package com.alishahabi.kokua

import android.content.Context
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.alishahabi.kokua.data.AppDatabase
import com.alishahabi.kokua.data.ChatMessageEntity
import com.alishahabi.kokua.data.EncryptedKeyStore
import com.alishahabi.kokua.data.SettingsStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WorkspaceDataTest {
    @get:Rule
    val migrationHelper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        AppDatabase::class.java,
    )

    private lateinit var settings: SettingsStore

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        settings = SettingsStore(context, EncryptedKeyStore(context))
        settings.disconnect()
    }

    @After
    fun tearDown() {
        settings.disconnect()
    }

    @Test
    fun goalsSupportAddEditMoveDoneAndDelete() {
        val g = settings.addGoal("Morning walk", "20 minutes after breakfast", "tracking")
        assertEquals("tracking", g.section)
        assertEquals(1, settings.state.value.goals.size)

        settings.updateGoal(g.id, "Evening walk", "Before dinner", "goal")
        val updated = settings.state.value.goals.single()
        assertEquals("Evening walk", updated.title)
        assertEquals("goal", updated.section)

        settings.setGoalDone(g.id, true)
        assertTrue(settings.state.value.goals.single().done)
        settings.deleteGoal(g.id)
        assertTrue(settings.state.value.goals.isEmpty())
    }

    @Test
    fun approvalsResolveAndAreStored() {
        val approval = settings.addApproval("Checkout", "shop.test", "Buy a lamp", "$25", "Lamp", "https://shop.test/checkout")
        assertEquals("pending", settings.state.value.approvals.single().status)
        assertEquals("https://shop.test/checkout", settings.state.value.approvals.single().url)
        settings.resolveApproval(approval.id, true, executedAt = 1234L, executionNote = "Opened https://shop.test/checkout in browser")
        val resolved = settings.state.value.approvals.single()
        assertEquals("approved", resolved.status)
        assertEquals(1234L, resolved.executedAt)
        assertEquals("Opened https://shop.test/checkout in browser", resolved.executionNote)

        val sms = settings.addApproval(
            title = "Text Sara",
            description = "Send a text to Sara",
            action = "SMS",
            target = "+1 (555) 123-4567",
            body = "Running late",
        )
        assertEquals("sms", sms.action)
        assertEquals("+1 (555) 123-4567", sms.target)
        assertEquals("Running late", sms.body)
        settings.resolveApproval(sms.id, false)
        assertEquals("denied", settings.state.value.approvals.first { it.id == sms.id }.status)
        settings.clearResolvedApprovals()
        assertTrue(settings.state.value.approvals.isEmpty())

        val content = "- Day 1: drive to the coast and have a picnic lunch by the beach with the family."
        // Artifacts were removed from the app; approvals still resolve and clear.
    }

    @Test
    fun avatarStyleAndNameAreManagedBySettingsStore() {
        settings.setAvatarStyle("manu")
        assertEquals("manu", settings.state.value.avatarStyle)
        settings.setAvatarName("Manu")
        assertEquals("Manu", settings.state.value.avatarName)
        settings.setAvatarStyle("not-a-style")
        assertEquals("mark", settings.state.value.avatarStyle)
    }

    @Test
    fun mainChatQueriesIgnoreLegacySideConversationRows() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        try {
            val dao = db.chatDao()
            dao.insert(ChatMessageEntity(role = "user", content = "main message", timestamp = 1, attachmentPath = "/data/photo.jpg"))
            // A legacy row from the removed side-chat feature must never show up in the single chat.
            dao.insert(ChatMessageEntity(role = "user", content = "side message", timestamp = 2, conversationId = "side_1"))
            dao.insert(ChatMessageEntity(role = "assistant", content = "main reply", timestamp = 3))

            assertEquals(listOf("main message", "main reply"), dao.observeMain().first().map { it.content })
            assertEquals(listOf("main message", "main reply"), dao.latest(10).sortedBy { it.id }.map { it.content })
            assertEquals(listOf("main message", "main reply"), dao.after(0, 10).map { it.content })
            assertEquals(2, dao.count())
            assertEquals(listOf("/data/photo.jpg"), dao.attachmentMessages().map { it.attachmentPath })

            dao.clear()
            assertTrue(dao.observeMain().first().isEmpty())
            assertEquals(0, dao.count())
        } finally {
            db.close()
        }
    }

    @Test
    fun migration1To2PreservesMessagesAndDefaultsThemToMainChat() {
        val dbName = "migration-1-2-test.db"
        migrationHelper.createDatabase(dbName, 1).apply {
            execSQL("INSERT INTO messages(role, content, timestamp, model, proactive) VALUES ('user', 'old message', 1, NULL, 0)")
            close()
        }
        val migrated = migrationHelper.runMigrationsAndValidate(dbName, 2, true, AppDatabase.MIGRATION_1_2)
        migrated.query("SELECT content, conversationId FROM messages").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("old message", cursor.getString(0))
            assertEquals("main", cursor.getString(1))
        }
        migrated.close()
    }

    @Test
    fun multipleProviderKeysAndModelsAreStoredSeparately() {
        val s = settings
        s.disconnect()
        // Legacy single-argument key save stores an OpenCode Go key.
        s.saveApiKey("oc_sk_test")
        assertTrue(s.state.value.hasApiKey)
        assertEquals("opencode", s.state.value.activeProvider)
        assertEquals("oc_sk_test", s.apiKey())

        val openCodeModels = listOf(com.alishahabi.kokua.data.ModelInfo("deepseek-v4.1-flash", "DeepSeek V4.1 Flash"))
        s.setModels(openCodeModels)
        s.selectModel(openCodeModels.first())
        assertEquals("deepseek-v4.1-flash", s.state.value.modelId)

        // Adding a second provider keeps the first key and does not switch by itself.
        s.saveApiKey("openrouter", "sk-or-test")
        assertEquals(setOf("opencode", "openrouter"), s.state.value.connectedProviders)
        assertEquals("opencode", s.state.value.activeProvider)
        assertEquals("oc_sk_test", s.apiKey("opencode"))
        assertEquals("sk-or-test", s.apiKey("openrouter"))

        s.setActiveProvider("openrouter")
        assertTrue(s.state.value.hasApiKey)
        assertEquals("sk-or-test", s.apiKey())
        val routerModels = listOf(
            com.alishahabi.kokua.data.ModelInfo("deepseek/deepseek-chat-v3:free", "DeepSeek V3 (free)", free = true),
            com.alishahabi.kokua.data.ModelInfo("openai/gpt-4o-mini", "OpenAI: GPT-4o mini"),
        )
        s.setModels(routerModels)
        s.selectModel(routerModels[1])
        assertEquals("openai/gpt-4o-mini", s.state.value.modelId)
        assertEquals(2, s.state.value.models.size)

        // Per-provider model catalogs and selections are remembered when switching back.
        s.setActiveProvider("opencode")
        assertEquals("deepseek-v4.1-flash", s.state.value.modelId)
        assertEquals(1, s.state.value.models.size)
        s.setActiveProvider("openrouter")
        assertEquals("openai/gpt-4o-mini", s.state.value.modelId)
        assertEquals(2, s.state.value.models.size)

        // A memory model from another provider is cleared when switching.
        s.saveApiKey("openai", "sk-openai-test")
        s.saveApiKey("gemini", "AIza-test")
        assertEquals(4, s.state.value.connectedProviders.size)
        s.setActiveProvider("openai")
        val openAiModels = listOf(com.alishahabi.kokua.data.ModelInfo("gpt-4o-mini", "gpt-4o-mini"))
        s.setModels(openAiModels)
        s.selectModel(openAiModels.first())
        s.setActiveProvider("opencode")
        s.setMemoryModel("deepseek-v4.1-flash")
        assertEquals("deepseek-v4.1-flash", s.state.value.memoryModelId)
        s.setActiveProvider("openai")
        assertEquals("", s.state.value.memoryModelId)
        assertEquals("gpt-4o-mini", s.state.value.modelId)

        // Removing the active provider's key keeps other providers and marks the active one unconnected.
        s.removeApiKey("openai")
        assertEquals(setOf("opencode", "openrouter", "gemini"), s.state.value.connectedProviders)
        assertFalse(s.state.value.hasApiKey)
        assertEquals("sk-or-test", s.apiKey("openrouter"))

        // Switching to a connected provider restores readiness.
        s.setActiveProvider("gemini")
        assertTrue(s.state.value.hasApiKey)

        // Custom OpenAI-compatible provider: base URL persists and a blank API key is allowed.
        s.setCustomBaseUrl("https://api.example.com/v1")
        assertEquals("https://api.example.com/v1", s.state.value.customBaseUrl)
        s.saveApiKey("custom", "")
        s.setActiveProvider("custom")
        assertTrue(s.state.value.hasApiKey)
        assertTrue(s.state.value.hasKeyFor("custom"))

        // Reset clears every provider key, catalog and selection.
        s.disconnect()
        assertTrue(s.state.value.connectedProviders.isEmpty())
        assertFalse(s.state.value.hasApiKey)
        assertEquals("opencode", s.state.value.activeProvider)
        assertEquals("", s.state.value.customBaseUrl)
        assertTrue(s.state.value.modelsByProvider.isEmpty())
        assertTrue(s.state.value.modelIdsByProvider.isEmpty())
        assertEquals(null, s.apiKey("openrouter"))
    }

    @Test
    fun musePreferencesChatThemeAvatarSoulAndFeedArePersisted() {
        val s = settings
        s.disconnect()
        // Appearance
        s.setChatTheme("violet")
        assertEquals("violet", s.state.value.chatTheme)
        s.setChatTheme("not-a-theme")
        assertEquals("blue", s.state.value.chatTheme)
        s.setChatTheme("rose")
        s.setAvatarBackground("dark")
        assertEquals("dark", s.state.value.avatarBackground)

        // SOUL.md persona
        assertEquals(com.alishahabi.kokua.data.DEFAULT_SOUL_TEXT, s.state.value.soulText)
        s.setSoul("Be concise and kind.")
        assertEquals("Be concise and kind.", s.state.value.soulText)
        s.resetSoul()
        assertEquals(com.alishahabi.kokua.data.DEFAULT_SOUL_TEXT, s.state.value.soulText)

        // Voice input language defaults to Persian and can be changed; unknown values fall back.
        assertEquals("fa-IR", s.state.value.voiceLanguage)
        s.setVoiceLanguage("en-US")
        assertEquals("en-US", s.state.value.voiceLanguage)
        s.setVoiceLanguage("not-a-language")
        assertEquals("fa-IR", s.state.value.voiceLanguage)
        s.setVoiceLanguage("en-GB")
        assertEquals("en-GB", s.state.value.voiceLanguage)

        // Thinking effort: Default by default, selectable, unknown values fall back.
        assertEquals("default", s.state.value.thinkingEffort)
        s.setThinkingEffort("high")
        assertEquals("high", s.state.value.thinkingEffort)
        s.setThinkingEffort("not-an-effort")
        assertEquals("default", s.state.value.thinkingEffort)
        s.setThinkingEffort("medium")
        assertEquals("medium", s.state.value.thinkingEffort)

        // Feed instructions + items + likes
        assertEquals(com.alishahabi.kokua.data.DEFAULT_FEED_INSTRUCTIONS, s.state.value.feedInstructions)
        s.setFeedInstructions("Short tech news, no clickbait.")
        assertEquals("Short tech news, no clickbait.", s.state.value.feedInstructions)
        s.setFeedInstructions("   ")
        assertEquals(com.alishahabi.kokua.data.DEFAULT_FEED_INSTRUCTIONS, s.state.value.feedInstructions)
        val item = com.alishahabi.kokua.data.FeedItem(id = "f1", emoji = "📬", title = "Title", body = "Body", createdAt = 123L)
        s.setFeedItems(listOf(item))
        assertEquals(1, s.state.value.feedItems.size)
        s.toggleFeedLike("f1")
        assertTrue(s.state.value.feedItems.single().liked)
        s.toggleFeedLike("f1")
        assertFalse(s.state.value.feedItems.single().liked)
        s.clearFeed()
        assertTrue(s.state.value.feedItems.isEmpty())

        // Reset returns everything to defaults
        s.setChatTheme("amber")
        s.setFeedItems(listOf(item))
        s.setSoul("Custom soul")
        s.disconnect()
        assertEquals("blue", s.state.value.chatTheme)
        assertEquals("system", s.state.value.avatarBackground)
        assertEquals(com.alishahabi.kokua.data.DEFAULT_SOUL_TEXT, s.state.value.soulText)
        assertTrue(s.state.value.feedItems.isEmpty())
    }

    @Test
    fun migration2To3AddsAttachmentPathAndKeepsExistingMessages() {
        val dbName = "migration-2-3-test.db"
        migrationHelper.createDatabase(dbName, 2).apply {
            execSQL("INSERT INTO messages(role, content, timestamp, model, proactive, conversationId) VALUES ('user', 'photo message', 1, NULL, 0, 'main')")
            close()
        }
        val migrated = migrationHelper.runMigrationsAndValidate(dbName, 3, true, AppDatabase.MIGRATION_2_3)
        migrated.query("SELECT content, attachmentPath, conversationId FROM messages").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("photo message", cursor.getString(0))
            assertTrue(cursor.isNull(1))
            assertEquals("main", cursor.getString(2))
        }
        migrated.close()
    }
}
