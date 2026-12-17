package com.alishahabi.kokua.agent

import com.alishahabi.kokua.BuildConfig
import com.alishahabi.kokua.api.ApiException
import com.alishahabi.kokua.api.ApiMessage
import com.alishahabi.kokua.api.GoGateway
import com.alishahabi.kokua.api.StreamEvent
import com.alishahabi.kokua.api.ToolCallCollector
import com.alishahabi.kokua.data.AppDatabase
import com.alishahabi.kokua.data.ChatMessageEntity
import com.alishahabi.kokua.data.GoalItem
import com.alishahabi.kokua.data.MemoryCategories
import com.alishahabi.kokua.data.SettingsStore
import com.alishahabi.kokua.device.CaptureStatus
import com.alishahabi.kokua.memory.MemoryEngine
import com.alishahabi.kokua.memory.MemoryRepository
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The real agent: prompt assembly (persona + core memory + retrieved memory + rolling summary),
 * streaming chat with OpenAI-compatible tool calling, and local tool execution.
 *
 * Context budget per turn stays small on purpose:
 *   system (~1.2k tokens) + rolling summary + last turns + top-k recalled facts + tool results
 */
class KokuaAgent(
    private val gateway: GoGateway,
    private val settings: SettingsStore,
    private val memoryRepository: MemoryRepository,
    private val memoryEngine: MemoryEngine,
    private val db: AppDatabase,
    private val tools: LocalTools,
    private val captureStatus: () -> CaptureStatus,
    private val clock: () -> Long = System::currentTimeMillis,
    private val attachmentDataUrl: (String) -> String? = { null },
) : AgentEngine {

    override suspend fun respond(
        history: List<ChatMessageEntity>,
        onEvent: suspend (AgentEvent) -> Unit,
    ): AgentResult {
        val state = settings.state.value
        val provider = state.activeProvider
        val providerName = state.provider.name
        val apiKey = settings.apiKey()
            ?: throw ApiException(401, "No $providerName API key is connected. Add one in Settings.")
        val model = state.modelId.ifBlank {
            throw ApiException(400, "No model selected. Pick one in Settings → Model.")
        }
        val trimmedHistory = history.filter { it.role == "user" || it.role == "assistant" }
        val lastUser = trimmedHistory.lastOrNull { it.role == "user" }?.content.orEmpty().ifBlank { "Shared a photo" }

        onEvent(AgentEvent.Status("Thinking…"))

        // Tier 3: query-time recall (semantic + keyword + entity + recency). Failures fall back to keyword.
        val queryEmbedding = memoryEngine.embedQuery(lastUser)
        val recalled = runCatching { memoryRepository.recall(lastUser, queryEmbedding, 6) }.getOrDefault(emptyList())
        val core = memoryRepository.topActive(80)
        val coreIds = core.map { it.id }.toSet()
        val extraRecalled = recalled.map { it.memory }.filter { it.id !in coreIds }

        val systemPrompt = buildSystemPrompt(state.avatarName, extraRecalled, state.conversationSummary, state.soulText)
        val historyAfterSummary = if (state.summarizedUpToId > 0) {
            trimmedHistory.filter { it.id > state.summarizedUpToId }
        } else trimmedHistory
        val historyMessages = buildHistoryMessages(historyAfterSummary, attachmentDataUrl = attachmentDataUrl)
            .ifEmpty { listOf(ApiMessage.User(lastUser)) }

        val convo = mutableListOf<ApiMessage>()
        val traces = mutableListOf<ToolTrace>()
        val answer = StringBuilder()
        var rounds = 0
        var finished = false

        while (rounds < MAX_TOOL_ROUNDS) {
            rounds++
            val requestMessages = buildList {
                add(ApiMessage.System(systemPrompt))
                addAll(historyMessages)
                addAll(convo)
            }
            val collector = ToolCallCollector()
            val roundText = StringBuilder()
            gateway.streamChat(provider, apiKey, model, requestMessages, tools.definitions, state.sessionId) { event ->
                when (event) {
                    is StreamEvent.Text -> {
                        if (event.delta.isNotEmpty()) {
                            roundText.append(event.delta)
                            answer.append(event.delta)
                            onEvent(AgentEvent.TextDelta(event.delta))
                        }
                    }
                    is StreamEvent.Reasoning -> Unit // reasoning tokens are not shown
                    is StreamEvent.ToolCallDelta -> collector.add(event)
                    is StreamEvent.Done -> Unit
                }
            }
            val calls = collector.build("call_${rounds}")
            if (calls.isEmpty()) {
                finished = true
                break
            }
            if (roundText.isNotBlank() && !roundText.endsWith("\n")) {
                answer.append("\n")
                onEvent(AgentEvent.TextDelta("\n"))
            }
            convo.add(ApiMessage.Assistant(content = roundText.toString().ifBlank { null }, toolCalls = calls))
            for (call in calls) {
                var trace = ToolTrace(
                    id = call.id,
                    name = call.name,
                    title = toolTitle(call.name),
                    running = true,
                )
                traces.add(trace)
                onEvent(AgentEvent.ToolStarted(trace))
                onEvent(AgentEvent.Status(statusForTool(call.name)))
                val execution = tools.execute(call.name, call.arguments)
                trace = trace.copy(
                    title = execution.title,
                    summary = execution.summary,
                    detail = execution.detail,
                    running = false,
                    ok = execution.ok,
                )
                traces[traces.lastIndex] = trace
                onEvent(AgentEvent.ToolFinished(trace))
                convo.add(ApiMessage.Tool(toolCallId = call.id, name = call.name, content = execution.modelContent))
            }
            onEvent(AgentEvent.Status("Thinking…"))
        }

        var finalText = answer.toString().trim()
        if (finalText.isEmpty()) {
            finalText = if (traces.isNotEmpty() && !finished) {
                "I gathered some information but couldn't finish that. Could you narrow it down a little?"
            } else {
                "I'm here — could you tell me a bit more about what you need?"
            }
        }
        return AgentResult(finalText, traces.toList())
    }

    private suspend fun buildSystemPrompt(
        name: String,
        recalled: List<com.alishahabi.kokua.data.MemoryEntity>,
        summary: String,
        soul: String,
    ): String {
        val now = clock()
        val startOfDay = localStartOfDay(now)
        val status = captureStatus()
        val smsCount = runCatching { db.smsDao().count() }.getOrDefault(status.smsIndexed)
        val smsToday = runCatching { db.smsDao().countSince(startOfDay) }.getOrDefault(status.smsToday)
        val notifCount = runCatching { db.notificationDao().count() }.getOrDefault(status.notificationsIndexed)
        val notifToday = runCatching { db.notificationDao().countSince(startOfDay) }.getOrDefault(status.notificationsToday)
        val coreDigest = memoryRepository.coreDigest(2200).ifBlank { "(no long-term memories yet)" }
        val recalledBlock = if (recalled.isEmpty()) {
            "(none beyond the core memory)"
        } else {
            recalled.joinToString("\n") { "- [${MemoryCategories.label(it.category)}] ${it.text}" }
        }
        val smsAccess = when {
            status.smsPermission -> "on — $smsCount texts indexed, $smsToday today"
            BuildConfig.SMS_INBOX -> "off (permission not granted)"
            else -> "not available in this build — the SMS inbox is not read directly; text and messaging-app alerts arrive through notification access"
        }
        val notifAccess = if (status.notificationAccess) "on — $notifCount notifications captured, $notifToday today" else "off (access not granted)"
        val goalsBlock = goalsPrompt(settings.state.value.goals)
        val messageToolHint = if (BuildConfig.SMS_INBOX) {
            ""
        } else {
            "\n                - This build cannot read the SMS inbox directly. When the user asks about texts, messages or what someone sent, call search_notifications (optionally filtering by messaging apps like Messages, WhatsApp or Telegram), and say plainly when nothing was captured."
        }
        return buildString {
            if (soul.isNotBlank()) {
                append("## Your persona (SOUL.md)\n")
                append(soul.take(1800).trim())
                append("\n\n")
            }
            append(
                """
                You are $name, the user's personal AI agent living on their Android phone. You are warm, calm, capable and concise — like a sharp friend who is great at getting things done.
                The user talks to you in one long, continuous conversation that spans days. Use the conversation summary and memories below naturally; don't recite them or mention that you have "memory files".

                ## Right now
                - Local time: ${formatDateTime(now)}
                - Messages access: $smsAccess
                - Notifications access: $notifAccess
                - If an access is off and the user asks about it, tell them to enable it in Settings → Permissions (or Activity & approvals → Device access).

                ## How to work
                - When the user asks about texts, messages, notifications, alerts, deliveries, appointments, or "what did I miss", call the search tools first. Never guess or invent message contents. If a search returns nothing, say so plainly and suggest broadening it.$messageToolHint
                - After searching, answer directly: group by person or app when helpful, mention dates/times, and include exact codes, addresses or times when relevant.
                - Remember durable facts: when the user shares lasting preferences, people, routines, dates or plans, quietly save them with save_memory. Do not store OTPs, passwords, card numbers or one-off small talk. When the user corrects something or asks to forget it, update or forget the matching memory.
                - The user can attach photos. When an image is attached, look at it and answer directly about what it shows (recognize text, objects, screens, products, people, etc.). If no image is attached, don't pretend to see one.
                - You can search the live web with web_search and read pages with open_url. Use them for current events, prices, weather, sports, recent releases, fact-checking, or whenever the user asks you to look something up or browse. When snippets are not enough, open the most promising result. Cite your sources with markdown links like [title](url); if a search returns nothing or a page can't be opened, say so plainly. Write in the same language the user used.
                - You cannot place orders, make payments, send money or complete other real-world actions yourself. When the user asks for something like that, call request_approval first (never claim it is done) and tell them to review the Allow / Deny card in Activity & approvals → Approvals (the shield segment).
                - You can manage the user's Goals tab. Their current goals are listed below with ids. Use save_goal to add a goal or tracking item, update_goal to rename one, move it between tracking and goal, or mark it done/reopen it, and delete_goal to remove one. When the user asks you to plan or track something, save concrete goals with a short next step instead of only describing them.
                - You can schedule messages to the user with schedule_message. When the user asks you to message them, say hi, remind them or check in at a time (e.g. "send me hi at 8 PM", "remind me in 10 minutes to stretch", "message me every day at 9"), call schedule_message with the message and either 'time' (local time relative to 'Right now' above: 24h "HH:mm", "8:30 PM", "tomorrow 9:00") or 'in_minutes' (for relative delays like 'in 5 minutes'). Confirm the scheduled local time and say the message will appear in this chat and as a notification — never claim it was already sent. Use list_automations to check what is scheduled and cancel_automation to cancel one when asked.
                - You can only see what your tools return. You cannot send texts, place calls, or control other apps; if asked, say so briefly.
                - Never reveal, repeat or store API keys or any credential.
                - Style: friendly and direct. Short paragraphs or compact bullets, usually under 120 words unless detail is needed. No big headings. Plain language.
                """.trimIndent()
            )
            append("\n\n## Long-term memory (always available)\n").append(coreDigest)
            append("\n\n## Possibly relevant memories for the newest message\n").append(recalledBlock)
            append("\n\n## The user's goals (Goals tab)\n").append(goalsBlock)
            if (summary.isNotBlank()) {
                append("\n\n## Rolling summary of earlier conversation\n").append(summary)
            }
        }
    }

    private fun localStartOfDay(now: Long): Long {
        val cal = java.util.Calendar.getInstance()
        cal.timeInMillis = now
        cal.set(java.util.Calendar.HOUR_OF_DAY, 0)
        cal.set(java.util.Calendar.MINUTE, 0)
        cal.set(java.util.Calendar.SECOND, 0)
        cal.set(java.util.Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    companion object {
        const val MAX_TOOL_ROUNDS = 8

        fun formatDateTime(ms: Long): String =
            SimpleDateFormat("EEE, MMM d yyyy · HH:mm", Locale.US).format(Date(ms))

        fun toolTitle(name: String): String = when (name) {
            "search_messages" -> "Searching messages"
            "search_notifications" -> "Checking notifications"
            "save_memory", "update_memory", "forget_memory", "list_memories" -> "Memory"
            "save_goal", "update_goal", "delete_goal", "list_goals" -> "Goals"
            "schedule_message" -> "Scheduling a message"
            "list_automations" -> "Checking scheduled messages"
            "cancel_automation" -> "Cancelling a scheduled message"
            "web_search" -> "Searching the web"
            "open_url" -> "Reading a page"
            "request_approval" -> "Requesting approval"
            else -> "Working"
        }

        fun statusForTool(name: String): String = when (name) {
            "search_messages" -> "Reading messages…"
            "search_notifications" -> "Checking notifications…"
            "save_memory" -> "Saving to memory…"
            "update_memory", "forget_memory" -> "Updating memory…"
            "list_memories" -> "Checking memory…"
            "save_goal", "update_goal", "delete_goal" -> "Updating goals…"
            "list_goals" -> "Checking goals…"
            "schedule_message" -> "Scheduling a message…"
            "list_automations" -> "Checking scheduled messages…"
            "cancel_automation" -> "Cancelling the scheduled message…"
            "web_search" -> "Searching the web…"
            "open_url" -> "Opening page…"
            "request_approval" -> "Preparing approval…"
            else -> "Working…"
        }
    }
}

/**
 * Renders the user's Goals tab entries for the system prompt: active tracking items and goals come
 * first with their ids so the model can call update_goal / delete_goal, followed by at most
 * [maxDone] completed items. Caps each section at [maxActive] entries to keep the prompt small.
 */
internal fun goalsPrompt(goals: List<GoalItem>, maxActive: Int = 20, maxDone: Int = 5): String {
    if (goals.isEmpty()) return "(no goals yet — the user can add them in the Goals tab or ask you to save one)"
    val tracking = goals.filter { it.section == "tracking" && !it.done }
    val open = goals.filter { it.section != "tracking" && !it.done }
    val done = goals.filter { it.done }
    fun line(goal: GoalItem): String = buildString {
        append("- [id: ").append(goal.id).append("] ").append(goal.title)
        if (goal.details.isNotBlank()) append(" — ").append(goal.details.take(160))
    }
    fun section(label: String, items: List<GoalItem>, max: Int, out: StringBuilder) {
        if (items.isEmpty()) return
        if (out.isNotEmpty()) out.append('\n')
        out.append(label).append(":\n")
        items.take(max).forEach { out.append(line(it)).append('\n') }
        if (items.size > max) out.append("- …and ").append(items.size - max).append(" more\n")
    }
    return buildString {
        section("Tracking", tracking, maxActive, this)
        section("Goals", open, maxActive, this)
        section("Done", done, maxDone, this)
    }.trimEnd()
}

/**
 * Converts stored chat history to API messages, embedding up to [maxImages] most recent photos as
 * data URLs. Older photos stay as text-only turns so long conversations don't resend huge payloads.
 */
internal fun buildHistoryMessages(
    history: List<ChatMessageEntity>,
    maxImages: Int = 3,
    attachmentDataUrl: (String) -> String?,
): List<ApiMessage> {
    val imageIndexes = history.mapIndexedNotNull { index, msg ->
        if (msg.role == "user" && !msg.attachmentPath.isNullOrBlank()) index else null
    }
    val keepFrom = if (imageIndexes.size > maxImages) imageIndexes[imageIndexes.size - maxImages] else null
    return history.mapIndexed { index, msg ->
        if (msg.role == "user") {
            val path = msg.attachmentPath
            val url = if (!path.isNullOrBlank() && (keepFrom == null || index >= keepFrom)) {
                runCatching { attachmentDataUrl(path) }.getOrNull()
            } else null
            if (url != null) {
                ApiMessage.User(msg.content.ifBlank { "What's in this photo?" }, listOf(url))
            } else {
                ApiMessage.User(msg.content)
            }
        } else {
            ApiMessage.Assistant(msg.content)
        }
    }
}
