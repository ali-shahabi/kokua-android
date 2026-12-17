package com.alishahabi.kokua.agent

import com.alishahabi.kokua.BuildConfig
import com.alishahabi.kokua.api.arr
import com.alishahabi.kokua.api.int
import com.alishahabi.kokua.api.obj
import com.alishahabi.kokua.api.str
import com.alishahabi.kokua.api.long
import com.alishahabi.kokua.data.ChatMessageEntity
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Debug-only local responder used when "Demo mode" is chosen in onboarding. It exercises the
 * exact same UI, tool traces and local tools (SMS search, notification search, memory) without
 * an API key or network, which keeps QA possible on an emulator.
 */
class DemoAgent(
    private val tools: LocalTools,
) : AgentEngine {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    override suspend fun respond(history: List<ChatMessageEntity>, onEvent: suspend (AgentEvent) -> Unit): AgentResult {
        val lastUser = history.lastOrNull { it.role == "user" }
        val message = lastUser?.content.orEmpty().trim()
        val lower = message.lowercase()
        val hasImage = !lastUser?.attachmentPath.isNullOrBlank()
        val traces = mutableListOf<ToolTrace>()
        val reply = when {
            hasImage -> "I can see you attached a photo! Demo mode runs locally and can't analyze images, so add an API key in Settings (OpenCode Go, OpenRouter, ChatGPT or Gemini) and pick a vision-capable model to have me read or describe it. (Your photo stayed on this device.)"
            Regex("https?://\\S+").containsMatchIn(message) -> handleOpenUrl(message, traces, onEvent)
            // Feed "Discuss" and the feed item text can mention goals, texts or notifications — keep it first.
            lower.startsWith("tell me more about this:") -> handleFeedDiscuss(message)
            // Scheduled messages / reminders ("send me hi at 8 PM", "remind me in 5 minutes to stretch").
            looksLikeScheduling(lower) -> handleSchedule(message, traces, onEvent)
            lower.startsWith("order") || lower.startsWith("buy") || lower.startsWith("purchase") || lower.contains("place an order") ->
                handleApproval(message, traces, onEvent)
            lower.startsWith("text ") || lower.startsWith("send a text") -> handleTextApproval(message, traces, onEvent)
            lower.startsWith("email ") || lower.startsWith("send an email") -> handleEmailApproval(message, traces, onEvent)
            lower.startsWith("directions to ") || lower.startsWith("navigate to ") -> handleMapsApproval(message, traces, onEvent)
            lower.startsWith("search") || lower.startsWith("google ") || lower.startsWith("look up") || lower.contains("search the web") ->
                handleWebSearch(message, traces, onEvent)
            lower.startsWith("remember") -> handleRemember(message, traces, onEvent)
            lower.contains("forget") -> handleForget(message, traces, onEvent)
            lower.contains("what do you remember") || lower.contains("my memory") || lower == "memory" ->
                handleListMemory(traces, onEvent)
            lower.contains("goal") -> handleGoals(traces, onEvent)
            lower.contains("notes into a plan") || lower.contains("turn my notes") ->
                "I can turn your notes into a plan. Paste the details here in one message — dates, people, places and constraints — and with an API key connected I'll organize them into clear steps you can keep. In demo mode I can still save a goal for you: try \"help me plan my goals\" or add one in the Goals tab."
            lower == "what can you help me with?" ->
                "In demo mode I can work with your local data right now: summarize your texts, check notifications, remember facts, schedule messages and reminders (try \"Send me hi at 8 PM\" or \"Remind me in 5 minutes to stretch\"), search the live web, open a link, prepare approvals (orders, texts, emails, directions), and review your goals. Add an API key in Settings (OpenCode Go, OpenRouter, ChatGPT or Gemini) for full open-ended chat."
            lower.contains("message") || lower.contains("sms") || lower.contains("text") ->
                handleMessages(traces, onEvent)
            lower.contains("notification") || lower.contains("missed") || lower.contains("alert") ->
                handleNotifications(traces, onEvent)
            lower.contains("hello") || lower.contains("hi") || lower.contains("hey") ->
                "Hey! I'm in demo mode, so I answer from local rules instead of a real model. Try \"summarize my messages\", \"what notifications did I miss?\", \"search the web for OpenCode Go\", \"remember that I prefer tea\", \"what do you remember?\", or \"help me plan my goals\"."
            else -> "I'm running in demo mode right now, so I can only show a few local abilities. Try searching messages or notifications, reviewing your goals, or telling me something to remember — then add an API key in Settings (OpenCode Go, OpenRouter, ChatGPT or Gemini) to chat for real."
        }
        onEvent(AgentEvent.Status(""))
        streamText(reply, onEvent)
        return AgentResult(reply, traces)
    }

    private suspend fun runTool(
        name: String,
        args: JsonObject,
        traces: MutableList<ToolTrace>,
        onEvent: suspend (AgentEvent) -> Unit,
    ): ToolExecution {
        var trace = ToolTrace(id = "demo_${traces.size}", name = name, title = KokuaAgent.toolTitle(name), running = true)
        traces.add(trace)
        onEvent(AgentEvent.ToolStarted(trace))
        onEvent(AgentEvent.Status(KokuaAgent.statusForTool(name)))
        delay(350)
        val exec = tools.execute(name, args.toString())
        trace = trace.copy(title = exec.title, summary = exec.summary, detail = exec.detail, running = false, ok = exec.ok)
        traces[traces.lastIndex] = trace
        onEvent(AgentEvent.ToolFinished(trace))
        delay(150)
        return exec
    }

    private suspend fun handleRemember(
        message: String,
        traces: MutableList<ToolTrace>,
        onEvent: suspend (AgentEvent) -> Unit,
    ): String {
        val fact = message.replace(Regex("(?i)^remember( that)?[ ,:]*"), "").trim()
        if (fact.isBlank()) return "Tell me what to remember, for example: \"Remember that I prefer aisle seats.\""
        val exec = runTool(
            "save_memory",
            buildJsonObject {
                put("text", demoThirdPerson(fact))
                put("category", "notes")
                put("importance", 3)
            },
            traces, onEvent,
        )
        val root = runCatching { json.parseToJsonElement(exec.modelContent) as JsonObject }.getOrNull()
        return when {
            root?.str("status") == "saved" -> "Got it — I'll remember that: \"$fact\". You can review or edit it in Library → MEMORY.md."
            root?.str("status") == "rejected" -> "I'd rather not keep one-time codes or sensitive numbers in memory."
            else -> "I couldn't save that (${exec.detail})."
        }
    }

    private suspend fun handleForget(
        message: String,
        traces: MutableList<ToolTrace>,
        onEvent: suspend (AgentEvent) -> Unit,
    ): String {
        val query = message.replace(Regex("(?i).*forget( that| about)?[ ,:]*"), "").trim()
        if (query.isBlank()) return "What should I forget? Tell me the fact or its topic."
        val exec = runTool("forget_memory", buildJsonObject { put("query", query) }, traces, onEvent)
        val root = runCatching { json.parseToJsonElement(exec.modelContent) as JsonObject }.getOrNull()
        val deleted = root?.int("deleted") ?: 0
        return if (deleted > 0) {
            if (deleted == 1) "Done — I forgot that memory." else "Done — I forgot $deleted matching memories."
        } else "I couldn't find a memory matching \"$query\"."
    }

    private suspend fun handleListMemory(
        traces: MutableList<ToolTrace>,
        onEvent: suspend (AgentEvent) -> Unit,
    ): String {
        val exec = runTool("list_memories", buildJsonObject { put("category", "all") }, traces, onEvent)
        val root = runCatching { json.parseToJsonElement(exec.modelContent) as JsonObject }.getOrNull()
        val memories = root?.arr("memories")?.mapNotNull { it as? JsonObject }.orEmpty()
        if (memories.isEmpty()) return "I don't have any long-term memories yet. Tell me something like \"Remember that I prefer tea over coffee.\""
        return buildString {
            append("Here's what I remember right now (${memories.size}):\n")
            memories.take(12).forEach { m -> append("\n• ").append(m.str("text") ?: "") }
        }
    }

    private suspend fun handleGoals(
        traces: MutableList<ToolTrace>,
        onEvent: suspend (AgentEvent) -> Unit,
    ): String {
        val exec = runTool("list_goals", buildJsonObject { }, traces, onEvent)
        val root = runCatching { json.parseToJsonElement(exec.modelContent) as JsonObject }.getOrNull()
        val goals = root?.arr("goals")?.mapNotNull { it as? JsonObject }.orEmpty()
        val active = goals.filter { it.str("done") != "true" }
        val tracking = active.filter { it.str("section") == "tracking" }
        val open = active.filter { it.str("section") != "tracking" }
        val done = goals.size - active.size
        if (active.isEmpty()) {
            return if (done > 0) {
                "All $done of your goals are marked done — nice work. Add a new one in the Goals tab (or tell me one) whenever you're ready."
            } else {
                "You don't have any goals yet. Add one in the Goals tab, or tell me something like \"help me plan my goals\" once you've added a few."
            }
        }
        fun row(g: JsonObject): String {
            val title = g.str("title").orEmpty()
            val details = g.str("details").orEmpty()
            return "• **$title**" + if (details.isNotBlank()) " — $details" else ""
        }
        return buildString {
            append("Here's a quick plan based on your ${active.size} open ${if (active.size == 1) "goal" else "goals"}:\n")
            if (tracking.isNotEmpty()) {
                append("\n**Tracking now**\n")
                tracking.take(6).forEach { append(row(it)).append('\n') }
            }
            if (open.isNotEmpty()) {
                append("\n**Goals to move forward**\n")
                open.take(6).forEach { append(row(it)).append('\n') }
            }
            append("\n**Next step:** pick one item above and give it a single small action for today — you can edit it in the Goals tab or ask me to update it.")
            if (done > 0) append("\n\n$done completed ${if (done == 1) "item" else "items"} in Done.")
            append("\n\n(Demo mode — read from your Goals tab locally; add an API key in Settings for a full planning conversation.)")
        }
    }

    private fun handleFeedDiscuss(message: String): String {
        val rest = message.substringAfter(':').trim().removeSuffix(".").trim()
        val cut = rest.indexOf(". ")
        val title = (if (cut > 0) rest.substring(0, cut) else rest).trim()
        val body = if (cut > 0) rest.substring(cut + 2).trim() else ""
        return buildString {
            append("Here's more on **").append(title.ifBlank { "that post" }).append("**")
            if (body.isNotBlank()) append(":\n\n").append(body)
            append("\n\nFeed posts are generated for you — in demo mode they're local samples. Ask me in your own words and, with an API key connected, I'll dig into the topic for real.")
        }
    }

    private suspend fun handleWebSearch(
        message: String,
        traces: MutableList<ToolTrace>,
        onEvent: suspend (AgentEvent) -> Unit,
    ): String {
        val query = message
            .replace(Regex("(?i)^(please\\s+)?(can you\\s+)?(search( the web)?( for)?|google|look up)\\s*"), "")
            .trim()
            .ifBlank { "OpenCode Go" }
        val exec = runTool("web_search", buildJsonObject { put("query", query); put("count", 5) }, traces, onEvent)
        if (!exec.ok) return "I couldn't search the web just now (${exec.detail}). Check your connection and try again."
        val root = runCatching { json.parseToJsonElement(exec.modelContent) as JsonObject }.getOrNull()
        val rows = root?.arr("results")?.mapNotNull { it as? JsonObject }.orEmpty()
        if (rows.isEmpty()) return "I couldn't find web results for \"$query\"."
        return buildString {
            append("Here's what I found for **").append(query).append("**:\n")
            rows.take(5).forEach { r ->
                val title = r.str("title") ?: "Result"
                val url = r.str("url") ?: ""
                append("\n• [").append(title).append("](").append(url).append(")")
                val snippet = r.str("snippet").orEmpty().replace("\n", " ")
                if (snippet.isNotBlank()) append(" — ").append(snippet.take(180))
            }
            append("\n\n(Demo mode — live results without a model summary.)")
        }
    }

    private suspend fun handleOpenUrl(
        message: String,
        traces: MutableList<ToolTrace>,
        onEvent: suspend (AgentEvent) -> Unit,
    ): String {
        val url = Regex("https?://[^\\s)<>\\]]+").find(message)?.value
            ?: return "Send me a full http(s) link and I'll read it."
        val exec = runTool("open_url", buildJsonObject { put("url", url) }, traces, onEvent)
        if (!exec.ok) return "I couldn't open that page: ${exec.detail}"
        val root = runCatching { json.parseToJsonElement(exec.modelContent) as JsonObject }.getOrNull()
        val title = root?.str("title") ?: url
        val content = root?.str("content").orEmpty()
        return "**$title**\n\n${content.take(1800)}\n\n(Demo mode — direct page text, no model summary.)"
    }

    private suspend fun handleApproval(
        message: String,
        traces: MutableList<ToolTrace>,
        onEvent: suspend (AgentEvent) -> Unit,
    ): String {
        val item = message.replace(Regex("(?i)^(please\\s+)?(order|buy|purchase)\\s*"), "").trim().ifBlank { "an item" }
        val exec = runTool(
            "request_approval",
            buildJsonObject {
                put("title", "Checkout")
                put("merchant", "example-store.com")
                put("description", "Kōkua wants to place an order for $item. Verify the item and terms before approving.")
                put("amount", "$80")
                put("details", "Estimated total $80 · Free shipping · 2-year warranty")
                put("url", "https://example.com")
            },
            traces, onEvent,
        )
        return if (exec.ok) {
            "I've prepared an approval request for \"$item\" — review it in Activity & approvals → Approvals and tap Allow or Deny."
        } else {
            "I couldn't create that approval request (${exec.detail})."
        }
    }

    private suspend fun handleTextApproval(
        message: String,
        traces: MutableList<ToolTrace>,
        onEvent: suspend (AgentEvent) -> Unit,
    ): String {
        val rest = message.replace(Regex("(?i)^(send a text|text)\\s*(to\\s*)?"), "").trim()
        val recipient = rest.substringBefore(' ').ifBlank { "Sara" }
        val body = rest.substringAfter(' ', "").ifBlank { "Hi!" }
        val exec = runTool(
            "request_approval",
            buildJsonObject {
                put("title", "Text $recipient")
                put("description", "Kōkua wants to send a text to $recipient: \"$body\". Tap Allow to open Messages with it pre-filled.")
                put("action", "sms")
                put("target", "+15551234567")
                put("body", body)
            },
            traces, onEvent,
        )
        return if (exec.ok) "I've prepared an approval request to text $recipient — review it in Activity & approvals → Approvals and tap Allow or Deny."
        else "I couldn't create that approval request (${exec.detail})."
    }

    private suspend fun handleEmailApproval(
        message: String,
        traces: MutableList<ToolTrace>,
        onEvent: suspend (AgentEvent) -> Unit,
    ): String {
        val rest = message.replace(Regex("(?i)^(send an email|email)\\s*(to\\s*)?"), "").trim()
        val address = rest.substringBefore(' ').let { if ('@' in it) it else "friend@example.com" }
        val body = rest.substringAfter(' ', "").ifBlank { "Hello!" }
        val exec = runTool(
            "request_approval",
            buildJsonObject {
                put("title", "Email $address")
                put("description", "Kōkua wants to send an email to $address: \"$body\". Tap Allow to open your email app with it pre-filled.")
                put("action", "email")
                put("target", address)
                put("body", body)
            },
            traces, onEvent,
        )
        return if (exec.ok) "I've prepared an approval request to email $address — review it in Activity & approvals → Approvals and tap Allow or Deny."
        else "I couldn't create that approval request (${exec.detail})."
    }

    private suspend fun handleMapsApproval(
        message: String,
        traces: MutableList<ToolTrace>,
        onEvent: suspend (AgentEvent) -> Unit,
    ): String {
        val query = message.replace(Regex("(?i)^(directions|navigate)\\s*to\\s*"), "").trim().ifBlank { "coffee near me" }
        val exec = runTool(
            "request_approval",
            buildJsonObject {
                put("title", "Directions to $query")
                put("description", "Kōkua wants to open Maps for \"$query\". Tap Allow to launch directions.")
                put("action", "maps")
                put("target", query)
            },
            traces, onEvent,
        )
        return if (exec.ok) "I've prepared an approval request for directions to $query — review it in Activity & approvals → Approvals and tap Allow or Deny."
        else "I couldn't create that approval request (${exec.detail})."
    }

    private fun looksLikeScheduling(lower: String): Boolean {
        val wantsSend = Regex("^(please\\s+)?(send|remind|message|text|notify|schedule)\\b").containsMatchIn(lower)
        val hasTime = lower.contains(" at ") || lower.contains("tomorrow") || lower.contains("today") ||
            lower.contains("every day") || lower.contains("daily") ||
            AutomationTime.findRelativePhrase(lower) != null
        return wantsSend && hasTime
    }

    private suspend fun handleSchedule(
        message: String,
        traces: MutableList<ToolTrace>,
        onEvent: suspend (AgentEvent) -> Unit,
    ): String {
        val lower = message.lowercase()
        var rest = message.trim()
        var timeText: String? = null
        val relative = AutomationTime.findRelativePhrase(rest)
        val atIndex = rest.lowercase().lastIndexOf(" at ")
        when {
            relative != null -> {
                timeText = relative
                val idx = rest.indexOf(relative, ignoreCase = true)
                if (idx >= 0) rest = (rest.substring(0, idx) + rest.substring(idx + relative.length)).trim()
            }
            atIndex >= 0 -> {
                val afterAt = rest.substring(atIndex + 4).trim()
                var before = rest.substring(0, atIndex).trim()
                var dayPrefix = ""
                val beforeLower = before.lowercase()
                when {
                    beforeLower.endsWith(" tomorrow") -> {
                        dayPrefix = "tomorrow "
                        before = before.dropLast(" tomorrow".length).trim()
                    }
                    beforeLower.endsWith(" today") -> {
                        dayPrefix = "today "
                        before = before.dropLast(" today".length).trim()
                    }
                }
                timeText = (dayPrefix + afterAt).trim()
                rest = before
            }
            else -> {
                val tomorrowIdx = rest.lowercase().indexOf("tomorrow")
                if (tomorrowIdx > 0) {
                    timeText = rest.substring(tomorrowIdx).trim()
                    rest = rest.substring(0, tomorrowIdx).trim()
                }
            }
        }
        if (timeText.isNullOrBlank()) {
            return "Tell me when to send it — for example \"Send me hi at 8 PM\" or \"Remind me in 10 minutes to stretch\"."
        }
        val repeat = if (lower.contains("every day") || lower.contains("everyday") || lower.contains("daily")) "daily" else "once"
        var content = rest
        content = content.replace(
            Regex("(?i)^(please\\s+)?(schedule (a )?(message|reminder)( to)?|remind me to|remind me|send me|send|message me|message|text me|text|notify me|notify)( a message| a note| that)?\\s*"),
            "",
        ).trim()
        content = content.replace(Regex("(?i)^(that|to)\\s+"), "").trim()
        content = content.replace(Regex("(?i)\\s*(every day|everyday|daily)$"), "").trim().trim('.', ',', '!', ' ')
        if (content.isBlank()) content = "Hi"
        val inMinutes = AutomationTime.parseInMinutes(timeText)
        val args = buildJsonObject {
            put("message", content)
            if (inMinutes != null) put("in_minutes", inMinutes) else put("time", timeText)
            put("repeat", repeat)
        }
        val exec = runTool("schedule_message", args, traces, onEvent)
        if (!exec.ok) return "I couldn't schedule that: ${exec.detail}"
        val root = runCatching { json.parseToJsonElement(exec.modelContent) as JsonObject }.getOrNull()
        val triggerAt = root?.long("trigger_at_ms")
        val whenText = if (triggerAt != null) AutomationTime.formatFriendly(triggerAt, System.currentTimeMillis()) else timeText
        val repeatNote = if (repeat == "daily") " (every day)" else ""
        return "Scheduled — I'll send you \"$content\" $whenText$repeatNote. It will appear in this chat and as a notification."
    }

    private suspend fun handleMessages(
        traces: MutableList<ToolTrace>,
        onEvent: suspend (AgentEvent) -> Unit,
    ): String {
        if (!BuildConfig.SMS_INBOX) return handleMessageNotifications(traces, onEvent)
        val exec = runTool("search_messages", buildJsonObject { put("limit", 8) }, traces, onEvent)
        val root = runCatching { json.parseToJsonElement(exec.modelContent) as JsonObject }.getOrNull()
        val rows = root?.arr("messages")?.mapNotNull { it as? JsonObject }.orEmpty()
        if (rows.isEmpty()) return "I don't see any texts yet. Grant the Messages permission in Settings → Permissions, then try again."
        return buildString {
            append("Here are your ${rows.size} most recent texts:\n")
            rows.take(6).forEach { m ->
                val dir = if (m.str("direction") == "sent") "You →" else ""
                append("\n• ").append(dir).append(m.str("contact") ?: "").append(" (").append(m.str("time") ?: "").append("): ")
                append((m.str("text") ?: "").take(140))
            }
            append("\n\n(Demo mode — summaries are assembled locally, not by a model.)")
        }
    }

    /** Play-flavor fallback: message alerts come from notification access, not the SMS inbox. */
    private suspend fun handleMessageNotifications(
        traces: MutableList<ToolTrace>,
        onEvent: suspend (AgentEvent) -> Unit,
    ): String {
        val exec = runTool("search_notifications", buildJsonObject { put("limit", 8) }, traces, onEvent)
        val root = runCatching { json.parseToJsonElement(exec.modelContent) as JsonObject }.getOrNull()
        val rows = root?.arr("notifications")?.mapNotNull { it as? JsonObject }.orEmpty()
        if (rows.isEmpty()) {
            return "I don't see any message alerts yet. Enable Notification access in Settings → Permissions, then try again. (This build reads message alerts from notifications instead of the SMS inbox.)"
        }
        return buildString {
            append("This build reads message alerts from notifications rather than the SMS inbox. Here are your ${rows.size} most recent notifications:\n")
            rows.take(6).forEach { n ->
                append("\n• ").append(n.str("app") ?: "").append(": ").append(n.str("title") ?: "")
                val text = n.str("text").orEmpty()
                if (text.isNotBlank()) append(" — ").append(text.take(110))
                append(" (").append(n.str("time") ?: "").append(")")
            }
            append("\n\n(Demo mode — summaries are assembled locally, not by a model.)")
        }
    }

    private suspend fun handleNotifications(
        traces: MutableList<ToolTrace>,
        onEvent: suspend (AgentEvent) -> Unit,
    ): String {
        val exec = runTool("search_notifications", buildJsonObject { put("limit", 8) }, traces, onEvent)
        val root = runCatching { json.parseToJsonElement(exec.modelContent) as JsonObject }.getOrNull()
        val rows = root?.arr("notifications")?.mapNotNull { it as? JsonObject }.orEmpty()
        if (rows.isEmpty()) return "I haven't captured any notifications yet. Enable Notification access in Settings → Permissions, then try again."
        return buildString {
            append("You have ${rows.size} recent notifications:\n")
            rows.take(6).forEach { n ->
                append("\n• ").append(n.str("app") ?: "").append(": ").append(n.str("title") ?: "")
                val text = n.str("text").orEmpty()
                if (text.isNotBlank()) append(" — ").append(text.take(110))
                append(" (").append(n.str("time") ?: "").append(")")
            }
            append("\n\n(Demo mode — summaries are assembled locally, not by a model.)")
        }
    }

    /** Demo-only helper: turn casual first-person facts into third-person notes. */
    private fun demoThirdPerson(fact: String): String {
        val text = fact.trim()
        val match = Regex("(?i)^i\\s+([a-z']+)(.*)$").find(text)
        if (match != null) {
            val verb = match.groupValues[1].lowercase()
            val rest = match.groupValues[2]
            val third = when (verb) {
                "am" -> "is"
                "have" -> "has"
                "do" -> "does"
                "go" -> "goes"
                "don't" -> "doesn't"
                "can", "will", "would", "should", "could", "might", "must", "did", "didn't", "was", "were", "had" -> verb
                else -> when {
                    verb.endsWith("y") && verb.length > 1 && verb[verb.length - 2] !in "aeiou" -> verb.dropLast(1) + "ies"
                    verb.endsWith("s") || verb.endsWith("x") || verb.endsWith("z") ||
                        verb.endsWith("ch") || verb.endsWith("sh") -> verb + "es"
                    else -> verb + "s"
                }
            }
            return "The user $third$rest"
        }
        return com.alishahabi.kokua.memory.MemoryRepository.thirdPerson(text)
    }

    private suspend fun streamText(text: String, onEvent: suspend (AgentEvent) -> Unit) {
        val chunks = text.split(" ")
        val buffer = StringBuilder()
        for ((index, word) in chunks.withIndex()) {
            buffer.append(word).append(if (index == chunks.lastIndex) "" else " ")
            if (buffer.length >= 14 || index == chunks.lastIndex) {
                onEvent(AgentEvent.TextDelta(buffer.toString()))
                buffer.clear()
                delay(18)
            }
        }
    }
}
