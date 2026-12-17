package com.alishahabi.kokua.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ChatMessageEntity::class,
        SmsEntity::class,
        NotificationEntity::class,
        MemoryEntity::class,
        MemoryFts::class,
        ActivityEntity::class,
    ],
    version = 3,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun chatDao(): ChatDao
    abstract fun smsDao(): SmsDao
    abstract fun notificationDao(): NotificationDao
    abstract fun memoryDao(): MemoryDao
    abstract fun activityDao(): ActivityDao

    companion object {
        /** Legacy v2 migration: added conversationId (side chats were later removed; the column
         *  stays for schema compatibility and legacy rows outside 'main' are purged on open). */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN conversationId TEXT NOT NULL DEFAULT 'main'")
            }
        }

        /** Adds attachmentPath so chat messages can carry a locally stored photo. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN attachmentPath TEXT")
            }
        }

        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, "kokua.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .fallbackToDestructiveMigration()
                .addCallback(object : RoomDatabase.Callback() {
                    override fun onOpen(db: SupportSQLiteDatabase) {
                        // Side chats were removed: purge any legacy side-conversation rows so the
                        // single continuous chat only ever contains main-chat messages.
                        runCatching { db.execSQL("DELETE FROM messages WHERE conversationId != 'main'") }
                    }
                })
                .build()
    }
}
