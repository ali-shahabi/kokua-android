package com.alishahabi.kokua.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.alishahabi.kokua.api.AiProvider
import com.alishahabi.kokua.api.AiProviders
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Stores API keys for each provider (OpenCode Go, OpenRouter, ChatGPT/OpenAI, Gemini) encrypted
 * with an Android Keystore AES-GCM key. The original single-key slot stays readable as the
 * OpenCode Go key so existing installs keep working after upgrading.
 */
class EncryptedKeyStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("kokua_secure", Context.MODE_PRIVATE)

    /** Legacy single-key entry point (OpenCode Go). */
    fun save(apiKey: String) = save(AiProviders.OPENCODE, apiKey)

    /** Legacy single-key entry point (OpenCode Go). */
    fun read(): String? = read(AiProviders.OPENCODE)

    fun save(provider: String, apiKey: String) {
        val id = AiProviders.byId(provider).id
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(apiKey.toByteArray(Charsets.UTF_8))
        val payload = Base64.encodeToString(iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(encrypted, Base64.NO_WRAP)
        prefs.edit().putString(keyName(id), payload).apply()
    }

    fun read(provider: String): String? {
        val id = AiProviders.byId(provider).id
        // Older builds stored the OpenCode Go key under the unprefixed slot.
        val payload = prefs.getString(keyName(id), null)
            ?: (if (id == AiProviders.OPENCODE) prefs.getString(KEY_API_LEGACY, null) else null)
            ?: return null
        return runCatching {
            val (ivPart, dataPart) = payload.split(":", limit = 2)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                secretKey(),
                GCMParameterSpec(128, Base64.decode(ivPart, Base64.NO_WRAP))
            )
            String(cipher.doFinal(Base64.decode(dataPart, Base64.NO_WRAP)), Charsets.UTF_8)
        }.getOrNull()
    }

    fun remove(provider: String) {
        val id = AiProviders.byId(provider).id
        prefs.edit().remove(keyName(id)).apply()
        if (id == AiProviders.OPENCODE) prefs.edit().remove(KEY_API_LEGACY).apply()
    }

    /** Removes every stored provider key. */
    fun clear() {
        prefs.edit().clear().apply()
    }

    fun connectedProviders(): Set<String> =
        AiProviders.all.map { it.id }.filterTo(mutableSetOf()) { read(it) != null }

    private fun keyName(providerId: String) = "api_key_payload_$providerId"

    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "kokua_opencode_go_key"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        /** Pre-multi-provider slot, still read as the OpenCode Go key. */
        const val KEY_API_LEGACY = "api_key_payload"
    }
}

data class AppSettings(
    /** True when the active provider has a key stored. */
    val hasApiKey: Boolean = false,
    /** "opencode" | "openrouter" | "openai" | "gemini" */
    val activeProvider: String = AiProviders.OPENCODE,
    /** Every provider that currently has an encrypted key on this device. */
    val connectedProviders: Set<String> = emptySet(),
    /** Normalized base URL for the custom OpenAI-compatible provider. */
    val customBaseUrl: String = "",
    /** Cached model catalog per provider id. */
    val modelsByProvider: Map<String, List<ModelInfo>> = emptyMap(),
    /** Selected model id per provider id. */
    val modelIdsByProvider: Map<String, String> = emptyMap(),
    /** Selected model display name per provider id. */
    val modelNamesByProvider: Map<String, String> = emptyMap(),
    val memoryModelId: String = "",
    val demoMode: Boolean = false,
    val onboardingDone: Boolean = false,
    val autoMemory: Boolean = true,
    val proactiveEnabled: Boolean = true,
    val lastProactiveSmsScan: Long = 0L,
    val avatarName: String = "Kōkua",
    val conversationSummary: String = "",
    val summarizedUpToId: Long = 0L,
    val lastMemoryScan: Long = 0L,
    val lastMemoryError: String = "",
    val lastProactiveCheck: Long = 0L,
    val lastProactiveError: String = "",
    val lastProactiveNote: String = "",
    val sessionId: String = "",
    /** "system" | "light" | "dark" — appearance preference. */
    val themeMode: String = "system",
    val goals: List<GoalItem> = emptyList(),
    /** Scheduled messages ("send me hi at 8 PM") — pending and recently delivered. */
    val automations: List<AutomationItem> = emptyList(),
    val approvals: List<ApprovalRequest> = emptyList(),
    /** "mark" (Kōkua K) | "manu" 🦜 | "pua" 🌺 | "nalu" 🌊 | "sun" ☀️ */
    val avatarStyle: String = "mark",
    /** Chat bubble color theme id (see [ChatThemes]). */
    val chatTheme: String = "blue",
    /** Header avatar backdrop: system | light | dark. */
    val avatarBackground: String = "system",
    /** BCP-47 tag for the mic voice-input button (see [VoiceLanguages]); Persian by default. */
    val voiceLanguage: String = VoiceLanguages.DEFAULT_ID,
    /** Thinking/reasoning effort sent to models that support it: default | low | medium | high. */
    val thinkingEffort: String = ThinkingEfforts.DEFAULT,
    /** Editable SOUL.md persona text injected into the system prompt. */
    val soulText: String = DEFAULT_SOUL_TEXT,
    /** Feed instructions prompt (editable in Feed → instructions sheet). */
    val feedInstructions: String = DEFAULT_FEED_INSTRUCTIONS,
    val feedItems: List<FeedItem> = emptyList(),
) {
    val ready: Boolean get() = onboardingDone && (demoMode || hasApiKey)

    val provider: AiProvider get() = AiProviders.byId(activeProvider)

    /** Models of the active provider. */
    val models: List<ModelInfo> get() = modelsByProvider[activeProvider].orEmpty()

    /** Selected chat model id for the active provider. */
    val modelId: String get() = modelIdsByProvider[activeProvider].orEmpty()

    /** Selected chat model display name for the active provider. */
    val modelName: String get() = modelNamesByProvider[activeProvider].orEmpty().ifBlank { modelId }

    /** Model used for background memory work: dedicated choice if set, otherwise the chat model. */
    val backgroundModelId: String
        get() = memoryModelId.takeIf { it.isNotBlank() && (models.isEmpty() || models.any { m -> m.id == it }) } ?: modelId

    fun modelById(id: String): ModelInfo? = models.firstOrNull { it.id == id }

    fun hasKeyFor(providerId: String): Boolean = providerId in connectedProviders
}

class SettingsStore(context: Context, private val keyStore: EncryptedKeyStore) {
    private val prefs = context.applicationContext.getSharedPreferences("kokua_prefs", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val _state = MutableStateFlow(load())
    val state: StateFlow<AppSettings> = _state.asStateFlow()

    private fun load(): AppSettings {
        // Side chats were removed; drop any leftover preference from older builds.
        if (prefs.contains("side_chats_json")) prefs.edit().remove("side_chats_json").apply()
        if (prefs.contains("app_style")) prefs.edit().remove("app_style").apply()
        if (prefs.contains("avatar_size")) prefs.edit().remove("avatar_size").apply()
        if (prefs.contains("artifacts_json")) prefs.edit().remove("artifacts_json").apply()
        val connected = runCatching { keyStore.connectedProviders() }.getOrDefault(emptySet())
        val activeProvider = prefs.getString(KEY_ACTIVE_PROVIDER, AiProviders.OPENCODE)
            ?.takeIf { AiProviders.exists(it) } ?: AiProviders.OPENCODE
        var modelsByProvider = runCatching {
            json.decodeFromString<Map<String, List<ModelInfo>>>(prefs.getString(KEY_MODELS_BY_PROVIDER, "{}") ?: "{}")
        }.getOrDefault(emptyMap())
        var modelIds = runCatching {
            json.decodeFromString<Map<String, String>>(prefs.getString(KEY_MODEL_IDS, "{}") ?: "{}")
        }.getOrDefault(emptyMap())
        var modelNames = runCatching {
            json.decodeFromString<Map<String, String>>(prefs.getString(KEY_MODEL_NAMES, "{}") ?: "{}")
        }.getOrDefault(emptyMap())
        // One-time migration from the single-provider (OpenCode Go only) prefs layout.
        if (modelsByProvider.isEmpty() && modelIds.isEmpty()) {
            val legacyModels = runCatching {
                json.decodeFromString<List<ModelInfo>>(prefs.getString(KEY_MODELS, "[]") ?: "[]")
            }.getOrDefault(emptyList())
            val legacyId = prefs.getString(KEY_MODEL_ID, "").orEmpty()
            val legacyName = prefs.getString(KEY_MODEL_NAME, "").orEmpty()
            if (legacyModels.isNotEmpty()) modelsByProvider = mapOf(AiProviders.OPENCODE to legacyModels)
            if (legacyId.isNotBlank()) {
                modelIds = mapOf(AiProviders.OPENCODE to legacyId)
                modelNames = mapOf(AiProviders.OPENCODE to legacyName)
            }
        }
        val session = prefs.getString(KEY_SESSION, null) ?: newSessionId().also {
            prefs.edit().putString(KEY_SESSION, it).apply()
        }
        val goals = runCatching {
            json.decodeFromString<List<GoalItem>>(prefs.getString(KEY_GOALS, "[]") ?: "[]")
        }.getOrDefault(emptyList())
        val approvals = runCatching {
            json.decodeFromString<List<ApprovalRequest>>(prefs.getString(KEY_APPROVALS, "[]") ?: "[]")
        }.getOrDefault(emptyList())
        val automations = runCatching {
            json.decodeFromString<List<AutomationItem>>(prefs.getString(KEY_AUTOMATIONS, "[]") ?: "[]")
        }.getOrDefault(emptyList())
        val feedItems = runCatching {
            json.decodeFromString<List<FeedItem>>(prefs.getString(KEY_FEED_ITEMS, "[]") ?: "[]")
        }.getOrDefault(emptyList())
        return AppSettings(
            hasApiKey = activeProvider in connected,
            activeProvider = activeProvider,
            connectedProviders = connected,
            customBaseUrl = prefs.getString(KEY_CUSTOM_BASE_URL, "") ?: "",
            modelsByProvider = modelsByProvider,
            modelIdsByProvider = modelIds,
            modelNamesByProvider = modelNames,
            memoryModelId = prefs.getString(KEY_MEMORY_MODEL, "") ?: "",
            demoMode = prefs.getBoolean(KEY_DEMO, false),
            onboardingDone = prefs.getBoolean(KEY_ONBOARDED, false),
            autoMemory = prefs.getBoolean(KEY_AUTO_MEMORY, true),
            proactiveEnabled = prefs.getBoolean(KEY_PROACTIVE, true),
            lastProactiveSmsScan = prefs.getLong(KEY_PROACTIVE_SMS_SCAN, 0L),
            avatarName = prefs.getString(KEY_AVATAR_NAME, "Kōkua") ?: "Kōkua",
            conversationSummary = prefs.getString(KEY_SUMMARY, "") ?: "",
            summarizedUpToId = prefs.getLong(KEY_SUMMARIZED_UP_TO, 0L),
            lastMemoryScan = prefs.getLong(KEY_LAST_MEMORY_SCAN, 0L),
            lastMemoryError = prefs.getString(KEY_LAST_MEMORY_ERROR, "") ?: "",
            lastProactiveCheck = prefs.getLong(KEY_LAST_PROACTIVE_CHECK, 0L),
            lastProactiveError = prefs.getString(KEY_LAST_PROACTIVE_ERROR, "") ?: "",
            lastProactiveNote = prefs.getString(KEY_LAST_PROACTIVE_NOTE, "") ?: "",
            sessionId = session,
            themeMode = prefs.getString(KEY_THEME_MODE, "system") ?: "system",
            goals = goals,
            automations = automations,
            approvals = approvals,
            avatarStyle = prefs.getString(KEY_AVATAR_STYLE, "mark") ?: "mark",
            chatTheme = prefs.getString(KEY_CHAT_THEME, "blue") ?: "blue",
            avatarBackground = prefs.getString(KEY_AVATAR_BG, "system") ?: "system",
            voiceLanguage = VoiceLanguages.byId(prefs.getString(KEY_VOICE_LANGUAGE, VoiceLanguages.DEFAULT_ID)).id,
            thinkingEffort = ThinkingEfforts.byId(prefs.getString(KEY_THINKING_EFFORT, ThinkingEfforts.DEFAULT)).id,
            soulText = prefs.getString(KEY_SOUL, null) ?: DEFAULT_SOUL_TEXT,
            feedInstructions = prefs.getString(KEY_FEED_INSTRUCTIONS, null) ?: DEFAULT_FEED_INSTRUCTIONS,
            feedItems = feedItems,
        )
    }

    private fun update(transform: (AppSettings) -> AppSettings) {
        _state.value = transform(_state.value)
    }

    /** API key of the active provider, or null when none is stored for it. */
    fun apiKey(): String? = keyStore.read(_state.value.activeProvider)

    /** API key for a specific provider (e.g. for background work pinned to OpenCode Go). */
    fun apiKey(provider: String): String? = keyStore.read(provider)

    /** Legacy single-key entry point: stores the OpenCode Go key. */
    fun saveApiKey(key: String) = saveApiKey(AiProviders.OPENCODE, key)

    fun saveApiKey(provider: String, key: String) {
        val id = AiProviders.byId(provider).id
        keyStore.save(id, key.trim())
        val connected = keyStore.connectedProviders()
        update { it.copy(connectedProviders = connected, hasApiKey = it.activeProvider in connected) }
    }

    fun removeApiKey(provider: String) {
        keyStore.remove(provider)
        val connected = keyStore.connectedProviders()
        update { it.copy(connectedProviders = connected, hasApiKey = it.activeProvider in connected) }
    }

    /** Switches which connected provider is used for chat and background work. */
    fun setActiveProvider(provider: String) {
        val id = AiProviders.byId(provider).id
        prefs.edit().putString(KEY_ACTIVE_PROVIDER, id).apply()
        update { state ->
            val models = state.modelsByProvider[id].orEmpty()
            val mem = state.memoryModelId
            val keepMem = mem.isNotBlank() && (models.isEmpty() || models.any { it.id == mem })
            if (!keepMem && mem.isNotBlank()) prefs.edit().putString(KEY_MEMORY_MODEL, "").apply()
            state.copy(
                activeProvider = id,
                hasApiKey = id in state.connectedProviders,
                memoryModelId = if (keepMem) mem else "",
            )
        }
    }

    /** Replaces the cached model catalog of the active provider. */
    fun setModels(models: List<ModelInfo>) {
        update { state ->
            val map = state.modelsByProvider + (state.activeProvider to models)
            prefs.edit().putString(KEY_MODELS_BY_PROVIDER, json.encodeToString(map)).apply()
            state.copy(modelsByProvider = map)
        }
    }

    fun selectModel(model: ModelInfo) {
        update { state ->
            val ids = state.modelIdsByProvider + (state.activeProvider to model.id)
            val names = state.modelNamesByProvider + (state.activeProvider to model.name)
            prefs.edit()
                .putString(KEY_MODEL_IDS, json.encodeToString(ids))
                .putString(KEY_MODEL_NAMES, json.encodeToString(names))
                .apply()
            state.copy(modelIdsByProvider = ids, modelNamesByProvider = names)
        }
    }

    fun setMemoryModel(modelId: String) {
        prefs.edit().putString(KEY_MEMORY_MODEL, modelId).apply()
        update { it.copy(memoryModelId = modelId) }
    }

    fun setDemoMode(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_DEMO, enabled).apply()
        update { it.copy(demoMode = enabled) }
    }

    fun setCustomBaseUrl(url: String) {
        val clean = url.trim()
        prefs.edit().putString(KEY_CUSTOM_BASE_URL, clean).apply()
        update { it.copy(customBaseUrl = clean) }
    }

    fun setOnboardingDone(done: Boolean) {
        prefs.edit().putBoolean(KEY_ONBOARDED, done).apply()
        update { it.copy(onboardingDone = done) }
    }

    fun setAutoMemory(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_MEMORY, enabled).apply()
        update { it.copy(autoMemory = enabled) }
    }

    fun setProactiveEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_PROACTIVE, enabled).apply()
        update { it.copy(proactiveEnabled = enabled) }
    }

    fun setLastProactiveSmsScan(timestamp: Long) {
        prefs.edit().putLong(KEY_PROACTIVE_SMS_SCAN, timestamp).apply()
        update { it.copy(lastProactiveSmsScan = timestamp) }
    }

    fun setThemeMode(mode: String) {
        val clean = mode.takeIf { it in setOf("system", "light", "dark") } ?: "system"
        prefs.edit().putString(KEY_THEME_MODE, clean).apply()
        update { it.copy(themeMode = clean) }
    }

    fun setAvatarName(name: String) {
        val clean = name.trim().ifBlank { "Kōkua" }.take(24)
        prefs.edit().putString(KEY_AVATAR_NAME, clean).apply()
        update { it.copy(avatarName = clean) }
    }

    fun setAvatarStyle(style: String) {
        val clean = style.takeIf { it in setOf("mark", "manu", "pua", "nalu", "sun") } ?: "mark"
        prefs.edit().putString(KEY_AVATAR_STYLE, clean).apply()
        update { it.copy(avatarStyle = clean) }
    }

    fun setChatTheme(id: String) {
        val clean = ChatThemes.byId(id).id
        prefs.edit().putString(KEY_CHAT_THEME, clean).apply()
        update { it.copy(chatTheme = clean) }
    }

    fun setAvatarBackground(background: String) {
        val clean = background.takeIf { it in AvatarAppearance.backgrounds } ?: "system"
        prefs.edit().putString(KEY_AVATAR_BG, clean).apply()
        update { it.copy(avatarBackground = clean) }
    }

    fun setVoiceLanguage(id: String) {
        val clean = VoiceLanguages.byId(id).id
        prefs.edit().putString(KEY_VOICE_LANGUAGE, clean).apply()
        update { it.copy(voiceLanguage = clean) }
    }

    fun setThinkingEffort(id: String) {
        val clean = ThinkingEfforts.byId(id).id
        prefs.edit().putString(KEY_THINKING_EFFORT, clean).apply()
        update { it.copy(thinkingEffort = clean) }
    }

    fun setSoul(text: String) {
        val clean = text.take(6000)
        prefs.edit().putString(KEY_SOUL, clean).apply()
        update { it.copy(soulText = clean) }
    }

    fun resetSoul() {
        prefs.edit().remove(KEY_SOUL).apply()
        update { it.copy(soulText = DEFAULT_SOUL_TEXT) }
    }

    fun setFeedInstructions(text: String) {
        val clean = text.trim().take(1200).ifBlank { DEFAULT_FEED_INSTRUCTIONS }
        prefs.edit().putString(KEY_FEED_INSTRUCTIONS, clean).apply()
        update { it.copy(feedInstructions = clean) }
    }

    private fun persistFeedItems(items: List<FeedItem>) {
        prefs.edit().putString(KEY_FEED_ITEMS, json.encodeToString(items)).apply()
        update { it.copy(feedItems = items) }
    }

    fun setFeedItems(items: List<FeedItem>) {
        persistFeedItems(items.take(40))
    }

    fun toggleFeedLike(id: String) {
        persistFeedItems(_state.value.feedItems.map { if (it.id == id) it.copy(liked = !it.liked) else it })
    }

    fun clearFeed() {
        prefs.edit().remove(KEY_FEED_ITEMS).apply()
        update { it.copy(feedItems = emptyList()) }
    }

    // ---------------------------------------------------------------- goals & approvals

    private fun persistGoals(goals: List<GoalItem>) {
        prefs.edit().putString(KEY_GOALS, json.encodeToString(goals)).apply()
        update { it.copy(goals = goals) }
    }

    fun addGoal(title: String, details: String = "", section: String = "goal"): GoalItem {
        val now = System.currentTimeMillis()
        val item = GoalItem(
            id = "goal_" + now.toString(36) + "_" + (0..0xFFFF).random().toString(16),
            title = title.trim().take(120),
            details = details.trim().take(240),
            section = if (section == "tracking") "tracking" else "goal",
            createdAt = now,
        )
        persistGoals(_state.value.goals + item)
        return item
    }

    fun updateGoal(id: String, title: String, details: String, section: String) {
        persistGoals(_state.value.goals.map {
            if (it.id == id) it.copy(title = title.trim().take(120), details = details.trim().take(240), section = if (section == "tracking") "tracking" else "goal")
            else it
        })
    }

    fun deleteGoal(id: String) {
        persistGoals(_state.value.goals.filterNot { it.id == id })
    }

    fun setGoalDone(id: String, done: Boolean) {
        persistGoals(_state.value.goals.map { if (it.id == id) it.copy(done = done) else it })
    }

    // ---------------------------------------------------------------- scheduled messages (automations)

    private fun persistAutomations(items: List<AutomationItem>) {
        prefs.edit().putString(KEY_AUTOMATIONS, json.encodeToString(items)).apply()
        update { it.copy(automations = items) }
    }

    fun addAutomation(message: String, triggerAt: Long, repeat: String = "once"): AutomationItem {
        val now = System.currentTimeMillis()
        val item = AutomationItem(
            id = "auto_" + now.toString(36) + "_" + (0..0xFFFF).random().toString(16),
            message = message.trim().take(600),
            triggerAt = triggerAt,
            repeat = if (repeat == "daily") "daily" else "once",
            status = "pending",
            createdAt = now,
        )
        val kept = _state.value.automations.filter { it.id != item.id }
        persistAutomations((kept + item).sortedBy { it.createdAt }.takeLast(80))
        return item
    }

    /**
     * Marks an automation as delivered. One-off items become "sent"; daily items stay "pending"
     * with triggerAt advanced to the next future day at the same local time.
     */
    fun markAutomationDelivered(id: String, firedAt: Long): AutomationItem? {
        val now = System.currentTimeMillis()
        var result: AutomationItem? = null
        val updated = _state.value.automations.map { item ->
            if (item.id != id) return@map item
            val next = if (item.repeat == "daily") {
                // Advance to the next local day at the same wall-clock time (keeps 9:00 AM across DST).
                val source = java.util.Calendar.getInstance().apply { timeInMillis = item.triggerAt }
                val hour = source.get(java.util.Calendar.HOUR_OF_DAY)
                val minute = source.get(java.util.Calendar.MINUTE)
                val second = source.get(java.util.Calendar.SECOND)
                val nextCal = java.util.Calendar.getInstance().apply {
                    timeInMillis = item.triggerAt
                    add(java.util.Calendar.DAY_OF_YEAR, 1)
                    set(java.util.Calendar.HOUR_OF_DAY, hour)
                    set(java.util.Calendar.MINUTE, minute)
                    set(java.util.Calendar.SECOND, second)
                    set(java.util.Calendar.MILLISECOND, 0)
                }
                while (nextCal.timeInMillis <= now) nextCal.add(java.util.Calendar.DAY_OF_YEAR, 1)
                item.copy(triggerAt = nextCal.timeInMillis, firedAt = firedAt, status = "pending")
            } else {
                item.copy(status = "sent", firedAt = firedAt)
            }
            result = next
            next
        }
        persistAutomations(updated)
        return result
    }

    fun deleteAutomation(id: String) {
        persistAutomations(_state.value.automations.filterNot { it.id == id })
    }

    /** Debug-only demo goal set so the Goals tab can be QA'd without typing. */
    fun seedDemoGoalsIfEmpty() {
        if (_state.value.goals.isNotEmpty()) return
        val now = System.currentTimeMillis()
        val demos = listOf(
            GoalItem("demo_g1", "Morning workout streak", "Next session is tomorrow at 7:00", "tracking", false, now - 3 * 86_400_000L),
            GoalItem("demo_g2", "Weekly meal planning", "Your draft plan is ready for review", "tracking", false, now - 2 * 86_400_000L),
            GoalItem("demo_g3", "Fall family trip", "Comparing weekend options nearby", "tracking", false, now - 86_400_000L),
            GoalItem("demo_g6", "Evening reading habit", "20 minutes before bed · 4 nights this week", "tracking", false, now - 4 * 86_400_000L),
            GoalItem("demo_g7", "Weekly budget check", "Sunday evening review of receipts", "tracking", false, now - 5 * 86_400_000L),
            GoalItem("demo_g4", "Weekend time with family", "Fun activities around parks and hiking", "goal", false, now - 5 * 86_400_000L),
            GoalItem("demo_g5", "Read 20 minutes a day", "New habit starts this week", "goal", false, now - 4 * 86_400_000L),
        )
        persistGoals(demos)
    }

    private fun persistApprovals(approvals: List<ApprovalRequest>) {
        prefs.edit().putString(KEY_APPROVALS, json.encodeToString(approvals)).apply()
        update { it.copy(approvals = approvals) }
    }

    fun addApproval(
        title: String,
        merchant: String = "",
        description: String = "",
        amount: String = "",
        details: String = "",
        url: String = "",
        action: String = "",
        target: String = "",
        body: String = "",
    ): ApprovalRequest {
        val now = System.currentTimeMillis()
        val cleanAction = action.trim().lowercase().takeIf { it in setOf("open_url", "sms", "email", "maps") } ?: ""
        val request = ApprovalRequest(
            id = "apr_" + now.toString(36) + "_" + (0..0xFFFF).random().toString(16),
            title = title.trim().take(140),
            merchant = merchant.trim().take(120),
            description = description.trim().take(400),
            amount = amount.trim().take(40),
            details = details.trim().take(400),
            url = url.trim().take(500),
            action = cleanAction,
            target = target.trim().take(200),
            body = body.trim().take(600),
            createdAt = now,
        )
        persistApprovals(_state.value.approvals + request)
        return request
    }

    fun resolveApproval(
        id: String,
        approved: Boolean,
        executedAt: Long = 0L,
        executionNote: String = "",
    ) {
        persistApprovals(_state.value.approvals.map {
            if (it.id == id) it.copy(
                status = if (approved) "approved" else "denied",
                executedAt = executedAt,
                executionNote = executionNote.take(240),
            ) else it
        })
    }

    fun clearResolvedApprovals() {
        persistApprovals(_state.value.approvals.filter { it.status == "pending" })
    }

    fun setSummary(summary: String, upToId: Long) {
        prefs.edit().putString(KEY_SUMMARY, summary).putLong(KEY_SUMMARIZED_UP_TO, upToId).apply()
        update { it.copy(conversationSummary = summary, summarizedUpToId = upToId) }
    }

    fun setLastProactiveCheck(timestamp: Long, error: String = "", note: String = "") {
        prefs.edit()
            .putLong(KEY_LAST_PROACTIVE_CHECK, timestamp)
            .putString(KEY_LAST_PROACTIVE_ERROR, error)
            .putString(KEY_LAST_PROACTIVE_NOTE, note)
            .apply()
        update { it.copy(lastProactiveCheck = timestamp, lastProactiveError = error, lastProactiveNote = note) }
    }

    fun setLastMemoryScan(timestamp: Long, error: String = "") {
        prefs.edit().putLong(KEY_LAST_MEMORY_SCAN, timestamp).putString(KEY_LAST_MEMORY_ERROR, error).apply()
        update { it.copy(lastMemoryScan = timestamp, lastMemoryError = error) }
    }

    fun disconnect() {
        keyStore.clear()
        prefs.edit()
            .remove(KEY_MODEL_ID).remove(KEY_MODEL_NAME).remove(KEY_MODELS)
            .remove(KEY_MODELS_BY_PROVIDER).remove(KEY_MODEL_IDS).remove(KEY_MODEL_NAMES)
            .remove(KEY_ACTIVE_PROVIDER).remove(KEY_MEMORY_MODEL).remove(KEY_CUSTOM_BASE_URL)
            .remove(KEY_SUMMARY).remove(KEY_SUMMARIZED_UP_TO)
            .remove(KEY_LAST_PROACTIVE_CHECK).remove(KEY_LAST_PROACTIVE_ERROR).remove(KEY_LAST_PROACTIVE_NOTE)
            .remove(KEY_GOALS).remove(KEY_AUTOMATIONS).remove(KEY_APPROVALS)
            .remove(KEY_AVATAR_STYLE)
            .remove(KEY_CHAT_THEME).remove(KEY_AVATAR_BG)
            .remove(KEY_VOICE_LANGUAGE).remove(KEY_THINKING_EFFORT)
            .remove(KEY_SOUL).remove(KEY_FEED_INSTRUCTIONS).remove(KEY_FEED_ITEMS)
            .putBoolean(KEY_DEMO, false)
            .putBoolean(KEY_ONBOARDED, false)
            .apply()
        update {
            it.copy(
                hasApiKey = false, activeProvider = AiProviders.OPENCODE, connectedProviders = emptySet(),
                customBaseUrl = "",
                modelsByProvider = emptyMap(), modelIdsByProvider = emptyMap(), modelNamesByProvider = emptyMap(),
                memoryModelId = "",
                demoMode = false, onboardingDone = false, conversationSummary = "", summarizedUpToId = 0L,
                lastProactiveCheck = 0L, lastProactiveError = "", lastProactiveNote = "",
                goals = emptyList(), automations = emptyList(), approvals = emptyList(),
                avatarStyle = "mark",
                chatTheme = "blue", avatarBackground = "system",
                voiceLanguage = VoiceLanguages.DEFAULT_ID,
                thinkingEffort = ThinkingEfforts.DEFAULT,
                soulText = DEFAULT_SOUL_TEXT, feedInstructions = DEFAULT_FEED_INSTRUCTIONS,
                feedItems = emptyList(),
            )
        }
    }

    private fun newSessionId(): String {
        val bytes = ByteArray(12)
        SecureRandom().nextBytes(bytes)
        return "ses_" + bytes.joinToString("") { "%02x".format(it) }
    }

    private companion object {
        const val KEY_MODELS = "models_json"
        const val KEY_MODEL_ID = "model_id"
        const val KEY_MODEL_NAME = "model_name"
        const val KEY_MEMORY_MODEL = "memory_model_id"
        const val KEY_DEMO = "demo_mode"
        const val KEY_ONBOARDED = "onboarding_done"
        const val KEY_AUTO_MEMORY = "auto_memory"
        const val KEY_PROACTIVE = "proactive_enabled"
        const val KEY_PROACTIVE_SMS_SCAN = "proactive_sms_scan"
        const val KEY_AVATAR_NAME = "avatar_name"
        const val KEY_SUMMARY = "conversation_summary"
        const val KEY_SUMMARIZED_UP_TO = "summarized_up_to"
        const val KEY_LAST_MEMORY_SCAN = "last_memory_scan"
        const val KEY_LAST_MEMORY_ERROR = "last_memory_error"
        const val KEY_LAST_PROACTIVE_CHECK = "last_proactive_check"
        const val KEY_LAST_PROACTIVE_ERROR = "last_proactive_error"
        const val KEY_LAST_PROACTIVE_NOTE = "last_proactive_note"
        const val KEY_SESSION = "session_id"
        const val KEY_THEME_MODE = "theme_mode"
        const val KEY_GOALS = "goals_json"
        const val KEY_AUTOMATIONS = "automations_json"
        const val KEY_APPROVALS = "approvals_json"
        const val KEY_AVATAR_STYLE = "avatar_style"
        const val KEY_ACTIVE_PROVIDER = "active_provider"
        const val KEY_CUSTOM_BASE_URL = "custom_base_url"
        const val KEY_MODELS_BY_PROVIDER = "models_by_provider_json"
        const val KEY_MODEL_IDS = "model_ids_by_provider_json"
        const val KEY_MODEL_NAMES = "model_names_by_provider_json"
        const val KEY_CHAT_THEME = "chat_theme"
        const val KEY_AVATAR_BG = "avatar_background"
        const val KEY_VOICE_LANGUAGE = "voice_language"
        const val KEY_THINKING_EFFORT = "thinking_effort"
        const val KEY_SOUL = "soul_text"
        const val KEY_FEED_INSTRUCTIONS = "feed_instructions"
        const val KEY_FEED_ITEMS = "feed_items_json"
    }
}
