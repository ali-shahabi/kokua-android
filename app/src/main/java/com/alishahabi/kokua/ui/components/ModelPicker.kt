package com.alishahabi.kokua.ui.components

import com.alishahabi.kokua.ui.theme.KokuaColors
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alishahabi.kokua.data.ModelInfo

fun modelContextLabel(context: Int): String = when {
    context <= 0 -> ""
    context >= 1_000_000 -> "${"%.1f".format(context / 1_000_000f).removeSuffix(".0")}M context"
    else -> "${context / 1000}K context"
}

@Composable
fun ModelBadges(model: ModelInfo, modifier: Modifier = Modifier) {
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (model.free) Badge("Free", KokuaColors.current.green, KokuaColors.current.greenSoft)
        if (model.training) Badge("Trains on data", KokuaColors.current.amber, KokuaColors.current.amberSoft)
        val ctx = modelContextLabel(model.context)
        if (ctx.isNotEmpty()) Badge(ctx, KokuaColors.current.textSecondary, KokuaColors.current.surface)
        model.monthlyUsage?.let { Badge("Go usage \$$it/mo", KokuaColors.current.blue, KokuaColors.current.blueSoft) }
    }
}

@Composable
private fun Badge(text: String, color: Color, background: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(background)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(text, style = MaterialTheme.typography.labelSmall, color = color, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun ModelRow(
    model: ModelInfo,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(if (selected) KokuaColors.current.blueSoft.copy(alpha = 0.55f) else Color.Transparent)
            .border(1.dp, if (selected) KokuaColors.current.blue.copy(alpha = 0.45f) else Color.Transparent, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = model.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = KokuaColors.current.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (model.featured) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(KokuaColors.current.blue)
                            .padding(horizontal = 6.dp, vertical = 1.dp)
                    ) {
                        Text("Featured", style = MaterialTheme.typography.labelSmall, color = KokuaColors.current.onBlue, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            if (model.description.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = model.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = KokuaColors.current.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(6.dp))
            ModelBadges(model)
        }
        Spacer(Modifier.width(10.dp))
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(CircleShape)
                .background(if (selected) KokuaColors.current.blue else Color.Transparent)
                .then(if (selected) Modifier else Modifier.border(1.5.dp, KokuaColors.current.border, CircleShape)),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = KokuaColors.current.onBlue, modifier = Modifier.size(16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelPickerSheet(
    models: List<ModelInfo>,
    selectedId: String,
    title: String = "Choose a model",
    subtitle: String = "Models available to your active API key.",
    sameAsChatLabel: String? = null,
    extraFirstOption: String? = null,
    refreshing: Boolean = false,
    refreshError: String? = null,
    onSelect: (ModelInfo) -> Unit,
    onSelectExtra: (String) -> Unit = {},
    onRefresh: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by remember { mutableStateOf("") }
    val filtered = remember(query, models) {
        val q = query.trim()
        if (q.isEmpty()) models
        else models.filter { m ->
            m.id.contains(q, true) || m.name.contains(q, true) || m.description.contains(q, true)
        }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = KokuaColors.current.card,
        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
        dragHandle = { SheetHandle() },
    ) {
        Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.headlineSmall, color = KokuaColors.current.text)
                    Spacer(Modifier.height(2.dp))
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = KokuaColors.current.textSecondary)
                }
                IconButton(onClick = onRefresh, enabled = !refreshing) {
                    if (refreshing) {
                        CircularProgressIndicator(strokeWidth = 2.dp, color = KokuaColors.current.blue, modifier = Modifier.size(18.dp))
                    } else {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh models", tint = KokuaColors.current.textSecondary)
                    }
                }
            }
            if (refreshError != null) {
                Text(
                    text = refreshError,
                    style = MaterialTheme.typography.bodySmall,
                    color = KokuaColors.current.red,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                )
            }
            if (models.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = KokuaColors.current.surface,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.Search, contentDescription = null, tint = KokuaColors.current.textSecondary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Box(modifier = Modifier.weight(1f).padding(vertical = 11.dp)) {
                            if (query.isEmpty()) {
                                Text("Search models", style = MaterialTheme.typography.bodyLarge, color = KokuaColors.current.textTertiary)
                            }
                            BasicTextField(
                                value = query,
                                onValueChange = { query = it.take(80) },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(color = KokuaColors.current.text),
                                cursorBrush = SolidColor(KokuaColors.current.blue),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }, modifier = Modifier.size(30.dp)) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear search", tint = KokuaColors.current.textSecondary, modifier = Modifier.size(17.dp))
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            LazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(max = 520.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if ((sameAsChatLabel != null || extraFirstOption != null) && query.isBlank()) {
                    item {
                        val active = selectedId.isBlank()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .background(if (active) KokuaColors.current.blueSoft.copy(alpha = 0.55f) else Color.Transparent)
                                .clickable { onSelectExtra("") }
                                .padding(horizontal = 14.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(sameAsChatLabel ?: extraFirstOption ?: "", style = MaterialTheme.typography.titleMedium, color = KokuaColors.current.text)
                                Text("Uses whichever model is selected for chat", style = MaterialTheme.typography.bodySmall, color = KokuaColors.current.textSecondary)
                            }
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(if (active) KokuaColors.current.blue else Color.Transparent)
                                    .then(if (active) Modifier else Modifier.border(1.5.dp, KokuaColors.current.border, CircleShape)),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (active) Icon(Icons.Rounded.Check, contentDescription = null, tint = KokuaColors.current.onBlue, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
                if (models.isEmpty()) {
                    item {
                        EmptyState(
                            icon = Icons.Rounded.Refresh,
                            title = "No models yet",
                            body = "Connect an AI provider in Settings, then refresh to load the models available to you.",
                        )
                    }
                } else if (filtered.isEmpty()) {
                    item {
                        Text(
                            "No models match \"${query.trim()}\".",
                            style = MaterialTheme.typography.bodyMedium,
                            color = KokuaColors.current.textSecondary,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 16.dp),
                        )
                    }
                }
                items(filtered, key = { it.id }) { model ->
                    ModelRow(
                        model = model,
                        selected = selectedId.isNotBlank() && model.id == selectedId,
                        onClick = { onSelect(model) },
                    )
                }
            }
        }
    }
}
