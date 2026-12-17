package com.alishahabi.kokua.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.automirrored.rounded.Feed
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.alishahabi.kokua.data.AppSettings
import com.alishahabi.kokua.data.MemoryCategories
import com.alishahabi.kokua.di.AppContainer
import com.alishahabi.kokua.ui.activity.ActivityScreen
import com.alishahabi.kokua.ui.chat.ChatScreen
import com.alishahabi.kokua.ui.chat.ChatViewModel
import com.alishahabi.kokua.ui.components.AutoDirectionText
import com.alishahabi.kokua.ui.components.MenuGlyph
import com.alishahabi.kokua.ui.components.MuseCircleButton
import com.alishahabi.kokua.ui.components.SheetHandle
import com.alishahabi.kokua.ui.feed.FeedScreen
import com.alishahabi.kokua.ui.goals.GoalsScreen
import com.alishahabi.kokua.ui.ideas.IdeasScreen
import com.alishahabi.kokua.ui.library.LibraryScreen
import com.alishahabi.kokua.ui.memory.MemoryScreen
import com.alishahabi.kokua.ui.memory.MemoryViewModel
import com.alishahabi.kokua.ui.onboarding.OnboardingScreen
import com.alishahabi.kokua.ui.settings.SettingsScreen
import com.alishahabi.kokua.ui.theme.KokuaColors
import com.alishahabi.kokua.ui.theme.KokuaTheme

private const val OVERLAY_NONE = ""
private const val OVERLAY_ACTIVITY = "activity"
private const val OVERLAY_SETTINGS = "settings"
private const val OVERLAY_MEMORY = "memory"

@Composable
fun KokuaRoot(container: AppContainer) {
    val settings by container.settings.state.collectAsStateWithLifecycle()
    val dark = when (settings.themeMode) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }
    KokuaTheme(darkTheme = dark) {
        val c = KokuaColors.current
        Box(modifier = Modifier.fillMaxSize().background(c.bg)) {
            if (!settings.ready) {
                OnboardingScreen(container, settings)
            } else {
                MainScaffold(container)
            }
        }
    }
}

@Composable
private fun MainScaffold(container: AppContainer) {
    val settings by container.settings.state.collectAsStateWithLifecycle()
    val unseen by container.unseenProactive.collectAsStateWithLifecycle()
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var overlay by rememberSaveable { mutableStateOf(OVERLAY_NONE) }
    // Remembers the overlay underneath the current one (e.g. Settings opened from Activity) so
    // system Back returns to the previous screen instead of jumping straight to the tabs.
    var overlayReturn by rememberSaveable { mutableStateOf(OVERLAY_NONE) }
    var drawerOpen by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    val chatViewModel: ChatViewModel = viewModel(factory = ChatViewModel.factory(container))
    val memoryViewModel: MemoryViewModel = viewModel(factory = MemoryViewModel.factory(container))
    val openChatSignal by container.openChatSignal.collectAsStateWithLifecycle()

    fun openOverlay(target: String) {
        overlayReturn = if (overlay == OVERLAY_NONE) OVERLAY_NONE else overlay
        overlay = target
    }

    fun closeOverlay() {
        overlay = overlayReturn
        overlayReturn = OVERLAY_NONE
    }

    fun clearOverlay() {
        overlay = OVERLAY_NONE
        overlayReturn = OVERLAY_NONE
    }

    // Opening the drawer must dismiss the soft keyboard (and drop composer focus) so it never
    // stays up over the drawer panel.
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    fun openDrawer() {
        keyboardController?.hide()
        focusManager.clearFocus(force = true)
        drawerOpen = true
    }

    // System Back: unwinds drawer → overlays (each overlay's own sub-pages handle Back first) →
    // non-Chat tabs → Chat. Disabled on the main screen, so Back there exits the app as usual.
    // Registered before the screens so their BackHandlers take priority.
    val canNavigateBack = drawerOpen || showSearch || overlay != OVERLAY_NONE || selectedTab != 0
    BackHandler(enabled = canNavigateBack) {
        when {
            showSearch -> showSearch = false
            drawerOpen -> drawerOpen = false
            overlay != OVERLAY_NONE -> closeOverlay()
            selectedTab != 0 -> selectedTab = 0
        }
    }

    LaunchedEffect(selectedTab, overlay, unseen) {
        if (selectedTab == 0 && overlay == OVERLAY_NONE && unseen > 0) container.markChatSeen()
    }
    // A tapped proactive notification asks the app to land on Chat.
    LaunchedEffect(openChatSignal) {
        if (openChatSignal > 0) {
            clearOverlay()
            selectedTab = 0
            container.markChatSeen()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (overlay == OVERLAY_NONE) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp)
                    .align(Alignment.TopCenter),
            ) {
                when (selectedTab) {
                    0 -> ChatScreen(
                        container = container,
                        settings = settings,
                        viewModel = chatViewModel,
                        onOpenActivity = { openOverlay(OVERLAY_ACTIVITY) },
                        onMenu = { openDrawer() },
                    )
                    1 -> FeedScreen(
                        container = container,
                        settings = settings,
                        onMenu = { openDrawer() },
                        onDiscuss = { item ->
                            selectedTab = 0
                            chatViewModel.sendMessage("Tell me more about this: ${item.title}. ${item.body}")
                        },
                    )
                    2 -> IdeasScreen(
                        container = container,
                        settings = settings,
                        onMenu = { openDrawer() },
                        onTryIdea = { prompt ->
                            selectedTab = 0
                            chatViewModel.sendMessage(prompt)
                        },
                    )
                    3 -> GoalsScreen(
                        container = container,
                        settings = settings,
                        onMenu = { openDrawer() },
                    )
                    else -> LibraryScreen(
                        container = container,
                        settings = settings,
                        onMenu = { openDrawer() },
                        onOpenMemory = { openOverlay(OVERLAY_MEMORY) },
                    )
                }
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .widthIn(max = 720.dp)
                    .align(Alignment.TopCenter),
            ) {
                when (overlay) {
                    OVERLAY_SETTINGS -> SettingsScreen(
                        container = container,
                        settings = settings,
                        onBack = { closeOverlay() },
                    )
                    OVERLAY_ACTIVITY -> ActivityScreen(
                        container = container,
                        settings = settings,
                        onOpenSettings = { openOverlay(OVERLAY_SETTINGS) },
                        onBack = { closeOverlay() },
                    )
                    OVERLAY_MEMORY -> MemoryScreen(
                        container = container,
                        settings = settings,
                        viewModel = memoryViewModel,
                        onBack = { closeOverlay() },
                    )
                }
            }
        }

        if (drawerOpen) {
            MuseDrawer(
                settings = settings,
                selectedTab = selectedTab,
                overlay = overlay,
                unseenProactive = unseen,
                onDismiss = { drawerOpen = false },
                onSelectTab = { index ->
                    selectedTab = index
                    clearOverlay()
                    drawerOpen = false
                },
                onOpenActivity = {
                    openOverlay(OVERLAY_ACTIVITY)
                    drawerOpen = false
                },
                onOpenSettings = {
                    openOverlay(OVERLAY_SETTINGS)
                    drawerOpen = false
                },
                onOpenSearch = {
                    drawerOpen = false
                    showSearch = true
                },
            )
        }
    }

    if (showSearch) {
        SearchSheet(
            container = container,
            settings = settings,
            onDismiss = { showSearch = false },
            onOpenMemory = {
                showSearch = false
                openOverlay(OVERLAY_MEMORY)
            },
        )
    }
}

@Composable
private fun MuseDrawer(
    settings: AppSettings,
    selectedTab: Int,
    overlay: String,
    unseenProactive: Int,
    onDismiss: () -> Unit,
    onSelectTab: (Int) -> Unit,
    onOpenActivity: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSearch: () -> Unit,
) {
    val c = KokuaColors.current
    val panelBg = if (c.dark) Color(0xFF0B0B0C) else Color.White
    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = if (c.dark) 0.55f else 0.32f))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss)
        )
        Surface(
            color = panelBg,
            shape = RoundedCornerShape(topEnd = 26.dp, bottomEnd = 26.dp),
            modifier = Modifier.fillMaxHeight().width(318.dp).align(Alignment.CenterStart),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(top = 6.dp),
            ) {
                Text(
                    text = settings.avatarName,
                    style = MaterialTheme.typography.headlineLarge.copy(fontSize = 29.sp),
                    color = c.text,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 20.dp, bottom = 12.dp),
                )
                DrawerLabel("TABS")
                DrawerRow(
                    icon = Icons.Rounded.ChatBubble,
                    label = "Chat",
                    selected = selectedTab == 0 && overlay == OVERLAY_NONE,
                    showDot = unseenProactive > 0,
                    onClick = { onSelectTab(0) },
                )
                DrawerRow(
                    icon = Icons.AutoMirrored.Rounded.Feed,
                    label = "Feed",
                    selected = selectedTab == 1 && overlay == OVERLAY_NONE,
                    onClick = { onSelectTab(1) },
                )
                DrawerRow(
                    icon = Icons.Rounded.Lightbulb,
                    label = "Ideas",
                    selected = selectedTab == 2 && overlay == OVERLAY_NONE,
                    onClick = { onSelectTab(2) },
                )
                DrawerRow(
                    icon = Icons.Rounded.CheckBox,
                    label = "Goals",
                    selected = selectedTab == 3 && overlay == OVERLAY_NONE,
                    onClick = { onSelectTab(3) },
                )
                DrawerRow(
                    icon = Icons.Rounded.Category,
                    label = "Library",
                    selected = selectedTab == 4 && overlay == OVERLAY_NONE,
                    onClick = { onSelectTab(4) },
                )
                Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp).height(1.dp).background(c.divider))
                DrawerLabel("MORE")
                DrawerRow(
                    icon = Icons.Rounded.Bolt,
                    label = "Activity & approvals",
                    selected = overlay == OVERLAY_ACTIVITY,
                    onClick = onOpenActivity,
                )
                Spacer(Modifier.weight(1f))
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MuseCircleButton(
                        icon = Icons.Rounded.Settings,
                        contentDescription = "Settings",
                        onClick = onOpenSettings,
                        size = 48.dp,
                    )
                    Spacer(Modifier.width(10.dp))
                    Surface(
                        onClick = onOpenSearch,
                        shape = RoundedCornerShape(50),
                        color = c.surface,
                        modifier = Modifier.weight(1f).height(48.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.Search, contentDescription = null, tint = c.textSecondary, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Search", style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp), color = c.textSecondary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DrawerLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp, letterSpacing = 1.sp),
        color = KokuaColors.current.textSecondary,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 22.dp, top = 6.dp, bottom = 6.dp),
    )
}

@Composable
private fun DrawerRow(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    showDot: Boolean = false,
) {
    val c = KokuaColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 1.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) c.surface else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) c.text else c.text,
                modifier = Modifier.size(22.dp),
            )
            if (showDot) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 3.dp, y = (-2).dp)
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(c.blue)
                )
            }
        }
        Spacer(Modifier.width(14.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp),
            color = c.text,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchSheet(
    container: AppContainer,
    settings: AppSettings,
    onDismiss: () -> Unit,
    onOpenMemory: () -> Unit,
) {
    val c = KokuaColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by remember { mutableStateOf("") }
    val memories by remember { container.db.memoryDao().observeActive() }
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val q = query.trim()
    val memoryHits = remember(q, memories) {
        if (q.length < 2) emptyList()
        else memories.filter { it.text.contains(q, true) || MemoryCategories.label(it.category).contains(q, true) }.take(6)
    }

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
                .heightIn(max = 560.dp)
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp),
        ) {
            Text("Search", style = MaterialTheme.typography.headlineSmall.copy(fontSize = 23.sp), color = c.text, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            Surface(shape = RoundedCornerShape(50), color = c.surface, modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Search, contentDescription = null, tint = c.textSecondary, modifier = Modifier.size(19.dp))
                    Spacer(Modifier.width(10.dp))
                    Box(modifier = Modifier.weight(1f).padding(vertical = 13.dp)) {
                        if (query.isEmpty()) {
                            Text("Search memories", style = MaterialTheme.typography.bodyLarge, color = c.textTertiary)
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it.take(120) },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(color = c.text),
                            cursorBrush = SolidColor(c.blue),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            LazyColumn(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(bottom = 8.dp)) {
                if (q.length < 2) {
                    item {
                        Text(
                            "Type at least two letters to search what ${settings.avatarName} remembers.",
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.5.sp, lineHeight = 19.sp),
                            color = c.textSecondary,
                            modifier = Modifier.padding(vertical = 10.dp),
                        )
                    }
                } else if (memoryHits.isEmpty()) {
                    item {
                        Text(
                            "No matches for \"$q\".",
                            style = MaterialTheme.typography.bodyMedium,
                            color = c.textSecondary,
                            modifier = Modifier.padding(vertical = 10.dp),
                        )
                    }
                }
                if (memoryHits.isNotEmpty()) {
                    item { DrawerLabel("MEMORIES") }
                    items(memoryHits, key = { "m_${it.id}" }) { memory ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(onClick = onOpenMemory)
                                .padding(horizontal = 4.dp, vertical = 9.dp),
                        ) {
                            Text(
                                MemoryCategories.label(memory.category),
                                style = MaterialTheme.typography.labelSmall,
                                color = c.blue,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(Modifier.height(2.dp))
                            AutoDirectionText(
                                text = memory.text,
                                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 21.sp),
                                color = c.text,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}
