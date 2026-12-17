package com.alishahabi.kokua.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ChatDao {
    /** The one continuous chat. Legacy side-chat rows (if any survive) are never shown. */
    @Query("SELECT * FROM messages WHERE conversationId = 'main' ORDER BY id ASC")
    fun observeMain(): Flow<List<ChatMessageEntity>>

    /** Newest messages of the continuous chat (used by proactive context and compaction). */
    @Query("SELECT * FROM messages WHERE conversationId = 'main' ORDER BY id DESC LIMIT :limit")
    suspend fun latest(limit: Int): List<ChatMessageEntity>

    @Query("SELECT * FROM messages WHERE conversationId = 'main' AND id > :afterId ORDER BY id ASC LIMIT :limit")
    suspend fun after(afterId: Long, limit: Int): List<ChatMessageEntity>

    @Query("SELECT COUNT(*) FROM messages WHERE conversationId = 'main'")
    suspend fun count(): Int

    @Query("SELECT COUNT(*) FROM messages WHERE conversationId = 'main' AND proactive = 1 AND timestamp >= :since")
    suspend fun proactiveCountSince(since: Long): Int

    @Query("SELECT MAX(id) FROM messages WHERE conversationId = 'main'")
    suspend fun maxId(): Long?

    @Insert
    suspend fun insert(message: ChatMessageEntity): Long

    @Query("SELECT * FROM messages WHERE conversationId = 'main' AND attachmentPath IS NOT NULL ORDER BY id DESC LIMIT 120")
    suspend fun attachmentMessages(): List<ChatMessageEntity>

    @Query("DELETE FROM messages")
    suspend fun clear()
}

@Dao
interface SmsDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(items: List<SmsEntity>): List<Long>

    @Query("SELECT COUNT(*) FROM sms")
    fun observeCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM sms")
    suspend fun count(): Int

    @Query("SELECT COUNT(*) FROM sms WHERE date >= :since")
    suspend fun countSince(since: Long): Int

    @Query("SELECT MAX(date) FROM sms")
    suspend fun latestDate(): Long?

    @Query(
        """SELECT * FROM sms
           WHERE (:query IS NULL OR body LIKE '%' || :query || '%' OR address LIKE '%' || :query || '%')
             AND (:contact IS NULL OR address LIKE '%' || :contact || '%')
             AND (:since IS NULL OR date >= :since)
             AND (:until IS NULL OR date <= :until)
           ORDER BY date DESC LIMIT :limit"""
    )
    suspend fun search(
        query: String?,
        contact: String?,
        since: Long?,
        until: Long?,
        limit: Int,
    ): List<SmsEntity>

    @Query("SELECT * FROM sms WHERE date > :after ORDER BY date ASC LIMIT :limit")
    suspend fun newerThan(after: Long, limit: Int): List<SmsEntity>

    @Query("DELETE FROM sms")
    suspend fun clear()
}

@Dao
interface NotificationDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(item: NotificationEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(items: List<NotificationEntity>)

    @Query("SELECT COUNT(*) FROM notifications")
    fun observeCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM notifications")
    suspend fun count(): Int

    @Query("SELECT COUNT(*) FROM notifications WHERE postTime >= :since")
    suspend fun countSince(since: Long): Int

    @Query(
        """SELECT * FROM notifications
           WHERE (:query IS NULL OR title LIKE '%' || :query || '%' OR text LIKE '%' || :query || '%' OR appName LIKE '%' || :query || '%')
             AND (:app IS NULL OR appName LIKE '%' || :app || '%' OR packageName LIKE '%' || :app || '%')
             AND (:since IS NULL OR postTime >= :since)
             AND (:until IS NULL OR postTime <= :until)
           ORDER BY postTime DESC LIMIT :limit"""
    )
    suspend fun search(
        query: String?,
        app: String?,
        since: Long?,
        until: Long?,
        limit: Int,
    ): List<NotificationEntity>

    @Query("SELECT * FROM notifications WHERE postTime > :after ORDER BY postTime ASC LIMIT :limit")
    suspend fun newerThan(after: Long, limit: Int): List<NotificationEntity>

    @Query("SELECT * FROM notifications ORDER BY postTime DESC LIMIT :limit")
    suspend fun recent(limit: Int): List<NotificationEntity>

    @Query("SELECT * FROM notifications WHERE analyzed = 0 ORDER BY postTime ASC LIMIT :limit")
    suspend fun unanalyzed(limit: Int = 60): List<NotificationEntity>

    @Query("UPDATE notifications SET analyzed = 1, proactive = :proactive WHERE id IN (:ids)")
    suspend fun markAnalyzed(ids: List<Long>, proactive: Boolean)

    @Query("DELETE FROM notifications")
    suspend fun clear()
}

@Dao
interface MemoryDao {
    @Query("SELECT * FROM memories WHERE active = 1 ORDER BY importance DESC, updatedAt DESC")
    fun observeActive(): Flow<List<MemoryEntity>>

    @Query("SELECT * FROM memories WHERE active = 1 ORDER BY importance DESC, updatedAt DESC LIMIT :limit")
    suspend fun topActive(limit: Int): List<MemoryEntity>

    @Query("SELECT * FROM memories WHERE active = 1 ORDER BY updatedAt DESC")
    suspend fun allActive(): List<MemoryEntity>

    @Query("SELECT * FROM memories WHERE id = :id LIMIT 1")
    suspend fun byId(id: Long): MemoryEntity?

    @Query("SELECT * FROM memories WHERE id IN (:ids)")
    suspend fun byIds(ids: List<Long>): List<MemoryEntity>

    @Query("SELECT * FROM memories ORDER BY updatedAt DESC")
    suspend fun allIncludingInactive(): List<MemoryEntity>

    @Query("SELECT COUNT(*) FROM memories WHERE active = 1")
    fun observeActiveCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM memories WHERE active = 1")
    suspend fun activeCount(): Int

    @Insert
    suspend fun insert(memory: MemoryEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFts(fts: MemoryFts)

    @Query("DELETE FROM memory_fts WHERE rowid = :rowId")
    suspend fun deleteFts(rowId: Long)

    @Update
    suspend fun update(memory: MemoryEntity)

    @Update
    suspend fun updateAll(memories: List<MemoryEntity>)

    @Query("DELETE FROM memories WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM memories WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)

    @Query("DELETE FROM memories")
    suspend fun clear()

    @Query("DELETE FROM memory_fts")
    suspend fun clearFts()

    @Query(
        """SELECT rowid FROM memory_fts
           WHERE memory_fts MATCH :matchQuery
           LIMIT :limit"""
    )
    suspend fun searchFts(matchQuery: String, limit: Int = 60): List<Long>

    @Query("UPDATE memories SET lastAccessedAt = :now, accessCount = accessCount + 1 WHERE id IN (:ids)")
    suspend fun touch(ids: List<Long>, now: Long)
}

@Dao
interface ActivityDao {
    @Query("SELECT * FROM activities ORDER BY timestamp DESC, id DESC LIMIT :limit")
    fun observeRecent(limit: Int = 300): Flow<List<ActivityEntity>>

    @Insert
    suspend fun insert(activity: ActivityEntity): Long

    @Insert
    suspend fun insertAll(items: List<ActivityEntity>)

    @Query("SELECT COUNT(*) FROM activities WHERE timestamp >= :since")
    suspend fun countSince(since: Long): Int

    @Query("DELETE FROM activities")
    suspend fun clear()
}
