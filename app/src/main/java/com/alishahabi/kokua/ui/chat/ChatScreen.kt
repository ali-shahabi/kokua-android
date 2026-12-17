package com.alishahabi.kokua.ui.chat

import com.alishahabi.kokua.ui.theme.KokuaColors
import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alishahabi.kokua.BuildConfig
import com.alishahabi.kokua.agent.ToolTrace
import com.alishahabi.kokua.data.AppSettings
import com.alishahabi.kokua.data.ChatTheme
import com.alishahabi.kokua.data.ChatThemes
import com.alishahabi.kokua.data.ChatMessageEntity
import com.alishahabi.kokua.data.VoiceLanguages
import com.alishahabi.kokua.di.AppContainer
import com.alishahabi.kokua.ui.components.CardSurface
import com.alishahabi.kokua.ui.components.MuseCircleButton
import com.alishahabi.kokua.ui.components.MuseTopBar
import com.alishahabi.kokua.ui.components.TelegramChromeLayout
import com.alishahabi.kokua.ui.components.KokuaAvatar
import com.alishahabi.kokua.ui.components.AutoDirectionText
import com.alishahabi.kokua.ui.components.KokuaMarkdown
import com.alishahabi.kokua.ui.components.PrimaryButton
import com.alishahabi.kokua.ui.components.SheetHandle
import com.alishahabi.kokua.ui.formatTimeOrDay
import com.alishahabi.kokua.ui.isRtlText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ChatScreen(
    container: AppContainer,
    settings: AppSettings,
    viewModel: ChatViewModel,
    onOpenActivity: () -> Unit,
    onMenu: () -> Unit,
) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    var input by rememberSaveable { mutableStateOf("") }
    val unseen by container.unseenProactive.collectAsStateWithLifecycle()
    var pendingAttachment by rememberSaveable { mutableStateOf<String?>(null) }
    var importingPhoto by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            importingPhoto = true
            scope.launch {
                runCatching { container.attachments.importImage(uri) }
                    .onSuccess { pendingAttachment = it }
                    .onFailure { Toast.makeText(context, "Couldn't attach that photo.", Toast.LENGTH_SHORT).show() }
                importingPhoto = false
            }
        }
    }

    val speechLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull().orEmpty().trim()
            if (spoken.isNotEmpty()) {
                input = (input.trimEnd() + " " + spoken).trim()
            }
        }
    }

    val name = settings.avatarName
    // Telegram-style header status: idle shows "Online"; while the agent works the live activity
    // ("Thinking…", "Searching the web…", "Reading messages…") replaces it under the name.
    val agentStatus = if (ui.isGenerating) ui.statusText.ifBlank { "Thinking…" } else "Online"
    val chatTheme = ChatThemes.byId(settings.chatTheme)
    val errorCardVisible = ui.error != null
    val itemCount = ui.messages.size + (if (ui.isGenerating) 1 else 0) + (if (errorCardVisible) 1 else 0)

    LaunchedEffect(itemCount, ui.streamingText.length) {
        if (itemCount > 0) {
            runCatching { listState.animateScrollToItem(itemCount - 1) }
        }
    }

    fun send(text: String) {
        val clean = text.trim()
        val attachment = pendingAttachment
        if ((clean.isEmpty() && attachment == null) || ui.isGenerating) return
        viewModel.sendMessage(clean, attachment)
        input = ""
        pendingAttachment = null
    }

    fun startVoiceInput() {
        val voiceLanguage = VoiceLanguages.byId(settings.voiceLanguage)
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            // Voice input opens in the language chosen in Settings (Persian by default).
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, voiceLanguage.id)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, voiceLanguage.id)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to $name…")
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        val available = runCatching { intent.resolveActivity(context.packageManager) != null }.getOrDefault(false)
        if (!available) {
            Toast.makeText(context, "Voice input needs a speech recognizer app on this device.", Toast.LENGTH_SHORT).show()
            return
        }
        runCatching { speechLauncher.launch(intent) }
            .onFailure { Toast.makeText(context, "Couldn't start voice input.", Toast.LENGTH_SHORT).show() }
    }

    TelegramChromeLayout(
        modifier = Modifier.fillMaxSize(),
        header = {
            MuseTopBar(
                name = name,
                avatarStyle = settings.avatarStyle,
                avatarBackground = settings.avatarBackground,
                onMenu = onMenu,
                showUnseenDot = unseen > 0,
                status = agentStatus,
                working = ui.isGenerating,
                onAvatarClick = onOpenActivity,
            )
        },
        bottom = {
            // Floating composer area: the fade/blur scrim behind it continues under the Android
            // navigation bar (and lifts above the keyboard with the IME inset).
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)),
            ) {
                Composer(
                    name = name,
                    input = input,
                    onInputChange = { input = it },
                    pendingAttachment = pendingAttachment,
                    importingPhoto = importingPhoto,
                    container = container,
                    generating = ui.isGenerating,
                    chatTheme = chatTheme,
                    onPickPhoto = { pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    onRemoveAttachment = {
                        container.attachments.delete(pendingAttachment)
                        pendingAttachment = null
                    },
                    onVoice = { startVoiceInput() },
                    onSend = { send(input) },
                    onStop = { viewModel.stop() },
                )
            }
        },
    ) { padding ->
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 14.dp,
                    end = 14.dp,
                    top = padding.calculateTopPadding() + 8.dp,
                    bottom = padding.calculateBottomPadding() + 8.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (ui.messages.isEmpty() && !ui.isGenerating) {
                    item(key = "empty") {
                        EmptyChat(
                            name = name,
                            onSend = { send(it) },
                        )
                    }
                }
                items(ui.messages, key = { it.id }) { message ->
                    if (message.role == "user") {
                        UserBubble(message, container, chatTheme)
                    } else {
                        AssistantBubble(
                            message = message,
                            traces = emptyList(),
                            streaming = false,
                        )
                    }
                }
                if (ui.isGenerating) {
                    item(key = "streaming") {
                        AssistantBubble(
                            message = ChatMessageEntity(role = "assistant", content = ui.streamingText, timestamp = 0),
                            traces = ui.streamingTraces,
                            streaming = true,
                        )
                    }
                }
                if (ui.error != null) {
                    item(key = "error") {
                        ErrorCard(
                            message = ui.error.orEmpty(),
                            onRetry = { viewModel.retry() },
                            onDismiss = { viewModel.dismissError() },
                        )
                    }
                }
            }
    }

}

@Composable
private fun EmptyChat(name: String, onSend: (String) -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "Hi, I'm $name",
            style = MaterialTheme.typography.headlineMedium.copy(fontSize = 29.sp),
            color = KokuaColors.current.text,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = if (BuildConfig.SMS_INBOX) "Your personal agent on this phone. I can read your texts and notifications, remember what matters, search the web, and check in when something needs you."
            else "Your personal agent on this phone. I can read your notifications, remember what matters, search the web, and check in when something needs you.",
            style = MaterialTheme.typography.bodyLarge,
            color = KokuaColors.current.textSecondary,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.padding(horizontal = 8.dp),
        )
        Spacer(Modifier.height(24.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val messageSuggestion = if (BuildConfig.SMS_INBOX) "Summarize my recent messages" else "Summarize my recent notifications"
            Suggestion(messageSuggestion) { onSend(messageSuggestion) }
            Suggestion("What did I miss in notifications?") { onSend("What did I miss in notifications?") }
            Suggestion("What do you remember about me?") { onSend("What do you remember about me?") }
            Suggestion("Search the web for OpenCode Go") { onSend("Search the web for OpenCode Go") }
        }
    }
}

@Composable
private fun Suggestion(text: String, onClick: () -> Unit) {
    CardSurface(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        color = KokuaColors.current.surface,
        border = false,
        corner = 22.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = KokuaColors.current.blue, modifier = Modifier.size(19.dp))
            Spacer(Modifier.width(12.dp))
            Text(text, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp), color = KokuaColors.current.text, modifier = Modifier.weight(1f))
            Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = KokuaColors.current.textTertiary, modifier = Modifier.size(19.dp))
        }
    }
}

@Composable
private fun UserBubble(message: ChatMessageEntity, container: AppContainer, theme: ChatTheme) {
    // Direction follows the message content itself: Persian/Arabic text aligns and shapes RTL,
    // English stays LTR — no app-wide direction switch.
    val rtl = remember(message.content) { isRtlText(message.content) }
    val attachment = message.attachmentPath
    val bubbleColor = Color(theme.color)
    val onBubble = Color(theme.onColor)
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 34.dp),
        horizontalArrangement = Arrangement.End,
    ) {
        Surface(
            color = bubbleColor,
            shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp, bottomStart = 22.dp, bottomEnd = 6.dp),
            modifier = Modifier.widthIn(max = 318.dp),
        ) {
            Column {
                if (!attachment.isNullOrBlank()) {
                    // null = still decoding; (true, null) = file missing/unreadable.
                    val thumb by produceState<Pair<Boolean, Bitmap?>?>(initialValue = null, attachment) {
                        val bmp = withContext(Dispatchers.IO) { container.attachments.loadThumbnail(attachment) }
                        value = true to bmp
                    }
                    val image = thumb?.second
                    if (image != null) {
                        Image(
                            bitmap = image.asImageBitmap(),
                            contentDescription = "Attached photo",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .padding(
                                    start = 6.dp,
                                    end = 6.dp,
                                    top = 6.dp,
                                    bottom = if (message.content.isBlank()) 6.dp else 2.dp,
                                )
                                .width(252.dp)
                                .height(196.dp)
                                .clip(RoundedCornerShape(17.dp)),
                        )
                    } else if (thumb?.first == true) {
                        Text(
                            text = "Photo unavailable",
                            style = MaterialTheme.typography.labelMedium,
                            color = onBubble.copy(alpha = 0.85f),
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        )
                    }
                }
                if (message.content.isNotBlank()) {
                    CompositionLocalProvider(LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                        SelectionContainer {
                            Text(
                                text = message.content,
                                style = MaterialTheme.typography.bodyLarge,
                                color = onBubble,
                                textAlign = TextAlign.Start,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AssistantBubble(
    message: ChatMessageEntity,
    traces: List<ToolTrace>,
    streaming: Boolean,
) {
    val c = KokuaColors.current
    Column(modifier = Modifier.fillMaxWidth().padding(end = 26.dp)) {
        if (message.proactive) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = 6.dp, bottom = 5.dp),
            ) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = c.blue, modifier = Modifier.size(13.dp))
                Spacer(Modifier.width(4.dp))
                Text(
                    text = "Reached out proactively",
                    style = MaterialTheme.typography.labelSmall,
                    color = c.blue,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        Surface(
            color = c.surface,
            shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp, bottomStart = 6.dp, bottomEnd = 22.dp),
            modifier = Modifier.widthIn(max = 340.dp),
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                if (traces.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        traces.forEach { trace -> ToolTraceRow(trace) }
                    }
                    if (message.content.isNotBlank() || !streaming) Spacer(Modifier.height(8.dp))
                }
                if (message.content.isNotBlank()) {
                    KokuaMarkdown(text = message.content, baseSize = 16)
                } else if (streaming) {
                    TypingDots()
                }
            }
        }
    }
}

@Composable
private fun ToolTraceRow(trace: ToolTrace) {
    var expanded by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(KokuaColors.current.toolTraceBg)
            .clickable(enabled = trace.detail.isNotBlank()) { expanded = !expanded }
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (trace.running) {
                CircularProgressIndicator(strokeWidth = 1.8.dp, color = KokuaColors.current.blue, modifier = Modifier.size(13.dp))
            } else {
                Icon(
                    imageVector = if (trace.ok) Icons.Rounded.Check else Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = if (trace.ok) KokuaColors.current.blue else KokuaColors.current.red,
                    modifier = Modifier.size(14.dp),
                )
            }
            Spacer(Modifier.width(6.dp))
            Text(
                text = trace.title,
                style = MaterialTheme.typography.labelMedium,
                color = KokuaColors.current.text,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (trace.summary.isNotBlank()) {
                Text(
                    text = trace.summary,
                    style = MaterialTheme.typography.labelSmall,
                    color = KokuaColors.current.textSecondary,
                    maxLines = 1,
                )
            }
            if (trace.detail.isNotBlank()) {
                Spacer(Modifier.width(2.dp))
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "Hide details" else "Show details",
                    tint = KokuaColors.current.textTertiary,
                    modifier = Modifier.size(15.dp),
                )
            }
        }
        if (expanded && trace.detail.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            AutoDirectionText(
                text = trace.detail,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                color = KokuaColors.current.textSecondary,
            )
        }
    }
}

@Composable
private fun TypingDots() {
    val transition = rememberInfiniteTransition(label = "typing")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.height(22.dp),
    ) {
        repeat(3) { index ->
            val alpha by transition.animateFloat(
                initialValue = 0.25f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 520, delayMillis = index * 150),
                    repeatMode = RepeatMode.Reverse,
                ),
                label = "dot$index",
            )
            Box(
                Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(KokuaColors.current.textTertiary.copy(alpha = alpha))
            )
        }
    }
}

@Composable
private fun ErrorCard(message: String, onRetry: () -> Unit, onDismiss: () -> Unit) {
    CardSurface(color = KokuaColors.current.redSoft, border = false, corner = 24.dp, modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = KokuaColors.current.red, modifier = Modifier.size(19.dp))
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text("That didn't go through", style = MaterialTheme.typography.titleSmall, color = KokuaColors.current.red)
                    Spacer(Modifier.height(2.dp))
                    AutoDirectionText(message, style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.5.sp), color = KokuaColors.current.text)
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                PrimaryButton(
                    text = "Try again",
                    onClick = onRetry,
                    height = 40.dp,
                    modifier = Modifier.weight(1f),
                )
                Surface(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(50),
                    color = KokuaColors.current.card,
                    modifier = Modifier.height(40.dp).weight(1f),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("Dismiss", style = MaterialTheme.typography.labelLarge, color = KokuaColors.current.textSecondary)
                    }
                }
            }
        }
    }
}

@Composable
private fun AttachmentPreview(path: String, container: AppContainer, onRemove: () -> Unit) {
    val bitmap by produceState<Bitmap?>(initialValue = null, path) {
        value = withContext(Dispatchers.IO) { container.attachments.loadThumbnail(path) }
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            val image = bitmap
            if (image != null) {
                Image(
                    bitmap = image.asImageBitmap(),
                    contentDescription = "Photo ready to send",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(68.dp).clip(RoundedCornerShape(16.dp)),
                )
            } else {
                Box(Modifier.size(68.dp).clip(RoundedCornerShape(16.dp)).background(KokuaColors.current.track))
            }
            Surface(
                onClick = onRemove,
                shape = CircleShape,
                color = KokuaColors.current.text,
                modifier = Modifier.size(24.dp).align(Alignment.TopEnd).offset(x = 7.dp, y = (-7).dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Remove photo",
                        tint = KokuaColors.current.onText,
                        modifier = Modifier.size(15.dp),
                    )
                }
            }
        }
        Spacer(Modifier.width(12.dp))
        Text("Photo attached", style = MaterialTheme.typography.labelMedium, color = KokuaColors.current.textSecondary)
    }
}

@Composable
private fun Composer(
    name: String,
    input: String,
    onInputChange: (String) -> Unit,
    pendingAttachment: String?,
    importingPhoto: Boolean,
    container: AppContainer,
    generating: Boolean,
    chatTheme: ChatTheme,
    onPickPhoto: () -> Unit,
    onRemoveAttachment: () -> Unit,
    onVoice: () -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
) {
    // The composer mirrors what the user types: as soon as the draft starts with a Persian/Arabic
    // letter it becomes RTL; switching back to English flips it to LTR again. Kept for parity.
    val inputRtl = remember(input) { input.isNotEmpty() && isRtlText(input) }
    val c = KokuaColors.current
    val canSend = input.isNotBlank() || !pendingAttachment.isNullOrBlank()
    Column(modifier = Modifier.fillMaxWidth()) {
        if (!pendingAttachment.isNullOrBlank()) {
            AttachmentPreview(path = pendingAttachment, container = container, onRemove = onRemoveAttachment)
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 8.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = c.surface.copy(alpha = if (c.dark) 0.84f else 0.88f),
                border = BorderStroke(1.dp, c.border),
                modifier = Modifier.weight(1f),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 4.dp),
                ) {
                    IconButton(
                        onClick = onPickPhoto,
                        enabled = !generating && !importingPhoto,
                        modifier = Modifier.size(44.dp),
                    ) {
                        if (importingPhoto) {
                            CircularProgressIndicator(strokeWidth = 2.dp, color = c.blue, modifier = Modifier.size(19.dp))
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = "Attach photo",
                                tint = if (generating) c.textTertiary else c.text,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }
                    CompositionLocalProvider(LocalLayoutDirection provides if (inputRtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                        Box(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
                            if (input.isEmpty()) {
                                Text(
                                    text = "Message",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = c.textTertiary,
                                    textAlign = TextAlign.Start,
                                    modifier = Modifier.padding(vertical = 12.dp),
                                )
                            }
                            BasicTextField(
                                value = input,
                                onValueChange = { if (it.length <= 6000) onInputChange(it) },
                                textStyle = MaterialTheme.typography.bodyLarge.copy(
                                    color = c.text,
                                    textAlign = TextAlign.Start,
                                ),
                                cursorBrush = SolidColor(c.blue),
                                maxLines = 5,
                                keyboardOptions = KeyboardOptions(
                                    capitalization = KeyboardCapitalization.Sentences,
                                    imeAction = ImeAction.Send,
                                ),
                                keyboardActions = KeyboardActions(onSend = { onSend() }),
                                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                            )
                        }
                    }
                    when {
                        generating -> Spacer(Modifier.width(42.dp))
                        canSend -> IconButton(onClick = onSend, modifier = Modifier.size(42.dp)) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(Color(chatTheme.color)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ArrowUpward,
                                    contentDescription = "Send",
                                    tint = Color(chatTheme.onColor),
                                    modifier = Modifier.size(19.dp),
                                )
                            }
                        }
                        else -> IconButton(
                            onClick = onVoice,
                            enabled = !importingPhoto,
                            modifier = Modifier.size(42.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Mic,
                                contentDescription = "Voice input",
                                tint = c.textSecondary,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                }
            }
            if (generating) {
                Spacer(Modifier.width(9.dp))
                Surface(
                    onClick = onStop,
                    shape = CircleShape,
                    color = c.text,
                    modifier = Modifier.size(50.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Stop,
                            contentDescription = "Stop",
                            tint = c.onText,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }
        }
    }
}
