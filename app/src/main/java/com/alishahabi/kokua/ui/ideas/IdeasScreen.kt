package com.alishahabi.kokua.ui.ideas

import com.alishahabi.kokua.BuildConfig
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alishahabi.kokua.data.AppSettings
import com.alishahabi.kokua.di.AppContainer
import com.alishahabi.kokua.ui.components.MuseCircleButton
import com.alishahabi.kokua.ui.components.MuseTopBar
import com.alishahabi.kokua.ui.components.TelegramChromeLayout
import com.alishahabi.kokua.ui.components.SheetHandle
import com.alishahabi.kokua.ui.theme.KokuaColors

private data class Idea(
    val emoji: String,
    val title: String,
    val description: String,
    val prompt: String,
    val included: List<Pair<String, String>>,
)

/**
 * Ideas screen styled after the real Muse app: emoji-led suggestion rows separated by hairlines;
 * tapping one opens a detail sheet with "What's included" and a "Let's do it" button.
 */
@Composable
fun IdeasScreen(
    container: AppContainer,
    settings: AppSettings,
    onMenu: () -> Unit,
    onTryIdea: (String) -> Unit,
) {
    val capture by container.captureStatus.collectAsStateWithLifecycle()
    val memories by remember { container.db.memoryDao().observeActiveCount() }
        .collectAsStateWithLifecycle(initialValue = 0)
    val newToday = capture.smsToday + capture.notificationsToday
    val openGoals = settings.goals.count { !it.done }
    var openIdea by remember { mutableStateOf<Idea?>(null) }
    val c = KokuaColors.current

    val ideas = remember(newToday, capture.notificationsIndexed, capture.smsIndexed, memories, openGoals, settings.proactiveEnabled) {
        buildList {
            if (newToday > 0) {
                add(
                    Idea(
                        emoji = "👀",
                        title = "I can brief you on what arrived today",
                        description = if (BuildConfig.SMS_INBOX) "You have $newToday new notifications and texts since midnight. Ask me to pull out what actually needs you and what can wait."
                        else "You have $newToday new notifications since midnight. Ask me to pull out what actually needs you and what can wait.",
                        prompt = "What did I miss today?",
                        included = listOf(
                            "Today's briefing" to if (BuildConfig.SMS_INBOX) "Texts and notifications grouped by what needs you" else "Notifications grouped by what needs you",
                            "Action list" to "Replies and follow-ups worth sending",
                        ),
                    )
                )
            }
            add(
                Idea(
                    emoji = "💬",
                    title = if (BuildConfig.SMS_INBOX) "I can turn your texts into a quick to-do list" else "I can turn your notifications into a quick to-do list",
                    description = if (BuildConfig.SMS_INBOX) "I can read your recent messages and pull out appointments, times, addresses and anything that still needs a reply."
                    else "I can read your recent notifications and pull out appointments, times, addresses and anything that still needs a reply.",
                    prompt = if (BuildConfig.SMS_INBOX) "Summarize my recent messages" else "Summarize my recent notifications",
                    included = listOf(
                        "To-do list" to if (BuildConfig.SMS_INBOX) "Appointments, times and addresses pulled from messages" else "Appointments, times and addresses pulled from notifications",
                        "Draft replies" to "Short replies ready to send",
                    ),
                )
            )
            add(
                Idea(
                    emoji = "🧠",
                    title = "I can keep a running memory of what matters",
                    description = if (memories > 0) {
                        "You have $memories long-term ${if (memories == 1) "fact" else "facts"} saved. Ask me what I remember, or tell me something new to keep."
                    } else {
                        "Tell me things like \"Remember that I prefer morning meetings\" and I'll keep them for our next conversation."
                    },
                    prompt = "What do you remember about me?",
                    included = listOf(
                        "Memory recap" to "The facts Kōkua currently keeps about you",
                        "New memory" to "Save something new in one message",
                    ),
                )
            )
            add(
                Idea(
                    emoji = "🌐",
                    title = "I can look things up on the live web",
                    description = "Search the web, read pages in full and answer with clickable sources — useful for news, prices, weather, releases or fact-checking.",
                    prompt = "Search the web for OpenCode Go",
                    included = listOf(
                        "Web results" to "Live answers with clickable sources",
                        "Page summary" to "Readable highlights from the pages you open",
                    ),
                )
            )
            add(
                Idea(
                    emoji = "🎯",
                    title = "I can help you make progress on your goals",
                    description = if (openGoals > 0) {
                        "You're tracking $openGoals open ${if (openGoals == 1) "goal" else "goals"}. Ask me to break one into small next steps."
                    } else {
                        "Add a goal in the Goals tab and I'll help you break it into small, doable next steps."
                    },
                    prompt = "Help me plan my goals",
                    included = listOf(
                        "Goal plan" to "Break an open goal into small steps",
                        "Next actions" to "A short checklist you can keep",
                    ),
                )
            )
            add(
                Idea(
                    emoji = "🔔",
                    title = if (settings.proactiveEnabled) "I can watch for messages that need an answer" else "I can speak up when a notification matters",
                    description = if (BuildConfig.SMS_INBOX) "With proactive checks on, I read new notifications and texts quietly and only interrupt when something looks important — with a native notification if you want one."
                    else "With proactive checks on, I read new notifications quietly and only interrupt when something looks important — with a native notification if you want one.",
                    prompt = "What can you help me with?",
                    included = listOf(
                        "Quiet watching" to "Only important notifications interrupt you",
                        "Heads-up summary" to "A short message in chat when it matters",
                    ),
                )
            )
            add(
                Idea(
                    emoji = "📝",
                    title = "I can turn a messy note into a clear plan",
                    description = "Give me the details — dates, people, constraints — and I'll organise them into a short plan with next steps you can keep in chat.",
                    prompt = "Help me turn my notes into a plan",
                    included = listOf(
                        "Clear plan" to "Dates, people and constraints organised",
                        "Next steps" to "A checklist saved in the chat",
                    ),
                )
            )
        }
    }

    TelegramChromeLayout(
        modifier = Modifier.fillMaxSize(),
        header = {
            MuseTopBar(
                name = settings.avatarName,
                avatarStyle = settings.avatarStyle,
                avatarBackground = settings.avatarBackground,
                onMenu = onMenu,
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
                    text = "Ideas",
                    style = MaterialTheme.typography.headlineLarge.copy(fontSize = 30.sp, lineHeight = 38.sp),
                    color = c.text,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 6.dp),
                )
            }
            itemsIndexed(ideas) { index, idea ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { openIdea = idea }
                        .padding(horizontal = 20.dp, vertical = 15.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Text(
                        text = idea.emoji,
                        fontSize = 27.sp,
                        modifier = Modifier.width(46.dp).padding(top = 1.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = idea.title,
                            style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, lineHeight = 23.sp),
                            color = c.text,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = idea.description,
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 22.sp),
                            color = c.textSecondary,
                        )
                    }
                }
                if (index < ideas.lastIndex) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp)
                            .height(1.dp)
                            .background(c.divider)
                    )
                }
            }
        }
    }

    openIdea?.let { idea ->
        IdeaDetailSheet(
            idea = idea,
            onDismiss = { openIdea = null },
            onDoIt = {
                openIdea = null
                onTryIdea(idea.prompt)
            },
            onSaveGoal = {
                val title = idea.title.removePrefix("I can ").replaceFirstChar { it.uppercase() }
                container.settings.addGoal(title, idea.description.take(240), "goal")
                openIdea = null
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun IdeaDetailSheet(
    idea: Idea,
    onDismiss: () -> Unit,
    onDoIt: () -> Unit,
    onSaveGoal: () -> Unit,
) {
    val c = KokuaColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var moreOpen by remember { mutableStateOf(false) }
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
                .padding(horizontal = 20.dp)
                .padding(bottom = 18.dp),
        ) {
            Text(
                text = idea.title,
                style = MaterialTheme.typography.headlineSmall.copy(fontSize = 23.sp, lineHeight = 30.sp),
                color = c.text,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = idea.description,
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 24.sp),
                color = c.text,
            )
            Spacer(Modifier.height(16.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(c.divider))
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "What's included",
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp),
                    color = c.text,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                Icon(Icons.Rounded.Description, contentDescription = null, tint = c.textSecondary, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.height(8.dp))
            idea.included.forEach { (title, subtitle) ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(title, style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.5.sp), color = c.text, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(2.dp))
                        Text(subtitle, style = MaterialTheme.typography.bodySmall.copy(fontSize = 14.sp), color = c.textSecondary)
                    }
                    Spacer(Modifier.width(10.dp))
                    Box(
                        modifier = Modifier.size(24.dp).clip(CircleShape).background(c.blue),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.Check, contentDescription = null, tint = c.onBlue, modifier = Modifier.size(15.dp))
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box {
                    MuseCircleButton(
                        icon = Icons.Rounded.MoreHoriz,
                        contentDescription = "More options",
                        onClick = { moreOpen = true },
                        size = 52.dp,
                    )
                    DropdownMenu(expanded = moreOpen, onDismissRequest = { moreOpen = false }, containerColor = c.card) {
                        DropdownMenuItem(
                            text = { Text("Ask in chat", color = c.text) },
                            onClick = { moreOpen = false; onDoIt() },
                        )
                        DropdownMenuItem(
                            text = { Text("Save as goal", color = c.text) },
                            onClick = { moreOpen = false; onSaveGoal() },
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Surface(
                    onClick = onDoIt,
                    shape = RoundedCornerShape(50),
                    color = c.blue,
                    modifier = Modifier.weight(1f).height(52.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = c.onBlue, modifier = Modifier.size(19.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Let's do it", style = MaterialTheme.typography.labelLarge.copy(fontSize = 17.sp), color = c.onBlue, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}
