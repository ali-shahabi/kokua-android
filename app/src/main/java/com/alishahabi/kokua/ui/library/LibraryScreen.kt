package com.alishahabi.kokua.ui.library

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alishahabi.kokua.data.AppSettings
import com.alishahabi.kokua.data.ChatMessageEntity
import com.alishahabi.kokua.data.DEFAULT_SOUL_TEXT
import com.alishahabi.kokua.di.AppContainer
import com.alishahabi.kokua.ui.components.AutoDirectionText
import com.alishahabi.kokua.ui.components.EmptyState
import com.alishahabi.kokua.ui.components.IconCircleButton
import com.alishahabi.kokua.ui.components.MuseCircleButton
import com.alishahabi.kokua.ui.components.MuseTopBar
import com.alishahabi.kokua.ui.components.TelegramChromeLayout
import com.alishahabi.kokua.ui.components.PillSegmented
import com.alishahabi.kokua.ui.components.PrimaryButton
import com.alishahabi.kokua.ui.theme.KokuaColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class LibraryFile(
    val name: String,
    val kind: String,
    val subtitle: String,
)

/**
 * Library tab (Library → Files / Media), styled after Muse: markdown files like MEMORY.md and
 * SOUL.md in the Files list and a 3-column media grid of photos attached in chat.
 */
@Composable
fun LibraryScreen(
    container: AppContainer,
    settings: AppSettings,
    onMenu: () -> Unit,
    onOpenMemory: () -> Unit,
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var menuOpen by remember { mutableStateOf(false) }
    var editingSoul by rememberSaveable { mutableStateOf(false) }
    // System Back in the SOUL.md editor returns to the Library file list.
    BackHandler(enabled = editingSoul) { editingSoul = false }
    if (editingSoul) {
        SoulEditorScreen(
            container = container,
            settings = settings,
            onBack = { editingSoul = false },
        )
        return
    }

    val c = KokuaColors.current
    val files = listOf(
        LibraryFile("MEMORY.md", "MD", "Long-term memories"),
        LibraryFile("SOUL.md", "MD", "Persona & values"),
    )

    TelegramChromeLayout(
        modifier = Modifier.fillMaxSize(),
        header = {
            MuseTopBar(
                name = settings.avatarName,
                avatarStyle = settings.avatarStyle,
                avatarBackground = settings.avatarBackground,
                onMenu = onMenu,
                right = {
                    Box {
                        MuseCircleButton(
                            icon = Icons.Rounded.MoreVert,
                            contentDescription = "Library options",
                            onClick = { menuOpen = true },
                            size = 52.dp,
                        )
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }, containerColor = c.card) {
                            DropdownMenuItem(
                                text = { Text("Open MEMORY.md", color = c.text) },
                                onClick = { menuOpen = false; onOpenMemory() },
                            )
                            DropdownMenuItem(
                                text = { Text("Open SOUL.md", color = c.text) },
                                onClick = { menuOpen = false; editingSoul = true },
                            )
                        }
                    }
                },
            )
        },
    ) { padding ->
        if (tab == 0) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 20.dp,
                    end = 12.dp,
                    top = padding.calculateTopPadding() + 6.dp,
                    bottom = padding.calculateBottomPadding() + 24.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                item(key = "segments") {
                    PillSegmented(
                        options = listOf("Files", "Media"),
                        selectedIndex = tab,
                        onSelect = { tab = it },
                        modifier = Modifier.padding(end = 8.dp, bottom = 10.dp),
                    )
                }
                items(files, key = { it.name }) { file ->
                    FileRow(
                        file = file,
                        onClick = { if (file.name == "MEMORY.md") onOpenMemory() else editingSoul = true },
                        onDeleteHint = null,
                    )
                }
            }
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                PillSegmented(
                    options = listOf("Files", "Media"),
                    selectedIndex = tab,
                    onSelect = { tab = it },
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = padding.calculateTopPadding() + 6.dp),
                )
                Spacer(Modifier.height(10.dp))
                MediaTab(container, bottomPadding = padding.calculateBottomPadding() + 16.dp)
            }
        }
    }
}

@Composable
private fun FileRow(file: LibraryFile, onClick: () -> Unit, onDeleteHint: (() -> Unit)?) {
    val c = KokuaColors.current
    var menu by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MdFileIcon()
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            AutoDirectionText(
                text = file.name,
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp),
                color = c.text,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(1.dp))
            Text(file.kind, style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp), color = c.textSecondary)
        }
        Box {
            MuseCircleButton(
                icon = Icons.Rounded.MoreVert,
                contentDescription = "${file.name} options",
                onClick = { menu = true },
                size = 36.dp,
            )
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = c.card) {
                DropdownMenuItem(
                    text = { Text(if (file.name == "SOUL.md") "Edit" else "Open", color = c.text) },
                    onClick = { menu = false; onClick() },
                )
                DropdownMenuItem(
                    text = { Text(file.subtitle, color = c.textSecondary) },
                    onClick = { menu = false },
                )
            }
        }
    }
}

@Composable
private fun MdFileIcon() {
    val c = KokuaColors.current
    val paper = if (c.dark) Color(0xFFEDEDED) else Color(0xFFFFFFFF)
    val ink = if (c.dark) Color(0xFF111111) else Color(0xFF3A3A3C)
    Box(
        modifier = Modifier
            .width(36.dp)
            .height(44.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(paper)
            .then(if (!c.dark) Modifier.border(1.dp, c.border, RoundedCornerShape(9.dp)) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Text("MD", style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold), color = ink)
    }
}

@Composable
private fun MediaTab(container: AppContainer, bottomPadding: Dp = 24.dp) {
    val c = KokuaColors.current
    var media by remember { mutableStateOf<List<ChatMessageEntity>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    var viewer by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        media = runCatching { container.db.chatDao().attachmentMessages() }.getOrDefault(emptyList())
        loaded = true
    }
    if (loaded && media.isEmpty()) {
        EmptyState(
            icon = Icons.Rounded.Image,
            title = "No media yet",
            body = "Photos you attach in chat show up here. Tap + in the composer to add one.",
        )
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = bottomPadding),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        gridItems(media, key = { it.id }) { message ->
            val path = message.attachmentPath.orEmpty()
            val bitmap by produceState<Bitmap?>(initialValue = null, path) {
                value = withContext(Dispatchers.IO) { container.attachments.loadThumbnail(path, targetPx = 360) }
            }
            val image = bitmap
            Box(
                modifier = Modifier
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(3.dp))
                    .background(c.surface)
                    .clickable { viewer = path },
                contentAlignment = Alignment.Center,
            ) {
                if (image != null) {
                    Image(
                        bitmap = image.asImageBitmap(),
                        contentDescription = "Photo from chat",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
    viewer?.let { path ->
        MediaViewer(container = container, path = path, onDismiss = { viewer = null })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MediaViewer(container: AppContainer, path: String, onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val c = KokuaColors.current
    val bitmap by produceState<Bitmap?>(initialValue = null, path) {
        value = withContext(Dispatchers.IO) { container.attachments.loadThumbnail(path, targetPx = 1400) }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = c.card,
        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
    ) {
        Box(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            val image = bitmap
            if (image != null) {
                Image(
                    bitmap = image.asImageBitmap(),
                    contentDescription = "Photo from chat",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth().height(460.dp).clip(RoundedCornerShape(20.dp)),
                )
            } else {
                Box(Modifier.fillMaxWidth().height(300.dp))
            }
        }
    }
}

@Composable
private fun SoulEditorScreen(container: AppContainer, settings: AppSettings, onBack: () -> Unit) {
    val c = KokuaColors.current
    var text by remember(settings.soulText) { mutableStateOf(settings.soulText) }
    val changed = text.trim() != settings.soulText.trim()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(c.bg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        Box(modifier = Modifier.fillMaxWidth().height(58.dp)) {
            IconCircleButton(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "Back",
                onClick = onBack,
                background = if (c.dark) c.surface else c.card,
                modifier = Modifier.align(Alignment.CenterStart).padding(start = 16.dp),
            )
            Text(
                text = "SOUL.md",
                style = MaterialTheme.typography.titleLarge.copy(fontSize = 19.sp),
                color = c.text,
                modifier = Modifier.align(Alignment.Center),
            )
            TextButton(
                onClick = {
                    container.settings.setSoul(text.trim())
                    onBack()
                },
                enabled = changed && text.trim().length >= 20,
                modifier = Modifier.align(Alignment.CenterEnd).padding(end = 8.dp),
            ) {
                Text("Save", style = MaterialTheme.typography.labelLarge, color = if (changed) c.blue else c.textTertiary)
            }
        }
        Text(
            "This is Kōkua's persona, yours to grow and edit. Changes apply to future chats right away.",
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 18.sp),
            color = c.textSecondary,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
        )
        Spacer(Modifier.height(8.dp))
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = c.surface,
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp),
        ) {
            Box(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
                if (text.isEmpty()) {
                    Text("Write your persona…", style = MaterialTheme.typography.bodyLarge, color = c.textTertiary)
                }
                BasicTextField(
                    value = text,
                    onValueChange = { if (it.length <= 6000) text = it },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.5.sp, lineHeight = 23.sp, color = c.text),
                    cursorBrush = SolidColor(c.blue),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = { text = DEFAULT_SOUL_TEXT }) {
                Text("Reset to default", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
            }
            Spacer(Modifier.weight(1f))
            PrimaryButton(
                text = "Save persona",
                onClick = {
                    container.settings.setSoul(text.trim())
                    onBack()
                },
                enabled = changed && text.trim().length >= 20,
                height = 46.dp,
            )
        }
    }
}
