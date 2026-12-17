package com.alishahabi.kokua.ui.settings

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alishahabi.kokua.BuildConfig
import com.alishahabi.kokua.api.AiProvider
import com.alishahabi.kokua.api.AiProviders
import com.alishahabi.kokua.data.AppSettings
import com.alishahabi.kokua.data.AvatarAppearance
import com.alishahabi.kokua.data.ChatThemes
import com.alishahabi.kokua.data.ThinkingEfforts
import com.alishahabi.kokua.data.VoiceLanguages
import com.alishahabi.kokua.device.DeviceAccess
import com.alishahabi.kokua.di.AppContainer
import com.alishahabi.kokua.memory.MemoryEngine
import com.alishahabi.kokua.ui.components.CardSurface
import com.alishahabi.kokua.ui.components.IconCircleButton
import com.alishahabi.kokua.ui.components.KokuaAvatar
import com.alishahabi.kokua.ui.components.IconTile
import com.alishahabi.kokua.ui.components.ModelPickerSheet
import com.alishahabi.kokua.ui.components.PillSegmented
import com.alishahabi.kokua.ui.components.PrimaryButton
import com.alishahabi.kokua.ui.components.ProfileEditorSheet
import com.alishahabi.kokua.ui.components.SectionLabel
import com.alishahabi.kokua.ui.components.SheetHandle
import com.alishahabi.kokua.ui.components.SoftDivider
import com.alishahabi.kokua.ui.components.StatusPill
import com.alishahabi.kokua.ui.components.avatarBackdrop
import com.alishahabi.kokua.ui.components.avatarOption
import com.alishahabi.kokua.ui.isRtlText
import com.alishahabi.kokua.ui.onboarding.ToggleRow
import com.alishahabi.kokua.ui.theme.KokuaColors
import com.alishahabi.kokua.work.WorkScheduler
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(container: AppContainer, settings: AppSettings, onBack: () -> Unit = {}) {
    var page by rememberSaveable { mutableStateOf("root") }
    // System Back on a Settings sub-page (Appearance) returns to the Settings root first.
    BackHandler(enabled = page != "root") { page = "root" }
    if (page == "appearance") {
        AppearancePage(container = container, settings = settings, onBack = { page = "root" })
        return
    }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val capture by container.captureStatus.collectAsStateWithLifecycle()
    val smsLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()
    ) {
        scope.launch {
            runCatching { container.syncSms() }
            container.refreshCaptureStatus()
        }
    }
    val notifPermLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) {
        container.refreshCaptureStatusAsync()
    }

    var showModelPicker by remember { mutableStateOf(false) }
    var showMemoryModelPicker by remember { mutableStateOf(false) }
    var showProviderSheet by remember { mutableStateOf(false) }
    var showProfileSheet by remember { mutableStateOf(false) }
    var showVoiceLanguageSheet by remember { mutableStateOf(false) }
    var showThinkingSheet by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<ConfirmAction?>(null) }
    var refreshingModels by remember { mutableStateOf(false) }
    var refreshError by remember { mutableStateOf<String?>(null) }

    val c = KokuaColors.current
    val activeProvider = settings.provider
    val connectedCount = settings.connectedProviders.size

    Column(modifier = Modifier.fillMaxSize().background(c.bg)) {
        SubPageHeader(title = "Settings", onBack = onBack)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            MuseGroupLabel("Connection")
            MuseCard {
                Column {
                    MuseSettingsRow(
                        icon = Icons.Rounded.Key,
                        title = "AI providers & API keys",
                        subtitle = if (settings.demoMode) "Demo mode · $connectedCount of ${AiProviders.all.size} connected"
                        else "$connectedCount of ${AiProviders.all.size} connected · active ${activeProvider.name}",
                        onClick = { showProviderSheet = true },
                    )
                    MuseDivider()
                    MuseSettingsRow(
                        icon = Icons.Rounded.AutoAwesome,
                        title = "Model",
                        subtitle = if (settings.demoMode) "Demo" else settings.modelName.ifBlank { "Not selected" },
                        onClick = if (settings.demoMode) null else if (settings.hasApiKey) ({ showModelPicker = true }) else ({ showProviderSheet = true }),
                    )
                    MuseDivider()
                    MuseSettingsRow(
                        icon = Icons.Rounded.Bolt,
                        title = "Memory & proactive model",
                        subtitle = if (settings.demoMode) "Demo" else {
                            val bgId = settings.memoryModelId
                            if (bgId.isBlank()) "Same as chat · ${settings.modelName.ifBlank { "Not selected" }}"
                            else settings.modelById(bgId)?.name ?: bgId
                        },
                        onClick = if (settings.demoMode) null else if (settings.hasApiKey) ({ showMemoryModelPicker = true }) else ({ showProviderSheet = true }),
                    )
                    MuseDivider()
                    MuseSettingsRow(
                        icon = Icons.Rounded.Tune,
                        title = "Thinking effort",
                        subtitle = ThinkingEfforts.byId(settings.thinkingEffort).let { "${it.label} · ${it.description}" },
                        onClick = { showThinkingSheet = true },
                    )
                }
            }
            if (settings.demoMode) {
                Spacer(Modifier.height(10.dp))
                PrimaryButton(
                    text = "Add an API key",
                    onClick = {
                        container.settings.setDemoMode(false)
                        container.settings.setOnboardingDone(false)
                    },
                    height = 46.dp,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            MuseGroupLabel("Permissions")
            MuseCard {
                Column(Modifier.padding(14.dp)) {
                    AccessRow(
                        icon = Icons.Rounded.NotificationsNone,
                        title = "Notifications",
                        status = when {
                            !capture.notificationAccess -> "Off · Kōkua can't read notifications"
                            capture.listenerConnected -> "On · ${capture.notificationsIndexed} captured (${capture.notificationsToday} today)"
                            else -> "On · waiting for the system to connect"
                        },
                        granted = capture.notificationAccess && capture.listenerConnected,
                        action = if (capture.notificationAccess) "Manage" else "Enable",
                        onAction = { DeviceAccess.openNotificationAccessSettings(context) },
                    )
                    Spacer(Modifier.height(12.dp))
                    Box(Modifier.fillMaxWidth().height(1.dp).background(c.divider))
                    Spacer(Modifier.height(12.dp))
                    AccessRow(
                        icon = Icons.Rounded.NotificationsActive,
                        title = "Kōkua notifications",
                        status = when {
                            capture.canPostNotifications -> "On · proactive messages arrive as Android notifications"
                            DeviceAccess.needsPostNotificationPermission(context) -> "Off · allow notifications for Kōkua"
                            else -> "Off · blocked in system settings"
                        },
                        granted = capture.canPostNotifications,
                        action = if (capture.canPostNotifications) "App settings" else "Allow",
                        onAction = {
                            if (DeviceAccess.needsPostNotificationPermission(context)) {
                                notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                DeviceAccess.openAppNotificationSettings(context)
                            }
                        },
                    )
                    if (BuildConfig.SMS_INBOX) {
                        Spacer(Modifier.height(12.dp))
                        Box(Modifier.fillMaxWidth().height(1.dp).background(c.divider))
                        Spacer(Modifier.height(12.dp))
                        AccessRow(
                            icon = Icons.Rounded.Sms,
                            title = "Messages",
                            status = if (capture.smsPermission) "On · ${capture.smsIndexed} texts indexed (${capture.smsToday} today)" else "Off · Kōkua can't read texts",
                            granted = capture.smsPermission,
                            action = if (capture.smsPermission) "App settings" else "Allow",
                            onAction = {
                                if (capture.smsPermission) {
                                    DeviceAccess.openAppDetailsSettings(context)
                                } else {
                                    smsLauncher.launch(arrayOf(Manifest.permission.READ_SMS))
                                }
                            },
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Box(Modifier.fillMaxWidth().height(1.dp).background(c.divider))
                    Spacer(Modifier.height(12.dp))
                    ToggleRow(
                        title = "Reach out proactively",
                        body = if (BuildConfig.SMS_INBOX) "When a new notification or text needs you, Kōkua says so in the chat. Batched, noise filtered, max 2 per hour."
                        else "When a new notification needs you, Kōkua says so in the chat. Batched, noise filtered, max 2 per hour.",
                        checked = settings.proactiveEnabled,
                        onCheckedChange = {
                            container.settings.setProactiveEnabled(it)
                            if (it) {
                                container.scheduleProactiveSoon(delayMs = 1_500)
                                WorkScheduler.enqueueProactiveCheck(context, delaySeconds = 2)
                            }
                        },
                    )
                    Spacer(Modifier.height(8.dp))
                    val lastProactive = settings.lastProactiveCheck
                    Text(
                        text = when {
                            settings.lastProactiveError.isNotBlank() -> "Last proactive check failed: ${settings.lastProactiveError}"
                            lastProactive > 0 -> "Last proactive check: ${MemoryEngine.formatDateTime(lastProactive)} · ${settings.lastProactiveNote}"
                            else -> "No proactive check has run yet. Make sure Notification access is on above."
                        },
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                        color = if (settings.lastProactiveError.isNotBlank()) c.red else c.textSecondary,
                    )
                    Spacer(Modifier.height(12.dp))
                    Box(Modifier.fillMaxWidth().height(1.dp).background(c.divider))
                    Spacer(Modifier.height(12.dp))
                    ToggleRow(
                        title = "Learn automatically",
                        body = if (BuildConfig.SMS_INBOX) "Extract lasting memories from new texts, notifications and chats every 15 minutes. No new data means no model call."
                        else "Extract lasting memories from new notifications and chats every 15 minutes. No new data means no model call.",
                        checked = settings.autoMemory,
                        onCheckedChange = { container.settings.setAutoMemory(it) },
                    )
                    Spacer(Modifier.height(10.dp))
                    val lastScan = settings.lastMemoryScan
                    Text(
                        text = when {
                            settings.lastMemoryError.isNotBlank() -> "Last memory scan failed: ${settings.lastMemoryError}"
                            lastScan > 0 -> "Last memory scan: ${MemoryEngine.formatDateTime(lastScan)}"
                            else -> "No background memory scan has run yet."
                        },
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                        color = if (settings.lastMemoryError.isNotBlank()) c.red else c.textSecondary,
                    )
                    Spacer(Modifier.height(10.dp))
                    Surface(
                        onClick = {
                            WorkScheduler.enqueueMemoryScan(context, delaySeconds = 1)
                            container.scheduleProactiveSoon(delayMs = 1_000)
                            WorkScheduler.enqueueProactiveCheck(context, delaySeconds = 2)
                        },
                        shape = RoundedCornerShape(50),
                        color = c.card,
                        modifier = Modifier.height(40.dp).fillMaxWidth(),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text("Run memory & proactive scan now", style = MaterialTheme.typography.labelLarge, color = c.text)
                        }
                    }
                }
            }

            MuseGroupLabel("Personalization")
            MuseCard {
                Column {
                    MuseSettingsRow(
                        icon = Icons.Rounded.Palette,
                        title = "Appearance",
                        subtitle = "Chat theme, avatar background & mode",
                        onClick = { page = "appearance" },
                    )
                    MuseDivider()
                    MuseSettingsRow(
                        icon = Icons.Rounded.Face,
                        title = "Voice and avatar",
                        subtitle = "${settings.avatarName} · ${avatarOption(settings.avatarStyle).name}",
                        onClick = { showProfileSheet = true },
                    )
                    MuseDivider()
                    MuseSettingsRow(
                        icon = Icons.Rounded.Mic,
                        title = "Voice input language",
                        subtitle = VoiceLanguages.label(settings.voiceLanguage),
                        onClick = { showVoiceLanguageSheet = true },
                    )
                }
            }

            MuseGroupLabel("Data controls")
            MuseCard {
                Column {
                    MuseSettingsRow(
                        icon = Icons.Rounded.AutoAwesome,
                        title = "Clear chat history",
                        subtitle = "Start a fresh continuous chat. Long-term memories stay.",
                        onClick = { confirm = ConfirmAction.CLEAR_CHAT },
                    )
                    MuseDivider()
                    MuseSettingsRow(
                        icon = Icons.Rounded.NotificationsNone,
                        title = if (BuildConfig.SMS_INBOX) "Clear captured texts & notifications" else "Clear captured notifications",
                        subtitle = "Remove the local index and activity feed. Memories and chat stay.",
                        onClick = { confirm = ConfirmAction.CLEAR_CAPTURE },
                    )
                    MuseDivider()
                    MuseSettingsRow(
                        icon = Icons.Rounded.Bolt,
                        title = "Forget all memories",
                        subtitle = "Delete every long-term memory Kōkua has about you.",
                        onClick = { confirm = ConfirmAction.CLEAR_MEMORY },
                    )
                    MuseDivider()
                    MuseSettingsRow(
                        icon = Icons.Rounded.Lock,
                        title = "Disconnect & reset everything",
                        subtitle = "Remove all API keys and erase all local data on this phone.",
                        danger = true,
                        onClick = { confirm = ConfirmAction.RESET_ALL },
                    )
                }
            }

            MuseGroupLabel("About")
            MuseCard {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Lock, contentDescription = null, tint = c.blue, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Private by design", style = MaterialTheme.typography.titleSmall, color = c.text)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (BuildConfig.SMS_INBOX) "Texts, notifications, memories and chats live in a local database on this phone. Your API keys are encrypted with Android Keystore. Data leaves the device only when Kōkua sends the needed excerpts to your active AI provider (${activeProvider.name}) to answer, remember, or check a notification. When you ask it to search or open a web page, the query or URL is sent directly to public search and page services (Brave, Wikipedia, DuckDuckGo, or a reader proxy) — never your messages or memories. Background checks use your chosen memory model and skip idle periods."
                        else "Notifications, memories and chats live in a local database on this phone. Your API keys are encrypted with Android Keystore. Data leaves the device only when Kōkua sends the needed excerpts to your active AI provider (${activeProvider.name}) to answer, remember, or check a notification. When you ask it to search or open a web page, the query or URL is sent directly to public search and page services (Brave, Wikipedia, DuckDuckGo, or a reader proxy) — never your messages or memories. Background checks use your chosen memory model and skip idle periods.",
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 19.sp),
                        color = c.textSecondary,
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Kōkua for Android · ${BuildConfig.VERSION_NAME}",
                        style = MaterialTheme.typography.labelSmall,
                        color = c.textTertiary,
                    )
                }
            }
            Spacer(Modifier.height(28.dp))
        }
    }

    if (showModelPicker) {
        ModelPickerSheet(
            models = settings.models,
            selectedId = settings.modelId,
            subtitle = "Models available with your ${settings.provider.name} key.",
            refreshing = refreshingModels,
            refreshError = refreshError,
            onSelect = { container.settings.selectModel(it); showModelPicker = false },
            onRefresh = {
                refreshingModels = true; refreshError = null
                scope.launch {
                    runCatching { container.refreshModels() }.onFailure { refreshError = it.message ?: "Couldn't refresh models." }
                    refreshingModels = false
                }
            },
            onDismiss = { showModelPicker = false },
        )
    }

    if (showMemoryModelPicker) {
        ModelPickerSheet(
            models = settings.models,
            selectedId = settings.memoryModelId,
            title = "Memory & proactive model",
            subtitle = "Used for background memory extraction and proactive checks (${settings.provider.name}). A fast, low-cost model saves usage.",
            sameAsChatLabel = "Same as chat · ${settings.modelName}",
            refreshing = refreshingModels,
            refreshError = refreshError,
            onSelect = { container.settings.setMemoryModel(it.id); showMemoryModelPicker = false },
            onSelectExtra = { container.settings.setMemoryModel(""); showMemoryModelPicker = false },
            onRefresh = {
                refreshingModels = true; refreshError = null
                scope.launch {
                    runCatching { container.refreshModels() }.onFailure { refreshError = it.message ?: "Couldn't refresh models." }
                    refreshingModels = false
                }
            },
            onDismiss = { showMemoryModelPicker = false },
        )
    }

    if (showProviderSheet) {
        ProviderSheet(
            container = container,
            state = settings,
            onDismiss = { showProviderSheet = false },
        )
    }

    if (showProfileSheet) {
        ProfileEditorSheet(
            container = container,
            settings = settings,
            onDismiss = { showProfileSheet = false },
        )
    }

    if (showVoiceLanguageSheet) {
        VoiceLanguageSheet(
            selectedId = settings.voiceLanguage,
            onSelect = {
                container.settings.setVoiceLanguage(it)
                showVoiceLanguageSheet = false
            },
            onDismiss = { showVoiceLanguageSheet = false },
        )
    }

    if (showThinkingSheet) {
        ThinkingEffortSheet(
            selectedId = settings.thinkingEffort,
            onSelect = {
                container.settings.setThinkingEffort(it)
                showThinkingSheet = false
            },
            onDismiss = { showThinkingSheet = false },
        )
    }

    confirm?.let { action ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            containerColor = KokuaColors.current.card,
            title = { Text(action.title, style = MaterialTheme.typography.titleLarge, color = KokuaColors.current.text) },
            text = { Text(action.body, style = MaterialTheme.typography.bodyMedium, color = KokuaColors.current.textSecondary) },
            confirmButton = {
                TextButton(onClick = {
                    confirm = null
                    when (action) {
                        ConfirmAction.CLEAR_CHAT -> scope.launch {
                            container.db.chatDao().clear()
                            container.attachments.clearAll()
                            container.settings.setSummary("", 0L)
                        }
                        ConfirmAction.CLEAR_CAPTURE -> scope.launch {
                            container.db.smsDao().clear()
                            container.db.notificationDao().clear()
                            container.db.activityDao().clear()
                            container.settings.setLastMemoryScan(0)
                            container.settings.setLastProactiveSmsScan(0)
                            container.refreshCaptureStatus()
                        }
                        ConfirmAction.CLEAR_MEMORY -> scope.launch {
                            container.memoryRepository.clearAll()
                            container.db.activityDao().clear()
                        }
                        ConfirmAction.RESET_ALL -> scope.launch {
                            container.db.chatDao().clear()
                            container.attachments.clearAll()
                            container.db.smsDao().clear()
                            container.db.notificationDao().clear()
                            container.db.activityDao().clear()
                            container.memoryRepository.clearAll()
                            container.settings.disconnect()
                            container.refreshCaptureStatus()
                        }
                        ConfirmAction.REMOVE_KEY -> {
                            container.settings.removeApiKey(settings.activeProvider)
                        }
                    }
                }) { Text(action.confirmLabel, style = MaterialTheme.typography.labelLarge, color = if (action.danger) KokuaColors.current.red else KokuaColors.current.blue) }
            },
            dismissButton = {
                TextButton(onClick = { confirm = null }) { Text("Cancel", style = MaterialTheme.typography.labelLarge, color = KokuaColors.current.textSecondary) }
            },
        )
    }
}

@Composable
private fun SubPageHeader(title: String, onBack: () -> Unit) {
    val c = KokuaColors.current
    Box(modifier = Modifier.fillMaxWidth().height(58.dp)) {
        IconCircleButton(
            icon = Icons.AutoMirrored.Rounded.ArrowBack,
            contentDescription = "Back",
            onClick = onBack,
            background = if (c.dark) c.surface else c.card,
            modifier = Modifier.align(Alignment.CenterStart).padding(start = 16.dp),
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge.copy(fontSize = 19.sp),
            color = c.text,
            modifier = Modifier.align(Alignment.Center),
        )
    }
}

@Composable
private fun MuseGroupLabel(text: String) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp, letterSpacing = 0.9.sp),
        color = KokuaColors.current.textSecondary,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 4.dp, top = 16.dp, bottom = 8.dp),
    )
}

@Composable
private fun MuseCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = KokuaColors.current.surface,
        modifier = modifier.fillMaxWidth(),
    ) { content() }
}

@Composable
private fun MuseDivider() {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(start = 50.dp)
            .height(1.dp)
            .background(KokuaColors.current.divider)
    )
}

@Composable
private fun MuseSettingsRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    danger: Boolean = false,
    onClick: (() -> Unit)?,
) {
    val c = KokuaColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (danger) c.red else c.textSecondary,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.5.sp),
                color = if (danger) c.red else c.text,
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(1.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                    color = c.textSecondary,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
            }
        }
        if (onClick != null) {
            Spacer(Modifier.width(8.dp))
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = if (danger) c.red.copy(alpha = 0.7f) else c.textTertiary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppearancePage(container: AppContainer, settings: AppSettings, onBack: () -> Unit) {
    val c = KokuaColors.current
    var bgMenu by remember { mutableStateOf(false) }
    val theme = ChatThemes.byId(settings.chatTheme)

    Column(modifier = Modifier.fillMaxSize().background(c.bg)) {
        SubPageHeader(title = "Appearance", onBack = onBack)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            // Live mini phone preview (avatar, name pill, themed bubbles, surfaces).
            Box(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .width(212.dp)
                        .height(300.dp)
                        .clip(RoundedCornerShape(34.dp))
                        .background(c.bg)
                        .border(2.dp, c.blue, RoundedCornerShape(34.dp))
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                ) {
                    Column(modifier = Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            modifier = Modifier
                                .size(60.dp)
                                .clip(CircleShape)
                                .background(avatarBackdrop(settings.avatarBackground)),
                            contentAlignment = Alignment.Center,
                        ) {
                            KokuaAvatar(size = 56.dp, style = settings.avatarStyle)
                        }
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (c.dark) Color(0xFF2C2C2E) else Color.White,
                            border = if (c.dark) null else BorderStroke(1.dp, c.border),
                            modifier = Modifier.offset(y = (-5).dp),
                        ) {
                            Text(
                                settings.avatarName,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                color = c.text,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                maxLines = 1,
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            Box(Modifier.width(142.dp).height(38.dp).clip(RoundedCornerShape(14.dp)).background(Color(theme.color)))
                        }
                        Spacer(Modifier.height(7.dp))
                        Row(Modifier.fillMaxWidth()) {
                            Box(Modifier.width(112.dp).height(16.dp).clip(RoundedCornerShape(8.dp)).background(c.surface))
                        }
                        Spacer(Modifier.height(7.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            Box(Modifier.width(156.dp).height(26.dp).clip(RoundedCornerShape(12.dp)).background(Color(theme.color)))
                        }
                        Spacer(Modifier.height(7.dp))
                        Row(Modifier.fillMaxWidth()) {
                            Box(Modifier.width(92.dp).height(16.dp).clip(RoundedCornerShape(8.dp)).background(c.surface))
                        }
                        Spacer(Modifier.height(7.dp))
                        Row(Modifier.fillMaxWidth()) {
                            Box(Modifier.width(60.dp).height(16.dp).clip(RoundedCornerShape(8.dp)).background(c.surface))
                        }
                    }
                }
            }

            Text(
                "Chat theme",
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp),
                color = c.textSecondary,
                modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
            )
            Surface(shape = RoundedCornerShape(26.dp), color = c.surface, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ChatThemes.all.forEach { option ->
                        val selected = option.id == settings.chatTheme
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .then(if (selected) Modifier.border(2.dp, c.blue, CircleShape) else Modifier)
                                .clickable { container.settings.setChatTheme(option.id) },
                        ) {
                            if (option.id == "blue") {
                                // Default swatch mirrors the avatar-backed Muse theme.
                                Box(
                                    modifier = Modifier.size(31.dp).clip(CircleShape).background(avatarBackdrop(settings.avatarBackground)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    KokuaAvatar(size = 25.dp, style = settings.avatarStyle)
                                }
                                Box(
                                    modifier = Modifier.align(Alignment.BottomEnd).size(11.dp).clip(CircleShape).background(Color(option.color)).border(1.5.dp, c.surface, CircleShape)
                                )
                            } else {
                                Box(Modifier.size(31.dp).clip(CircleShape).background(Color(option.color)))
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(18.dp))
            Text(
                "Avatar appearance",
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp),
                color = c.textSecondary,
                modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
            )
            MuseCard {
                Column {
                    Box {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { bgMenu = true }
                                .padding(horizontal = 16.dp, vertical = 15.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Background color", style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp), color = c.text, modifier = Modifier.weight(1f))
                            Text(
                                AvatarAppearance.backgroundLabel(settings.avatarBackground),
                                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp),
                                color = c.textSecondary,
                            )
                            Spacer(Modifier.width(6.dp))
                            Icon(Icons.Rounded.UnfoldMore, contentDescription = null, tint = c.textSecondary, modifier = Modifier.size(20.dp))
                        }
                        DropdownMenu(expanded = bgMenu, onDismissRequest = { bgMenu = false }, containerColor = c.card) {
                            AvatarAppearance.backgrounds.forEach { id ->
                                DropdownMenuItem(
                                    text = { Text(AvatarAppearance.backgroundLabel(id), color = c.text) },
                                    onClick = {
                                        container.settings.setAvatarBackground(id)
                                        bgMenu = false
                                    },
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(18.dp))
            Text(
                "Mode",
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp),
                color = c.textSecondary,
                modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
            )
            MuseCard {
                Column {
                    val modes = listOf("system" to "System", "light" to "Light", "dark" to "Dark")
                    modes.forEachIndexed { index, (id, label) ->
                        if (index > 0) MuseDivider()
                        val selected = settings.themeMode == id
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { container.settings.setThemeMode(id) }
                                .padding(horizontal = 16.dp, vertical = 15.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(label, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp), color = c.text, modifier = Modifier.weight(1f))
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(if (selected) c.text else Color.Transparent)
                                    .then(if (selected) Modifier else Modifier.border(1.5.dp, c.textSecondary, CircleShape)),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (selected) {
                                    Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = c.onText, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}

private enum class ConfirmAction(val title: String, val body: String, val confirmLabel: String, val danger: Boolean) {
    CLEAR_CHAT("Clear chat history?", "All messages in your continuous chat and its rolling summary will be deleted. Long-term memories stay.", "Clear chat", true),
    CLEAR_CAPTURE(
        if (BuildConfig.SMS_INBOX) "Clear captured texts & notifications?" else "Clear captured notifications?",
        if (BuildConfig.SMS_INBOX) "The local SMS index, captured notifications and the activity feed will be deleted. Long-term memories and chat stay."
        else "Captured notifications and the activity feed will be deleted. Long-term memories and chat stay.",
        "Clear data", true,
    ),
    CLEAR_MEMORY("Forget all memories?", "Every long-term memory will be permanently deleted, including facts you added yourself.", "Forget all", true),
    RESET_ALL(
        "Disconnect & reset everything?",
        if (BuildConfig.SMS_INBOX) "All stored API keys are removed and all local data (chats, memories, texts index, notifications, activity) is erased. This can't be undone."
        else "All stored API keys are removed and all local data (chats, memories, notifications, activity) is erased. This can't be undone.",
        "Reset everything", true,
    ),
    REMOVE_KEY("Remove API key?", "Kōkua will stop working until you connect a key again. Your chats, memories and indexed data stay on this device.", "Remove key", true),
}

@Composable
private fun SettingsRow(title: String, subtitle: String, onClick: (() -> Unit)? = null, danger: Boolean = false) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = if (danger) KokuaColors.current.red else KokuaColors.current.text)
            if (subtitle.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(subtitle, style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp), color = KokuaColors.current.textSecondary)
            }
        }
        if (onClick != null) {
            Spacer(Modifier.width(8.dp))
            Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = if (danger) KokuaColors.current.red.copy(alpha = 0.7f) else KokuaColors.current.textTertiary, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun TextAction(text: String, color: Color = KokuaColors.current.blue, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.padding(horizontal = 2.dp)) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = color)
    }
}

@Composable
private fun AccessRow(
    icon: ImageVector,
    title: String,
    status: String,
    granted: Boolean,
    action: String,
    onAction: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        IconTile(icon = icon, tint = if (granted) KokuaColors.current.blue else KokuaColors.current.textSecondary, background = KokuaColors.current.card, size = 40.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = KokuaColors.current.text)
            Text(status, style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp), color = KokuaColors.current.textSecondary)
        }
        Spacer(Modifier.width(6.dp))
        Surface(onClick = onAction, shape = RoundedCornerShape(50), color = KokuaColors.current.card) {
            Text(action, style = MaterialTheme.typography.labelMedium, color = KokuaColors.current.blue, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
        }
    }
}

@Composable
private fun ProviderBadge(provider: AiProvider, size: Dp = 40.dp) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.3f))
            .background(Color(provider.brandColor)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            provider.badge,
            style = MaterialTheme.typography.labelMedium,
            color = Color.White,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun SmallPillButton(text: String, primary: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = if (primary) KokuaColors.current.blue else KokuaColors.current.card,
        modifier = Modifier.height(34.dp),
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 14.dp)) {
            Text(
                text,
                style = MaterialTheme.typography.labelLarge,
                color = if (primary) KokuaColors.current.onBlue else KokuaColors.current.blue,
            )
        }
    }
}

@Composable
private fun ProviderRow(
    provider: AiProvider,
    connected: Boolean,
    active: Boolean,
    onActivate: () -> Unit,
    onAddKey: () -> Unit,
    onRemove: () -> Unit,
    subtitle: String? = null,
    connectedSubtitle: String? = null,
) {
    CardSurface(
        color = KokuaColors.current.surface,
        border = false,
        corner = 22.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ProviderBadge(provider)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(provider.name, style = MaterialTheme.typography.titleMedium, color = KokuaColors.current.text)
                    Spacer(Modifier.height(1.dp))
                    Text(
                        when {
                            active && connected -> connectedSubtitle?.let { "Active · $it" } ?: "Active · key saved on this device"
                            connected -> connectedSubtitle?.let { "Connected · $it" } ?: "Connected · tap Use to switch to it"
                            else -> subtitle ?: provider.tagline
                        },
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp, lineHeight = 17.sp),
                        color = KokuaColors.current.textSecondary,
                        maxLines = 2,
                    )
                }
                Spacer(Modifier.width(8.dp))
                when {
                    !connected -> SmallPillButton("Add key", primary = true, onClick = onAddKey)
                    active -> StatusPill("Active", true)
                    else -> SmallPillButton("Use", primary = false, onClick = onActivate)
                }
            }
            if (connected) {
                Spacer(Modifier.height(2.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextAction("Replace key", onClick = onAddKey)
                    TextAction("Remove key", color = KokuaColors.current.red, onClick = onRemove)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ThinkingEffortSheet(selectedId: String, onSelect: (String) -> Unit, onDismiss: () -> Unit) {
    val c = KokuaColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val current = ThinkingEfforts.byId(selectedId)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = c.card,
        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
        dragHandle = { SheetHandle() },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 18.dp),
        ) {
            Text("Thinking effort", style = MaterialTheme.typography.headlineSmall, color = c.text)
            Spacer(Modifier.height(4.dp))
            Text(
                "How hard reasoning-capable models think before answering. Sent as reasoning_effort (OpenAI, OpenCode Go, Gemini, custom endpoints) or reasoning.effort (OpenRouter). Default sends nothing; other models may ignore it.",
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.5.sp, lineHeight = 19.sp),
                color = c.textSecondary,
            )
            Spacer(Modifier.height(14.dp))
            ThinkingEfforts.all.forEach { option ->
                val selected = option.id == current.id
                Surface(
                    onClick = { onSelect(option.id) },
                    shape = RoundedCornerShape(18.dp),
                    color = if (selected) c.blue.copy(alpha = 0.14f) else c.surface,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                option.label,
                                style = MaterialTheme.typography.titleSmall,
                                color = c.text,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            )
                            Text(option.description, style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                        }
                        if (selected) {
                            Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = c.blue, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VoiceLanguageSheet(selectedId: String, onSelect: (String) -> Unit, onDismiss: () -> Unit) {
    val c = KokuaColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val current = VoiceLanguages.byId(selectedId)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = c.card,
        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
        dragHandle = { SheetHandle() },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 18.dp),
        ) {
            Text("Voice input language", style = MaterialTheme.typography.headlineSmall, color = c.text)
            Spacer(Modifier.height(4.dp))
            Text(
                "The mic button opens your device's speech recognizer in this language. Persian is the default; pick any language your recognizer supports.",
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.5.sp, lineHeight = 19.sp),
                color = c.textSecondary,
            )
            Spacer(Modifier.height(14.dp))
            VoiceLanguages.all.forEach { language ->
                val selected = language.id == current.id
                Surface(
                    onClick = { onSelect(language.id) },
                    shape = RoundedCornerShape(18.dp),
                    color = if (selected) c.blue.copy(alpha = 0.14f) else c.surface,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                language.label,
                                style = MaterialTheme.typography.titleSmall,
                                color = c.text,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            )
                            Text(language.nativeName, style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                        }
                        if (language.id == VoiceLanguages.DEFAULT_ID) {
                            Text("Default", style = MaterialTheme.typography.labelSmall, color = c.textTertiary)
                            Spacer(Modifier.width(8.dp))
                        }
                        if (selected) {
                            Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = c.blue, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProviderSheet(container: AppContainer, state: AppSettings, onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var addingProviderId by remember { mutableStateOf<String?>(null) }
    var key by remember { mutableStateOf("") }
    var baseUrl by remember { mutableStateOf("") }
    var modelId by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    var connecting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var removeTarget by remember { mutableStateOf<AiProvider?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = KokuaColors.current.card,
        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
        dragHandle = { SheetHandle() },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 18.dp),
        ) {
            val adding = addingProviderId?.let { AiProviders.byId(it) }
            if (adding == null) {
                Text("AI providers", style = MaterialTheme.typography.headlineSmall, color = KokuaColors.current.text)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Add API keys for one or more providers. The active provider is used for chat, memory and proactive checks — you can switch anytime.",
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.5.sp),
                    color = KokuaColors.current.textSecondary,
                )
                Spacer(Modifier.height(14.dp))
                AiProviders.all.forEach { provider ->
                    val isCustomProvider = provider.id == AiProviders.CUSTOM
                    ProviderRow(
                        provider = provider,
                        connected = state.hasKeyFor(provider.id),
                        active = state.activeProvider == provider.id && state.hasKeyFor(provider.id),
                        onActivate = { container.settings.setActiveProvider(provider.id) },
                        onAddKey = {
                            addingProviderId = provider.id
                            key = ""
                            baseUrl = state.customBaseUrl
                            modelId = ""
                            visible = false
                            error = null
                        },
                        onRemove = { removeTarget = provider },
                        subtitle = if (isCustomProvider && state.customBaseUrl.isNotBlank()) "Endpoint: ${state.customBaseUrl}" else null,
                        connectedSubtitle = if (isCustomProvider) state.customBaseUrl.ifBlank { null } else null,
                    )
                    Spacer(Modifier.height(8.dp))
                }
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.Top) {
                    Icon(Icons.Rounded.Lock, contentDescription = null, tint = KokuaColors.current.textTertiary, modifier = Modifier.size(14.dp).padding(top = 1.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "Every key is encrypted on this device with Android Keystore. Local data stays private; only needed excerpts go to your active provider when Kōkua answers or checks a notification.",
                        style = MaterialTheme.typography.labelSmall,
                        color = KokuaColors.current.textTertiary,
                    )
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    TextAction("‹ Providers", onClick = {
                        addingProviderId = null
                        error = null
                        key = ""
                        baseUrl = ""
                        modelId = ""
                    })
                }
                Spacer(Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ProviderBadge(adding, size = 36.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (state.hasKeyFor(adding.id)) "Replace ${adding.name} key" else "Connect ${adding.name}",
                            style = MaterialTheme.typography.headlineSmall,
                            color = KokuaColors.current.text,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(adding.tagline, style = MaterialTheme.typography.bodySmall, color = KokuaColors.current.textSecondary)
                    }
                }
                val isCustomAdding = adding.id == AiProviders.CUSTOM
                if (isCustomAdding) {
                    Spacer(Modifier.height(14.dp))
                    Text("Base URL (OpenAI-compatible)", style = MaterialTheme.typography.labelMedium, color = KokuaColors.current.textSecondary)
                    Spacer(Modifier.height(6.dp))
                    Surface(shape = RoundedCornerShape(18.dp), color = KokuaColors.current.surface, modifier = Modifier.fillMaxWidth()) {
                        Box(Modifier.padding(horizontal = 14.dp, vertical = 14.dp)) {
                            if (baseUrl.isEmpty()) Text("https://api.example.com/v1", style = MaterialTheme.typography.bodyLarge, color = KokuaColors.current.textTertiary)
                            BasicTextField(
                                value = baseUrl,
                                onValueChange = { baseUrl = it.trim(); error = null },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(color = KokuaColors.current.text),
                                cursorBrush = SolidColor(KokuaColors.current.blue),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    if (isCustomAdding) "API key (optional if your server doesn't need one)" else "API key",
                    style = MaterialTheme.typography.labelMedium,
                    color = KokuaColors.current.textSecondary,
                )
                Spacer(Modifier.height(6.dp))
                Surface(shape = RoundedCornerShape(18.dp), color = KokuaColors.current.surface, modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.padding(start = 14.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f).padding(vertical = 12.dp)) {
                            if (key.isEmpty()) Text(adding.keyHint, style = MaterialTheme.typography.bodyLarge, color = KokuaColors.current.textTertiary)
                            BasicTextField(
                                value = key,
                                onValueChange = { key = it.trim(); error = null },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(color = KokuaColors.current.text),
                                cursorBrush = SolidColor(KokuaColors.current.blue),
                                visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        IconButton(onClick = { visible = !visible }) {
                            Icon(
                                if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = if (visible) "Hide key" else "Show key",
                                tint = KokuaColors.current.textSecondary,
                            )
                        }
                    }
                }
                if (isCustomAdding) {
                    Spacer(Modifier.height(14.dp))
                    Text("Model id (optional — only if your endpoint doesn't list models)", style = MaterialTheme.typography.labelMedium, color = KokuaColors.current.textSecondary)
                    Spacer(Modifier.height(6.dp))
                    Surface(shape = RoundedCornerShape(18.dp), color = KokuaColors.current.surface, modifier = Modifier.fillMaxWidth()) {
                        Box(Modifier.padding(horizontal = 14.dp, vertical = 14.dp)) {
                            if (modelId.isEmpty()) Text("e.g. llama-3.1-70b or gpt-4o-mini", style = MaterialTheme.typography.bodyLarge, color = KokuaColors.current.textTertiary)
                            BasicTextField(
                                value = modelId,
                                onValueChange = { modelId = it.trim(); error = null },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(color = KokuaColors.current.text),
                                cursorBrush = SolidColor(KokuaColors.current.blue),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
                if (error != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(error.orEmpty(), style = MaterialTheme.typography.bodySmall, color = KokuaColors.current.red)
                }
                Spacer(Modifier.height(14.dp))
                val canSubmit = (if (isCustomAdding) baseUrl.isNotBlank() else key.isNotBlank()) && !connecting
                PrimaryButton(
                    text = if (connecting) "Checking your key…" else "Validate & save",
                    onClick = {
                        if (canSubmit) {
                            connecting = true
                            error = null
                            scope.launch {
                                runCatching {
                                    container.connectProvider(
                                        providerId = adding.id,
                                        rawKey = key,
                                        baseUrl = if (isCustomAdding) baseUrl else null,
                                        manualModel = if (isCustomAdding) modelId else null,
                                    )
                                }
                                    .onSuccess {
                                        connecting = false
                                        addingProviderId = null
                                        key = ""
                                        baseUrl = ""
                                        modelId = ""
                                        onDismiss()
                                    }
                                    .onFailure {
                                        error = it.message ?: "Couldn't validate that key."
                                        connecting = false
                                    }
                            }
                        }
                    },
                    enabled = canSubmit,
                    loading = connecting,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (adding.consoleUrl.isNotBlank() && adding.consoleLabel.isNotBlank()) {
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.Key, contentDescription = null, tint = KokuaColors.current.textSecondary, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            adding.consoleLabel,
                            style = MaterialTheme.typography.labelLarge,
                            color = KokuaColors.current.blue,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { DeviceAccess.openUrl(context, adding.consoleUrl) }
                                .padding(4.dp),
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                CardSurface(color = KokuaColors.current.surface, border = false, corner = 18.dp, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text("Good to know", style = MaterialTheme.typography.titleSmall, color = KokuaColors.current.text)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "• Your key is stored encrypted on this device with Android Keystore — never in plain text.\n" +
                                "• Saving a key for this provider makes it the active provider.\n" +
                                "• ${adding.notice}",
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 18.sp),
                            color = KokuaColors.current.textSecondary,
                        )
                    }
                }
            }
        }
    }

    removeTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { removeTarget = null },
            containerColor = KokuaColors.current.card,
            title = { Text("Remove ${target.name} key?", style = MaterialTheme.typography.titleLarge, color = KokuaColors.current.text) },
            text = {
                Text(
                    "Kōkua will forget the ${target.name} key stored on this device. Your chats, memories and data stay.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = KokuaColors.current.textSecondary,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    container.settings.removeApiKey(target.id)
                    removeTarget = null
                }) { Text("Remove key", style = MaterialTheme.typography.labelLarge, color = KokuaColors.current.red) }
            },
            dismissButton = {
                TextButton(onClick = { removeTarget = null }) { Text("Cancel", style = MaterialTheme.typography.labelLarge, color = KokuaColors.current.textSecondary) }
            },
        )
    }
}
