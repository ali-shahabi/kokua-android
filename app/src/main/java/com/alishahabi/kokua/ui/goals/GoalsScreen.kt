package com.alishahabi.kokua.ui.goals

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alishahabi.kokua.data.AppSettings
import com.alishahabi.kokua.data.GoalItem
import com.alishahabi.kokua.di.AppContainer
import com.alishahabi.kokua.ui.components.CardSurface
import com.alishahabi.kokua.ui.components.EmptyState
import com.alishahabi.kokua.ui.components.IconCircleButton
import com.alishahabi.kokua.ui.components.MuseCircleButton
import com.alishahabi.kokua.ui.components.MuseTopBar
import com.alishahabi.kokua.ui.components.TelegramChromeLayout
import com.alishahabi.kokua.ui.components.PillSegmented
import com.alishahabi.kokua.ui.components.PrimaryButton
import com.alishahabi.kokua.ui.components.SheetHandle
import com.alishahabi.kokua.ui.theme.KokuaColors

/**
 * Goals screen styled after Muse's Goals sheet: "Tracking" (green) and "Goals" (blue) sections
 * with rounded-square checkboxes, title + subtitle rows, overflow menus and "Show N more".
 */
@Composable
fun GoalsScreen(container: AppContainer, settings: AppSettings, onMenu: () -> Unit) {
    var showEditor by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<GoalItem?>(null) }
    var editorCategory by remember { mutableStateOf<String?>(null) }
    var topMenu by remember { mutableStateOf(false) }

    val goals = settings.goals
    val tracking = goals.filter { it.section == "tracking" && !it.done }
    val openGoals = goals.filter { it.section != "tracking" && !it.done }
    val done = goals.filter { it.done }

    val c = KokuaColors.current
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
                            contentDescription = "Goals options",
                            onClick = { topMenu = true },
                            size = 52.dp,
                        )
                        DropdownMenu(expanded = topMenu, onDismissRequest = { topMenu = false }, containerColor = c.card) {
                            DropdownMenuItem(
                                text = { Text("New goal", color = c.text) },
                                onClick = { topMenu = false; editing = null; editorCategory = null; showEditor = true },
                            )
                            DropdownMenuItem(
                                text = { Text("New tracking item", color = c.text) },
                                onClick = {
                                    topMenu = false
                                    editing = GoalItem(id = "", title = "", section = "tracking", createdAt = 0L)
                                    editorCategory = null
                                    showEditor = true
                                },
                            )
                        }
                    }
                },
            )
        },
    ) { padding ->
        val titleStyle = MaterialTheme.typography.headlineLarge.copy(fontSize = 30.sp, lineHeight = 38.sp)
        if (goals.isEmpty()) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 20.dp,
                    end = 20.dp,
                    top = padding.calculateTopPadding() + 10.dp,
                    bottom = padding.calculateBottomPadding() + 28.dp,
                ),
            ) {
                item(key = "title_empty") {
                    Text(text = "Goals", style = titleStyle, color = c.text, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 4.dp))
                }
                item(key = "empty") {
                    EmptyState(
                        icon = Icons.Rounded.Flag,
                        title = "No goals yet",
                        body = "Add a goal to track progress, or ask Kōkua in chat to help you plan one.",
                    )
                }
                item(key = "create_empty") {
                    CreateGoalSection(
                        onAdd = { category ->
                            editing = null
                            editorCategory = category
                            showEditor = true
                        },
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 20.dp,
                    end = 12.dp,
                    top = padding.calculateTopPadding() + 10.dp,
                    bottom = padding.calculateBottomPadding() + 24.dp,
                ),
            ) {
                item(key = "title") {
                    Text(text = "Goals", style = titleStyle, color = c.text, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 4.dp))
                }
                if (tracking.isNotEmpty()) {
                    item(key = "sec_tracking") {
                        GoalSection(
                            label = "Tracking",
                            color = KokuaColors.current.green,
                            soft = KokuaColors.current.greenSoft,
                            items = tracking,
                            sectionKey = "tracking",
                            onAdd = { editing = null; editorCategory = null; showEditor = true },
                            onToggle = { container.settings.setGoalDone(it.id, !it.done) },
                            onEdit = { editing = it; showEditor = true },
                            onDelete = { container.settings.deleteGoal(it.id) },
                            onMove = { container.settings.updateGoal(it.id, it.title, it.details, if (it.section == "tracking") "goal" else "tracking") },
                        )
                    }
                }
                if (openGoals.isNotEmpty()) {
                    item(key = "sec_goals") {
                        if (tracking.isNotEmpty()) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(top = 10.dp, bottom = 14.dp)
                                    .height(1.dp)
                                    .background(KokuaColors.current.divider)
                            )
                        }
                        GoalSection(
                            label = "Goals",
                            color = KokuaColors.current.blue,
                            soft = KokuaColors.current.blueSoft,
                            items = openGoals,
                            sectionKey = "goal",
                            onAdd = { editing = null; editorCategory = null; showEditor = true },
                            onToggle = { container.settings.setGoalDone(it.id, !it.done) },
                            onEdit = { editing = it; showEditor = true },
                            onDelete = { container.settings.deleteGoal(it.id) },
                            onMove = { container.settings.updateGoal(it.id, it.title, it.details, if (it.section == "tracking") "goal" else "tracking") },
                        )
                    }
                }
                if (done.isNotEmpty()) {
                    item(key = "sec_done") {
                        if (tracking.isNotEmpty() || openGoals.isNotEmpty()) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(top = 10.dp, bottom = 14.dp)
                                    .height(1.dp)
                                    .background(KokuaColors.current.divider)
                            )
                        }
                        GoalSection(
                            label = "Done",
                            color = KokuaColors.current.textSecondary,
                            soft = KokuaColors.current.surfaceStrong,
                            items = done,
                            sectionKey = "done",
                            onToggle = { container.settings.setGoalDone(it.id, !it.done) },
                            onEdit = { editing = it; showEditor = true },
                            onDelete = { container.settings.deleteGoal(it.id) },
                            onMove = null,
                            onAdd = null,
                        )
                    }
                }
                item(key = "create_goal") {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 18.dp, bottom = 6.dp)
                            .height(1.dp)
                            .background(c.divider)
                    )
                    CreateGoalSection(
                        onAdd = { category ->
                            editing = null
                            editorCategory = category
                            showEditor = true
                        },
                    )
                }
            }
        }
    }

    if (showEditor) {
        val target = editing
        GoalEditorSheet(
            initial = target?.takeIf { it.id.isNotBlank() },
            category = editorCategory,
            onDismiss = { showEditor = false },
            onSave = { title, details, section ->
                if (target == null || target.id.isBlank()) container.settings.addGoal(title, details, section)
                else container.settings.updateGoal(target.id, title, details, section)
                showEditor = false
            },
        )
    }
}

private val GOAL_CATEGORIES = listOf(
    "Health" to Icons.Rounded.Favorite,
    "Relationships" to Icons.Rounded.People,
    "Career" to Icons.Rounded.Work,
    "Learning" to Icons.Rounded.School,
    "Finance" to Icons.Rounded.Savings,
)

@Composable
private fun CreateGoalSection(onAdd: (String) -> Unit, modifier: Modifier = Modifier) {
    val c = KokuaColors.current
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = "Create a goal",
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp),
            color = c.text,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(top = 14.dp, bottom = 4.dp),
        )
        GOAL_CATEGORIES.forEach { (label, icon) ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onAdd(label) }
                    .padding(vertical = 11.dp, horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(icon, contentDescription = null, tint = c.textSecondary, modifier = Modifier.size(23.dp))
                Spacer(Modifier.width(14.dp))
                Text(label, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp), color = c.text, modifier = Modifier.weight(1f))
                Icon(Icons.Rounded.Add, contentDescription = "Add $label goal", tint = c.textSecondary, modifier = Modifier.size(22.dp))
            }
        }
    }
}

@Composable
private fun GoalSection(
    label: String,
    color: Color,
    soft: Color,
    items: List<GoalItem>,
    sectionKey: String,
    onAdd: (() -> Unit)?,
    onToggle: (GoalItem) -> Unit,
    onEdit: (GoalItem) -> Unit,
    onDelete: (GoalItem) -> Unit,
    onMove: ((GoalItem) -> Unit)?,
) {
    var expanded by rememberSaveable(sectionKey) { mutableStateOf(false) }
    val visible = if (expanded) items else items.take(3)
    val hidden = items.size - visible.size

    Column(modifier = Modifier.fillMaxWidth()) {
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier.size(22.dp).clip(CircleShape).background(soft),
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(9.dp).clip(CircleShape).background(color))
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.5.sp),
                color = color,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            if (onAdd != null) {
                IconCircleButton(
                    icon = Icons.Rounded.Add,
                    contentDescription = "Add to $label",
                    onClick = onAdd,
                    size = 36.dp,
                    background = Color.Transparent,
                    tint = KokuaColors.current.textSecondary,
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        visible.forEach { goal ->
            GoalRow(
                goal = goal,
                onToggle = { onToggle(goal) },
                onEdit = { onEdit(goal) },
                onDelete = { onDelete(goal) },
                onMove = onMove?.let { { it(goal) } },
            )
        }
        if (hidden > 0) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { expanded = true }
                    .padding(vertical = 12.dp, horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Apps,
                    contentDescription = null,
                    tint = KokuaColors.current.textSecondary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "Show $hidden more",
                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp),
                    color = KokuaColors.current.textSecondary,
                )
            }
        } else if (expanded && items.size > 3) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { expanded = false }
                    .padding(vertical = 10.dp, horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Show less",
                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
                    color = KokuaColors.current.textSecondary,
                )
            }
        }
    }
}

@Composable
private fun GoalRow(
    goal: GoalItem,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onMove: (() -> Unit)?,
) {
    var menu by remember { mutableStateOf(false) }
    val c = KokuaColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        // Muse-style rounded-square checkbox
        Box(
            modifier = Modifier
                .padding(top = 2.dp)
                .size(27.dp)
                .clip(RoundedCornerShape(8.dp))
                .then(
                    if (goal.done) Modifier.background(c.blue)
                    else Modifier.border(2.dp, c.textSecondary, RoundedCornerShape(8.dp))
                )
                .clickable(onClick = onToggle),
            contentAlignment = Alignment.Center,
        ) {
            if (goal.done) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "Mark as not done",
                    tint = c.onBlue,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onEdit)
                .padding(end = 4.dp),
        ) {
            Text(
                text = goal.title,
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp),
                color = if (goal.done) c.textTertiary else c.text,
                fontWeight = FontWeight.SemiBold,
                textDecoration = if (goal.done) TextDecoration.LineThrough else null,
                maxLines = 2,
            )
            if (goal.details.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = goal.details,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 21.sp),
                    color = c.textSecondary,
                    maxLines = 3,
                )
            }
        }
        Box {
            IconButton(onClick = { menu = true }, modifier = Modifier.size(30.dp)) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = "Goal options",
                    tint = c.textSecondary,
                    modifier = Modifier.size(20.dp),
                )
            }
            DropdownMenu(
                expanded = menu,
                onDismissRequest = { menu = false },
                containerColor = c.card,
            ) {
                DropdownMenuItem(
                    text = { Text("Edit", color = c.text) },
                    onClick = { menu = false; onEdit() },
                )
                if (onMove != null) {
                    DropdownMenuItem(
                        text = { Text(if (goal.section == "tracking") "Move to Goals" else "Move to Tracking", color = c.text) },
                        onClick = { menu = false; onMove() },
                    )
                }
                DropdownMenuItem(
                    text = { Text(if (goal.done) "Reopen" else "Mark as done", color = c.text) },
                    onClick = { menu = false; onToggle() },
                )
                DropdownMenuItem(
                    text = { Text("Delete", color = c.red) },
                    onClick = { menu = false; onDelete() },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GoalEditorSheet(
    initial: GoalItem?,
    category: String?,
    onDismiss: () -> Unit,
    onSave: (String, String, String) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var title by remember { mutableStateOf(initial?.title ?: "") }
    var details by remember { mutableStateOf(initial?.details ?: "") }
    var section by remember { mutableStateOf(initial?.section ?: "goal") }
    val c = KokuaColors.current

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
                .imePadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
        ) {
            Text(
                text = when {
                    initial != null -> "Edit goal"
                    category != null -> "New ${category.lowercase()} goal"
                    else -> "New goal"
                },
                style = MaterialTheme.typography.headlineSmall.copy(fontSize = 25.sp),
                color = c.text,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "Give it a short title and a line of context. Tracking is for things in motion; Goals is for what you're aiming at.",
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.5.sp, lineHeight = 19.sp),
                color = c.textSecondary,
            )
            Spacer(Modifier.height(16.dp))
            CardSurface(color = c.surface, border = false, corner = 20.dp, modifier = Modifier.fillMaxWidth()) {
                Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp).heightIn(min = 54.dp)) {
                    if (title.isEmpty()) {
                        Text("Goal title", style = MaterialTheme.typography.bodyLarge, color = c.textTertiary)
                    }
                    BasicTextField(
                        value = title,
                        onValueChange = { if (it.length <= 120) title = it },
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = c.text, fontWeight = FontWeight.SemiBold),
                        cursorBrush = SolidColor(c.blue),
                        maxLines = 2,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            CardSurface(color = c.surface, border = false, corner = 20.dp, modifier = Modifier.fillMaxWidth()) {
                Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp).heightIn(min = 64.dp)) {
                    if (details.isEmpty()) {
                        Text("Details (optional)", style = MaterialTheme.typography.bodyLarge, color = c.textTertiary)
                    }
                    BasicTextField(
                        value = details,
                        onValueChange = { if (it.length <= 240) details = it },
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = c.text),
                        cursorBrush = SolidColor(c.blue),
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            Text("Section", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
            Spacer(Modifier.height(8.dp))
            PillSegmented(
                options = listOf("Tracking", "Goals"),
                selectedIndex = if (section == "tracking") 0 else 1,
                onSelect = { section = if (it == 0) "tracking" else "goal" },
            )
            Spacer(Modifier.height(20.dp))
            PrimaryButton(
                text = if (initial == null) "Add goal" else "Save changes",
                onClick = { onSave(title.trim(), details.trim(), section) },
                enabled = title.trim().length >= 2,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
