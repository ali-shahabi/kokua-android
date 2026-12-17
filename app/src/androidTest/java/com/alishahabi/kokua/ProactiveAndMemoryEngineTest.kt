package com.alishahabi.kokua

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.alishahabi.kokua.agent.ProactiveEngine
import com.alishahabi.kokua.api.ApiException
import com.alishahabi.kokua.api.ApiMessage
import com.alishahabi.kokua.api.GoGateway
import com.alishahabi.kokua.data.ActivityTypes
import com.alishahabi.kokua.data.AppDatabase
import com.alishahabi.kokua.data.EncryptedKeyStore
import com.alishahabi.kokua.data.ModelInfo
import com.alishahabi.kokua.data.NotificationEntity
import com.alishahabi.kokua.data.SettingsStore
import com.alishahabi.kokua.data.SmsEntity
import com.alishahabi.kokua.api.UsageInfo
import com.alishahabi.kokua.memory.MemoryEngine
import com.alishahabi.kokua.memory.MemoryRepository
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

private class FakeGateway : GoGateway {
    val completeCalls = mutableListOf<Triple<String, String, List<ApiMessage>>>()
    val streamCalls = mutableListOf<List<ApiMessage>>()
    val embedCalls = mutableListOf<List<String>>()
    var completeResponse: String = "{}"
    var failComplete: Exception? = null

    override suspend fun fetchModels(apiKey: String): List<ModelInfo> = emptyList()
    override suspend fun fetchUsage(apiKey: String): UsageInfo? = null
    override suspend fun complete(apiKey: String, model: String, messages: List<ApiMessage>, sessionId: String): String {
        completeCalls.add(Triple(apiKey, model, messages))
        failComplete?.let { throw it }
        return completeResponse
    }

    override suspend fun streamChat(apiKey: String, model: String, messages: List<ApiMessage>, tools: List<JsonObject>, sessionId: String, onEvent: suspend (com.alishahabi.kokua.api.StreamEvent) -> Unit) {
        streamCalls.add(messages)
    }

    override suspend fun embed(apiKey: String, model: String, inputs: List<String>): List<FloatArray> {
        embedCalls.add(inputs)
        return inputs.map { floatArrayOf(0.5f, 0.25f, 0f) }
    }
}

@RunWith(AndroidJUnit4::class)
class ProactiveAndMemoryEngineTest {
    private lateinit var db: AppDatabase
    private lateinit var settings: SettingsStore
    private lateinit var gateway: FakeGateway
    private lateinit var repository: MemoryRepository
    private var proactiveCallbacks = 0

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        settings = SettingsStore(context, EncryptedKeyStore(context))
        settings.disconnect()
        settings.saveApiKey("oc_sk_emulator_test")
        settings.setDemoMode(false)
        settings.selectModel(ModelInfo(id = "test-chat", name = "Test Chat"))
        settings.setProactiveEnabled(true)
        settings.setAutoMemory(true)
        settings.setLastProactiveSmsScan(System.currentTimeMillis())
        gateway = FakeGateway()
        repository = MemoryRepository(db)
        proactiveCallbacks = 0
    }

    @After
    fun tearDown() = runBlocking {
        settings.disconnect()
        db.close()
    }

    private fun proactiveEngine(now: () -> Long = { System.currentTimeMillis() }) = ProactiveEngine(
        gateway = gateway,
        db = db,
        memoryRepository = repository,
        settings = settings,
        onProactiveMessage = { _ -> proactiveCallbacks++ },
        clock = now,
    )

    private fun memoryEngine() = MemoryEngine(
        gateway = gateway,
        repository = repository,
        db = db,
        settings = settings,
    )

    private fun notification(
        id: Int,
        title: String,
        text: String,
        category: String? = "msg",
        time: Long = System.currentTimeMillis() - 30_000,
        pkg: String = "com.test.chat",
        app: String = "Chat",
    ) = NotificationEntity(
        dedupeKey = "key_$id",
        packageName = pkg,
        appName = app,
        title = title,
        text = text,
        postTime = time,
        category = category,
    )

    private suspend fun sms(id: Int, address: String, body: String, time: Long) {
        db.smsDao().insertAll(listOf(SmsEntity(providerId = "sms_$id", address = address, body = body, date = time, type = 1)))
    }

    private fun count(sql: String): Int = db.query(sql, null).use { c -> c.moveToFirst(); c.getInt(0) }

    @Test
    fun noiseIsFilteredBeforeAnyModelCall() = runBlocking {
        db.notificationDao().insertAll(
            listOf(
                notification(1, "50% off everything", "Flash sale ends tonight", category = "promo", pkg = "com.shop", app = "Shop"),
                notification(2, "Your code", "Your verification code is 482913", category = "msg", pkg = "com.bank", app = "Bank"),
                notification(3, "New game", "Install now", category = null, pkg = "com.android.vending", app = "Play Store"),
                notification(4, "Weekly digest", "Top stories for you", category = "recommendation", pkg = "com.news", app = "News"),
            )
        )
        val result = proactiveEngine().analyzePending()
        assertEquals(0, gateway.completeCalls.size)
        assertFalse(result.notified)
        assertTrue(db.notificationDao().unanalyzed().isEmpty())
    }

    @Test
    fun notifyWritesOneProactiveChatMessageThenStaysQuiet() = runBlocking {
        val now = System.currentTimeMillis()
        db.notificationDao().insert(
            notification(1, "Sara", "Can you pick up the kids at 5 today? Need a yes or no before 3.", time = now - 30_000)
        )
        gateway.completeResponse = """{"action":"notify","message":"Sara asked if you can pick up the kids at 5 today — she needs a yes or no before 3.","ref":"urgent message"}"""
        val engine = proactiveEngine()

        val result = engine.analyzePending()
        assertTrue(result.notified)
        assertEquals("Sara asked if you can pick up the kids at 5 today — she needs a yes or no before 3.", result.message)
        assertEquals(1, proactiveCallbacks)
        assertEquals(1, gateway.completeCalls.size)
        val (apiKey, model, messages) = gateway.completeCalls.single()
        assertEquals("oc_sk_emulator_test", apiKey)
        assertEquals("test-chat", model)
        assertTrue((messages[0] as ApiMessage.System).content.contains("proactive personal assistant"))
        val prompt = (messages[1] as ApiMessage.User).content
        assertTrue(prompt.contains("Sara"))
        assertTrue(prompt.contains("Can you pick up the kids at 5 today?"))

        val chat = db.chatDao().latest(10)
        assertEquals(1, chat.size)
        assertEquals("assistant", chat[0].role)
        assertTrue(chat[0].proactive)
        assertTrue(chat[0].content.startsWith("Sara asked"))
        assertEquals(1, count("SELECT COUNT(*) FROM activities WHERE type = '${ActivityTypes.PROACTIVE}'"))
        val stored = db.notificationDao().recent(5).single()
        assertTrue(stored.analyzed)
        assertTrue(stored.proactive)

        // Same notification is never processed twice
        val second = engine.analyzePending()
        assertFalse(second.notified)
        assertEquals(1, gateway.completeCalls.size)
        assertEquals(1, db.chatDao().count())
        assertEquals(1, proactiveCallbacks)

        // A silent verdict marks items consumed without writing to chat
        db.notificationDao().insert(notification(2, "Newsletter", "Weekly roundup", category = "email", time = System.currentTimeMillis() - 10_000))
        gateway.completeResponse = """{"action":"silent","message":""}"""
        val third = engine.analyzePending()
        assertFalse(third.notified)
        assertEquals(2, gateway.completeCalls.size)
        assertEquals(1, db.chatDao().count())
        assertTrue(db.notificationDao().unanalyzed().isEmpty())
    }

    @Test
    fun rateLimitAllowsTwoProactiveMessagesPerHourThenStops() = runBlocking {
        val now = System.currentTimeMillis()
        gateway.completeResponse = """{"action":"notify","message":"Sara needs an answer about pickup at 5."}"""
        val engine = proactiveEngine()
        db.notificationDao().insert(notification(1, "Sara", "Can you pick up at 5?", time = now - 50_000))
        assertTrue(engine.analyzePending().notified)
        db.notificationDao().insert(notification(2, "Sara", "Are you coming at 6?", time = now - 40_000))
        assertTrue(engine.analyzePending().notified)
        assertEquals(2, gateway.completeCalls.size)
        assertEquals(2, db.chatDao().proactiveCountSince(now - 3_600_000))

        db.notificationDao().insert(notification(3, "Sara", "One more thing?", time = now - 30_000))
        val limited = engine.analyzePending()
        assertFalse(limited.notified)
        assertTrue(limited.skipped)
        assertEquals(2, gateway.completeCalls.size) // no model call while rate limited
        assertTrue(db.notificationDao().unanalyzed().isEmpty()) // consumed so it is not replayed later
        assertEquals(2, db.chatDao().count())
    }

    @Test
    fun staleItemsAreNeverDeliveredLate() = runBlocking {
        val now = System.currentTimeMillis()
        db.notificationDao().insert(notification(1, "Sara", "Can you pick up at 5?", time = now - 20 * 60_000))
        gateway.completeResponse = """{"action":"notify","message":"Sara asked if you can pick up at 5."}"""
        val result = proactiveEngine().analyzePending()
        assertFalse(result.notified)
        assertEquals(0, gateway.completeCalls.size)
        assertTrue(db.notificationDao().unanalyzed().isEmpty())
        assertEquals(0, db.chatDao().count())
    }

    @Test
    fun disabledProactiveSettingConsumesPendingItemsWithoutCallingModel() = runBlocking {
        settings.setProactiveEnabled(false)
        db.notificationDao().insert(notification(1, "Sara", "Can you pick up at 5?"))
        val result = proactiveEngine().analyzePending()
        assertTrue(result.skipped)
        assertEquals(0, gateway.completeCalls.size)
        assertTrue(db.notificationDao().unanalyzed().isEmpty())
    }

    @Test
    fun failedProactiveCallLeavesItemsPendingForRetry() = runBlocking {
        val now = System.currentTimeMillis()
        db.notificationDao().insert(notification(1, "Sara", "Can you pick up at 5?", time = now - 5_000))
        gateway.failComplete = ApiException(503, "temporary outage")
        val first = proactiveEngine().analyzePending()
        assertEquals("temporary outage", first.error)
        assertEquals(1, db.notificationDao().unanalyzed().size)
        assertNotNull(first.error)
        gateway.failComplete = null
        gateway.completeResponse = """{"action":"notify","message":"Sara asked if you can pick up at 5 today."}"""
        val second = proactiveEngine().analyzePending()
        assertTrue(second.notified)
        assertEquals(1, db.chatDao().count())
    }

    @Test
    fun memoryScanExtractsFactsEmbedsThemAndSkipsIdleRuns() = runBlocking {
        val now = System.currentTimeMillis()
        settings.setLastMemoryScan(now - 10 * 60_000)
        sms(1, "+15551234567", "Don't forget your dentist appointment on Dec 18 at 15:00 with Dr. Ahmadi", now - 2 * 60_000)
        db.notificationDao().insert(
            notification(1, "Sara", "My birthday dinner is on Friday at 8!", category = "msg", time = now - 60_000)
        )
        gateway.completeResponse = """
            {"facts":[
              {"text":"The user has a dentist appointment on Dec 18 at 15:00 with Dr. Ahmadi","category":"routines","importance":4,"entities":["dentist","ahmadi"],"replaces":[]},
              {"text":"Sara's birthday dinner is on Friday at 8","category":"people","importance":3,"entities":["sara"],"replaces":[]},
              {"text":"Your verification code is 123456","category":"notes","importance":2,"entities":[],"replaces":[]}
            ]}
        """.trimIndent()
        val engine = memoryEngine()
        val result = engine.runScan()
        assertEquals(2, result.scanned)
        assertEquals(2, result.learned)
        assertNull(result.error)
        assertEquals(1, gateway.completeCalls.size)
        val active = repository.allActive()
        assertEquals(2, active.size)
        assertTrue(active.all { it.embedding != null })
        assertEquals(1, gateway.embedCalls.size)
        assertEquals(2, gateway.embedCalls.single().size)
        assertTrue(active.any { it.text.contains("dentist") && it.category == "routines" && it.importance == 4 })
        assertTrue(active.none { it.text.contains("verification code") })
        val cursor = settings.state.value.lastMemoryScan
        assertTrue(cursor > now - 10 * 60_000)

        // No new data -> no model call
        val idle = engine.runScan()
        assertEquals(0, idle.scanned)
        assertEquals(0, idle.learned)
        assertEquals(1, gateway.completeCalls.size)

        // A later failure keeps the cursor and records the error; the next run recovers
        settings.setLastMemoryScan(now - 60_000)
        sms(2, "+15557654321", "Dinner at ours on Friday?", now - 10_000)
        gateway.failComplete = ApiException(500, "model overloaded")
        val failed = engine.runScan()
        assertEquals(1, failed.scanned)
        assertEquals("model overloaded", failed.error)
        assertEquals(now - 60_000, settings.state.value.lastMemoryScan)
        assertEquals("model overloaded", settings.state.value.lastMemoryError)

        gateway.failComplete = null
        gateway.completeResponse = """{"facts":[{"text":"The user is invited to dinner on Friday","category":"notes","importance":2,"entities":[],"replaces":[]}]}"""
        val recovered = engine.runScan()
        assertEquals(1, recovered.learned)
        assertNull(recovered.error)
        assertEquals("", settings.state.value.lastMemoryError)
        assertEquals(3, repository.allActive().size)
    }

    @Test
    fun scanReplacementMarksOldFactInactive() = runBlocking {
        val now = System.currentTimeMillis()
        val oldId = repository.add("The user's dentist is Dr. Ahmadi on Valiasr Street", "notes", 3, "auto")!!
        settings.setLastMemoryScan(now - 5 * 60_000)
        sms(1, "+15551234567", "Dr. Ahmadi moved to Keshavarz Boulevard", now - 30_000)
        gateway.completeResponse = """{"facts":[{"text":"The user's dentist Dr. Ahmadi is now on Keshavarz Boulevard","category":"notes","importance":3,"entities":["ahmadi"],"replaces":[$oldId]}]}"""
        val result = memoryEngine().runScan()
        assertEquals(1, result.learned)
        val active = repository.allActive()
        assertTrue(active.none { it.id == oldId })
        assertEquals(1, active.size)
        val storedOld = db.memoryDao().byId(oldId)!!
        assertFalse(storedOld.active)
        assertNotNull(storedOld.supersededBy)
        assertEquals(1, count("SELECT COUNT(*) FROM activities WHERE type = '${ActivityTypes.MEMORY}' AND title = 'Updated a memory'"))
    }

    @Test
    fun compactionRollsOldTurnsIntoSummaryAndKeepsRecentVerbatim() = runBlocking {
        val now = System.currentTimeMillis()
        repeat(75) { i ->
            db.chatDao().insert(
                com.alishahabi.kokua.data.ChatMessageEntity(
                    role = if (i % 2 == 0) "user" else "assistant",
                    content = "Message number $i about the trip planning and other details",
                    timestamp = now - (75 - i) * 60_000L,
                )
            )
        }
        gateway.completeResponse = "Rolling summary: the user is planning a trip; several details were discussed."
        val engine = memoryEngine()
        assertTrue(engine.maybeCompact())
        val state = settings.state.value
        assertTrue(state.conversationSummary.startsWith("Rolling summary"))
        val maxId = db.chatDao().maxId()!!
        val summarized = state.summarizedUpToId
        assertEquals(maxId - 30, summarized)
        assertEquals(1, gateway.completeCalls.size)
        val prompt = (gateway.completeCalls.single().third[1] as ApiMessage.User).content
        assertTrue(prompt.contains("Message number 0"))
        assertFalse(prompt.contains("Message number 74"))

        // Only 30 unsummarized messages remain, below the threshold -> no second call
        assertFalse(engine.maybeCompact())
        assertEquals(1, gateway.completeCalls.size)
    }
}
