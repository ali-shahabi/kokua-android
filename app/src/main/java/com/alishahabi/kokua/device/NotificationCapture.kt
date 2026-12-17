package com.alishahabi.kokua.device

import android.app.Notification
import android.app.Person
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.service.notification.StatusBarNotification
import com.alishahabi.kokua.data.ActivityEntity
import com.alishahabi.kokua.data.ActivityTypes
import com.alishahabi.kokua.data.AppDatabase
import com.alishahabi.kokua.data.NotificationEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Process-local binding state maintained by [KokuaNotificationListener]. */
object ListenerBinding {
    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected.asStateFlow()
    fun set(value: Boolean) { _connected.value = value }
}

/**
 * Turns posted notifications into compact local rows (never full RemoteViews) and writes
 * them to Room. Runs on the app-wide coroutine scope so the listener callback returns fast.
 */
class NotificationCapture(
    private val context: Context,
    private val db: AppDatabase,
    private val scope: CoroutineScope,
    private val onCaptured: () -> Unit,
) {
    private val packageManager: PackageManager get() = context.packageManager

    fun handle(sbn: StatusBarNotification) {
        val parsed = parse(sbn) ?: return
        scope.launch {
            val inserted = runCatching { db.notificationDao().insert(parsed.notification) }.getOrDefault(-1L)
            if (inserted != -1L) {
                runCatching {
                    db.activityDao().insert(
                        ActivityEntity(
                            type = ActivityTypes.NOTIFICATION,
                            title = parsed.notification.title.ifBlank { parsed.notification.appName },
                            detail = parsed.notification.text.take(180),
                            ref = parsed.notification.packageName,
                            timestamp = parsed.notification.postTime,
                        )
                    )
                }
                onCaptured()
            }
        }
    }

    data class Parsed(val notification: NotificationEntity, val appLabel: String)

    fun parse(sbn: StatusBarNotification, now: Long = System.currentTimeMillis()): Parsed? {
        if (sbn.packageName == context.packageName) return null
        val n = sbn.notification ?: return null
        val extras = n.extras ?: return null
        val flags = n.flags
        if (flags and Notification.FLAG_GROUP_SUMMARY != 0) return null
        if (flags and Notification.FLAG_ONGOING_EVENT != 0) return null

        val rawTitle = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val conversationTitle = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()?.trim().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val textLines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
            ?.joinToString(" · ") { it.toString().trim() }?.trim().orEmpty()
        val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.trim().orEmpty()
        // MessagingStyle notifications (WhatsApp, Telegram, Google Messages, ...) on recent Android
        // versions may only carry their conversation in EXTRA_MESSAGES instead of EXTRA_TEXT.
        val messaging = extractMessaging(extras)
        val body = listOf(bigText, text, textLines, subText).firstOrNull { it.isNotBlank() }
            ?: messaging.lines.joinToString(" · ").takeIf { it.isNotBlank() }.orEmpty()
        val title = rawTitle.ifBlank { conversationTitle.ifBlank { messaging.title } }
        if (title.isBlank() && body.isBlank()) return null
        // Skip silent/group-noise entries with neither text nor title.
        val appName = appLabel(sbn.packageName)
        val postTime = if (sbn.postTime > 0) sbn.postTime else now
        val textHash = (title + "|" + body).hashCode()
        val dedupeKey = "${sbn.packageName}|${sbn.key}|$postTime|$textHash"
        // (dedupe keeps a repeated post of the exact same content out of the local index)
        return Parsed(
            notification = NotificationEntity(
                dedupeKey = dedupeKey,
                packageName = sbn.packageName,
                appName = appName,
                title = title.take(200),
                text = body.take(600),
                postTime = postTime,
                category = n.category,
            ),
            appLabel = appName,
        )
    }

    private data class MessagingText(val title: String, val lines: List<String>)

    /** Pulls sender/text pairs out of Notification.EXTRA_MESSAGES / EXTRA_HISTORIC_MESSAGES. */
    @Suppress("DEPRECATION")
    private fun extractMessaging(extras: Bundle): MessagingText {
        val raw = extras.getParcelableArray(Notification.EXTRA_MESSAGES)
            ?: extras.getParcelableArray(Notification.EXTRA_HISTORIC_MESSAGES)
            ?: return MessagingText("", emptyList())
        val lines = mutableListOf<String>()
        var lastSender = ""
        for (item in raw.takeLast(4)) {
            val bundle = item as? Bundle ?: continue
            val text = bundle.getCharSequence("text")?.toString()?.trim().orEmpty()
            if (text.isBlank()) continue
            val sender = when (val value = bundle.get("sender")) {
                is Person -> value.name?.toString().orEmpty()
                is CharSequence -> value.toString()
                else -> ""
            }.trim()
            if (sender.isNotEmpty()) lastSender = sender
            lines += if (sender.isNotEmpty() && sender != text) "$sender: $text" else text
        }
        return MessagingText(lastSender, lines)
    }

    private fun appLabel(packageName: String): String = runCatching {
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            packageManager.getApplicationInfo(packageName, 0)
        }
        packageManager.getApplicationLabel(info).toString()
    }.getOrNull()?.takeIf { it.isNotBlank() } ?: packageName.substringAfterLast('.').replaceFirstChar { it.uppercase() }
}

class KokuaNotificationListener : android.service.notification.NotificationListenerService() {
    override fun onListenerConnected() {
        super.onListenerConnected()
        ListenerBinding.set(true)
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        ListenerBinding.set(false)
    }

    override fun onDestroy() {
        ListenerBinding.set(false)
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        val app = application as? com.alishahabi.kokua.KokuaApp ?: return
        app.container.notificationCapture.handle(sbn)
    }
}
