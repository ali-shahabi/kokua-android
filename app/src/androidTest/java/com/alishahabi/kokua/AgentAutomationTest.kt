package com.alishahabi.kokua

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.alishahabi.kokua.agent.AgentEvent
import com.alishahabi.kokua.agent.DemoAgent
import com.alishahabi.kokua.agent.LocalTools
import com.alishahabi.kokua.api.arr
import com.alishahabi.kokua.api.int
import com.alishahabi.kokua.api.obj
import com.alishahabi.kokua.api.str
import com.alishahabi.kokua.data.AppDatabase
import com.alishahabi.kokua.data.ChatMessageEntity
import com.alishahabi.kokua.data.EncryptedKeyStore
import com.alishahabi.kokua.data.SettingsStore
import com.alishahabi.kokua.device.SmsRepository
import com.alishahabi.kokua.memory.MemoryRepository
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * Scheduled messages ("send me hi at 8 PM"): tool definitions, DemoAgent intent parsing,
 * SettingsStore persistence and cancellation.
 */
@RunWith(AndroidJUnit4::class)
class AgentAutomationTest {
    private lateinit var db: AppDatabase
    private lateinit var settings: SettingsStore
    private lateinit var tools: LocalTools
    private var changedCalls = 0
    private var fixedNow = 0L

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        settings = SettingsStore(context, EncryptedKeyStore(context))
        settings.disconnect()
        settings.state.value.automations.forEach { settings.deleteAutomation(it.id) }
        changedCalls = 0
        // Local noon so "8 PM" is always later today and "tomorrow 9:00" is unambiguous.
        fixedNow = Calendar.getInstance(TimeZone.getDefault(), Locale.US).apply {
            clear()
            set(2026, Calendar.DECEMBER, 15, 12, 0, 0)
        }.timeInMillis
        tools = LocalTools(
            db = db,
            memoryRepository = MemoryRepository(db),
            smsRepository = SmsRepository(context, db),
            clock = { fixedNow },
            web = com.alishahabi.kokua.agent.WebTools(),
            settings = settings,
            onAutomationsChanged = { changedCalls++ },
        )
    }

    @After
    fun tearDown() = runBlocking {
        settings.state.value.automations.forEach { settings.deleteAutomation(it.id) }
        settings.disconnect()
        db.close()
    }

    private suspend fun demoRespond(message: String): Pair<String, List<String>> {
        val events = mutableListOf<AgentEvent>()
        val result = DemoAgent(tools).respond(
            listOf(ChatMessageEntity(role = "user", content = message, timestamp = 1L)),
        ) { events.add(it) }
        return result.text to result.traces.map { it.name }
    }

    @Test
    fun scheduleMessageToolCreatesListsAndCancels() = runBlocking {
        val names = tools.definitions.mapNotNull { it.obj("function")?.str("name") }
        assertTrue(names.containsAll(listOf("schedule_message", "list_automations", "cancel_automation")))

        val result = tools.execute(
            "schedule_message",
            """{"message":"Hi Ali","in_minutes":5,"repeat":"once"}""",
        )
        assertTrue(result.ok)
        assertEquals("Scheduled a message", result.title)
        assertTrue(changedCalls >= 1)
        val item = settings.state.value.automations.single()
        assertEquals("Hi Ali", item.message)
        assertEquals(fixedNow + 5 * 60_000L, item.triggerAt)
        assertEquals("once", item.repeat)
        assertEquals("pending", item.status)

        val root = Json.parseToJsonElement(result.modelContent) as JsonObject
        assertEquals("scheduled", root.str("status"))
        assertEquals(item.id, root.str("id"))
        assertEquals(fixedNow + 5 * 60_000L, root["trigger_at_ms"]?.toString()?.toLongOrNull())

        val listed = tools.execute("list_automations", "{}")
        assertTrue(listed.ok)
        val listedJson = Json.parseToJsonElement(listed.modelContent) as JsonObject
        assertEquals(1, listedJson.int("count"))
        assertEquals("Hi Ali", listedJson.arr("scheduled")?.firstOrNull()?.let { (it as JsonObject).str("message") })

        val cancelled = tools.execute("cancel_automation", """{"id":"${item.id}"}""")
        assertTrue(cancelled.ok)
        assertEquals("Cancelled a scheduled message", cancelled.title)
        assertTrue(settings.state.value.automations.isEmpty())
        val emptyList = Json.parseToJsonElement(tools.execute("list_automations", "{}").modelContent) as JsonObject
        assertEquals(0, emptyList.int("count"))
    }

    @Test
    fun scheduleMessageRejectsInvalidOrPastInput() = runBlocking {
        val missingTime = tools.execute("schedule_message", """{"message":"Hi"}""")
        assertEquals(false, missingTime.ok)
        val badTime = tools.execute("schedule_message", """{"message":"Hi","time":"whenever"}""")
        assertEquals(false, badTime.ok)
        val missingMessage = tools.execute("schedule_message", """{"message":"  ","in_minutes":5}""")
        assertEquals(false, missingMessage.ok)
        // "today" time already in the past (local noon now, 8 AM requested today).
        val past = tools.execute("schedule_message", """{"message":"Hi","time":"today 08:00"}""")
        assertEquals(false, past.ok)
        assertTrue(settings.state.value.automations.isEmpty())
    }

    @Test
    fun demoAgentSchedulesAtTimeRelativeAndDaily() = runBlocking {
        // "Send me hi at 8 PM" → message "hi", today 20:00 local, once.
        val (firstText, firstTraces) = demoRespond("Send me hi at 8 PM")
        assertTrue(firstText.contains("Scheduled"))
        assertTrue(firstText.contains("8:00 PM"))
        assertTrue(firstTraces.contains("schedule_message"))
        val at8 = settings.state.value.automations.single()
        assertEquals("hi", at8.message)
        assertEquals("once", at8.repeat)
        val cal = Calendar.getInstance(TimeZone.getDefault(), Locale.US).apply { timeInMillis = at8.triggerAt }
        assertEquals(20, cal.get(Calendar.HOUR_OF_DAY))
        assertEquals(0, cal.get(Calendar.MINUTE))
        assertEquals(15, cal.get(Calendar.DAY_OF_MONTH))

        // "Remind me in 10 minutes to stretch" → message "stretch", now + 10 min.
        val (secondText, _) = demoRespond("Remind me in 10 minutes to stretch")
        assertTrue(secondText.contains("Scheduled"))
        val stretch = settings.state.value.automations.first { it.message == "stretch" }
        assertEquals(fixedNow + 10 * 60_000L, stretch.triggerAt)
        assertEquals("once", stretch.repeat)

        // "Message me every day at 9:00 AM" → daily "Hi" at 09:00.
        val (thirdText, _) = demoRespond("Message me every day at 9:00 AM")
        assertTrue(thirdText.contains("every day"))
        val daily = settings.state.value.automations.first { it.repeat == "daily" }
        assertEquals("Hi", daily.message)
        val dailyCal = Calendar.getInstance(TimeZone.getDefault(), Locale.US).apply { timeInMillis = daily.triggerAt }
        assertEquals(9, dailyCal.get(Calendar.HOUR_OF_DAY))

        // "Send me a note tomorrow at 1:00 PM" keeps the tomorrow day (1 PM is still later today, so only the explicit "tomorrow" yields Dec 16).
        val (fourthText, _) = demoRespond("Send me a note tomorrow at 1:00 PM")
        assertTrue(fourthText.contains("1:00 PM"))
        val tomorrow = settings.state.value.automations.first { item ->
            val cal = Calendar.getInstance(TimeZone.getDefault(), Locale.US).apply { timeInMillis = item.triggerAt }
            cal.get(Calendar.HOUR_OF_DAY) == 13 && cal.get(Calendar.MINUTE) == 0
        }
        val tomorrowCal = Calendar.getInstance(TimeZone.getDefault(), Locale.US).apply { timeInMillis = tomorrow.triggerAt }
        assertEquals(16, tomorrowCal.get(Calendar.DAY_OF_MONTH))
        assertEquals("Hi", tomorrow.message)

        assertNotNull(settings.state.value.automations.firstOrNull { it.status == "pending" })
    }

    @Test
    fun markDeliveredMarksOnceSentAndAdvancesDaily() {
        val once = settings.addAutomation("Hi", fixedNow + 60_000L, "once")
        val markedOnce = settings.markAutomationDelivered(once.id, firedAt = fixedNow + 61_000L)
        assertNotNull(markedOnce)
        assertEquals("sent", markedOnce!!.status)
        assertEquals(fixedNow + 61_000L, markedOnce.firedAt)

        val daily = settings.addAutomation("Daily hi", fixedNow + 60_000L, "daily")
        val markedDaily = settings.markAutomationDelivered(daily.id, firedAt = fixedNow + 61_000L)
        assertNotNull(markedDaily)
        assertEquals("pending", markedDaily!!.status)
        assertEquals(fixedNow + 60_000L + 86_400_000L, markedDaily.triggerAt)

        settings.deleteAutomation(daily.id)
        assertTrue(settings.state.value.automations.none { it.id == daily.id })
    }
}
