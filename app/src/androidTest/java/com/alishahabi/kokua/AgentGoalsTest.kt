package com.alishahabi.kokua

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.alishahabi.kokua.agent.AgentEvent
import com.alishahabi.kokua.agent.DemoAgent
import com.alishahabi.kokua.agent.KokuaAgent
import com.alishahabi.kokua.agent.LocalTools
import com.alishahabi.kokua.api.ApiMessage
import com.alishahabi.kokua.api.GoGateway
import com.alishahabi.kokua.api.StreamEvent
import com.alishahabi.kokua.api.UsageInfo
import com.alishahabi.kokua.api.arr
import com.alishahabi.kokua.api.int
import com.alishahabi.kokua.api.obj
import com.alishahabi.kokua.api.str
import com.alishahabi.kokua.data.AppDatabase
import com.alishahabi.kokua.data.ChatMessageEntity
import com.alishahabi.kokua.data.EncryptedKeyStore
import com.alishahabi.kokua.data.ModelInfo
import com.alishahabi.kokua.data.SettingsStore
import com.alishahabi.kokua.device.CaptureStatus
import com.alishahabi.kokua.device.SmsRepository
import com.alishahabi.kokua.memory.MemoryEngine
import com.alishahabi.kokua.memory.MemoryRepository
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

private class CapturingGateway : GoGateway {
    val streamCalls = mutableListOf<List<ApiMessage>>()
    val toolLists = mutableListOf<List<JsonObject>>()

    override suspend fun fetchModels(apiKey: String): List<ModelInfo> = emptyList()
    override suspend fun fetchUsage(apiKey: String): UsageInfo? = null
    override suspend fun complete(apiKey: String, model: String, messages: List<ApiMessage>, sessionId: String): String = "{}"
    override suspend fun streamChat(
        apiKey: String,
        model: String,
        messages: List<ApiMessage>,
        tools: List<JsonObject>,
        sessionId: String,
        onEvent: suspend (StreamEvent) -> Unit,
    ) {
        streamCalls.add(messages)
        toolLists.add(tools)
    }

    override suspend fun embed(apiKey: String, model: String, inputs: List<String>): List<FloatArray> =
        inputs.map { floatArrayOf(0.5f, 0.25f, 0f) }
}

@RunWith(AndroidJUnit4::class)
class AgentGoalsTest {
    private lateinit var db: AppDatabase
    private lateinit var settings: SettingsStore
    private lateinit var repository: MemoryRepository
    private lateinit var tools: LocalTools
    private lateinit var gateway: CapturingGateway

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        settings = SettingsStore(context, EncryptedKeyStore(context))
        settings.disconnect()
        repository = MemoryRepository(db)
        gateway = CapturingGateway()
        tools = LocalTools(
            db = db,
            memoryRepository = repository,
            smsRepository = SmsRepository(context, db),
            web = com.alishahabi.kokua.agent.WebTools(),
            settings = settings,
        )
    }

    @After
    fun tearDown() = runBlocking {
        settings.disconnect()
        db.close()
    }

    private suspend fun textOf(agent: DemoAgent, message: String): Pair<String, List<String>> {
        val events = mutableListOf<AgentEvent>()
        val result = agent.respond(
            listOf(ChatMessageEntity(role = "user", content = message, timestamp = 1L)),
        ) { events.add(it) }
        return result.text to result.traces.map { it.name }
    }

    @Test
    fun goalToolsCreateUpdateListAndDeleteGoals() = runBlocking {
        val names = tools.definitions.mapNotNull { it.obj("function")?.str("name") }
        assertTrue(names.containsAll(listOf("save_goal", "update_goal", "delete_goal", "list_goals")))

        val saved = tools.execute(
            "save_goal",
            """{"title":"Morning walks","details":"20 minutes after breakfast","section":"tracking"}""",
        )
        assertTrue(saved.ok)
        assertEquals("Added a goal", saved.title)
        val created = settings.state.value.goals.single()
        assertEquals("Morning walks", created.title)
        assertEquals("tracking", created.section)
        val savedJson = kotlinx.serialization.json.Json.parseToJsonElement(saved.modelContent) as JsonObject
        assertEquals("saved", savedJson.str("status"))
        assertEquals(created.id, savedJson.obj("goal")?.str("id"))

        val updated = tools.execute(
            "update_goal",
            """{"id":"${created.id}","title":"Evening walks","details":"Before dinner","section":"goal","done":true}""",
        )
        assertTrue(updated.ok)
        val afterUpdate = settings.state.value.goals.single()
        assertEquals("Evening walks", afterUpdate.title)
        assertEquals("Before dinner", afterUpdate.details)
        assertEquals("goal", afterUpdate.section)
        assertTrue(afterUpdate.done)

        val reopened = tools.execute("update_goal", """{"id":"${created.id}","done":false}""")
        assertTrue(reopened.ok)
        assertFalse(settings.state.value.goals.single().done)
        assertEquals("Evening walks", settings.state.value.goals.single().title)

        val listed = tools.execute("list_goals", "{}")
        assertTrue(listed.ok)
        val listedJson = kotlinx.serialization.json.Json.parseToJsonElement(listed.modelContent) as JsonObject
        assertEquals(1, listedJson.int("count") ?: -1)
        assertEquals(1, listedJson.arr("goals")?.size ?: -1)

        val missing = tools.execute("save_goal", """{"details":"no title"}""")
        assertFalse(missing.ok)

        val deleted = tools.execute("delete_goal", """{"id":"${created.id}"}""")
        assertTrue(deleted.ok)
        assertTrue(settings.state.value.goals.isEmpty())
        assertFalse(tools.execute("delete_goal", """{"id":"${created.id}"}""").ok)
        assertFalse(tools.execute("update_goal", """{"id":"nope","title":"x"}""").ok)
    }

    @Test
    fun demoAgentPlansGoalsAndDiscussesFeedPosts() = runBlocking {
        settings.addGoal("Fall family trip", "Compare weekend cabins nearby", "goal")
        settings.addGoal("Morning workout streak", "Next session at 7:00", "tracking")
        val agent = DemoAgent(tools)

        val (goalsReply, goalTraces) = textOf(agent, "Help me plan my goals")
        assertTrue(goalTraces.contains("list_goals"))
        assertTrue(goalsReply.contains("Fall family trip"))
        assertTrue(goalsReply.contains("Morning workout streak"))
        assertTrue(goalsReply.contains("Tracking now"))
        assertTrue(goalsReply.contains("Next step"))

        val (discussReply, _) = textOf(
            agent,
            "Tell me more about this: Your day, wrapped into one short brief. Ask Kōkua to summarize what arrived today — texts, notifications and anything that still needs a reply.",
        )
        assertTrue(discussReply.contains("Your day, wrapped into one short brief"))
        assertTrue(discussReply.contains("summarize what arrived today"))

        val (capabilities, _) = textOf(agent, "What can you help me with?")
        assertTrue(capabilities.contains("review your goals"))

        val remembered = tools.execute("save_memory", """{"text":"The user prefers morning meetings","category":"notes"}""")
        assertTrue(remembered.ok)
        val (rememberReply, _) = textOf(agent, "Remember that I prefer evening tea")
        assertTrue(rememberReply.contains("Library → MEMORY.md"))
    }

    @Test
    fun agentSystemPromptIncludesSoulAndGoalsAndExposesGoalTools() = runBlocking {
        settings.saveApiKey("oc_sk_emulator_test")
        settings.setDemoMode(false)
        settings.selectModel(ModelInfo(id = "test-chat", name = "Test Chat"))
        settings.setSoul("Be concise and kind.")
        val goal = settings.addGoal("Read 20 minutes a day", "Before bed", "goal")
        val agent = KokuaAgent(
            gateway = gateway,
            settings = settings,
            memoryRepository = repository,
            memoryEngine = MemoryEngine(gateway, repository, db, settings),
            db = db,
            tools = tools,
            captureStatus = { CaptureStatus() },
            clock = { 1_700_000_000_000L },
        )
        val result = agent.respond(
            listOf(ChatMessageEntity(role = "user", content = "Help me plan my goals", timestamp = 1L)),
        ) { }
        assertNotNull(result)
        val system = (gateway.streamCalls.single().first() as ApiMessage.System).content
        assertTrue(system.contains("## Your persona (SOUL.md)"))
        assertTrue(system.contains("Be concise and kind."))
        assertTrue(system.contains("## The user's goals (Goals tab)"))
        assertTrue(system.contains("[id: ${goal.id}] Read 20 minutes a day — Before bed"))
        assertTrue(system.contains("save_goal"))
        val toolNames = gateway.toolLists.single().mapNotNull { it.obj("function")?.str("name") }
        assertTrue(toolNames.containsAll(listOf("save_goal", "update_goal", "delete_goal", "list_goals")))
    }
}
