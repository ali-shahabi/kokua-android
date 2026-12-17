package com.alishahabi.kokua

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.alishahabi.kokua.agent.AgentEvent
import com.alishahabi.kokua.agent.DemoAgent
import com.alishahabi.kokua.agent.LocalTools
import com.alishahabi.kokua.agent.WebTools
import com.alishahabi.kokua.api.obj
import com.alishahabi.kokua.api.str
import com.alishahabi.kokua.data.AppDatabase
import com.alishahabi.kokua.data.ChatMessageEntity
import com.alishahabi.kokua.data.EncryptedKeyStore
import com.alishahabi.kokua.data.SettingsStore
import com.alishahabi.kokua.device.SmsRepository
import com.alishahabi.kokua.memory.MemoryRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Verifies the distribution flavors' manifest and tool surface. Both flavors now restore the
 * Messages access with READ_SMS only (no RECEIVE_SMS / SmsReceiver), while per-flavor build
 * outputs stay available.
 */
@RunWith(AndroidJUnit4::class)
class DistributionFlavorTest {
    private lateinit var db: AppDatabase
    private lateinit var settings: SettingsStore
    private lateinit var tools: LocalTools

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        settings = SettingsStore(context, EncryptedKeyStore(context))
        settings.disconnect()
        tools = LocalTools(
            db = db,
            memoryRepository = MemoryRepository(db),
            smsRepository = SmsRepository(context, db),
            web = WebTools(),
            settings = settings,
        )
    }

    @After
    fun tearDown() = runBlocking {
        settings.disconnect()
        db.close()
    }

    private fun toolNames(): List<String> =
        tools.definitions.mapNotNull { it.obj("function")?.str("name") }

    @Test
    fun manifestRequestsReadSmsOnlyNotReceiveSms() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        val requested = info.requestedPermissions?.toSet().orEmpty()
        assertTrue(requested.contains(Manifest.permission.INTERNET))
        assertTrue(requested.contains(Manifest.permission.POST_NOTIFICATIONS))
        // Messages access is back: read-only SMS permission for both flavors.
        assertTrue(requested.contains(Manifest.permission.READ_SMS))
        assertFalse(requested.contains(Manifest.permission.RECEIVE_SMS))
        assertFalse(requested.contains(Manifest.permission.SEND_SMS))
        assertTrue(BuildConfig.SMS_INBOX)
    }

    @Test
    fun messageSearchToolIsAvailable() = runBlocking {
        val names = toolNames()
        assertTrue(names.contains("search_notifications"))
        assertTrue(names.contains("search_messages"))
        val result = tools.execute("search_messages", """{"limit":5}""")
        assertTrue(result.ok)
        assertEquals(0, result.title.indexOf("Searched messages"))
    }

    @Test
    fun demoAgentMessageRequestUsesSmsSearch() = runBlocking {
        val agent = DemoAgent(tools)
        val events = mutableListOf<AgentEvent>()
        val result = agent.respond(
            listOf(ChatMessageEntity(role = "user", content = "Summarize my recent messages", timestamp = 1L)),
        ) { events.add(it) }
        val traceNames = result.traces.map { it.name }
        assertTrue(traceNames.contains("search_messages"))
        assertFalse(traceNames.contains("search_notifications"))
    }
}
