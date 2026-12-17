package com.alishahabi.kokua.agent

import com.alishahabi.kokua.BuildConfig
import com.alishahabi.kokua.api.arr
import com.alishahabi.kokua.api.bool
import com.alishahabi.kokua.api.int
import com.alishahabi.kokua.api.long
import com.alishahabi.kokua.api.obj
import com.alishahabi.kokua.api.str
import com.alishahabi.kokua.data.AppDatabase
import com.alishahabi.kokua.data.AutomationItem
import com.alishahabi.kokua.data.GoalItem
import com.alishahabi.kokua.data.MemoryCategories
import com.alishahabi.kokua.data.SettingsStore
import com.alishahabi.kokua.device.SmsRepository
import com.alishahabi.kokua.memory.MemoryRepository
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ToolExecution(
    val title: String,
    val summary: String,
    val detail: String,
    val modelContent: String,
    val ok: Boolean = true,
)

/**
 * On-device tools the model can call. Everything executes locally against Room; only the
 * compact tool result is sent back to the model, and only for the current turn.
 */
class LocalTools(
    private val db: AppDatabase,
    private val memoryRepository: MemoryRepository,
    private val smsRepository: SmsRepository,
    private val clock: () -> Long = System::currentTimeMillis,
    private val web: WebGateway = WebTools(),
    private val settings: SettingsStore? = null,
    /** Called whenever scheduled messages change, so WorkManager can be re-synced. */
    private val onAutomationsChanged: (List<AutomationItem>) -> Unit = {},
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private val allDefinitions: List<JsonObject> = listOf(
        tool(
            name = "search_messages",
            description = "Search the user's local SMS inbox and sent messages on this phone. Use this whenever the user asks about texts, who messaged them, appointments, deliveries, addresses, plans or anything received by SMS. Returns newest matches first. Prefer specific keywords or a contact filter; an empty query returns the most recent messages.",
            properties = mapOf(
                "query" to stringProp("Optional keywords to look for in the message text or sender."),
                "contact" to stringProp("Optional contact filter: a phone number or part of the sender/recipient address."),
                "since_days" to intProp("Only include messages from the last N days (e.g. 1 for today, 7 for this week)."),
                "limit" to intProp("Maximum results to return, 1-50. Default 20."),
            ),
        ),
        tool(
            name = "search_notifications",
            description = if (BuildConfig.SMS_INBOX) {
                "Search notifications captured from apps on this phone (title, text and app name). Use this for questions about notifications, alerts, messages from other apps, deliveries, reminders, or what the user missed. Newest first."
            } else {
                "Search notifications captured from apps on this phone (title, text and app name), including text/SMS and messaging-app alerts. Use this for questions about texts, messages, notifications, alerts, deliveries, reminders, or what the user missed. Newest first."
            },
            properties = mapOf(
                "query" to stringProp("Optional keywords to look for in notification title/text/app name."),
                "app" to stringProp("Optional app name or package fragment, e.g. 'Telegram' or 'WhatsApp'."),
                "since_days" to intProp("Only include notifications from the last N days."),
                "limit" to intProp("Maximum results to return, 1-50. Default 20."),
            ),
        ),
        tool(
            name = "save_memory",
            description = "Store one durable fact about the user in long-term memory. Use it when the user shares lasting preferences, relationships, routines, important dates, plans or personal details they would expect you to remember later. Do not store OTPs, passwords, card numbers or one-off small talk. If a fact replaces an older memory, call update_memory or forget_memory first and keep the memory list clean.",
            properties = mapOf(
                "text" to stringProp("One short third-person sentence, e.g. 'The user prefers morning meetings'."),
                "category" to enumProp(listOf("profile", "people", "preferences", "routines", "notes"), "Memory category."),
                "importance" to intProp("1 (minor) to 5 (core, always relevant)."),
                "entities" to stringArrayProp("0-4 lowercase names/places/organizations this fact is about."),
            ),
            required = listOf("text", "category"),
        ),
        tool(
            name = "update_memory",
            description = "Correct or refine an existing memory by its numeric id (ids are shown in the memory list you were given).",
            properties = mapOf(
                "id" to intProp("Id of the memory to update."),
                "text" to stringProp("New fact text."),
                "category" to enumProp(listOf("profile", "people", "preferences", "routines", "notes"), "New category."),
                "importance" to intProp("New importance 1-5."),
            ),
            required = listOf("id", "text"),
        ),
        tool(
            name = "forget_memory",
            description = "Delete a memory the user wants forgotten. Provide an id when you know it, or a short query describing the memory.",
            properties = mapOf(
                "id" to intProp("Id of the memory to delete."),
                "query" to stringProp("Short description/keywords of the memory to forget when the id is unknown."),
            ),
        ),
        tool(
            name = "list_memories",
            description = "List the active long-term memories (optionally only one category) with their ids, categories and importance.",
            properties = mapOf(
                "category" to enumProp(listOf("all", "profile", "people", "preferences", "routines", "notes"), "Optional category filter."),
            ),
        ),
        tool(
            name = "save_goal",
            description = "Create a new goal or tracking item in the user's Goals tab. Use it when the user asks to set, track or save a goal, habit or plan they are working toward (e.g. 'help me eat healthier' -> save a concrete goal with a one-line next step).",
            properties = mapOf(
                "title" to stringProp("Short goal title, e.g. 'Run a 5K' or 'Weekly meal planning'."),
                "details" to stringProp("Optional one-line detail or next step."),
                "section" to enumProp(listOf("tracking", "goal"), "'tracking' for an item being actively worked on now, 'goal' for a future goal. Defaults to 'goal'."),
            ),
            required = listOf("title"),
        ),
        tool(
            name = "update_goal",
            description = "Update an existing goal by its id (ids are listed with the user's goals): rename it, change its details, move it between tracking and goal, or mark it done / reopen it.",
            properties = mapOf(
                "id" to stringProp("Id of the goal to update."),
                "title" to stringProp("New title (optional)."),
                "details" to stringProp("New one-line details or next step (optional)."),
                "section" to enumProp(listOf("tracking", "goal"), "Move the goal to this section (optional)."),
                "done" to booleanProp("true to mark the goal as done, false to reopen it (optional)."),
            ),
            required = listOf("id"),
        ),
        tool(
            name = "delete_goal",
            description = "Delete a goal by id when the user asks to remove it.",
            properties = mapOf(
                "id" to stringProp("Id of the goal to delete."),
            ),
            required = listOf("id"),
        ),
        tool(
            name = "list_goals",
            description = "List the user's goals and tracking items with their ids, details, section (tracking/goal) and done state. Returns the same list that is included in your prompt, refreshed after edits.",
            properties = emptyMap(),
        ),
        tool(
            name = "schedule_message",
            description = "Schedule a message from you (Kōkua) to be delivered to the user's chat at a future local time — also posted as a native Android notification, even when the app is closed. Use this whenever the user asks you to message them, say hi, remind them or check in at a time (e.g. 'send me hi at 8 PM', 'remind me to stretch in 10 minutes', 'message me every day at 9:00'). The current local time is in the 'Right now' section of your system prompt; resolve times relative to it. Confirm the scheduled local time; never claim the message was already sent.",
            properties = mapOf(
                "message" to stringProp("Text of the message to deliver to the user at that time."),
                "time" to stringProp("Local time to deliver: 24h 'HH:mm' (e.g. '18:30'), 12h '8:30 PM', optional 'today'/'tomorrow' prefix, 'YYYY-MM-DD HH:mm', or a relative phrase like 'in 5 minutes'."),
                "in_minutes" to intProp("Alternatively, deliver this many minutes from now (e.g. 5 for 'in 5 minutes', 60 for 'in an hour')."),
                "repeat" to enumProp(listOf("once", "daily"), "Deliver once (default) or every day at the same local time."),
            ),
            required = listOf("message"),
        ),
        tool(
            name = "list_automations",
            description = "List scheduled messages (pending reminders/check-ins) with their ids, message text, local time and repeat mode.",
            properties = emptyMap(),
        ),
        tool(
            name = "cancel_automation",
            description = "Cancel a scheduled message by its id (ids come from list_automations or schedule_message).",
            properties = mapOf(
                "id" to stringProp("Id of the scheduled message to cancel."),
            ),
            required = listOf("id"),
        ),
        tool(
            name = "web_search",
            description = "Search the live web for current information, news, prices, weather, sports, releases, or facts you are unsure about. Returns result titles, links and snippets. Use open_url to read a promising result in full, and cite sources with markdown links in your answer.",
            properties = mapOf(
                "query" to stringProp("What to search for. Use specific keywords; Persian queries are supported."),
                "count" to intProp("How many results to return, 1-8. Default 5."),
            ),
            required = listOf("query"),
        ),
        tool(
            name = "open_url",
            description = "Open a web page (http/https) and return its title and readable main text. Use it after web_search when snippets are not enough, or when the user shares a link to read.",
            properties = mapOf(
                "url" to stringProp("Full http(s) URL of the page to read."),
            ),
            required = listOf("url"),
        ),
        tool(
            name = "request_approval",
            description = "Ask the user to approve a sensitive or real-world action before it happens, then execute it after Allow: open a checkout/booking link, compose an SMS or email, or open Maps. Never claim the action was completed. This creates an Allow / Deny approval card the user reviews in the app under Activity & approvals → Approvals.",
            properties = mapOf(
                "title" to stringProp("Short action title, e.g. 'Checkout', 'Text Sara' or 'Directions'."),
                "merchant" to stringProp("Merchant, website or recipient involved, if any."),
                "description" to stringProp("One or two sentences explaining what will happen and what the user should verify before approving."),
                "amount" to stringProp("Estimated total including currency, e.g. '$80' (optional)."),
                "details" to stringProp("Compact summary of items or terms (optional)."),
                "url" to stringProp("Optional https checkout/booking link to open if the user approves."),
                "action" to enumProp(listOf("open_url", "sms", "email", "maps"), "What to run after Allow. Defaults to open_url when a URL/merchant is present."),
                "target" to stringProp("Phone number for sms, email address for email, or place/query for maps."),
                "body" to stringProp("Message text to pre-fill for sms or email."),
            ),
            required = listOf("title", "description"),
        ),
    )

    /**
     * Tools advertised to the model. The Play flavor has no SMS inbox permission, so direct SMS
     * search is not offered there; message alerts are found through search_notifications instead.
     */
    val definitions: List<JsonObject> =
        if (BuildConfig.SMS_INBOX) allDefinitions
        else allDefinitions.filterNot { it.obj("function")?.str("name") == "search_messages" }

    suspend fun execute(name: String, argumentsJson: String): ToolExecution {
        val args = runCatching { json.parseToJsonElement(argumentsJson) as? JsonObject }.getOrNull() ?: JsonObject(emptyMap())
        return runCatching {
            when (name) {
                "search_messages" -> if (BuildConfig.SMS_INBOX) {
                    searchMessages(args)
                } else {
                    fail("Direct SMS inbox access isn't available in this build. Use search_notifications to look for texts and messaging-app alerts.")
                }
                "search_notifications" -> searchNotifications(args)
                "save_memory" -> saveMemory(args)
                "update_memory" -> updateMemory(args)
                "forget_memory" -> forgetMemory(args)
                "list_memories" -> listMemories(args)
                "save_goal" -> saveGoal(args)
                "update_goal" -> updateGoal(args)
                "delete_goal" -> deleteGoal(args)
                "list_goals" -> listGoals()
                "schedule_message" -> scheduleMessage(args)
                "list_automations" -> listAutomations()
                "cancel_automation" -> cancelAutomation(args)
                "web_search" -> webSearch(args)
                "open_url" -> openUrl(args)
                "request_approval" -> requestApproval(args)
                else -> fail("Unknown tool: $name")
            }
        }.getOrElse { e ->
            fail("Tool failed: ${e.message ?: "unknown error"}")
        }
    }

    private suspend fun searchMessages(args: JsonObject): ToolExecution {
        val query = args.str("query")?.trim()?.takeIf { it.isNotEmpty() }
        val contact = args.str("contact")?.trim()?.takeIf { it.isNotEmpty() }
        val sinceDays = args.int("since_days")?.coerceIn(0, 3650)
        val limit = (args.int("limit") ?: 20).coerceIn(1, 50)
        val now = clock()
        val since = sinceDays?.takeIf { it > 0 }?.let { now - it * DAY_MS }
        // Pull the latest SMS from the provider first so answers are never stale.
        runCatching { smsRepository.syncInbox(now) }
        val rows = db.smsDao().search(query, contact, since, null, limit)
        val results = buildJsonArray {
            rows.forEach { sms ->
                add(buildJsonObject {
                    put("direction", if (sms.type == 2) "sent" else "received")
                    put("contact", sms.address)
                    put("time", formatDateTime(sms.date))
                    put("text", sms.body.take(400))
                })
            }
        }
        val detail = buildString {
            append("query=").append(query ?: "recent")
            contact?.let { append(" · contact=").append(it) }
            sinceDays?.let { append(" · last ").append(it).append("d") }
        }
        return ToolExecution(
            title = "Searched messages",
            summary = if (rows.isEmpty()) "none found" else "${rows.size} found",
            detail = detail,
            modelContent = buildJsonObject {
                put("count", rows.size)
                put("messages", results)
            }.toString(),
        )
    }

    private suspend fun searchNotifications(args: JsonObject): ToolExecution {
        val query = args.str("query")?.trim()?.takeIf { it.isNotEmpty() }
        val app = args.str("app")?.trim()?.takeIf { it.isNotEmpty() }
        val sinceDays = args.int("since_days")?.coerceIn(0, 3650)
        val limit = (args.int("limit") ?: 20).coerceIn(1, 50)
        val since = sinceDays?.takeIf { it > 0 }?.let { clock() - it * DAY_MS }
        val rows = db.notificationDao().search(query, app, since, null, limit)
        val results = buildJsonArray {
            rows.forEach { n ->
                add(buildJsonObject {
                    put("app", n.appName)
                    put("title", n.title)
                    put("text", n.text.take(300))
                    put("time", formatDateTime(n.postTime))
                })
            }
        }
        val detail = buildString {
            append("query=").append(query ?: "recent")
            app?.let { append(" · app=").append(it) }
            sinceDays?.let { append(" · last ").append(it).append("d") }
        }
        return ToolExecution(
            title = "Searched notifications",
            summary = if (rows.isEmpty()) "none found" else "${rows.size} found",
            detail = detail,
            modelContent = buildJsonObject {
                put("count", rows.size)
                put("notifications", results)
            }.toString(),
        )
    }

    private suspend fun saveMemory(args: JsonObject): ToolExecution {
        val text = args.str("text")?.trim().orEmpty()
        if (text.isBlank()) return fail("Missing 'text'.")
        if (MemoryRepository.looksSensitiveOrEphemeral(text)) {
            return fail("Refused: looks like a one-time code or sensitive number. Do not store it.")
        }
        val category = MemoryCategories.normalize(args.str("category") ?: MemoryCategories.NOTES)
        val importance = (args.int("importance") ?: 3).coerceIn(1, 5)
        val entities = when (val e = args["entities"]) {
            is JsonArray -> e.mapNotNull { (it as? JsonPrimitive)?.content }
            is JsonPrimitive -> e.content.split(',')
            else -> emptyList()
        }
        val id = memoryRepository.add(text, category, importance, source = "chat", entities = entities)
        return ToolExecution(
            title = "Saved to memory",
            summary = "",
            detail = text,
            modelContent = buildJsonObject {
                put("status", if (id != null) "saved" else "rejected")
                put("id", id ?: -1L)
            }.toString(),
        )
    }

    private suspend fun updateMemory(args: JsonObject): ToolExecution {
        val id = args.long("id") ?: return fail("Missing 'id'.")
        val existing = memoryRepository.allActive().firstOrNull { it.id == id } ?: return fail("Memory $id not found.")
        val text = args.str("text")?.trim()?.takeIf { it.isNotEmpty() } ?: existing.text
        if (MemoryRepository.looksSensitiveOrEphemeral(text)) return fail("Refused: looks like a one-time code or sensitive number.")
        val category = args.str("category")?.let { MemoryCategories.normalize(it) } ?: existing.category
        val importance = (args.int("importance") ?: existing.importance).coerceIn(1, 5)
        memoryRepository.update(id, text, category, importance)
        return ToolExecution(
            title = "Updated a memory",
            summary = "#$id",
            detail = text,
            modelContent = buildJsonObject { put("status", "updated"); put("id", id) }.toString(),
        )
    }

    private suspend fun forgetMemory(args: JsonObject): ToolExecution {
        val id = args.long("id")
        if (id != null) {
            memoryRepository.delete(id)
            return ToolExecution(
                title = "Forgot a memory",
                summary = "#$id",
                detail = "",
                modelContent = buildJsonObject { put("status", "deleted"); put("deleted", 1) }.toString(),
            )
        }
        val query = args.str("query")?.trim().orEmpty()
        if (query.isBlank()) return fail("Provide 'id' or 'query'.")
        val removed = memoryRepository.forgetMatching(query)
        return ToolExecution(
            title = "Forgot ${removed.size} ${if (removed.size == 1) "memory" else "memories"}",
            summary = "",
            detail = removed.joinToString("; ") { it.text }.take(240),
            modelContent = buildJsonObject {
                put("status", "deleted")
                put("deleted", removed.size)
                put("removed", buildJsonArray { removed.forEach { add(JsonPrimitive(it.text)) } })
            }.toString(),
        )
    }

    private suspend fun listMemories(args: JsonObject): ToolExecution {
        val category = args.str("category")?.lowercase()?.takeIf { it.isNotBlank() && it != "all" }
        val all = memoryRepository.allActive().filter { category == null || it.category == category }
        val results = buildJsonArray {
            all.forEach { m ->
                add(buildJsonObject {
                    put("id", m.id)
                    put("text", m.text)
                    put("category", m.category)
                    put("importance", m.importance)
                    put("updated", formatDateTime(m.updatedAt))
                })
            }
        }
        return ToolExecution(
            title = "Read memory",
            summary = "${all.size} ${if (all.size == 1) "fact" else "facts"}",
            detail = category?.let { "category=$it" } ?: "all categories",
            modelContent = buildJsonObject { put("count", all.size); put("memories", results) }.toString(),
        )
    }

    private fun saveGoal(args: JsonObject): ToolExecution {
        val store = settings ?: return fail("Goals are not available right now.")
        val title = args.str("title")?.trim().orEmpty()
        if (title.isBlank()) return fail("Missing 'title'.")
        val details = args.str("details")?.trim().orEmpty()
        val section = if (args.str("section") == "tracking") "tracking" else "goal"
        val item = store.addGoal(title, details, section)
        return ToolExecution(
            title = "Added a goal",
            summary = item.title,
            detail = if (item.section == "tracking") "Tracking" else "Goals",
            modelContent = buildJsonObject {
                put("status", "saved")
                put("goal", goalJson(item))
            }.toString(),
        )
    }

    private fun updateGoal(args: JsonObject): ToolExecution {
        val store = settings ?: return fail("Goals are not available right now.")
        val id = args.str("id")?.trim().orEmpty()
        if (id.isBlank()) return fail("Missing 'id'.")
        val existing = store.state.value.goals.firstOrNull { it.id == id } ?: return fail("Goal $id not found.")
        val title = args.str("title")?.trim()?.takeIf { it.isNotEmpty() } ?: existing.title
        val details = args.str("details")?.trim() ?: existing.details
        val section = args.str("section")?.trim()?.takeIf { it == "tracking" || it == "goal" } ?: existing.section
        store.updateGoal(id, title, details, section)
        val done = args.bool("done")
        if (done != null) store.setGoalDone(id, done)
        val updated = store.state.value.goals.firstOrNull { it.id == id } ?: existing
        return ToolExecution(
            title = "Updated a goal",
            summary = updated.title,
            detail = listOf(
                if (updated.section == "tracking") "Tracking" else "Goals",
                if (updated.done) "done" else "open",
            ).joinToString(" · "),
            modelContent = buildJsonObject {
                put("status", "updated")
                put("goal", goalJson(updated))
            }.toString(),
        )
    }

    private fun deleteGoal(args: JsonObject): ToolExecution {
        val store = settings ?: return fail("Goals are not available right now.")
        val id = args.str("id")?.trim().orEmpty()
        if (id.isBlank()) return fail("Missing 'id'.")
        val existing = store.state.value.goals.firstOrNull { it.id == id } ?: return fail("Goal $id not found.")
        store.deleteGoal(id)
        return ToolExecution(
            title = "Deleted a goal",
            summary = existing.title,
            detail = "",
            modelContent = buildJsonObject {
                put("status", "deleted")
                put("id", id)
            }.toString(),
        )
    }

    private fun listGoals(): ToolExecution {
        val store = settings ?: return fail("Goals are not available right now.")
        val goals = store.state.value.goals
        return ToolExecution(
            title = "Read goals",
            summary = "${goals.size} ${if (goals.size == 1) "goal" else "goals"}",
            detail = "",
            modelContent = buildJsonObject {
                put("count", goals.size)
                put("goals", buildJsonArray { goals.forEach { add(goalJson(it)) } })
            }.toString(),
        )
    }

    private fun scheduleMessage(args: JsonObject): ToolExecution {
        val store = settings ?: return fail("Scheduling is not available right now.")
        val message = args.str("message")?.trim().orEmpty().take(600)
        if (message.isBlank()) return fail("Missing 'message'.")
        val now = clock()
        val rawTime = args.str("time")
        val inMinutes = args.int("in_minutes") ?: AutomationTime.parseInMinutes(rawTime)
        val triggerAt = AutomationTime.parseTrigger(rawTime, inMinutes, now)
            ?: return fail("Missing or invalid time. Pass 'time' (e.g. \"18:30\", \"8:30 PM\", \"tomorrow 9:00\", \"2026-12-16 09:00\", \"in 5 minutes\") or 'in_minutes' (e.g. 5).")
        if (triggerAt < now - 2_000L) return fail("That time is in the past (${formatDateTime(triggerAt)}). Use a future time or in_minutes.")
        val repeat = if (args.str("repeat")?.trim()?.lowercase() == "daily") "daily" else "once"
        val safeTrigger = if (triggerAt <= now + 1_500L) now + 2_000L else triggerAt
        val item = store.addAutomation(message, safeTrigger, repeat)
        onAutomationsChanged(store.state.value.automations)
        val whenText = formatDateTime(safeTrigger)
        return ToolExecution(
            title = "Scheduled a message",
            summary = whenText + if (repeat == "daily") " · daily" else "",
            detail = message.take(120),
            modelContent = buildJsonObject {
                put("status", "scheduled")
                put("id", item.id)
                put("message", item.message)
                put("time", whenText)
                put("trigger_at_ms", safeTrigger)
                put("repeat", repeat)
            }.toString(),
        )
    }

    private fun listAutomations(): ToolExecution {
        val store = settings ?: return fail("Scheduling is not available right now.")
        val pending = store.state.value.automations.filter { it.status == "pending" }.sortedBy { it.triggerAt }
        return ToolExecution(
            title = "Read scheduled messages",
            summary = "${pending.size} pending",
            detail = "",
            modelContent = buildJsonObject {
                put("count", pending.size)
                put("scheduled", buildJsonArray {
                    pending.forEach { item ->
                        add(buildJsonObject {
                            put("id", item.id)
                            put("message", item.message)
                            put("time", formatDateTime(item.triggerAt))
                            put("trigger_at_ms", item.triggerAt)
                            put("repeat", item.repeat)
                        })
                    }
                })
            }.toString(),
        )
    }

    private fun cancelAutomation(args: JsonObject): ToolExecution {
        val store = settings ?: return fail("Scheduling is not available right now.")
        val id = args.str("id")?.trim().orEmpty()
        if (id.isBlank()) return fail("Missing 'id'.")
        val existing = store.state.value.automations.firstOrNull { it.id == id && it.status == "pending" }
            ?: return fail("Scheduled message $id not found.")
        store.deleteAutomation(id)
        onAutomationsChanged(store.state.value.automations)
        return ToolExecution(
            title = "Cancelled a scheduled message",
            summary = existing.message.take(40),
            detail = formatDateTime(existing.triggerAt),
            modelContent = buildJsonObject { put("status", "cancelled"); put("id", id) }.toString(),
        )
    }

    private fun goalJson(item: GoalItem): JsonObject = buildJsonObject {
        put("id", item.id)
        put("title", item.title)
        put("details", item.details)
        put("section", item.section)
        put("done", item.done)
    }

    private suspend fun webSearch(args: JsonObject): ToolExecution {
        val query = args.str("query")?.trim().orEmpty()
        if (query.isBlank()) return fail("Missing 'query'.")
        val count = (args.int("count") ?: 5).coerceIn(1, 8)
        val result = web.search(query, count)
        val results = buildJsonArray {
            result.hits.forEach { hit ->
                add(buildJsonObject {
                    put("title", hit.title)
                    put("url", hit.url)
                    put("snippet", hit.snippet)
                })
            }
        }
        val detail = buildString {
            append("query=").append(query)
            append(" · provider=").append(result.provider)
            if (result.note.isNotBlank()) append(" · ").append(result.note.take(160))
        }
        return ToolExecution(
            title = "Searched the web",
            summary = if (result.hits.isEmpty()) "no results" else "${result.hits.size} results",
            detail = detail,
            modelContent = buildJsonObject {
                put("query", query)
                put("provider", result.provider)
                put("count", result.hits.size)
                put("results", results)
                if (result.note.isNotBlank()) put("note", result.note.take(300))
            }.toString(),
            ok = result.hits.isNotEmpty() || result.note.isBlank(),
        )
    }

    private suspend fun openUrl(args: JsonObject): ToolExecution {
        val raw = args.str("url")?.trim().orEmpty()
        if (raw.isBlank()) return fail("Missing 'url'.")
        val page = web.openUrl(raw)
        if (!page.ok) {
            return ToolExecution(
                title = "Couldn't open page",
                summary = "",
                detail = page.error.ifBlank { raw },
                modelContent = buildJsonObject { put("error", page.error.ifBlank { "Couldn't open that page." }); put("url", raw) }.toString(),
                ok = false,
            )
        }
        val title = page.title.ifBlank { page.url }
        return ToolExecution(
            title = "Read a web page",
            summary = "${page.text.length} chars",
            detail = "$title · ${page.url}",
            modelContent = buildJsonObject {
                put("url", page.url)
                put("title", title)
                put("content", page.text)
                put("truncated", page.truncated)
                if (page.source.isNotBlank()) put("fetched_via", page.source)
            }.toString(),
        )
    }

    private suspend fun requestApproval(args: JsonObject): ToolExecution {
        val title = args.str("title")?.trim().orEmpty().ifBlank { "Approval request" }
        val description = args.str("description")?.trim().orEmpty().ifBlank { "Review this request before approving." }
        val store = settings ?: return fail("Approvals are not available right now.")
        val request = store.addApproval(
            title = title,
            merchant = args.str("merchant")?.trim().orEmpty(),
            description = description,
            amount = args.str("amount")?.trim().orEmpty(),
            details = args.str("details")?.trim().orEmpty(),
            url = args.str("url")?.trim().orEmpty(),
            action = args.str("action")?.trim().orEmpty(),
            target = args.str("target")?.trim().orEmpty(),
            body = args.str("body")?.trim().orEmpty(),
        )
        return ToolExecution(
            title = "Requested approval",
            summary = request.amount,
            detail = listOf(request.title, request.merchant).filter { it.isNotBlank() }.joinToString(" · "),
            modelContent = buildJsonObject {
                put("status", "pending_approval")
                put("id", request.id)
                put("note", "An Allow / Deny approval card is waiting for the user in Activity & approvals → Approvals. The action has NOT happened yet.")
            }.toString(),
        )
    }

    private fun fail(message: String): ToolExecution = ToolExecution(
        title = "Tool error",
        summary = "",
        detail = message,
        modelContent = buildJsonObject { put("error", message) }.toString(),
        ok = false,
    )

    private fun tool(
        name: String,
        description: String,
        properties: Map<String, JsonObject>,
        required: List<String> = emptyList(),
    ): JsonObject = buildJsonObject {
        put("type", "function")
        put("function", buildJsonObject {
            put("name", name)
            put("description", description)
            put("parameters", buildJsonObject {
                put("type", "object")
                put("properties", JsonObject(properties))
                if (required.isNotEmpty()) put("required", buildJsonArray { required.forEach { add(JsonPrimitive(it)) } })
            })
        })
    }

    private fun stringProp(description: String): JsonObject = buildJsonObject {
        put("type", "string"); put("description", description)
    }

    private fun intProp(description: String): JsonObject = buildJsonObject {
        put("type", "integer"); put("description", description)
    }

    private fun booleanProp(description: String): JsonObject = buildJsonObject {
        put("type", "boolean"); put("description", description)
    }

    private fun enumProp(values: List<String>, description: String): JsonObject = buildJsonObject {
        put("type", "string")
        put("description", description)
        put("enum", buildJsonArray { values.forEach { add(JsonPrimitive(it)) } })
    }

    private fun stringArrayProp(description: String): JsonObject = buildJsonObject {
        put("type", "array")
        put("description", description)
        put("items", buildJsonObject { put("type", "string") })
    }

    companion object {
        private const val DAY_MS = 24 * 60 * 60 * 1000L
        fun formatDateTime(ms: Long): String =
            SimpleDateFormat("EEE MMM d, HH:mm", Locale.US).format(Date(ms))
    }
}
