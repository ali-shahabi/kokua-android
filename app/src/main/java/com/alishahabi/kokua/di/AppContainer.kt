package com.alishahabi.kokua.di

import android.content.Context
import com.alishahabi.kokua.BuildConfig
import com.alishahabi.kokua.agent.AgentEngine
import com.alishahabi.kokua.agent.DemoAgent
import com.alishahabi.kokua.agent.FeedEngine
import com.alishahabi.kokua.agent.LocalTools
import com.alishahabi.kokua.agent.KokuaAgent
import com.alishahabi.kokua.agent.ProactiveEngine
import com.alishahabi.kokua.agent.ProactiveResult
import com.alishahabi.kokua.api.AiProviders
import com.alishahabi.kokua.api.GoGateway
import com.alishahabi.kokua.api.MultiProviderGateway
import com.alishahabi.kokua.api.OpenCodeGoClient
import com.alishahabi.kokua.api.normalizeCustomBaseUrl
import com.alishahabi.kokua.data.ActivityEntity
import com.alishahabi.kokua.data.ActivityTypes
import com.alishahabi.kokua.data.AppDatabase
import com.alishahabi.kokua.data.AutomationItem
import com.alishahabi.kokua.data.ChatMessageEntity
import com.alishahabi.kokua.data.EncryptedKeyStore
import com.alishahabi.kokua.data.ModelInfo
import com.alishahabi.kokua.data.SettingsStore
import com.alishahabi.kokua.device.AttachmentStore
import com.alishahabi.kokua.device.CaptureStatus
import com.alishahabi.kokua.device.DeviceAccess
import com.alishahabi.kokua.device.KokuaNotifier
import com.alishahabi.kokua.device.ListenerBinding
import com.alishahabi.kokua.device.NotificationCapture
import com.alishahabi.kokua.device.SmsRepository
import com.alishahabi.kokua.memory.MemoryEngine
import com.alishahabi.kokua.memory.MemoryRepository
import com.alishahabi.kokua.work.WorkScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.Calendar

/** Manual dependency container (no DI framework needed for an app of this size). */
class AppContainer(private val context: Context) {
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val db: AppDatabase = AppDatabase.build(context)
    private val keyStore = EncryptedKeyStore(context)
    val settings = SettingsStore(context, keyStore)
    val gateway: GoGateway = MultiProviderGateway(
        openCode = OpenCodeGoClient(reasoningEffortProvider = { settings.state.value.thinkingEffort }),
        customBaseUrlProvider = { settings.state.value.customBaseUrl },
        reasoningEffortProvider = { settings.state.value.thinkingEffort },
    )
    val memoryRepository = MemoryRepository(db)
    val memoryEngine = MemoryEngine(gateway, memoryRepository, db, settings)
    val feedEngine = FeedEngine(gateway, settings, memoryRepository)
    val smsRepository = SmsRepository(context, db)
    val notifier = KokuaNotifier(context)
    val attachments = AttachmentStore(context)
    val localTools = LocalTools(
        db,
        memoryRepository,
        smsRepository,
        settings = settings,
        onAutomationsChanged = { items -> runCatching { WorkScheduler.syncAutomations(context, items) } },
    )

    private val _captureStatus = MutableStateFlow(CaptureStatus())
    val captureStatus: StateFlow<CaptureStatus> = _captureStatus.asStateFlow()

    private val _unseenProactive = MutableStateFlow(0)
    /** Number of proactive messages the user hasn't looked at yet (drives the Chat tab dot). */
    val unseenProactive: StateFlow<Int> = _unseenProactive.asStateFlow()

    private val _openChatSignal = MutableStateFlow(0)
    /** Incremented when a notification is tapped; KokuaRoot switches to the Chat tab. */
    val openChatSignal: StateFlow<Int> = _openChatSignal.asStateFlow()

    private var proactiveDebounceJob: Job? = null

    val proactiveEngine = ProactiveEngine(
        gateway = gateway,
        db = db,
        memoryRepository = memoryRepository,
        settings = settings,
        onProactiveMessage = { message ->
            _unseenProactive.value = _unseenProactive.value + 1
            // Native heads-up notification; tapping it opens the Chat tab.
            notifier.notifyProactive(message, settings.state.value.avatarName)
        },
    )

    val notificationCapture = NotificationCapture(context, db, applicationScope) { onDataCaptured() }

    private val realAgent = KokuaAgent(
        gateway = gateway,
        settings = settings,
        memoryRepository = memoryRepository,
        memoryEngine = memoryEngine,
        db = db,
        tools = localTools,
        captureStatus = { _captureStatus.value },
        attachmentDataUrl = { path -> attachments.dataUrl(path) },
    )
    private val demoAgent = DemoAgent(localTools)

    val agent: AgentEngine
        get() = if (settings.state.value.demoMode) demoAgent else realAgent

    init {
        notifier.ensureChannels()
        applicationScope.launch {
            combine(
                db.smsDao().observeCount(),
                db.notificationDao().observeCount(),
                ListenerBinding.connected,
                settings.state.map { it.onboardingDone to it.autoMemory }.distinctUntilChanged(),
            ) { _, _, _, _ -> Unit }.collect { refreshCaptureStatus() }
        }
        refreshCaptureStatusAsync()
    }

    fun refreshCaptureStatusAsync() {
        applicationScope.launch { refreshCaptureStatus() }
    }

    suspend fun refreshCaptureStatus() {
        val now = System.currentTimeMillis()
        val startOfDay = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val smsCount = runCatching { db.smsDao().count() }.getOrDefault(0)
        val smsToday = runCatching { db.smsDao().countSince(startOfDay) }.getOrDefault(0)
        val notifCount = runCatching { db.notificationDao().count() }.getOrDefault(0)
        val notifToday = runCatching { db.notificationDao().countSince(startOfDay) }.getOrDefault(0)
        _captureStatus.value = CaptureStatus(
            smsPermission = DeviceAccess.hasSmsPermission(context),
            notificationAccess = DeviceAccess.hasNotificationAccess(context),
            listenerConnected = ListenerBinding.connected.value,
            smsIndexed = smsCount,
            notificationsIndexed = notifCount,
            smsToday = smsToday,
            notificationsToday = notifToday,
            canPostNotifications = notifier.canNotify(),
        )
    }

    /** Pull fresh SMS from the provider into the local index. Safe to call often. */
    suspend fun syncSms(): Int {
        if (!BuildConfig.SMS_INBOX) {
            refreshCaptureStatus()
            return 0
        }
        val inserted = smsRepository.syncInbox()
        refreshCaptureStatus()
        return inserted
    }

    private fun onDataCaptured() {
        refreshCaptureStatusAsync()
        // One debounced proactive check per burst of notifications. The in-process job runs even
        // if WorkManager is throttled by battery optimisation; WorkManager is the persisted backup.
        if (settings.state.value.proactiveEnabled) {
            scheduleProactiveSoon()
            WorkScheduler.enqueueProactiveCheck(context, delaySeconds = 25)
        }
    }

    /** Debounced analysis in the live process (the notification listener keeps it alive). */
    fun scheduleProactiveSoon(delayMs: Long = 12_000) {
        if (!settings.state.value.proactiveEnabled) return
        proactiveDebounceJob?.cancel()
        proactiveDebounceJob = applicationScope.launch {
            delay(delayMs)
            runProactiveCheck()
        }
    }

    /** Runs one proactive pass, records the outcome for Settings/Activity, and returns it. */
    suspend fun runProactiveCheck(): ProactiveResult {
        val result = runCatching { proactiveEngine.analyzePending() }
            .getOrElse { ProactiveResult(error = it.message ?: "Proactive check failed") }
        recordProactiveOutcome(result)
        refreshCaptureStatus()
        return result
    }

    private fun recordProactiveOutcome(result: ProactiveResult) {
        val now = System.currentTimeMillis()
        val state = settings.state.value
        val noWork = result.error == null && !result.notified && result.analyzed == 0 &&
            result.reason == ProactiveResult.NO_ITEMS_REASON
        // Don't overwrite a recent meaningful status (e.g. "Sent a proactive message") with a
        // trailing "no new notifications" from a backup worker seconds later.
        if (noWork && state.lastProactiveCheck > 0 && now - state.lastProactiveCheck < 120_000) return
        settings.setLastProactiveCheck(now, error = result.error.orEmpty(), note = result.describe())
    }

    fun markChatSeen() {
        if (_unseenProactive.value != 0) _unseenProactive.value = 0
        notifier.cancelProactive()
    }

    /**
     * Delivers a scheduled message (automation) into the continuous chat, logs it in Activity and
     * posts a native notification. Daily automations stay pending with the next day's trigger and
     * are re-enqueued; one-off automations are marked sent.
     */
    suspend fun deliverAutomation(id: String): Boolean {
        val item = settings.state.value.automations.firstOrNull { it.id == id && it.status == "pending" } ?: return false
        val now = System.currentTimeMillis()
        // WorkManager can fire a little early; if so, re-sync and wait for the real trigger.
        if (now + 1_000L < item.triggerAt) {
            runCatching { WorkScheduler.syncAutomations(context, settings.state.value.automations) }
            return false
        }
        val message = item.message
        runCatching {
            db.chatDao().insert(
                ChatMessageEntity(
                    role = "assistant",
                    content = message,
                    timestamp = now,
                    model = "scheduled",
                    proactive = true,
                )
            )
        }
        runCatching {
            db.activityDao().insert(
                ActivityEntity(
                    type = ActivityTypes.PROACTIVE,
                    title = "Scheduled message",
                    detail = message.take(180),
                    ref = item.id,
                    timestamp = now,
                )
            )
        }
        _unseenProactive.value = _unseenProactive.value + 1
        runCatching { notifier.notifyProactive(message, settings.state.value.avatarName) }
        settings.markAutomationDelivered(id, now)
        runCatching { WorkScheduler.syncAutomations(context, settings.state.value.automations) }
        return true
    }

    /** Called when the user taps a proactive notification (or launches from its intent). */
    fun requestOpenChat() {
        _openChatSignal.value = _openChatSignal.value + 1
    }

    /**
     * Validates an API key for [providerId] against the provider's live endpoint, stores it
     * encrypted (other providers' keys are kept), makes it the active provider and caches its
     * model catalog. Picks a preferred model when the provider has none selected yet.
     */
    suspend fun connectProvider(
        providerId: String,
        rawKey: String,
        baseUrl: String? = null,
        manualModel: String? = null,
    ): List<ModelInfo> {
        val provider = AiProviders.byId(providerId)
        val key = rawKey.trim()
        if (provider.id == AiProviders.CUSTOM) {
            val normalized = normalizeCustomBaseUrl(baseUrl.orEmpty())
                ?: throw IllegalArgumentException("Enter a valid base URL — HTTPS for remote servers (or http:// only for local/LAN endpoints), e.g. https://api.example.com/v1.")
            settings.setCustomBaseUrl(normalized)
            val modelEntered = manualModel?.trim().orEmpty().take(120)
            var models = runCatching { gateway.fetchModels(provider.id, key) }.getOrElse { e ->
                if (modelEntered.isBlank()) throw e else emptyList()
            }
            if (modelEntered.isNotBlank() && models.none { it.id == modelEntered }) {
                models = listOf(ModelInfo(id = modelEntered, name = modelEntered, hasTools = true)) + models
            }
            if (models.isEmpty()) {
                throw IllegalStateException("Reached $normalized, but no models were listed at /models. Enter a model id to use this endpoint.")
            }
            settings.saveApiKey(provider.id, key)
            settings.setDemoMode(false)
            settings.setActiveProvider(provider.id)
            settings.setModels(models)
            val state = settings.state.value
            if (models.none { it.id == state.modelId }) {
                val picked = if (modelEntered.isNotBlank()) models.firstOrNull { it.id == modelEntered } else null
                (picked ?: AiProviders.pickPreferred(provider.id, models))?.let { settings.selectModel(it) }
            }
            if (state.memoryModelId.isNotBlank() && models.none { it.id == state.memoryModelId }) {
                settings.setMemoryModel("")
            }
            return models
        }
        if (key.isBlank()) throw IllegalArgumentException("Enter your ${provider.name} API key.")
        val models = gateway.fetchModels(provider.id, key)
        if (models.isEmpty()) throw IllegalStateException("The key worked, but no chat models with tool support were returned.")
        settings.saveApiKey(provider.id, key)
        settings.setDemoMode(false)
        settings.setActiveProvider(provider.id)
        settings.setModels(models)
        val state = settings.state.value
        if (models.none { it.id == state.modelId }) {
            AiProviders.pickPreferred(provider.id, models)?.let { settings.selectModel(it) }
        }
        if (state.memoryModelId.isNotBlank() && models.none { it.id == state.memoryModelId }) {
            settings.setMemoryModel("")
        }
        return models
    }

    /** Legacy single-provider helper: connects an OpenCode Go key. */
    suspend fun connectWithKey(rawKey: String): List<ModelInfo> = connectProvider(AiProviders.OPENCODE, rawKey)

    /** Re-fetch the active provider's model catalog with its stored key. */
    suspend fun refreshModels(): List<ModelInfo> {
        val state = settings.state.value
        val provider = state.activeProvider
        val key = settings.apiKey() ?: throw IllegalStateException("No ${state.provider.name} API key connected.")
        val models = gateway.fetchModels(provider, key)
        if (models.isNotEmpty()) settings.setModels(models)
        return models
    }

    /** Used by the debug demo path and "Finish" on onboarding. */
    fun completeOnboarding() {
        settings.setOnboardingDone(true)
        if (settings.state.value.demoMode) {
            settings.seedDemoGoalsIfEmpty()
        }
        WorkScheduler.schedulePeriodic(context)
        if (!settings.state.value.demoMode) WorkScheduler.enqueueMemoryScan(context, delaySeconds = 5)
        // Catch anything that arrived while the app was still being set up.
        if (settings.state.value.proactiveEnabled) {
            scheduleProactiveSoon(delayMs = 3_000)
            WorkScheduler.enqueueProactiveCheck(context, delaySeconds = 5)
        }
        refreshCaptureStatusAsync()
    }

    fun onAppForeground() {
        refreshCaptureStatusAsync()
        applicationScope.launch {
            if (settings.state.value.ready) {
                runCatching { syncSms() }
                if (settings.state.value.autoMemory) {
                    WorkScheduler.enqueueMemoryScan(context, delaySeconds = 15)
                }
            }
        }
    }
}
