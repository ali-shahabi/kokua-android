package com.alishahabi.kokua.agent

import com.alishahabi.kokua.api.ApiMessage
import com.alishahabi.kokua.api.GoGateway
import com.alishahabi.kokua.api.str
import com.alishahabi.kokua.data.ActivityEntity
import com.alishahabi.kokua.data.ActivityTypes
import com.alishahabi.kokua.data.AppDatabase
import com.alishahabi.kokua.data.ChatMessageEntity
import com.alishahabi.kokua.data.NotificationEntity
import com.alishahabi.kokua.data.SettingsStore
import com.alishahabi.kokua.data.SmsEntity
import com.alishahabi.kokua.memory.MemoryRepository
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ProactiveResult(
    val analyzed: Int = 0,
    val notified: Boolean = false,
    val message: String? = null,
    val skipped: Boolean = false,
    val error: String? = null,
    /** Short human-readable explanation of what happened, shown in Settings/Activity. */
    val reason: String = "",
) {
    fun describe(): String = when {
        error != null -> "Failed: $error"
        notified -> "Sent a proactive message"
        skipped && reason.isNotBlank() -> "Skipped: $reason"
        analyzed > 0 && reason.isBlank() -> "Stayed silent — nothing worth interrupting"
        reason.isNotBlank() -> reason
        else -> NO_ITEMS_REASON
    }

    companion object {
        const val NO_ITEMS_REASON = "No new notifications"
    }
}

/**
 * Proactive path: runs shortly after a burst of notifications (or a new text) arrives.
 *
 * Efficiency guards:
 *  - noise (promos, OTPs, system/progress entries) is discarded locally, never sent to a model
 *  - one batched, tool-free call on the cheap background model per burst
 *  - items older than 15 minutes are never delivered late — they are dropped silently
 *  - at most 3 proactive messages per hour
 *  - stale/consumed notifications are marked analyzed so nothing is processed twice
 */
class ProactiveEngine(
    private val gateway: GoGateway,
    private val db: AppDatabase,
    private val memoryRepository: MemoryRepository,
    private val settings: SettingsStore,
    private val onProactiveMessage: (String) -> Unit,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val mutex = Mutex()

    /** Serialized so the in-process debounce and WorkManager never analyse the same batch twice. */
    suspend fun analyzePending(): ProactiveResult = mutex.withLock { analyzePendingLocked() }

    private suspend fun analyzePendingLocked(): ProactiveResult {
        val state = settings.state.value
        val now = clock()
        val notifDao = db.notificationDao()
        val smsDao = db.smsDao()
        val chatDao = db.chatDao()

        // Consume pending notifications locally first.
        val pending = runCatching { notifDao.unanalyzed(100) }.getOrDefault(emptyList())
        val (noise, candidates) = pending.partition { isNoise(it) }
        if (noise.isNotEmpty()) {
            runCatching { notifDao.markAnalyzed(noise.map { it.id }, false) }
        }
        if (!state.proactiveEnabled) {
            if (candidates.isNotEmpty()) runCatching { notifDao.markAnalyzed(candidates.map { it.id }, false) }
            return ProactiveResult(skipped = true, reason = "Proactive messages are turned off")
        }

        val staleNotifs = candidates.filter { it.postTime < now - FRESH_MS }
        val freshNotifs = candidates.filter { it.postTime >= now - FRESH_MS }
        if (staleNotifs.isNotEmpty()) {
            runCatching { notifDao.markAnalyzed(staleNotifs.map { it.id }, false) }
        }

        // New SMS since the last proactive pass (first run only looks back 15 minutes).
        val smsCursor = state.lastProactiveSmsScan
        val smsStart = if (smsCursor == 0L) now - FRESH_MS else smsCursor
        val newSms = runCatching { smsDao.newerThan(smsStart, 40) }.getOrDefault(emptyList())
            .filter { it.type == 1 && it.date <= now }
        val freshSms = newSms.filter { it.date >= now - FRESH_MS }.takeLast(6)

        if (state.demoMode) {
            return analyzeDemo(freshNotifs, freshSms, now, state.avatarName)
        }

        val batch: List<ProactiveItem> = buildList {
            freshNotifs.forEach { add(ProactiveItem.NotificationItem(it)) }
            freshSms.forEach { add(ProactiveItem.SmsItem(it)) }
        }.sortedBy { it.time }.takeLast(MAX_BATCH)

        if (batch.isEmpty()) {
            if (newSms.isNotEmpty() || smsCursor == 0L) settings.setLastProactiveSmsScan(now)
            return ProactiveResult(analyzed = staleNotifs.size + noise.size, reason = ProactiveResult.NO_ITEMS_REASON)
        }
        // Rate limit: never interrupt more than 3 times per rolling hour.
        val recentProactive = runCatching { chatDao.proactiveCountSince(now - HOUR_MS) }.getOrDefault(0)
        if (recentProactive >= MAX_PER_HOUR) {
            markBatchConsumed(batch, proactive = false)
            return ProactiveResult(analyzed = batch.size, skipped = true, reason = "Rate limit reached (2 per hour)")
        }
        val apiKey = settings.apiKey()
            ?: return ProactiveResult(skipped = true, reason = "No ${state.provider.name} API key connected")
        val model = state.backgroundModelId.ifBlank { state.modelId }
        if (model.isBlank()) return ProactiveResult(skipped = true, reason = "No model selected")

        val core = runCatching { memoryRepository.coreDigest(1400) }.getOrDefault("")
        val recentMessages = runCatching { chatDao.latest(28) }.getOrDefault(emptyList()).sortedBy { it.id }
        val earlierProactive = recentMessages.filter { it.proactive }.takeLast(5)
        val recentChat = recentMessages.filter { !it.proactive }.takeLast(4)

        val itemsBlock = batch.joinToString("\n") { item ->
            when (item) {
                is ProactiveItem.NotificationItem -> {
                    val n = item.notification
                    val head = listOf(n.title, n.text).filter { it.isNotBlank() }.joinToString(" — ")
                    "[notification ${fmt(n.postTime)}] ${n.appName}: ${head.take(320)}"
                }
                is ProactiveItem.SmsItem -> {
                    val s = item.sms
                    "[text message ${fmt(s.date)}] from ${s.address}: ${s.body.take(320)}"
                }
            }
        }
        val userPrompt = buildString {
            append("Current local time: ${fmt(now)}\n")
            if (core.isNotBlank()) append("\nWhat you already know about the user (long-term memory):\n$core\n")
            if (earlierProactive.isNotEmpty()) {
                append("\nProactive messages you already sent (never repeat these):\n")
                earlierProactive.forEach { append("- ").append(it.content.take(180)).append('\n') }
            }
            if (recentChat.isNotEmpty()) {
                append("\nLast few chat messages for context:\n")
                recentChat.forEach { m ->
                    append(if (m.role == "user") "User: " else "Kōkua: ").append(m.content.take(220)).append('\n')
                }
            }
            append("\nNew items that just arrived (oldest first):\n").append(itemsBlock)
            append("\n\nDecide now. Return the JSON object only.")
        }
        val messages = listOf(
            ApiMessage.System(systemPrompt(state.avatarName)),
            ApiMessage.User(userPrompt),
        )
        val raw = try {
            gateway.complete(state.activeProvider, apiKey, model, messages, state.sessionId)
        } catch (e: Exception) {
            // Leave items pending; they will be dropped as stale if they can't be analyzed in time.
            return ProactiveResult(error = e.message ?: "Proactive check failed")
        }

        var decision = parseDecision(raw)
        if (decision == null) {
            // One quick repair attempt when the model wrapped or mangled the JSON.
            val repairMessages = messages + ApiMessage.User(
                "Your previous reply was not valid JSON. Reply again with ONLY the JSON object " +
                    "{\"action\":\"notify\" or \"silent\",\"message\":\"...\",\"ref\":\"...\"} and nothing else."
            )
            val repaired = runCatching {
                gateway.complete(state.activeProvider, apiKey, model, repairMessages, state.sessionId)
            }.getOrNull()
            decision = repaired?.let { parseDecision(it) }
            if (decision == null) {
                markBatchConsumed(batch, proactive = false)
                return ProactiveResult(
                    analyzed = batch.size,
                    skipped = true,
                    reason = "Model reply wasn't valid JSON",
                )
            }
        }
        val notify = decision.first && !decision.second.isNullOrBlank()
        if (notify) {
            emitProactiveMessage(decision.second!!, now, model, batch)
            markBatchConsumed(batch, proactive = true)
            return ProactiveResult(
                analyzed = batch.size,
                notified = true,
                message = decision.second,
                reason = "Sent a proactive message",
            )
        }
        markBatchConsumed(batch, proactive = false)
        return ProactiveResult(analyzed = batch.size, reason = "Stayed silent — nothing worth interrupting")
    }

    /** Debug-only canned analysis so proactive behaviour can be QA'd without an API key. */
    private suspend fun analyzeDemo(
        freshNotifs: List<NotificationEntity>,
        freshSms: List<SmsEntity>,
        now: Long,
        name: String,
    ): ProactiveResult {
        val chatDao = db.chatDao()
        if (freshNotifs.isEmpty() && freshSms.isEmpty()) {
            return ProactiveResult(reason = ProactiveResult.NO_ITEMS_REASON)
        }
        if (chatDao.proactiveCountSince(now - HOUR_MS) >= MAX_PER_HOUR) {
            return ProactiveResult(skipped = true, reason = "Rate limit reached (2 per hour)")
        }
        // Demo mode is a QA tool: react to the newest fresh item so the whole pipeline is visible.
        val interestingNotif = freshNotifs.lastOrNull()
        val interestingSms = freshSms.lastOrNull()
        val message: String?
        val model: String
        val ref: String
        when {
            interestingNotif != null -> {
                val gist = listOf(interestingNotif.title, interestingNotif.text).filter { it.isNotBlank() }.joinToString(": ").take(140)
                message = "Heads up — ${interestingNotif.appName} just sent something worth a look: \"$gist\". Want me to do anything about it?"
                model = "demo"
                ref = interestingNotif.packageName
            }
            interestingSms != null -> {
                message = "New text from ${interestingSms.address}: \"${interestingSms.body.take(140)}\". Should I draft a reply or set a reminder?"
                model = "demo"
                ref = interestingSms.address
            }
            else -> { message = null; model = "demo"; ref = "" }
        }
        val items: List<ProactiveItem> = freshNotifs.map { ProactiveItem.NotificationItem(it) } +
            freshSms.map { ProactiveItem.SmsItem(it) }
        if (message != null) {
            emitProactiveMessage(message, now, model, items)
            markBatchConsumed(items, proactive = true)
            return ProactiveResult(
                analyzed = items.size,
                notified = true,
                message = message,
                reason = "Sent a proactive message (demo mode)",
            )
        }
        markBatchConsumed(items, proactive = false)
        return ProactiveResult(analyzed = items.size, reason = "Demo mode: nothing worth interrupting")
    }

    private suspend fun emitProactiveMessage(message: String, now: Long, model: String, batch: List<ProactiveItem>) {
        val clean = message.trim().take(600)
        val ref = when (val first = batch.firstOrNull()) {
            is ProactiveItem.NotificationItem -> first.notification.packageName
            is ProactiveItem.SmsItem -> first.sms.address
            null -> ""
        }
        runCatching {
            db.chatDao().insert(
                ChatMessageEntity(
                    role = "assistant",
                    content = clean,
                    timestamp = now,
                    model = model,
                    proactive = true,
                )
            )
            db.activityDao().insert(
                ActivityEntity(
                    type = ActivityTypes.PROACTIVE,
                    title = "Reached out proactively",
                    detail = clean.take(180),
                    ref = ref,
                    timestamp = now,
                )
            )
        }
        onProactiveMessage(clean)
    }

    private suspend fun markBatchConsumed(batch: List<ProactiveItem>, proactive: Boolean) {
        val notifIds = batch.filterIsInstance<ProactiveItem.NotificationItem>().map { it.notification.id }
        if (notifIds.isNotEmpty()) runCatching { db.notificationDao().markAnalyzed(notifIds, proactive) }
        if (batch.any { it is ProactiveItem.SmsItem }) settings.setLastProactiveSmsScan(clock())
    }

    private fun isNoise(n: NotificationEntity): Boolean {
        val category = n.category?.lowercase().orEmpty()
        if (category in NOISE_CATEGORIES) return true
        if (n.packageName in NOISE_PACKAGES) return true
        val combined = (n.title + " " + n.text)
        if (OTP_HINT.containsMatchIn(combined.lowercase())) return true
        if (NOISE_TEXT_HINTS.any { combined.lowercase().contains(it) }) return true
        return false
    }

    private fun systemPrompt(name: String): String = """
        You are $name, the user's proactive personal assistant on their Android phone.
        New notifications and text messages just arrived. Decide whether the user should be told about any of them in the chat right now.

        Speak up when a notification or text is genuinely useful for the user to hear about now:
        - a direct message, personal text, email or chat from apps like SMS/Messages, WhatsApp, Telegram, Signal, Instagram, Slack, Discord or Gmail — even a short greeting, question or test message from a real person
        - an appointment, booking, flight, delivery, meeting, deadline or reminder that is upcoming, changed or at risk
        - a payment, order, account or security issue that needs attention
        - something clearly important or time-sensitive for the user's plans
        - if you are unsure whether a notification matters, choose notify with a brief, helpful heads-up rather than staying silent

        Stay silent only for clear noise: promotions, marketing, newsletters, social likes/follows, routine app chatter, duplicates, group chatter that isn't about the user, one-time codes, or anything you already told the user.
        Never send generic summaries, never restate raw notification text, never greet the user.
        Do not mention that you are an AI or that you analysed notifications.

        Return STRICT JSON only:
        {"action":"notify"|"silent","message":"...","ref":"short reason"}
        - If action is "silent", message must be "".
        - If action is "notify", message is 1-2 warm, natural sentences (max 40 words): say what happened and why it matters, naming the person or app.
          Example: "Sara asked if you can pick up the kids at 5 today — she needs a yes or no before 3."
    """.trimIndent()

    private sealed interface ProactiveItem {
        val time: Long

        data class NotificationItem(val notification: NotificationEntity) : ProactiveItem {
            override val time: Long get() = notification.postTime
        }

        data class SmsItem(val sms: SmsEntity) : ProactiveItem {
            override val time: Long get() = sms.date
        }
    }

    companion object {
        /**
         * Returns (notify, message) or null when the response isn't usable JSON.
         * Tolerates the small schema variations models produce ("decision"/"should_notify",
         * "text"/"reply", YES/SPEAK/true ...).
         */
        fun parseDecision(raw: String): Pair<Boolean, String?>? {
            val cleaned = raw.trim()
                .removePrefix("```json").removePrefix("```JSON").removePrefix("```")
                .removeSuffix("```").trim()
            val start = cleaned.indexOf('{')
            val end = cleaned.lastIndexOf('}')
            if (start < 0 || end <= start) return null
            val root = runCatching { json.parseToJsonElement(cleaned.substring(start, end + 1)) as? JsonObject }.getOrNull()
                ?: return null
            val rawAction = (root.str("action") ?: root.str("decision") ?: root.str("notify") ?: root.str("should_notify"))
                ?.trim()?.lowercase() ?: return null
            val message = (root.str("message") ?: root.str("text") ?: root.str("reply"))
                ?.trim()?.takeIf { it.length >= 5 }
            val wantsNotify = when {
                rawAction in NOTIFY_WORDS -> true
                rawAction in SILENT_WORDS -> false
                rawAction.contains("notif") || rawAction.contains("speak") -> true
                else -> return null
            }
            val send = wantsNotify && message != null
            return send to if (send) message else null
        }

        private val NOTIFY_WORDS = setOf("notify", "speak", "message", "yes", "true", "1")
        private val SILENT_WORDS = setOf("silent", "skip", "none", "no", "false", "0", "stay_silent", "stay silent")

        private val json = Json { ignoreUnknownKeys = true; isLenient = true }
        private const val FRESH_MS = 15 * 60 * 1000L
        private const val HOUR_MS = 60 * 60 * 1000L
        const val MAX_PER_HOUR = 2
        private const val MAX_BATCH = 10

        private val NOISE_CATEGORIES = setOf("promo", "recommendation", "sys", "progress", "service")
        private val NOISE_PACKAGES = setOf("com.android.vending")
        private val OTP_HINT = Regex("(verification code|one[- ]time|passcode|otp|security code|code is|code:|\\b\\d{6}\\b is your)")
        private val NOISE_TEXT_HINTS = listOf("unsubscribe", "limited time offer", "flash sale", "you won", "rate your ride")
        private val MESSAGING_HINTS = listOf("messag", "sms", "whatsapp", "telegram", "signal", "instagram", "slack", "discord", "mail", "gmail")

        fun fmt(ms: Long): String = SimpleDateFormat("MMM d, HH:mm", Locale.US).format(Date(ms))
    }
}
