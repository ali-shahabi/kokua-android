package com.alishahabi.kokua.ui.memory

import com.alishahabi.kokua.BuildConfig
import com.alishahabi.kokua.ui.theme.KokuaColors
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alishahabi.kokua.data.AppSettings
import com.alishahabi.kokua.data.MemoryCategories
import com.alishahabi.kokua.data.MemoryEntity
import com.alishahabi.kokua.ui.components.AutoDirectionText
import com.alishahabi.kokua.ui.components.CardSurface
import com.alishahabi.kokua.ui.components.EmptyState
import com.alishahabi.kokua.ui.components.IconCircleButton
import com.alishahabi.kokua.ui.components.PrimaryButton
import com.alishahabi.kokua.ui.components.SheetHandle
import com.alishahabi.kokua.ui.formatTimeOrDay
import com.alishahabi.kokua.ui.isRtlText
import com.alishahabi.kokua.ui.onboarding.ToggleRow

@Composable
fun MemoryScreen(
    container: com.alishahabi.kokua.di.AppContainer,
    settings: AppSettings,
    viewModel: MemoryViewModel,
    onBack: () -> Unit = {},
) {
    val memories by viewModel.memories.collectAsStateWithLifecycle()
    val filtered by viewModel.filtered.collectAsStateWithLifecycle()
    val query by viewModel.query.collectAsStateWithLifecycle()
    val category by viewModel.category.collectAsStateWithLifecycle()
    var editorTarget by remember { mutableStateOf<MemoryEntity?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<MemoryEntity?>(null) }

    Column(modifier = Modifier.fillMaxSize().background(KokuaColors.current.bg)) {
        Box(modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 4.dp)) {
            IconCircleButton(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "Back to Library",
                onClick = onBack,
                background = if (KokuaColors.current.dark) KokuaColors.current.surface else KokuaColors.current.card,
                modifier = Modifier.align(Alignment.CenterStart).padding(start = 16.dp),
            )
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.align(Alignment.Center).padding(horizontal = 72.dp)) {
                Text("MEMORY.md", style = MaterialTheme.typography.titleLarge.copy(fontSize = 19.sp), color = KokuaColors.current.text)
                Spacer(Modifier.height(1.dp))
                Text(
                    "${memories.size} active ${if (memories.size == 1) "fact" else "facts"} · what ${settings.avatarName} remembers",
                    style = MaterialTheme.typography.labelSmall,
                    color = KokuaColors.current.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "auto_toggle") {
                CardSurface(color = KokuaColors.current.surface, border = false, corner = 24.dp, modifier = Modifier.fillMaxWidth()) {
                    Box(Modifier.padding(16.dp)) {
                        ToggleRow(
                            title = "Learn automatically",
                            body = if (BuildConfig.SMS_INBOX) "Kōkua quietly extracts lasting facts from texts, notifications and chats, and keeps them tidy."
                            else "Kōkua quietly extracts lasting facts from notifications and chats, and keeps them tidy.",
                            checked = settings.autoMemory,
                            onCheckedChange = { container.settings.setAutoMemory(it) },
                        )
                    }
                }
            }
            item(key = "search") {
                Surface(shape = RoundedCornerShape(50), color = KokuaColors.current.surface, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(start = 14.dp, end = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.Search, contentDescription = null, tint = KokuaColors.current.textSecondary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        val queryRtl = remember(query) { query.isNotEmpty() && isRtlText(query) }
                        CompositionLocalProvider(LocalLayoutDirection provides if (queryRtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                            Box(modifier = Modifier.weight(1f).padding(vertical = 12.dp)) {
                                if (query.isEmpty()) {
                                    Text("Search memories", style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp), color = KokuaColors.current.textTertiary, textAlign = TextAlign.Start)
                                }
                                BasicTextField(
                                    value = query,
                                    onValueChange = { viewModel.setQuery(it) },
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                                        fontSize = 15.sp,
                                        color = KokuaColors.current.text,
                                        textAlign = TextAlign.Start,
                                    ),
                                    cursorBrush = SolidColor(KokuaColors.current.blue),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { viewModel.setQuery("") }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear search", tint = KokuaColors.current.textSecondary, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
            item(key = "chips") {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CategoryChip("All", category == null) { viewModel.setCategory(null) }
                    MemoryCategories.all.forEach { cat ->
                        CategoryChip(MemoryCategories.label(cat), category == cat) { viewModel.setCategory(cat) }
                    }
                }
            }
            item(key = "count") {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 2.dp)) {
                    Text(
                        text = "${filtered.size} ${if (filtered.size == 1) "memory" else "memories"}",
                        style = MaterialTheme.typography.labelLarge,
                        color = KokuaColors.current.textSecondary,
                        modifier = Modifier.weight(1f),
                    )
                    Surface(
                        onClick = {
                            editorTarget = null
                            showEditor = true
                        },
                        shape = RoundedCornerShape(50),
                        color = KokuaColors.current.blue,
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 10.dp, end = 14.dp, top = 7.dp, bottom = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, tint = KokuaColors.current.onBlue, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(2.dp))
                            Text("Add", style = MaterialTheme.typography.labelLarge, color = KokuaColors.current.onBlue)
                        }
                    }
                }
            }
            if (filtered.isEmpty()) {
                item(key = "empty") {
                    EmptyState(
                        icon = if (memories.isEmpty()) Icons.Rounded.AutoAwesome else Icons.Rounded.Search,
                        title = if (memories.isEmpty()) "Nothing remembered yet" else "No matching memories",
                        body = if (memories.isEmpty()) {
                            "When you tell Kōkua something like \"Remember that I prefer morning meetings\", or when it learns from your texts and notifications, facts show up here — fully editable."
                        } else {
                            "Try another search or a different category."
                        },
                    )
                }
            } else {
                items(filtered, key = { it.id }) { memory ->
                    MemoryCard(
                        memory = memory,
                        onClick = {
                            editorTarget = memory
                            showEditor = true
                        },
                        onEdit = {
                            editorTarget = memory
                            showEditor = true
                        },
                        onDelete = { deleteTarget = memory },
                    )
                }
            }
        }
    }

    if (showEditor) {
        MemoryEditorSheet(
            initial = editorTarget,
            onDismiss = { showEditor = false },
            onSave = { text, cat, importance ->
                val target = editorTarget
                if (target == null) viewModel.add(text, cat, importance)
                else viewModel.update(target.id, text, cat, importance)
                showEditor = false
            },
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = KokuaColors.current.card,
            title = { Text("Forget this memory?", style = MaterialTheme.typography.titleLarge, color = KokuaColors.current.text) },
            text = { AutoDirectionText("\"${target.text}\"\n\nKokua will stop using this fact. This can't be undone.", style = MaterialTheme.typography.bodyMedium, color = KokuaColors.current.textSecondary) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.delete(target.id)
                    deleteTarget = null
                }) {
                    Text("Forget", style = MaterialTheme.typography.labelLarge, color = KokuaColors.current.red)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text("Cancel", style = MaterialTheme.typography.labelLarge, color = KokuaColors.current.textSecondary)
                }
            },
        )
    }
}

@Composable
private fun CategoryChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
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

@Composable
private fun MemoryCard(
    memory: MemoryEntity,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    CardSurface(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).clickable(onClick = onClick),
        color = KokuaColors.current.card,
        border = true,
        corner = 24.dp,
    ) {
        Column(modifier = Modifier.padding(start = 16.dp, end = 6.dp, top = 12.dp, bottom = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Muse-style category marker: pale colored circle + dot + colored label (no pill).
                val catColor = categoryColor(memory.category)
                Box(
                    modifier = Modifier.size(22.dp).clip(CircleShape).background(catColor.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(catColor))
                }
                Spacer(Modifier.width(7.dp))
                Text(
                    text = MemoryCategories.label(memory.category),
                    style = MaterialTheme.typography.labelMedium,
                    color = catColor,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.width(12.dp))
                ImportanceDots(memory.importance)
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onEdit, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Rounded.Edit, contentDescription = "Edit memory", tint = KokuaColors.current.textSecondary, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Forget memory", tint = KokuaColors.current.textSecondary, modifier = Modifier.size(19.dp))
                }
            }
            Spacer(Modifier.height(6.dp))
            AutoDirectionText(
                text = memory.text,
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 23.sp),
                color = KokuaColors.current.text,
                modifier = Modifier.padding(end = 10.dp),
                maxLines = 6,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(9.dp))
            val source = when (memory.source) {
                "auto" -> "Learned automatically"
                "chat" -> "Saved from chat"
                "manual" -> "Added by you"
                else -> memory.source
            }
            Text(
                text = "$source · updated ${formatTimeOrDay(memory.updatedAt)}",
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                color = KokuaColors.current.textSecondary,
            )
        }
    }
}

@Composable
private fun categoryColor(category: String): androidx.compose.ui.graphics.Color {
    val c = KokuaColors.current
    return when (category) {
        MemoryCategories.PROFILE -> c.blue
        MemoryCategories.PEOPLE -> c.green
        MemoryCategories.PREFERENCES -> c.amber
        MemoryCategories.ROUTINES -> c.blue
        else -> c.textSecondary
    }
}

@Composable
private fun ImportanceDots(importance: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(5) { index ->
            Box(
                Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(if (index < importance) KokuaColors.current.blue else KokuaColors.current.surfaceStrong)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MemoryEditorSheet(
    initial: MemoryEntity?,
    onDismiss: () -> Unit,
    onSave: (String, String, Int) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var text by remember { mutableStateOf(initial?.text ?: "") }
    var category by remember { mutableStateOf(initial?.category ?: MemoryCategories.PROFILE) }
    var importance by remember { mutableStateOf(initial?.importance ?: 3) }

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
                .padding(horizontal = 20.dp)
                .padding(bottom = 18.dp),
        ) {
            Text(
                text = if (initial == null) "Add a memory" else "Edit memory",
                style = MaterialTheme.typography.headlineSmall,
                color = KokuaColors.current.text,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "One short, self-contained fact in third person works best — e.g. \"The user's sister Sara lives in Berlin.\"",
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.5.sp, lineHeight = 19.sp),
                color = KokuaColors.current.textSecondary,
            )
            Spacer(Modifier.height(14.dp))
            val textRtl = remember(text) { text.isNotEmpty() && isRtlText(text) }
            Surface(shape = RoundedCornerShape(20.dp), color = KokuaColors.current.surface, modifier = Modifier.fillMaxWidth()) {
                CompositionLocalProvider(LocalLayoutDirection provides if (textRtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                    Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp).heightIn(min = 88.dp)) {
                        if (text.isEmpty()) {
                            Text("What should Kōkua remember?", style = MaterialTheme.typography.bodyLarge, color = KokuaColors.current.textTertiary, textAlign = TextAlign.Start)
                        }
                        BasicTextField(
                            value = text,
                            onValueChange = { if (it.length <= 420) text = it },
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                color = KokuaColors.current.text,
                                textAlign = TextAlign.Start,
                            ),
                            cursorBrush = SolidColor(KokuaColors.current.blue),
                            maxLines = 6,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Text("Category", style = MaterialTheme.typography.labelMedium, color = KokuaColors.current.textSecondary)
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MemoryCategories.all.forEach { cat ->
                    CategoryChip(MemoryCategories.label(cat), category == cat) { category = cat }
                }
            }
            Spacer(Modifier.height(16.dp))
            Text("Importance · $importance of 5", style = MaterialTheme.typography.labelMedium, color = KokuaColors.current.textSecondary)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (1..5).forEach { value ->
                    val selected = value == importance
                    Surface(
                        onClick = { importance = value },
                        shape = CircleShape,
                        color = if (selected) KokuaColors.current.blue else KokuaColors.current.surface,
                        modifier = Modifier.size(42.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = value.toString(),
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selected) KokuaColors.current.onBlue else KokuaColors.current.textSecondary,
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "Higher-importance facts (4–5) are always kept in core memory before anything else.",
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                color = KokuaColors.current.textSecondary,
            )
            Spacer(Modifier.height(18.dp))
            PrimaryButton(
                text = if (initial == null) "Save memory" else "Save changes",
                onClick = { onSave(text.trim(), category, importance) },
                enabled = text.trim().length >= 3,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
