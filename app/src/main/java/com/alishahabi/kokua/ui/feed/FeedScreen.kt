package com.alishahabi.kokua.ui.feed

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alishahabi.kokua.agent.feedNeedsRefresh
import com.alishahabi.kokua.data.AppSettings
import com.alishahabi.kokua.data.FeedItem
import com.alishahabi.kokua.device.DeviceAccess
import com.alishahabi.kokua.di.AppContainer
import com.alishahabi.kokua.ui.components.AutoDirectionText
import com.alishahabi.kokua.ui.components.EmptyState
import com.alishahabi.kokua.ui.components.MuseCircleButton
import com.alishahabi.kokua.ui.components.MuseTopBar
import com.alishahabi.kokua.ui.components.TelegramChromeLayout
import com.alishahabi.kokua.ui.components.SheetHandle
import com.alishahabi.kokua.ui.formatTimeOrDay
import com.alishahabi.kokua.ui.theme.KokuaColors
import kotlinx.coroutines.launch
import java.net.URI

/**
 * Muse-style Feed tab: a personalized digest generated from the user's feed instructions +
 * long-term memory. Instructions are editable in a bottom sheet; each post can be liked,
 * discussed in chat, or inspected for its source.
 */
@Composable
fun FeedScreen(
    container: AppContainer,
    settings: AppSettings,
    onMenu: () -> Unit,
    onDiscuss: (FeedItem) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val c = KokuaColors.current
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var showInstructions by remember { mutableStateOf(false) }
    var infoItem by remember { mutableStateOf<FeedItem?>(null) }
    val feed = settings.feedItems

    fun refresh() {
        if (loading) return
        loading = true
        error = null
        scope.launch {
            runCatching { container.feedEngine.generate() }
                .onSuccess { items -> container.settings.setFeedItems(items.sortedByDescending { it.createdAt }) }
                .onFailure { error = it.message ?: "Couldn't build your feed." }
            loading = false
        }
    }

    LaunchedEffect(Unit) {
        val state = container.settings.state.value
        // Build the feed on first open and quietly refresh it once it is more than six hours old.
        if ((state.demoMode || state.hasApiKey) && feedNeedsRefresh(state.feedItems, System.currentTimeMillis())) refresh()
    }

    TelegramChromeLayout(
        modifier = Modifier.fillMaxSize(),
        header = {
            MuseTopBar(
                name = settings.avatarName,
                avatarStyle = settings.avatarStyle,
                avatarBackground = settings.avatarBackground,
                onMenu = onMenu,
                right = {
                    MuseCircleButton(
                        icon = Icons.Rounded.Tune,
                        contentDescription = "Feed instructions",
                        onClick = { showInstructions = true },
                        size = 52.dp,
                    )
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = padding.calculateTopPadding() + 4.dp,
                bottom = padding.calculateBottomPadding() + 24.dp,
            ),
        ) {
            item(key = "title") {
                Text(
                    text = "Feed",
                    style = MaterialTheme.typography.headlineLarge.copy(fontSize = 30.sp, lineHeight = 38.sp),
                    color = c.text,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 8.dp),
                )
                Surface(
                    onClick = { showInstructions = true },
                    shape = RoundedCornerShape(50),
                    color = c.surface,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                ) {
                    Text(
                        text = settings.feedInstructions,
                        style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp),
                        color = c.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                    )
                }
                Spacer(Modifier.height(8.dp))
            }
            if (loading && feed.isEmpty()) {
                item(key = "loading") {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        CircularProgressIndicator(strokeWidth = 2.5.dp, color = c.blue, modifier = Modifier.size(28.dp))
                        Spacer(Modifier.height(12.dp))
                        Text("Building your feed…", style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
                    }
                }
            }
            if (error != null) {
                item(key = "error") {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = c.surface,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                    ) {
                        Column(Modifier.padding(14.dp)) {
                            Text("Feed couldn't refresh", style = MaterialTheme.typography.titleSmall, color = c.text, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(4.dp))
                            AutoDirectionText(error.orEmpty(), style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                            Spacer(Modifier.height(4.dp))
                            TextButton(onClick = { refresh() }, enabled = !loading) {
                                Text("Try again", style = MaterialTheme.typography.labelLarge, color = c.blue)
                            }
                        }
                    }
                }
            }
            if (!loading && feed.isEmpty() && error == null) {
                item(key = "empty") {
                    EmptyState(
                        icon = Icons.Rounded.Tune,
                        title = "Your feed is empty",
                        body = "Tap the pill above to adjust your feed instructions, then refresh to build a personal digest.",
                    )
                }
            }
            items(feed, key = { it.id }) { item ->
                FeedCard(
                    item = item,
                    onLike = { container.settings.toggleFeedLike(item.id) },
                    onDiscuss = { onDiscuss(item) },
                    onInfo = { infoItem = item },
                )
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .height(1.dp)
                        .background(c.divider)
                )
            }
            if (feed.isNotEmpty()) {
                item(key = "footer") {
                    TextButton(
                        onClick = { refresh() },
                        enabled = !loading,
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    ) {
                        if (loading) {
                            CircularProgressIndicator(strokeWidth = 2.dp, color = c.blue, modifier = Modifier.size(15.dp))
                        } else {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, tint = c.blue, modifier = Modifier.size(17.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (loading) "Refreshing…" else "Refresh feed",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (loading) c.textSecondary else c.blue,
                        )
                    }
                }
            }
        }
    }

    if (showInstructions) {
        FeedInstructionsSheet(
            settings = settings,
            loading = loading,
            onDismiss = { showInstructions = false },
            onSave = { text ->
                container.settings.setFeedInstructions(text)
                showInstructions = false
                refresh()
            },
            onRefresh = { refresh() },
        )
    }

    infoItem?.let { item ->
        AlertDialog(
            onDismissRequest = { infoItem = null },
            containerColor = c.card,
            title = { Text("Why this post?", style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp), color = c.text) },
            text = {
                Text(
                    "Generated for you from your Feed instructions and long-term memory" +
                        (if (settings.demoMode) " (demo sample — connect an API key for live posts)." else " using ${settings.modelName.ifBlank { settings.provider.name }}.") +
                        "\n\nPosted ${formatTimeOrDay(item.createdAt)}.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = c.textSecondary,
                )
            },
            confirmButton = {
                TextButton(onClick = { infoItem = null }) {
                    Text("Got it", style = MaterialTheme.typography.labelLarge, color = c.blue)
                }
            },
        )
    }
}

@Composable
private fun FeedCard(
    item: FeedItem,
    onLike: () -> Unit,
    onDiscuss: () -> Unit,
    onInfo: () -> Unit,
) {
    val c = KokuaColors.current
    val context = LocalContext.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 15.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(text = item.emoji, fontSize = 26.sp, modifier = Modifier.width(44.dp).padding(top = 1.dp))
        Spacer(Modifier.width(6.dp))
        Column(Modifier.weight(1f)) {
            AutoDirectionText(
                text = item.title,
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.5.sp, lineHeight = 23.sp),
                color = c.text,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(4.dp))
            AutoDirectionText(
                text = item.body,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.5.sp, lineHeight = 23.sp),
                color = c.text,
            )
            if (item.linkUrl.isNotBlank()) {
                val host = runCatching { URI(item.linkUrl).host?.removePrefix("www.") }.getOrNull().orEmpty()
                Spacer(Modifier.height(10.dp))
                Surface(
                    onClick = { DeviceAccess.openUrl(context, item.linkUrl) },
                    shape = RoundedCornerShape(18.dp),
                    color = c.surface,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = item.linkLabel.ifBlank { "Open link" },
                                style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.5.sp),
                                color = c.blue,
                                textDecoration = TextDecoration.Underline,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (host.isNotBlank()) {
                                Spacer(Modifier.height(2.dp))
                                Text(host, style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp), color = c.textSecondary, maxLines = 1)
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = c.textSecondary, modifier = Modifier.size(20.dp))
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onLike).padding(end = 8.dp, top = 4.dp, bottom = 4.dp),
                ) {
                    Icon(
                        imageVector = if (item.liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = if (item.liked) "Unlike" else "Like",
                        tint = if (item.liked) c.red else c.text,
                        modifier = Modifier.size(21.dp),
                    )
                    if (item.liked) {
                        Spacer(Modifier.width(4.dp))
                        Text("1", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
                    }
                }
                Spacer(Modifier.width(18.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onDiscuss).padding(vertical = 4.dp),
                ) {
                    Icon(Icons.Rounded.ChatBubbleOutline, contentDescription = null, tint = c.text, modifier = Modifier.size(19.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Discuss", style = MaterialTheme.typography.labelMedium.copy(fontSize = 14.sp), color = c.text)
                }
                Spacer(Modifier.weight(1f))
                Text(
                    text = relativeFeedTime(item.createdAt),
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                    color = c.textSecondary,
                )
                Spacer(Modifier.width(10.dp))
                Icon(
                    imageVector = Icons.Rounded.Info,
                    contentDescription = "About this post",
                    tint = c.textSecondary,
                    modifier = Modifier.size(18.dp).clip(RoundedCornerShape(50)).clickable(onClick = onInfo),
                )
            }
        }
    }
}

internal fun relativeFeedTime(createdAt: Long, now: Long = System.currentTimeMillis()): String {
    if (createdAt <= 0L) return ""
    val diff = (now - createdAt).coerceAtLeast(0L)
    val minutes = diff / 60_000L
    return when {
        minutes < 1 -> "now"
        minutes < 60 -> "$minutes min"
        minutes < 24 * 60 -> "${minutes / 60} hr"
        else -> formatTimeOrDay(createdAt)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FeedInstructionsSheet(
    settings: AppSettings,
    loading: Boolean,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
    onRefresh: () -> Unit,
) {
    val c = KokuaColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var text by remember(settings.feedInstructions) { mutableStateOf(settings.feedInstructions) }
    val changed = text.trim() != settings.feedInstructions.trim() && text.trim().isNotBlank()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = c.card,
        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 18.dp),
        ) {
            Text(
                text = "Feed instructions",
                style = MaterialTheme.typography.headlineSmall.copy(fontSize = 23.sp),
                color = c.text,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Your feed is powered by the instructions below. Any edits you make to this prompt will apply to future posts on the feed.",
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.5.sp, lineHeight = 19.sp),
                color = c.textSecondary,
            )
            Spacer(Modifier.height(14.dp))
            Surface(shape = RoundedCornerShape(22.dp), color = c.surface, modifier = Modifier.fillMaxWidth()) {
                Box(modifier = Modifier.padding(16.dp).heightIn(min = 170.dp)) {
                    BasicTextField(
                        value = text,
                        onValueChange = { if (it.length <= 1200) text = it },
                        textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 24.sp, color = c.text),
                        cursorBrush = SolidColor(c.blue),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Surface(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(50),
                    color = c.surface,
                    modifier = Modifier.weight(1f).height(50.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("Cancel", style = MaterialTheme.typography.labelLarge.copy(fontSize = 16.sp), color = c.text)
                    }
                }
                Surface(
                    onClick = { if (changed) onSave(text) },
                    enabled = changed,
                    shape = RoundedCornerShape(50),
                    color = if (changed) c.blue else c.surfaceStrong,
                    modifier = Modifier.weight(1f).height(50.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            "Save",
                            style = MaterialTheme.typography.labelLarge.copy(fontSize = 16.sp),
                            color = if (changed) c.onBlue else c.textTertiary,
                        )
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            TextButton(onClick = onRefresh, enabled = !loading, modifier = Modifier.fillMaxWidth()) {
                if (loading) {
                    CircularProgressIndicator(strokeWidth = 2.dp, color = c.blue, modifier = Modifier.size(15.dp))
                } else {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, tint = c.blue, modifier = Modifier.size(17.dp))
                }
                Spacer(Modifier.width(6.dp))
                Text(
                    if (loading) "Building your feed…" else "Refresh feed now",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (loading) c.textSecondary else c.blue,
                )
            }
        }
    }
}
