package com.alishahabi.kokua.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "messages", indices = [Index("timestamp")])
data class ChatMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val role: String,
    val content: String,
    val timestamp: Long,
    val model: String? = null,
    /** True for messages Kōkua sent on its own after analysing new notifications/texts. */
    val proactive: Boolean = false,
    /** Legacy schema column: always "main" (side chats were removed; kept for DB migration compat). */
    @ColumnInfo(defaultValue = "main") val conversationId: String = "main",
    /** Local JPEG path for a photo the user attached to this message (app-private storage). */
    val attachmentPath: String? = null,
)

@Entity(tableName = "sms", indices = [Index(value = ["providerId"], unique = true), Index("date")])
data class SmsEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val providerId: String,
    val address: String,
    val body: String,
    val date: Long,
    /** 1 = inbox, 2 = sent */
    val type: Int,
)

@Entity(
    tableName = "notifications",
    indices = [Index(value = ["dedupeKey"], unique = true), Index("postTime"), Index("packageName")]
)
data class NotificationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val dedupeKey: String,
    val packageName: String,
    val appName: String,
    val title: String,
    val text: String,
    val postTime: Long,
    val category: String? = null,
    /** Processed by the proactive engine (either judged silent or acted on). */
    val analyzed: Boolean = false,
    val proactive: Boolean = false,
)

/**
 * Long-term memory fact.
 *
 * Add-only: facts are never silently overwritten. When a newer fact replaces an older one,
 * the older row is marked inactive (`active = false`, `supersededBy` points at the new row)
 * so retrieval prefers current state while history stays auditable.
 */
@Entity(tableName = "memories", indices = [Index("category"), Index("updatedAt"), Index("active")])
data class MemoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val text: String,
    val category: String,
    val importance: Int,
    val source: String,
    val entities: String = "",
    val embedding: ByteArray? = null,
    val active: Boolean = true,
    val supersededBy: Long? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val lastAccessedAt: Long = 0L,
    val accessCount: Int = 0,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is MemoryEntity) return false
        return id == other.id && text == other.text && updatedAt == other.updatedAt && active == other.active
    }

    override fun hashCode(): Int = id.hashCode() * 31 + text.hashCode()
}

/** Full-text index over active memories, maintained by MemoryRepository. */
@Fts4
@Entity(tableName = "memory_fts")
data class MemoryFts(
    @PrimaryKey @ColumnInfo(name = "rowid") val rowId: Long,
    val text: String,
    val entities: String,
)

@Entity(tableName = "activities", indices = [Index("timestamp"), Index("type")])
data class ActivityEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: String,
    val title: String,
    val detail: String = "",
    /** Optional reference: package name for notifications, address for SMS, model id for chat. */
    val ref: String = "",
    val timestamp: Long,
)
