package com.lanline.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ServerNodeEntity::class,
        ChatSessionEntity::class,
        ChatMessageEntity::class,
        PromptShortcutEntity::class,
        CustomThemeEntity::class,
        ChatFolderEntity::class,
    ],
    version = 10,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun serverNodeDao(): ServerNodeDao
    abstract fun chatSessionDao(): ChatSessionDao
    abstract fun chatMessageDao(): ChatMessageDao
    abstract fun promptShortcutDao(): PromptShortcutDao
    abstract fun customThemeDao(): CustomThemeDao
    abstract fun chatFolderDao(): ChatFolderDao

    companion object {
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE server_nodes ADD COLUMN routingMode TEXT NOT NULL DEFAULT 'AUTO'",
                )
            }
        }

        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE server_nodes ADD COLUMN localWifiUrl TEXT DEFAULT NULL",
                )
            }
        }

        val MIGRATION_3_4: Migration = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE chat_messages ADD COLUMN reasoningContent TEXT DEFAULT NULL",
                )
                db.execSQL(
                    "ALTER TABLE chat_messages ADD COLUMN activityLog TEXT DEFAULT NULL",
                )
                db.execSQL(
                    "ALTER TABLE chat_messages ADD COLUMN thinkingDurationMs INTEGER DEFAULT NULL",
                )
            }
        }

        val MIGRATION_4_5: Migration = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE server_nodes ADD COLUMN defaultSystemPrompt TEXT DEFAULT NULL",
                )
                db.execSQL(
                    "ALTER TABLE server_nodes ADD COLUMN defaultTemperature REAL DEFAULT NULL",
                )
                db.execSQL(
                    "ALTER TABLE server_nodes ADD COLUMN defaultMaxTokens INTEGER DEFAULT NULL",
                )
                db.execSQL(
                    "ALTER TABLE chat_sessions ADD COLUMN systemPromptOverride TEXT DEFAULT NULL",
                )
                db.execSQL(
                    "ALTER TABLE chat_sessions ADD COLUMN temperatureOverride REAL DEFAULT NULL",
                )
                db.execSQL(
                    "ALTER TABLE chat_sessions ADD COLUMN maxTokensOverride INTEGER DEFAULT NULL",
                )
                db.execSQL(
                    "ALTER TABLE chat_messages ADD COLUMN attachmentsJson TEXT DEFAULT NULL",
                )
            }
        }

        val MIGRATION_5_6: Migration = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `prompt_shortcuts` (
                        `id` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `promptText` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
            }
        }

        val MIGRATION_6_7: Migration = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `custom_themes` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `author` TEXT NOT NULL,
                        `description` TEXT NOT NULL,
                        `themeJson` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
            }
        }

        val MIGRATION_7_8: Migration = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `chat_folders` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `colorHex` TEXT DEFAULT NULL,
                        `isPinned` INTEGER NOT NULL DEFAULT 0,
                        `pinnedAt` INTEGER DEFAULT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "ALTER TABLE chat_sessions ADD COLUMN folderId TEXT DEFAULT NULL",
                )
                db.execSQL(
                    "ALTER TABLE chat_sessions ADD COLUMN isPinned INTEGER NOT NULL DEFAULT 0",
                )
                db.execSQL(
                    "ALTER TABLE chat_sessions ADD COLUMN pinnedAt INTEGER DEFAULT NULL",
                )
            }
        }

        val MIGRATION_8_9: Migration = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE chat_messages ADD COLUMN finishReason TEXT DEFAULT NULL",
                )
                db.execSQL(
                    "ALTER TABLE chat_messages ADD COLUMN promptTokens INTEGER DEFAULT NULL",
                )
                db.execSQL(
                    "ALTER TABLE chat_messages ADD COLUMN completionTokens INTEGER DEFAULT NULL",
                )
                db.execSQL(
                    "ALTER TABLE chat_messages ADD COLUMN generationDurationMs INTEGER DEFAULT NULL",
                )
            }
        }

        val MIGRATION_9_10: Migration = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE server_nodes ADD COLUMN wakeMacAddress TEXT DEFAULT NULL",
                )
                db.execSQL(
                    "ALTER TABLE server_nodes ADD COLUMN wakeWebhookUrl TEXT DEFAULT NULL",
                )
            }
        }

        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                "lanline.db",
            )
                .addMigrations(
                    MIGRATION_1_2,
                    MIGRATION_2_3,
                    MIGRATION_3_4,
                    MIGRATION_4_5,
                    MIGRATION_5_6,
                    MIGRATION_6_7,
                    MIGRATION_7_8,
                    MIGRATION_8_9,
                    MIGRATION_9_10,
                )
                .build()
    }
}
