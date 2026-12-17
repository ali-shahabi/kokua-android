package com.alishahabi.kokua.ui.activity

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.ShoppingCart
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alishahabi.kokua.agent.LocalTools
import com.alishahabi.kokua.data.ActivityEntity
import com.alishahabi.kokua.data.ActivityTypes
import com.alishahabi.kokua.data.AppSettings
import com.alishahabi.kokua.data.ApprovalRequest
import com.alishahabi.kokua.device.ActionExecutor
import com.alishahabi.kokua.device.ActionPlanner
import com.alishahabi.kokua.device.DeviceAccess
import com.alishahabi.kokua.BuildConfig
import com.alishahabi.kokua.di.AppContainer
import com.alishahabi.kokua.memory.MemoryEngine
import com.alishahabi.kokua.ui.components.AutoDirectionText
import com.alishahabi.kokua.ui.components.CardSurface
import com.alishahabi.kokua.ui.components.EmptyState
import com.alishahabi.kokua.ui.components.IconCircleButton
import com.alishahabi.kokua.ui.components.IconTile
import com.alishahabi.kokua.ui.components.KokuaAvatar
import com.alishahabi.kokua.ui.components.PrimaryButton
import com.alishahabi.kokua.ui.components.ProfileEditorSheet
import com.alishahabi.kokua.ui.components.StatusPill
import com.alishahabi.kokua.ui.formatDayHeader
import com.alishahabi.kokua.ui.formatTimeOrDay
import com.alishahabi.kokua.ui.onboarding.ToggleRow
import com.alishahabi.kokua.ui.theme.KokuaColors
import com.alishahabi.kokua.work.WorkScheduler
import kotlinx.coroutines.launch

private val FILTERS = listOf(
    "All" to null,
    "Messages" to ActivityTypes.MESSAGE,
    "Notifications" to ActivityTypes.NOTIFICATION,
    "Memory" to ActivityTypes.MEMORY,
    "Chats" to ActivityTypes.PROACTIVE,
)

/**
 * Status sheet modelled on Muse's activity screen: large circular avatar with rename badge,
 * name + emoji status line, an icon-only segmented switch (Activity / Access / Privacy), then
 * the Today feed with light-gray cards.
 */
@Composable
fun ActivityScreen(container: AppContainer, settings: AppSettings, onOpenSettings: () -> Unit, onBack: (() -> Unit)? = null) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    val activities by remember { container.db.activityDao().observeRecent(300) }
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val memoryCount by remember { container.db.memoryDao().observeActiveCount() }
        .collectAsStateWithLifecycle(initialValue = 0)
    val capture by container.captureStatus.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var filterIndex by rememberSaveable { mutableIntStateOf(0) }
    var syncing by remember { mutableStateOf(false) }
    var showProfile by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) container.refreshCaptureStatusAsync()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val smsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        scope.launch {
            container.syncSms()
            container.refreshCaptureStatusAsync()
        }
    }
    val notifPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        container.refreshCaptureStatusAsync()
    }

    val today = capture.smsToday + capture.notificationsToday
    val statusLine = when {
        settings.demoMode && !capture.smsPermission && !capture.notificationAccess -> "✨ Demo mode · local replies"
        capture.notificationAccess || capture.smsPermission ->
            if (today > 0) "👀 Watching · $today new today" else "🤍 Watching · quiet today"
        else -> "🔒 Not watching yet · grant access below"
    }
    val filtered = remember(activities, filterIndex) {
        val type = FILTERS[filterIndex].second
        if (type == null) activities else activities.filter { it.type == type }
    }
    val grouped = remember(filtered) { filtered.groupBy { formatDayHeader(it.timestamp) } }
    val working = today > 0 && (capture.notificationAccess || capture.smsPermission)

    Box(modifier = Modifier.fillMaxSize().background(KokuaColors.current.bg)) {
        Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(modifier = Modifier.size(108.dp)) {
                KokuaAvatar(size = 104.dp, style = settings.avatarStyle, modifier = Modifier.align(Alignment.Center))
                Surface(
                    onClick = { showProfile = true },
                    shape = CircleShape,
                    color = KokuaColors.current.card,
                    shadowElevation = 3.dp,
                    modifier = Modifier.align(Alignment.BottomEnd).size(34.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = "Edit avatar and name",
                            tint = KokuaColors.current.text,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            AutoDirectionText(
                text = settings.avatarName,
                style = MaterialTheme.typography.headlineSmall.copy(fontSize = 24.sp),
                color = KokuaColors.current.text,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = statusLine,
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp),
                color = KokuaColors.current.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 24.dp),
            )
            Spacer(Modifier.height(18.dp))
            MuseIconSegments(
                selected = tab,
                onSelect = { tab = it },
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            Spacer(Modifier.height(4.dp))
        }

        when (tab) {
            0 -> ActivityFeed(
                filtered = filtered,
                grouped = grouped,
                filterIndex = filterIndex,
                onFilter = { filterIndex = it },
                modifier = Modifier.fillMaxSize(),
            )
            1 -> AccessTab(
                container = container,
                settings = settings,
                capture = capture,
                syncing = syncing,
                onSync = {
                    if (!syncing) {
                        syncing = true
                        scope.launch {
                            runCatching { container.syncSms() }
                            container.refreshCaptureStatusAsync()
                            syncing = false
                        }
                    }
                },
                onRequestSms = {
                    smsLauncher.launch(arrayOf(Manifest.permission.READ_SMS))
                },
                onRequestPostNotifications = {
                    notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                },
            )
            2 -> RoutinesTab(
                container = container,
                settings = settings,
            )
            else -> PrivacyTab(
                container = container,
                settings = settings,
                capture = capture,
                memoryCount = memoryCount,
                onOpenSettings = onOpenSettings,
            )
        }
        }
        if (onBack != null) {
            IconCircleButton(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "Back",
                onClick = onBack,
                background = if (KokuaColors.current.dark) KokuaColors.current.surface else KokuaColors.current.card,
                modifier = Modifier.align(Alignment.TopStart).padding(start = 12.dp, top = 8.dp),
            )
        }
    }

    if (showProfile) {
        ProfileEditorSheet(
            container = container,
            settings = settings,
            onDismiss = { showProfile = false },
        )
    }
}

/** Icon-only segmented control with hairline dividers, like the status sheet in the Muse design. */
@Composable
private fun MuseIconSegments(selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val c = KokuaColors.current
    val segments = listOf(
        Triple(Icons.AutoMirrored.Rounded.FormatListBulleted, "Activity", "Activity log"),
        Triple(Icons.Rounded.VerifiedUser, "Access", "Approvals and device access"),
        Triple(Icons.Rounded.Schedule, "Routines", "Background routines"),
        Triple(Icons.Rounded.Fingerprint, "Privacy", "Privacy and local data"),
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(54.dp)
            .clip(RoundedCornerShape(50))
            .background(c.track)
            .padding(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        segments.forEachIndexed { index, (icon, label, desc) ->
            val isSelected = index == selected
            val interaction = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .then(
                        if (isSelected) Modifier
                            .shadow(2.dp, RoundedCornerShape(50), clip = false)
                            .clip(RoundedCornerShape(50))
                            .background(c.card)
                        else Modifier.clip(RoundedCornerShape(50))
                    )
                    .clickable(interactionSource = interaction, indication = null) { onSelect(index) },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = desc,
                    tint = if (isSelected) c.text else c.textSecondary,
                    modifier = Modifier.size(22.dp),
                )
            }
            if (index < segments.lastIndex && !isSelected && index + 1 != selected) {
                Box(
                    Modifier
                        .width(1.dp)
                        .height(22.dp)
                        .background(c.border)
                )
            }
        }
    }
}

@Composable
private fun ActivityFeed(
    filtered: List<ActivityEntity>,
    grouped: Map<String, List<ActivityEntity>>,
    filterIndex: Int,
    onFilter: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var dismissedId by rememberSaveable { mutableStateOf(-1L) }
    val firstId = filtered.firstOrNull()?.id
    val highlightedId = firstId?.takeIf { it != dismissedId }
    Column(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FILTERS.forEachIndexed { index, (label, _) ->
                val selected = index == filterIndex
                Surface(
                    onClick = { onFilter(index) },
                    shape = RoundedCornerShape(50),
                    color = if (selected) KokuaColors.current.text else KokuaColors.current.surface,
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (selected) KokuaColors.current.onText else KokuaColors.current.textSecondary,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
            }
        }
        if (filtered.isEmpty()) {
            EmptyState(
                icon = Icons.Rounded.AutoAwesome,
                title = "Nothing here yet",
                body = if (BuildConfig.SMS_INBOX) "As Kōkua reads your texts and notifications, remembers things, and reaches out, everything it does shows up here."
                else "As Kōkua reads your notifications, remembers things, and reaches out, everything it does shows up here.",
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 20.dp),
            ) {
                grouped.forEach { (day, items) ->
                    item(key = "header_$day") {
                        Text(
                            text = day,
                            style = MaterialTheme.typography.headlineSmall.copy(fontSize = 20.sp),
                            color = KokuaColors.current.text,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(top = 14.dp, bottom = 8.dp),
                        )
                    }
                    items(items, key = { it.id }) { activity ->
                        val isHighlighted = activity.id == highlightedId
                        ActivityRow(
                            activity = activity,
                            highlighted = isHighlighted,
                            onStop = if (isHighlighted) {
                                { dismissedId = activity.id }
                            } else null,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ActivityRow(activity: ActivityEntity, highlighted: Boolean, onStop: (() -> Unit)? = null) {
    val c = KokuaColors.current
    val rowModifier = if (highlighted) {
        Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(c.surface)
            .padding(horizontal = 14.dp, vertical = 15.dp)
    } else {
        Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 12.dp)
    }
    Row(modifier = rowModifier, verticalAlignment = Alignment.Top) {
        val tileBg = if (highlighted) (if (c.dark) c.surfaceStrong else c.card) else c.surface
        when (activity.type) {
            ActivityTypes.NOTIFICATION -> AppIcon(activity.ref, fallbackBg = tileBg)
            ActivityTypes.MESSAGE -> MuseIconTile(Icons.Rounded.Sms, background = tileBg)
            ActivityTypes.MEMORY -> MuseIconTile(Icons.Rounded.AutoAwesome, background = tileBg)
            ActivityTypes.PROACTIVE -> MuseIconTile(Icons.Rounded.AutoAwesome, background = tileBg)
            else -> MuseIconTile(Icons.Rounded.ChatBubbleOutline, background = tileBg)
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            AutoDirectionText(
                text = activity.title,
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp),
                color = c.text,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (activity.detail.isNotBlank()) {
                Spacer(Modifier.height(3.dp))
                AutoDirectionText(
                    text = activity.detail,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 21.sp),
                    color = c.textSecondary,
                    maxLines = if (highlighted) 4 else 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(5.dp))
            Text(
                text = formatTimeOrDay(activity.timestamp),
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                color = c.textSecondary,
            )
        }
        if (onStop != null) {
            Spacer(Modifier.width(8.dp))
            // Muse-style active-task stop control: white circle with a black square.
            Box(
                modifier = Modifier
                    .align(Alignment.CenterVertically)
                    .size(40.dp)
                    .shadow(2.dp, CircleShape)
                    .clip(CircleShape)
                    .background(c.card)
                    .clickable(onClick = onStop)
                    .semantics { contentDescription = "Dismiss active item" },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .size(11.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(c.text)
                )
            }
        }
    }
}

@Composable
private fun MuseIconTile(icon: ImageVector, background: androidx.compose.ui.graphics.Color) {
    Box(
        modifier = Modifier
            .size(46.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(background),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = KokuaColors.current.textSecondary,
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
private fun AppIcon(packageName: String, fallbackBg: androidx.compose.ui.graphics.Color) {
    val context = LocalContext.current
    val bitmap: ImageBitmap? = remember(packageName) {
        if (packageName.isBlank()) null else runCatching {
            context.packageManager.getApplicationIcon(packageName).toBitmap(112, 112).asImageBitmap()
        }.getOrNull()
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)),
        )
    } else {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(fallbackBg),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.NotificationsNone,
                contentDescription = null,
                tint = KokuaColors.current.textSecondary,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun AccessTab(
    container: AppContainer,
    settings: AppSettings,
    capture: com.alishahabi.kokua.device.CaptureStatus,
    syncing: Boolean,
    onSync: () -> Unit,
    onRequestSms: () -> Unit,
    onRequestPostNotifications: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pendingApprovals = settings.approvals.filter { it.status == "pending" }.sortedByDescending { it.createdAt }
    fun resolveApproval(request: ApprovalRequest, approved: Boolean) {
        val now = System.currentTimeMillis()
        scope.launch {
            // Approved requests run through ActionExecutor: open checkout link, compose SMS/email,
            // or open Maps. Denied requests only record the decision.
            val executionNote = if (approved) ActionExecutor.execute(context, request) else ""
            container.settings.resolveApproval(
                request.id,
                approved,
                executedAt = now,
                executionNote = executionNote,
            )
            runCatching {
                container.db.activityDao().insert(
                    ActivityEntity(
                        type = ActivityTypes.SYSTEM,
                        title = if (approved) "Approved: ${request.title}" else "Denied: ${request.title}",
                        detail = listOf(executionNote, request.merchant, request.amount, request.description)
                            .filter { it.isNotBlank() }.joinToString(" · ").take(200),
                        ref = request.id,
                        timestamp = now,
                    )
                )
            }
        }
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Spacer(Modifier.height(4.dp))
        if (pendingApprovals.isNotEmpty()) {
            Text(
                text = "Approvals",
                style = MaterialTheme.typography.headlineSmall.copy(fontSize = 21.sp),
                color = KokuaColors.current.text,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
            )
            pendingApprovals.forEach { request ->
                ApprovalCard(
                    request = request,
                    onAllow = { resolveApproval(request, true) },
                    onDeny = { resolveApproval(request, false) },
                )
            }
            Text(
                text = "Device access",
                style = MaterialTheme.typography.headlineSmall.copy(fontSize = 21.sp),
                color = KokuaColors.current.text,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
            )
        }
        AccessBlock(
            icon = Icons.Rounded.NotificationsNone,
            title = "Notifications",
            granted = capture.notificationAccess,
            statusLabel = when {
                !capture.notificationAccess -> "Off"
                capture.listenerConnected -> "On · connected"
                else -> "On · waiting for system"
            },
            body = "Kōkua reads notifications from other apps, filters out promos and one-time codes on-device, and batches the rest for a quick relevance check. ${capture.notificationsIndexed} captured (${capture.notificationsToday} today).",
            actionLabel = if (capture.notificationAccess) "Open notification access" else "Enable notifications access",
            primary = !capture.notificationAccess,
            onAction = { DeviceAccess.openNotificationAccessSettings(context) },
        )
        AccessBlock(
            icon = Icons.Rounded.NotificationsActive,
            title = "Kōkua notifications",
            granted = capture.canPostNotifications,
            statusLabel = when {
                capture.canPostNotifications -> "On"
                DeviceAccess.needsPostNotificationPermission(context) -> "Off · not allowed"
                else -> "Off · blocked"
            },
            body = "Lets Kōkua post a native Android notification when a proactive message matters, even while you are in another app. Tapping the notification opens the chat.",
            actionLabel = if (capture.canPostNotifications) "Open system notification settings" else "Allow Kōkua notifications",
            primary = !capture.canPostNotifications,
            onAction = {
                if (DeviceAccess.needsPostNotificationPermission(context)) {
                    onRequestPostNotifications()
                } else {
                    DeviceAccess.openAppNotificationSettings(context)
                }
            },
        )
        if (BuildConfig.SMS_INBOX) {
            AccessBlock(
                icon = Icons.Rounded.Sms,
                title = "Messages",
                granted = capture.smsPermission,
                statusLabel = if (capture.smsPermission) "On" else "Off",
                body = "Your SMS inbox and sent messages are indexed locally so Kōkua can search and summarize them. ${capture.smsIndexed} texts indexed (${capture.smsToday} today).",
                actionLabel = when {
                    !capture.smsPermission -> "Allow messages access"
                    syncing -> "Syncing…"
                    else -> "Sync messages now"
                },
                primary = !capture.smsPermission,
                onAction = {
                    if (!capture.smsPermission) onRequestSms() else onSync()
                },
            )
        }

        val recentDecisions = settings.approvals
            .filter { it.status != "pending" }
            .sortedByDescending { it.executedAt }
            .take(5)
        if (recentDecisions.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Recent decisions",
                    style = MaterialTheme.typography.headlineSmall.copy(fontSize = 20.sp),
                    color = KokuaColors.current.text,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                Surface(
                    onClick = { container.settings.clearResolvedApprovals() },
                    shape = RoundedCornerShape(50),
                    color = KokuaColors.current.surface,
                ) {
                    Text(
                        text = "Clear",
                        style = MaterialTheme.typography.labelMedium,
                        color = KokuaColors.current.blue,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    )
                }
            }
            recentDecisions.forEach { req -> DecisionRow(req) }
        }
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun DecisionRow(request: ApprovalRequest) {
    val c = KokuaColors.current
    val approved = request.status == "approved"
    val tint = if (approved) c.green else c.red
    val soft = if (approved) c.greenSoft else c.redSoft
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(c.surface)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier.size(34.dp).clip(CircleShape).background(soft),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (approved) Icons.Rounded.Check else Icons.Rounded.Close,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(18.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = request.title.ifBlank { "Approval request" },
                style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.5.sp),
                color = c.text,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = buildString {
                    append(if (approved) "Approved" else "Denied")
                    listOf(request.executionNote, request.merchant, request.amount)
                        .firstOrNull { it.isNotBlank() }?.let { append(" · ").append(it) }
                },
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 18.sp),
                color = c.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun RoutinesTab(
    container: AppContainer,
    settings: AppSettings,
) {
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Routines",
            style = MaterialTheme.typography.headlineSmall.copy(fontSize = 21.sp),
            color = KokuaColors.current.text,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 4.dp, start = 2.dp),
        )
        CardSurface(color = KokuaColors.current.surface, border = false, corner = 24.dp, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                ToggleRow(
                    title = "Reach out proactively",
                    body = if (BuildConfig.SMS_INBOX) "After new notifications or texts arrive, Kōkua decides in one quick check whether something deserves a message. At most 2 per hour; nothing older than 15 minutes is delivered."
                    else "After new notifications arrive, Kōkua decides in one quick check whether something deserves a message. At most 2 per hour; nothing older than 15 minutes is delivered.",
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
                        else -> "No proactive check has run yet. Make sure Notification access is on."
                    },
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 18.sp),
                    color = if (settings.lastProactiveError.isNotBlank()) KokuaColors.current.red else KokuaColors.current.textSecondary,
                )
                Spacer(Modifier.height(14.dp))
                Box(Modifier.fillMaxWidth().height(1.dp).background(KokuaColors.current.divider))
                Spacer(Modifier.height(14.dp))
                ToggleRow(
                    title = "Learn automatically",
                    body = if (BuildConfig.SMS_INBOX) "Kōkua quietly turns new texts and notifications into lasting memories every 15 minutes. No new data means no model call."
                    else "Kōkua quietly turns new notifications into lasting memories every 15 minutes. No new data means no model call.",
                    checked = settings.autoMemory,
                    onCheckedChange = { container.settings.setAutoMemory(it) },
                )
                Spacer(Modifier.height(10.dp))
                val scan = settings.lastMemoryScan
                Text(
                    text = when {
                        settings.lastMemoryError.isNotBlank() -> "Last scan failed: ${settings.lastMemoryError}"
                        scan > 0 -> "Last scan: ${MemoryEngine.formatDateTime(scan)}"
                        else -> "No background memory scan has run yet."
                    },
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 18.sp),
                    color = if (settings.lastMemoryError.isNotBlank()) KokuaColors.current.red else KokuaColors.current.textSecondary,
                )
            }
        }

        // Scheduled messages (automations): one-off or daily messages Kōkua sends at a chosen time.
        CardSurface(color = KokuaColors.current.surface, border = false, corner = 24.dp, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.NotificationsActive, contentDescription = null, tint = KokuaColors.current.blue, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Scheduled messages", style = MaterialTheme.typography.titleMedium, color = KokuaColors.current.text, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(6.dp))
                val scheduled = settings.automations.filter { it.status == "pending" }.sortedBy { it.triggerAt }
                if (scheduled.isEmpty()) {
                    Text(
                        "Nothing scheduled yet. Ask Kōkua in chat — for example “Send me hi at 8 PM” or “Remind me in 10 minutes to stretch”. It will arrive in the chat and as a notification, even when the app is closed.",
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 18.sp),
                        color = KokuaColors.current.textSecondary,
                    )
                } else {
                    scheduled.forEach { item ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    item.message,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = KokuaColors.current.text,
                                    maxLines = 2,
                                )
                                Text(
                                    LocalTools.formatDateTime(item.triggerAt) + if (item.repeat == "daily") " · daily" else "",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = KokuaColors.current.textSecondary,
                                )
                            }
                            IconCircleButton(
                                icon = Icons.Rounded.Close,
                                contentDescription = "Cancel ${item.message}",
                                onClick = {
                                    container.settings.deleteAutomation(item.id)
                                    WorkScheduler.syncAutomations(context, container.settings.state.value.automations)
                                },
                                background = KokuaColors.current.surface,
                                size = 34.dp,
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Delivered in chat and as a notification. Ask Kōkua to schedule or cancel one.",
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp, lineHeight = 17.sp),
                        color = KokuaColors.current.textSecondary,
                    )
                }
            }
        }

        PrimaryButton(
            text = "Run a scan now",
            onClick = {
                WorkScheduler.enqueueMemoryScan(context, delaySeconds = 1)
                container.scheduleProactiveSoon(delayMs = 1_000)
                WorkScheduler.enqueueProactiveCheck(context, delaySeconds = 2)
            },
            height = 52.dp,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            text = if (BuildConfig.SMS_INBOX) "Routines run quietly in the background and skip idle periods — no new notifications or texts means no model call."
            else "Routines run quietly in the background and skip idle periods — no new notifications means no model call.",
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 18.sp),
            color = KokuaColors.current.textSecondary,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
        )
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun PrivacyTab(
    container: AppContainer,
    settings: AppSettings,
    capture: com.alishahabi.kokua.device.CaptureStatus,
    memoryCount: Int,
    onOpenSettings: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Spacer(Modifier.height(4.dp))
        CardSurface(color = KokuaColors.current.surface, border = false, corner = 24.dp, modifier = Modifier.fillMaxWidth()) {
            Row(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
                if (BuildConfig.SMS_INBOX) {
                    PrivateStat(Modifier.weight(1f), capture.smsIndexed.toString(), "Texts", "${capture.smsToday} today")
                }
                PrivateStat(Modifier.weight(1f), capture.notificationsIndexed.toString(), "Alerts", "${capture.notificationsToday} today")
                PrivateStat(Modifier.weight(1f), memoryCount.toString(), "Memories", "long-term")
            }
        }
        CardSurface(color = KokuaColors.current.surface, border = false, corner = 24.dp, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Lock, contentDescription = null, tint = KokuaColors.current.blue, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Private by design", style = MaterialTheme.typography.titleMedium, color = KokuaColors.current.text, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = if (BuildConfig.SMS_INBOX) "Texts, notifications, memories and chats live in a local database on this phone. Your API keys are encrypted with Android Keystore. Data leaves the device only when Kōkua sends the needed excerpts to your active AI provider to answer, remember, or check a notification — or when you ask it to search or open a web page."
                    else "Notifications, memories and chats live in a local database on this phone. Your API keys are encrypted with Android Keystore. Data leaves the device only when Kōkua sends the needed excerpts to your active AI provider to answer, remember, or check a notification — or when you ask it to search or open a web page.",
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.5.sp, lineHeight = 19.sp),
                    color = KokuaColors.current.textSecondary,
                )
            }
        }
        Surface(
            onClick = onOpenSettings,
            shape = RoundedCornerShape(50),
            color = KokuaColors.current.blue,
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text("Open Settings", style = MaterialTheme.typography.titleMedium, color = KokuaColors.current.onBlue, fontWeight = FontWeight.Bold)
            }
        }
        Text(
            text = if (BuildConfig.SMS_INBOX) "You can clear chat history, captured texts and notifications, memories or everything in Settings → Data."
            else "You can clear chat history, captured notifications, memories or everything in Settings → Data.",
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 18.sp),
            color = KokuaColors.current.textSecondary,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
        )
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun ApprovalCard(
    request: ApprovalRequest,
    onAllow: () -> Unit,
    onDeny: () -> Unit,
) {
    val c = KokuaColors.current
    val context = LocalContext.current
    val action = request.action.trim().lowercase()
    val isCheckout = action.isBlank() || action == "open_url"
    val heading = if (isCheckout) {
        buildString {
            append(request.title.ifBlank { "Checkout" })
            if (request.merchant.isNotBlank()) append(" · Kōkua wants to place an order at ${request.merchant}")
        }
    } else {
        when (action) {
            "sms" -> "Text message · Kōkua wants to text ${request.target}"
            "email" -> "Email · Kōkua wants to email ${request.target}"
            "maps" -> "Directions · Kōkua wants to open Maps for ${request.target.ifBlank { request.merchant }}"
            else -> request.title
        }
    }
    val productEmoji = remember(request.details, request.title, request.description, action) {
        when (action) {
            "sms" -> "💬"
            "email" -> "✉️"
            "maps" -> "🗺️"
            else -> {
                val t = (request.details + " " + request.title + " " + request.description).lowercase()
                when {
                    "stroller" in t || "cart" in t -> "🛒"
                    "lamp" in t || "light" in t -> "💡"
                    "flight" in t || "trip" in t || "hotel" in t || "booking" in t -> "✈️"
                    "book" in t -> "📚"
                    "coffee" in t || "tea" in t -> "☕"
                    "gift" in t || "flower" in t -> "🎁"
                    else -> "🛍️"
                }
            }
        }
    }
    val reviewUrl = remember(request.merchant, request.url) { ActionPlanner.resolveUrl(request) }
    val merchantInitial = request.merchant.trim().firstOrNull()?.uppercaseChar()?.toString()
        ?: request.target.trim().firstOrNull()?.uppercaseChar()?.toString()
        ?: "K"
    val coverPalette = when (productEmoji) {
        "🛒" -> listOf(Color(0xFFE3ECF7), Color(0xFFCFDFF1))
        "💡" -> listOf(Color(0xFFFFF0D6), Color(0xFFFFDDA8))
        "✈️" -> listOf(Color(0xFFDCEEFF), Color(0xFFC2DDF9))
        "🛍️" -> listOf(Color(0xFFF1E7FF), Color(0xFFE0D0FA))
        else -> listOf(Color(0xFFE9F3FF), Color(0xFFD8E9FF))
    }
    val headerIcon = when (action) {
        "sms" -> Icons.Rounded.Sms
        "email" -> Icons.Rounded.Email
        "maps" -> Icons.Rounded.Place
        else -> Icons.Rounded.ShoppingCart
    }
    CardSurface(color = c.card, border = true, corner = 24.dp, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Icon(
                    imageVector = headerIcon,
                    contentDescription = null,
                    tint = c.text,
                    modifier = Modifier.size(24.dp).padding(top = 1.dp),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = heading,
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, lineHeight = 25.sp),
                    color = c.text,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = request.description.ifBlank { "Verify the details and terms before approving." },
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 22.sp),
                color = c.textSecondary,
            )
            Spacer(Modifier.height(14.dp))

            if (isCheckout) {
                // Merchant preview card (Muse checkout reference): mini storefront + product row + Review order pill.
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(c.surface),
                ) {
                    Column(modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 46.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier.size(22.dp).clip(CircleShape).background(Color(0xFF2E7D6B)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(merchantInitial, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = request.merchant.ifBlank { "Merchant" },
                                style = MaterialTheme.typography.labelMedium,
                                color = c.text,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text("Cart (1)", style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(82.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(Brush.linearGradient(coverPalette)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(productEmoji, fontSize = 36.sp)
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                if (request.amount.isNotBlank()) {
                                    Text(
                                        text = request.amount,
                                        style = MaterialTheme.typography.titleLarge.copy(fontSize = 21.sp),
                                        color = c.text,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Spacer(Modifier.height(2.dp))
                                }
                                Text(
                                    text = request.details.ifBlank { "Review the order details and terms before approving." },
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 18.sp),
                                    color = c.textSecondary,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    if (reviewUrl != null) {
                        Surface(
                            onClick = { DeviceAccess.openUrl(context, reviewUrl) },
                            shape = RoundedCornerShape(50),
                            color = c.card,
                            shadowElevation = 3.dp,
                            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 10.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 5.dp, end = 12.dp, top = 5.dp, bottom = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier.size(24.dp).clip(CircleShape).background(Color(0xFF34A853)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(merchantInitial, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                                Spacer(Modifier.width(8.dp))
                                Text("Review order", style = MaterialTheme.typography.labelMedium, color = c.text, fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.width(4.dp))
                                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, tint = c.textSecondary, modifier = Modifier.size(15.dp))
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                // Payment method row
                Surface(shape = RoundedCornerShape(20.dp), color = c.surface, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .width(44.dp)
                                .height(28.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(c.card),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("VISA", style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = Color(0xFF1A1F71), fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "Credit Card •••• 1234",
                                style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.5.sp),
                                color = c.text,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(Modifier.height(2.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier.size(15.dp).clip(CircleShape).background(Color(0xFF1DB954)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text("L", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                }
                                Spacer(Modifier.width(6.dp))
                                Text("Pay with Link", style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp), color = c.textSecondary)
                            }
                        }
                        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = c.textTertiary, modifier = Modifier.size(20.dp))
                    }
                }
                if (request.amount.isNotBlank()) {
                    Spacer(Modifier.height(14.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Estimated total", style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp), color = c.text, modifier = Modifier.weight(1f))
                        Text(request.amount, style = MaterialTheme.typography.titleLarge.copy(fontSize = 22.sp), color = c.text, fontWeight = FontWeight.Bold)
                    }
                }
            } else {
                // Generic approved-action preview: SMS / email / Maps.
                Surface(shape = RoundedCornerShape(20.dp), color = c.surface, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(Brush.linearGradient(coverPalette)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(productEmoji, fontSize = 26.sp)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = request.target.ifBlank { request.merchant.ifBlank { "No target" } },
                                style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.5.sp),
                                color = c.text,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val preview = request.body.ifBlank { request.details }.ifBlank { request.description }
                            if (preview.isNotBlank()) {
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = preview,
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 18.sp),
                                    color = c.textSecondary,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    onClick = onDeny,
                    shape = RoundedCornerShape(50),
                    color = c.surface,
                    modifier = Modifier.weight(1f).height(52.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("Deny", style = MaterialTheme.typography.titleMedium, color = c.text, fontWeight = FontWeight.Bold)
                    }
                }
                Surface(
                    onClick = onAllow,
                    shape = RoundedCornerShape(50),
                    color = c.blue,
                    modifier = Modifier.weight(1f).height(52.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("Allow", style = MaterialTheme.typography.titleMedium, color = c.onBlue, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun PrivateStat(modifier: Modifier = Modifier, value: String, label: String, sub: String) {
    Column(modifier = modifier.padding(horizontal = 6.dp)) {
        Text(value, style = MaterialTheme.typography.headlineSmall, color = KokuaColors.current.text, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.labelMedium, color = KokuaColors.current.text, fontWeight = FontWeight.SemiBold)
        Text(sub, style = MaterialTheme.typography.labelSmall, color = KokuaColors.current.textSecondary, maxLines = 1)
    }
}

@Composable
private fun AccessBlock(
    icon: ImageVector,
    title: String,
    granted: Boolean,
    statusLabel: String,
    body: String,
    actionLabel: String,
    primary: Boolean,
    onAction: () -> Unit,
) {
    CardSurface(color = KokuaColors.current.surface, border = false, corner = 24.dp, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconTile(icon = icon, tint = if (granted) KokuaColors.current.blue else KokuaColors.current.textSecondary, background = KokuaColors.current.card)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, color = KokuaColors.current.text, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(3.dp))
                    StatusPill(statusLabel, granted)
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(body, style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.5.sp, lineHeight = 19.sp), color = KokuaColors.current.textSecondary)
            Spacer(Modifier.height(12.dp))
            Surface(
                onClick = onAction,
                shape = RoundedCornerShape(50),
                color = if (primary) KokuaColors.current.blue else KokuaColors.current.card,
                modifier = Modifier.height(44.dp).fillMaxWidth(),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = actionLabel,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (primary) KokuaColors.current.onBlue else KokuaColors.current.text,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}
