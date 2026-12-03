package com.lanline.app

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.lanline.app.data.local.AppDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy
import java.sql.Connection
import java.sql.DriverManager

/**
 * Pure-JVM SQLite migration suite that exercises every hand-written Room migration from
 * schema version 1 through version 9 against a real SQLite engine, ensuring existing user
 * data survives every upgrade and final table schemas match Room's @Entity definitions.
 */
class AppDatabaseMigrationTest {

    private data class ColumnSpec(
        val name: String,
        val type: String,
        val notNull: Boolean,
    )

    @Test
    fun `migrates real SQLite database cleanly from v1 through v9 preserving data and schema`() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { conn ->
            createV1Schema(conn)

            // Seed realistic v1 user records before running any migrations.
            conn.createStatement().use { st ->
                st.executeUpdate(
                    """
                    INSERT INTO server_nodes (id, name, baseUrl, cachedModelsJson, lastCheckedAt, createdAt, updatedAt)
                    VALUES ('n1', 'Home LM Studio', 'http://192.168.1.50:1234/v1', '["qwen2.5-32b"]', 1000, 1000, 1000)
                    """.trimIndent(),
                )
                st.executeUpdate(
                    """
                    INSERT INTO chat_sessions (id, title, nodeId, nodeNameSnapshot, modelName, createdAt, updatedAt)
                    VALUES ('s1', 'First chat', 'n1', 'Home LM Studio', 'qwen2.5-32b', 1000, 1000)
                    """.trimIndent(),
                )
                st.executeUpdate(
                    """
                    INSERT INTO chat_messages (id, sessionId, role, content, status, errorMessage, createdAt, orderIndex)
                    VALUES ('m1', 's1', 'USER', 'Hello local model', 'COMPLETE', NULL, 1000, 0)
                    """.trimIndent(),
                )
            }

            val migrations: List<Migration> = listOf(
                AppDatabase.MIGRATION_1_2,
                AppDatabase.MIGRATION_2_3,
                AppDatabase.MIGRATION_3_4,
                AppDatabase.MIGRATION_4_5,
                AppDatabase.MIGRATION_5_6,
                AppDatabase.MIGRATION_6_7,
                AppDatabase.MIGRATION_7_8,
                AppDatabase.MIGRATION_8_9,
                AppDatabase.MIGRATION_9_10,
            )

            // Ensure chain is contiguous from 1 -> 10 with no skipped or out-of-order steps.
            assertEquals(1, migrations.first().startVersion)
            assertEquals(10, migrations.last().endVersion)
            migrations.zipWithNext().forEach { (prev, next) ->
                assertEquals(prev.endVersion, next.startVersion)
            }

            val supportDb = jdbcBackedSupportDatabase(conn)
            migrations.forEach { migration ->
                migration.migrate(supportDb)
            }

            // 1. Verify original v1 data survived intact with expected column defaults.
            conn.createStatement().use { st ->
                st.executeQuery(
                    "SELECT name, routingMode, localWifiUrl, wakeMacAddress, wakeWebhookUrl FROM server_nodes WHERE id = 'n1'",
                ).use { rs ->
                    assertTrue(rs.next())
                    assertEquals("Home LM Studio", rs.getString("name"))
                    assertEquals("AUTO", rs.getString("routingMode"))
                    assertNull(rs.getString("localWifiUrl"))
                    assertNull(rs.getString("wakeMacAddress"))
                    assertNull(rs.getString("wakeWebhookUrl"))
                }
                st.executeQuery("SELECT title, folderId, isPinned, pinnedAt FROM chat_sessions WHERE id = 's1'").use { rs ->
                    assertTrue(rs.next())
                    assertEquals("First chat", rs.getString("title"))
                    assertNull(rs.getString("folderId"))
                    assertEquals(0, rs.getInt("isPinned"))
                    assertNull(rs.getObject("pinnedAt"))
                }
                st.executeQuery(
                    """
                    SELECT content, reasoningContent, attachmentsJson, finishReason, promptTokens, completionTokens, generationDurationMs
                    FROM chat_messages WHERE id = 'm1'
                    """.trimIndent(),
                ).use { rs ->
                    assertTrue(rs.next())
                    assertEquals("Hello local model", rs.getString("content"))
                    assertNull(rs.getString("reasoningContent"))
                    assertNull(rs.getString("attachmentsJson"))
                    assertNull(rs.getString("finishReason"))
                    assertNull(rs.getObject("promptTokens"))
                    assertNull(rs.getObject("completionTokens"))
                    assertNull(rs.getObject("generationDurationMs"))
                }
            }

            // 2. Verify all 6 final tables match Room @Entity column schemas.
            assertTableColumns(
                conn,
                "server_nodes",
                listOf(
                    ColumnSpec("id", "TEXT", true),
                    ColumnSpec("name", "TEXT", true),
                    ColumnSpec("baseUrl", "TEXT", true),
                    ColumnSpec("cachedModelsJson", "TEXT", true),
                    ColumnSpec("lastCheckedAt", "INTEGER", false),
                    ColumnSpec("createdAt", "INTEGER", true),
                    ColumnSpec("updatedAt", "INTEGER", true),
                    ColumnSpec("routingMode", "TEXT", true),
                    ColumnSpec("localWifiUrl", "TEXT", false),
                    ColumnSpec("defaultSystemPrompt", "TEXT", false),
                    ColumnSpec("defaultTemperature", "REAL", false),
                    ColumnSpec("defaultMaxTokens", "INTEGER", false),
                    ColumnSpec("wakeMacAddress", "TEXT", false),
                    ColumnSpec("wakeWebhookUrl", "TEXT", false),
                ),
            )
            assertTableColumns(
                conn,
                "chat_sessions",
                listOf(
                    ColumnSpec("id", "TEXT", true),
                    ColumnSpec("title", "TEXT", true),
                    ColumnSpec("nodeId", "TEXT", false),
                    ColumnSpec("nodeNameSnapshot", "TEXT", true),
                    ColumnSpec("modelName", "TEXT", true),
                    ColumnSpec("createdAt", "INTEGER", true),
                    ColumnSpec("updatedAt", "INTEGER", true),
                    ColumnSpec("systemPromptOverride", "TEXT", false),
                    ColumnSpec("temperatureOverride", "REAL", false),
                    ColumnSpec("maxTokensOverride", "INTEGER", false),
                    ColumnSpec("folderId", "TEXT", false),
                    ColumnSpec("isPinned", "INTEGER", true),
                    ColumnSpec("pinnedAt", "INTEGER", false),
                ),
            )
            assertTableColumns(
                conn,
                "chat_messages",
                listOf(
                    ColumnSpec("id", "TEXT", true),
                    ColumnSpec("sessionId", "TEXT", true),
                    ColumnSpec("role", "TEXT", true),
                    ColumnSpec("content", "TEXT", true),
                    ColumnSpec("status", "TEXT", true),
                    ColumnSpec("errorMessage", "TEXT", false),
                    ColumnSpec("createdAt", "INTEGER", true),
                    ColumnSpec("orderIndex", "INTEGER", true),
                    ColumnSpec("reasoningContent", "TEXT", false),
                    ColumnSpec("activityLog", "TEXT", false),
                    ColumnSpec("thinkingDurationMs", "INTEGER", false),
                    ColumnSpec("attachmentsJson", "TEXT", false),
                    ColumnSpec("finishReason", "TEXT", false),
                    ColumnSpec("promptTokens", "INTEGER", false),
                    ColumnSpec("completionTokens", "INTEGER", false),
                    ColumnSpec("generationDurationMs", "INTEGER", false),
                ),
            )
            assertTableColumns(
                conn,
                "prompt_shortcuts",
                listOf(
                    ColumnSpec("id", "TEXT", true),
                    ColumnSpec("title", "TEXT", true),
                    ColumnSpec("promptText", "TEXT", true),
                    ColumnSpec("createdAt", "INTEGER", true),
                    ColumnSpec("updatedAt", "INTEGER", true),
                ),
            )
            assertTableColumns(
                conn,
                "custom_themes",
                listOf(
                    ColumnSpec("id", "TEXT", true),
                    ColumnSpec("name", "TEXT", true),
                    ColumnSpec("author", "TEXT", true),
                    ColumnSpec("description", "TEXT", true),
                    ColumnSpec("themeJson", "TEXT", true),
                    ColumnSpec("createdAt", "INTEGER", true),
                    ColumnSpec("updatedAt", "INTEGER", true),
                ),
            )
            assertTableColumns(
                conn,
                "chat_folders",
                listOf(
                    ColumnSpec("id", "TEXT", true),
                    ColumnSpec("name", "TEXT", true),
                    ColumnSpec("colorHex", "TEXT", false),
                    ColumnSpec("isPinned", "INTEGER", true),
                    ColumnSpec("pinnedAt", "INTEGER", false),
                    ColumnSpec("createdAt", "INTEGER", true),
                    ColumnSpec("updatedAt", "INTEGER", true),
                ),
            )

            // 3. Verify inserting a v9 reply with full stats works cleanly on the migrated schema.
            conn.createStatement().use { st ->
                st.executeUpdate(
                    """
                    INSERT INTO chat_messages (
                        id, sessionId, role, content, status, errorMessage, createdAt, orderIndex,
                        finishReason, promptTokens, completionTokens, generationDurationMs
                    ) VALUES (
                        'm2', 's1', 'ASSISTANT', 'Partial reply...', 'COMPLETE', NULL, 2000, 1,
                        'length', 1200, 512, 10250
                    )
                    """.trimIndent(),
                )
                st.executeQuery(
                    "SELECT finishReason, promptTokens, completionTokens, generationDurationMs FROM chat_messages WHERE id = 'm2'",
                ).use { rs ->
                    assertTrue(rs.next())
                    assertEquals("length", rs.getString("finishReason"))
                    assertEquals(1200, rs.getInt("promptTokens"))
                    assertEquals(512, rs.getInt("completionTokens"))
                    assertEquals(10250L, rs.getLong("generationDurationMs"))
                }
            }
        }
    }

    private fun createV1Schema(conn: Connection) {
        conn.createStatement().use { st ->
            st.executeUpdate(
                """
                CREATE TABLE `server_nodes` (
                    `id` TEXT NOT NULL,
                    `name` TEXT NOT NULL,
                    `baseUrl` TEXT NOT NULL,
                    `cachedModelsJson` TEXT NOT NULL,
                    `lastCheckedAt` INTEGER,
                    `createdAt` INTEGER NOT NULL,
                    `updatedAt` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent(),
            )
            st.executeUpdate(
                """
                CREATE TABLE `chat_sessions` (
                    `id` TEXT NOT NULL,
                    `title` TEXT NOT NULL,
                    `nodeId` TEXT,
                    `nodeNameSnapshot` TEXT NOT NULL,
                    `modelName` TEXT NOT NULL,
                    `createdAt` INTEGER NOT NULL,
                    `updatedAt` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent(),
            )
            st.executeUpdate(
                """
                CREATE TABLE `chat_messages` (
                    `id` TEXT NOT NULL,
                    `sessionId` TEXT NOT NULL,
                    `role` TEXT NOT NULL,
                    `content` TEXT NOT NULL,
                    `status` TEXT NOT NULL,
                    `errorMessage` TEXT,
                    `createdAt` INTEGER NOT NULL,
                    `orderIndex` INTEGER NOT NULL,
                    PRIMARY KEY(`id`),
                    FOREIGN KEY(`sessionId`) REFERENCES `chat_sessions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent(),
            )
            st.executeUpdate(
                "CREATE INDEX `index_chat_messages_sessionId_orderIndex` ON `chat_messages` (`sessionId`, `orderIndex`)",
            )
        }
    }

    private fun assertTableColumns(
        conn: Connection,
        tableName: String,
        expected: List<ColumnSpec>,
    ) {
        val actual = mutableListOf<ColumnSpec>()
        conn.createStatement().use { st ->
            st.executeQuery("PRAGMA table_info(`$tableName`)").use { rs ->
                while (rs.next()) {
                    actual += ColumnSpec(
                        name = rs.getString("name"),
                        type = rs.getString("type").uppercase(),
                        notNull = rs.getInt("notnull") == 1,
                    )
                }
            }
        }
        assertEquals("Schema mismatch on table $tableName", expected.toSet(), actual.toSet())
    }

    private fun jdbcBackedSupportDatabase(conn: Connection): SupportSQLiteDatabase =
        Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java),
        ) { _, method, args ->
            when (method.name) {
                "execSQL" -> {
                    val sql = args?.get(0) as String
                    conn.createStatement().use { st -> st.executeUpdate(sql) }
                    null
                }

                "toString" -> "JdbcTestSupportSQLiteDatabase"
                else -> throw UnsupportedOperationException("Unexpected SupportSQLiteDatabase call: ${method.name}")
            }
        } as SupportSQLiteDatabase
}
