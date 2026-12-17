package com.alishahabi.kokua.device

import android.content.ContentResolver
import android.content.Context
import android.provider.Telephony
import com.alishahabi.kokua.data.ActivityEntity
import com.alishahabi.kokua.data.ActivityTypes
import com.alishahabi.kokua.data.AppDatabase
import com.alishahabi.kokua.data.SmsEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Local index of the device SMS inbox/sent box. Nothing leaves the phone here. */
class SmsRepository(
    private val context: Context,
    private val db: AppDatabase,
) {
    suspend fun syncInbox(now: Long = System.currentTimeMillis()): Int = withContext(Dispatchers.IO) {
        if (!DeviceAccess.hasSmsPermission(context)) return@withContext 0
        val items = readRecentMessages(context.contentResolver, MAX_READ) ?: return@withContext 0
        if (items.isEmpty()) return@withContext 0
        val rowIds = runCatching { db.smsDao().insertAll(items) }.getOrDefault(emptyList())
        if (rowIds.size != items.size) return@withContext 0
        val fresh = items.filterIndexed { index, _ -> rowIds[index] != -1L }
        if (fresh.isEmpty()) return@withContext 0

        // Only recent arrivals become activity entries (a first bulk import would flood the feed).
        val recent = fresh.filter { it.date >= now - DAY_MS }.sortedByDescending { it.date }.take(8)
        if (recent.isNotEmpty()) {
            runCatching {
                db.activityDao().insertAll(
                    recent.map { sms ->
                        ActivityEntity(
                            type = ActivityTypes.MESSAGE,
                            title = if (sms.type == TYPE_SENT) "Text to ${sms.address}" else "Text from ${sms.address}",
                            detail = sms.body.take(180),
                            ref = sms.address,
                            timestamp = sms.date,
                        )
                    }
                )
            }
        }
        fresh.size
    }

    private fun readRecentMessages(resolver: ContentResolver, max: Int): List<SmsEntity>? {
        val projection = arrayOf(
            Telephony.Sms._ID,
            Telephony.Sms.ADDRESS,
            Telephony.Sms.BODY,
            Telephony.Sms.DATE,
            Telephony.Sms.TYPE,
        )
        val result = mutableListOf<SmsEntity>()
        runCatching {
            resolver.query(Telephony.Sms.CONTENT_URI, projection, null, null, "${Telephony.Sms.DATE} DESC")?.use { c ->
                val idCol = c.getColumnIndexOrThrow(Telephony.Sms._ID)
                val addressCol = c.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
                val bodyCol = c.getColumnIndexOrThrow(Telephony.Sms.BODY)
                val dateCol = c.getColumnIndexOrThrow(Telephony.Sms.DATE)
                val typeCol = c.getColumnIndexOrThrow(Telephony.Sms.TYPE)
                while (c.moveToNext() && result.size < max) {
                    val type = c.getInt(typeCol)
                    if (type != TYPE_INBOX && type != TYPE_SENT) continue
                    val body = c.getString(bodyCol)?.trim().orEmpty()
                    val address = c.getString(addressCol)?.trim().orEmpty().ifBlank { "Unknown" }
                    val date = c.getLong(dateCol)
                    if (body.isBlank() || date <= 0) continue
                    result.add(
                        SmsEntity(
                            providerId = c.getLong(idCol).toString(),
                            address = address,
                            body = body.take(1200),
                            date = date,
                            type = type,
                        )
                    )
                }
            }
        }.onFailure { return null }
        return result.reversed()
    }

    companion object {
        const val MAX_READ = 500
        const val TYPE_INBOX = Telephony.Sms.MESSAGE_TYPE_INBOX // 1
        const val TYPE_SENT = Telephony.Sms.MESSAGE_TYPE_SENT // 2
        private const val DAY_MS = 24 * 60 * 60 * 1000L
    }
}
