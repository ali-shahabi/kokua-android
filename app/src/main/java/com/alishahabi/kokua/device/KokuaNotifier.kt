package com.alishahabi.kokua.device

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.alishahabi.kokua.MainActivity
import com.alishahabi.kokua.R

/**
 * Native Android notifications for Kōkua's proactive messages.
 * Uses a high-importance channel so a message that matters arrives as a heads-up notification;
 * tapping it opens the app straight on the Chat tab. No server/FCM is involved: the proactive
 * worker runs on-device and posts locally.
 */
class KokuaNotifier(private val context: Context) {

    fun ensureChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val channel = NotificationChannel(
            CHANNEL_PROACTIVE,
            "Kōkua updates",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Proactive messages when a text or notification needs your attention"
            enableVibration(true)
            setShowBadge(true)
        }
        nm.createNotificationChannel(channel)
    }

    /** True when the OS will actually show our notifications (permission granted + not blocked). */
    fun canNotify(): Boolean {
        if (DeviceAccess.needsPostNotificationPermission(context)) return false
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    fun notifyProactive(message: String, title: String) {
        if (!canNotify()) return
        ensureChannels()
        val body = message.trim().take(600)
        if (body.isEmpty()) return
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_CHAT, true)
        }
        val pending = PendingIntent.getActivity(
            context,
            REQ_OPEN_CHAT,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_PROACTIVE)
            .setSmallIcon(R.drawable.ic_stat_kokua)
            .setColor(ContextCompat.getColor(context, R.color.kokua_blue))
            .setContentTitle(title.ifBlank { "Kōkua" })
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setContentIntent(pending)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setWhen(System.currentTimeMillis())
            .setShowWhen(true)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(NOTIFICATION_PROACTIVE, notification) }
    }

    fun cancelProactive() {
        runCatching { NotificationManagerCompat.from(context).cancel(NOTIFICATION_PROACTIVE) }
    }

    companion object {
        const val CHANNEL_PROACTIVE = "kokua_proactive"
        const val EXTRA_OPEN_CHAT = "com.alishahabi.kokua.OPEN_CHAT"
        private const val NOTIFICATION_PROACTIVE = 4101
        private const val REQ_OPEN_CHAT = 4102
    }
}
