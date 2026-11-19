package com.thakku.assistant.data.local

import android.content.Context
import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "conversations")
data class ConversationEntity(
    @PrimaryKey val id: String,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long
)

@Entity(tableName = "tasks")
data class TaskEntity(
    @PrimaryKey val id: String,
    val title: String,
    val originalRequest: String,
    val status: String, // "pending", "in_progress", "waiting_approval", "completed", "rejected"
    val progress: Int, // 0 to 100
    val summary: String,
    val createdAt: Long,
    val updatedAt: Long
)

@Entity(tableName = "memories")
data class MemoryEntity(
    @PrimaryKey val id: String,
    val category: String, // "About Me", "Saved Facts", "Task Memory", "Preferences", "Projects", "Integration Context", "Sensitive"
    val content: String,
    val sourceContext: String,
    val createdAt: Long,
    val contextBoundary: String = "GLOBAL", // "GLOBAL", "WHATSAPP", "TELEGRAM_BOT", "TELEGRAM_USER", "LOCAL_ONLY"
    val sourceId: String = "", // e.g. chat ID, phone number, contact ID
    val confidence: Float = 1.0f,
    val isSensitive: Boolean = false,
    val requiresApproval: Boolean = false,
    val lastAccessedAt: Long = 0L
)

@Entity(tableName = "security_audit_logs")
data class SecurityAuditLogEntity(
    @PrimaryKey val id: String,
    val timestamp: Long = System.currentTimeMillis(),
    val actionType: String, // "APPROVAL_GRANTED", "APPROVAL_REJECTED", "EXTERNAL_DISPATCH", "PERMISSION_REVOKED", "MEMORY_DELETED"
    val integration: String, // "TELEGRAM_BOT", "TELEGRAM_USER", "WHATSAPP", "GMAIL", "SMS", "SYSTEM"
    val target: String,
    val details: String,
    val riskCategory: String, // "CATEGORY_A", "CATEGORY_B", "CATEGORY_C", "CATEGORY_D"
    val outcome: String // "SUCCESS", "REJECTED", "FAILED", "BLOCKED"
)

@Entity(tableName = "telegram_bot_chats")
data class TelegramBotChatEntity(
    @PrimaryKey val chatId: String,
    val title: String,
    val chatType: String = "private", // "private", "group", "supergroup", "channel"
    val isAuthorized: Boolean = false,
    val isAutoReplyEnabled: Boolean = false,
    val customTone: String = "Helpful and concise assistant",
    val lastMessageId: Long = 0L,
    val lastMessageText: String = "",
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "telegram_user_chats")
data class TelegramUserChatEntity(
    @PrimaryKey val chatId: String,
    val title: String,
    val chatType: String = "private", // "private", "group", "supergroup", "channel"
    val isAuthorized: Boolean = false,
    val isAutoReplyEnabled: Boolean = false,
    val customTone: String = "Calm, thoughtful friend",
    val isExcludedFromMemory: Boolean = false,
    val lastMessageId: Long = 0L,
    val lastMessageText: String = "",
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "telegram_messages")
data class TelegramMessageEntity(
    @PrimaryKey val id: String,
    val sourceMode: String, // "BOT" or "PERSONAL"
    val chatId: String,
    val telegramMessageId: Long,
    val senderId: String,
    val senderName: String,
    val text: String,
    val timestamp: Long,
    val isOutgoing: Boolean,
    val deliveryStatus: String, // "DRAFT", "PENDING_APPROVAL", "SENT", "FAILED"
    val replyToMessageId: Long? = null
)

@Entity(tableName = "approvals")
data class ApprovalEntity(
    @PrimaryKey val id: String,
    val taskId: String,
    val stepId: String,
    val actionTitle: String,
    val toolName: String,
    val payloadJson: String,
    val payloadHash: String,
    val consequence: String,
    val permission: String?,
    val decision: String, // "pending", "approved", "rejected"
    val timestamp: Long
)

@Entity(tableName = "chat_messages")
data class ChatMessageEntity(
    @PrimaryKey val id: String,
    val conversationId: String = "default",
    val sender: String, // "user" or "thakku"
    val text: String,
    val mood: String? = null,
    val toolCallName: String? = null,
    val toolCallResult: String? = null,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "reminders")
data class ReminderEntity(
    @PrimaryKey val id: String,
    val contactId: String,
    val description: String,
    val scheduledEpochMs: Long,
    val timezone: String = "Asia/Kolkata",
    val createdAt: Long = System.currentTimeMillis(),
    val status: String = "active", // "active", "completed", "cancelled"
    val requestingContact: String
)

@Entity(tableName = "contacts")
data class ContactEntity(
    @PrimaryKey val id: String,
    val name: String,
    val phoneNumber: String,
    val normalizedPhone: String = "",
    val normalizedName: String = "",
    val isAutoReplyEnabled: Boolean = false,
    val isPersonalChatActive: Boolean = false,
    val customContext: String = "Friendly and natural",
    val isFromDevice: Boolean = false,
    val lastHandoverTime: Long = 0L,
    val lastHandoverMessage: String = "",
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "schedules")
data class ScheduleEntity(
    @PrimaryKey val id: String,
    val title: String,
    val description: String = "",
    val hour: Int,
    val minute: Int,
    val isRecurring: Boolean = false,
    val repeatDays: String = "", // e.g. "2,3,4,5,6" (Calendar.MONDAY..FRIDAY)
    val targetDateEpochMs: Long? = null,
    val destinationType: String, // "CLOCK_APP", "CHRONOS_ALARM", "CALENDAR_EVENT", "TIMER"
    val status: String, // "DRAFT", "REVIEW_PENDING", "HANDOFF_PENDING", "HANDED_OFF", "USER_CONFIRMED", "FALLBACK_REQUIRED", "CANCELLED", "FAILED", "COMPLETED"
    val durationSeconds: Int = 0,
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Dao
interface ThakkuDao {
    @Query("SELECT * FROM tasks ORDER BY createdAt DESC")
    suspend fun getAllTasks(): List<TaskEntity>

    @Query("SELECT * FROM tasks ORDER BY createdAt DESC")
    fun observeAllTasks(): Flow<List<TaskEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTask(task: TaskEntity)

    @Update
    suspend fun updateTask(task: TaskEntity)

    @Query("DELETE FROM tasks WHERE id = :id")
    suspend fun deleteTask(id: String)

    @Query("SELECT * FROM memories ORDER BY createdAt DESC")
    suspend fun getAllMemories(): List<MemoryEntity>

    @Query("SELECT * FROM memories ORDER BY createdAt DESC")
    fun observeAllMemories(): Flow<List<MemoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMemory(memory: MemoryEntity)

    @Query("DELETE FROM memories WHERE id = :id")
    suspend fun deleteMemory(id: String)

    @Query("SELECT * FROM approvals WHERE decision = 'pending' ORDER BY timestamp DESC")
    suspend fun getPendingApprovals(): List<ApprovalEntity>

    @Query("SELECT * FROM approvals ORDER BY timestamp DESC")
    fun observeAllApprovals(): Flow<List<ApprovalEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertApproval(approval: ApprovalEntity)

    @Query("UPDATE approvals SET decision = :decision WHERE id = :id")
    suspend fun resolveApproval(id: String, decision: String)

    @Query("SELECT * FROM chat_messages WHERE conversationId = :convId ORDER BY timestamp ASC")
    fun observeChatMessages(convId: String = "default"): Flow<List<ChatMessageEntity>>

    @Query("SELECT * FROM chat_messages WHERE conversationId = :convId ORDER BY timestamp DESC LIMIT :limit")
    suspend fun getRecentMessages(convId: String = "default", limit: Int = 8): List<ChatMessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: ChatMessageEntity)

    @Query("DELETE FROM chat_messages")
    suspend fun clearMessages()

    @Query("SELECT * FROM reminders WHERE contactId = :contactId ORDER BY scheduledEpochMs ASC")
    suspend fun getRemindersForContact(contactId: String): List<ReminderEntity>

    @Query("SELECT * FROM reminders WHERE contactId = :contactId AND status = 'active' ORDER BY scheduledEpochMs ASC")
    suspend fun getActiveRemindersForContact(contactId: String): List<ReminderEntity>

    @Query("SELECT * FROM reminders ORDER BY scheduledEpochMs ASC")
    fun observeAllReminders(): Flow<List<ReminderEntity>>

    @Query("SELECT * FROM reminders WHERE id = :id LIMIT 1")
    suspend fun getReminderById(id: String): ReminderEntity?

    @Query("SELECT * FROM reminders WHERE status = 'active' ORDER BY scheduledEpochMs ASC")
    suspend fun getAllActiveReminders(): List<ReminderEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReminder(reminder: ReminderEntity)

    @Update
    suspend fun updateReminder(reminder: ReminderEntity)

    @Query("DELETE FROM reminders WHERE id = :id")
    suspend fun deleteReminder(id: String)

    // Contacts
    @Query("SELECT * FROM contacts ORDER BY name ASC")
    fun observeAllContacts(): Flow<List<ContactEntity>>

    @Query("SELECT * FROM contacts ORDER BY name ASC")
    suspend fun getAllContacts(): List<ContactEntity>

    @Query("SELECT * FROM contacts WHERE id = :id LIMIT 1")
    suspend fun getContactById(id: String): ContactEntity?

    @Query("SELECT * FROM contacts WHERE normalizedPhone = :normalizedPhone AND normalizedPhone != '' LIMIT 1")
    suspend fun getContactByNormalizedPhone(normalizedPhone: String): ContactEntity?

    @Query("SELECT * FROM contacts WHERE normalizedName = :normalizedName LIMIT 1")
    suspend fun getContactByNormalizedName(normalizedName: String): ContactEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertContact(contact: ContactEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertContacts(contacts: List<ContactEntity>)

    @Update
    suspend fun updateContact(contact: ContactEntity)

    @Query("DELETE FROM contacts WHERE id = :id")
    suspend fun deleteContact(id: String)

    @Query("UPDATE contacts SET isAutoReplyEnabled = :enabled, updatedAt = :timestamp WHERE id = :id")
    suspend fun setContactAutoReply(id: String, enabled: Boolean, timestamp: Long = System.currentTimeMillis())

    @Query("UPDATE contacts SET isPersonalChatActive = :active, lastHandoverTime = :handoverTime, lastHandoverMessage = :handoverMsg, updatedAt = :timestamp WHERE id = :id")
    suspend fun setPersonalChatMode(id: String, active: Boolean, handoverTime: Long, handoverMsg: String, timestamp: Long = System.currentTimeMillis())

    // Schedules
    @Query("SELECT * FROM schedules ORDER BY hour ASC, minute ASC")
    fun observeAllSchedules(): Flow<List<ScheduleEntity>>

    @Query("SELECT * FROM schedules ORDER BY hour ASC, minute ASC")
    suspend fun getAllSchedules(): List<ScheduleEntity>

    @Query("SELECT * FROM schedules WHERE id = :id LIMIT 1")
    suspend fun getScheduleById(id: String): ScheduleEntity?

    @Query("SELECT * FROM schedules WHERE status = :status ORDER BY hour ASC, minute ASC")
    suspend fun getSchedulesByStatus(status: String): List<ScheduleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSchedule(schedule: ScheduleEntity)

    @Update
    suspend fun updateSchedule(schedule: ScheduleEntity)

    @Query("UPDATE schedules SET status = :status, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateScheduleStatus(id: String, status: String, updatedAt: Long = System.currentTimeMillis())

    @Query("DELETE FROM schedules WHERE id = :id")
    suspend fun deleteSchedule(id: String)

    // Hybrid Memory queries
    @Query("SELECT * FROM memories WHERE contextBoundary = :boundary ORDER BY createdAt DESC")
    fun observeMemoriesByBoundary(boundary: String): Flow<List<MemoryEntity>>

    @Query("SELECT * FROM memories WHERE contextBoundary = :boundary OR contextBoundary = 'GLOBAL' ORDER BY createdAt DESC")
    suspend fun getMemoriesForBoundary(boundary: String): List<MemoryEntity>

    @Query("SELECT * FROM memories WHERE (contextBoundary = :boundary AND sourceId = :sourceId) OR contextBoundary = 'GLOBAL' ORDER BY createdAt DESC")
    suspend fun getMemoriesForContext(boundary: String, sourceId: String): List<MemoryEntity>

    @Query("DELETE FROM memories WHERE sourceId = :sourceId")
    suspend fun deleteMemoriesForSource(sourceId: String)

    @Query("UPDATE memories SET lastAccessedAt = :time WHERE id = :id")
    suspend fun markMemoryAccessed(id: String, time: Long = System.currentTimeMillis())

    // Security Audit Logs
    @Query("SELECT * FROM security_audit_logs ORDER BY timestamp DESC LIMIT :limit")
    fun observeRecentAuditLogs(limit: Int = 50): Flow<List<SecurityAuditLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAuditLog(log: SecurityAuditLogEntity)

    // Telegram Bot Chats
    @Query("SELECT * FROM telegram_bot_chats ORDER BY updatedAt DESC")
    fun observeTelegramBotChats(): Flow<List<TelegramBotChatEntity>>

    @Query("SELECT * FROM telegram_bot_chats WHERE chatId = :chatId LIMIT 1")
    suspend fun getTelegramBotChat(chatId: String): TelegramBotChatEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTelegramBotChat(chat: TelegramBotChatEntity)

    @Update
    suspend fun updateTelegramBotChat(chat: TelegramBotChatEntity)

    @Query("DELETE FROM telegram_bot_chats WHERE chatId = :chatId")
    suspend fun deleteTelegramBotChat(chatId: String)

    // Telegram User Chats
    @Query("SELECT * FROM telegram_user_chats ORDER BY updatedAt DESC")
    fun observeTelegramUserChats(): Flow<List<TelegramUserChatEntity>>

    @Query("SELECT * FROM telegram_user_chats WHERE chatId = :chatId LIMIT 1")
    suspend fun getTelegramUserChat(chatId: String): TelegramUserChatEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTelegramUserChat(chat: TelegramUserChatEntity)

    @Update
    suspend fun updateTelegramUserChat(chat: TelegramUserChatEntity)

    @Query("DELETE FROM telegram_user_chats WHERE chatId = :chatId")
    suspend fun deleteTelegramUserChat(chatId: String)

    // Telegram Messages
    @Query("SELECT * FROM telegram_messages ORDER BY timestamp DESC LIMIT :limit")
    fun observeAllTelegramMessages(limit: Int = 50): Flow<List<TelegramMessageEntity>>

    @Query("SELECT * FROM telegram_messages WHERE chatId = :chatId ORDER BY timestamp ASC")
    fun observeTelegramMessages(chatId: String): Flow<List<TelegramMessageEntity>>

    @Query("SELECT * FROM telegram_messages WHERE chatId = :chatId ORDER BY timestamp DESC LIMIT :limit")
    suspend fun getRecentTelegramMessages(chatId: String, limit: Int = 10): List<TelegramMessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTelegramMessage(message: TelegramMessageEntity)

    @Query("UPDATE telegram_messages SET deliveryStatus = :status WHERE id = :id")
    suspend fun updateTelegramMessageStatus(id: String, status: String)

    @Query("DELETE FROM telegram_messages WHERE chatId = :chatId")
    suspend fun deleteTelegramMessagesForChat(chatId: String)
}

@Database(
    entities = [
        ConversationEntity::class,
        TaskEntity::class,
        MemoryEntity::class,
        ApprovalEntity::class,
        ChatMessageEntity::class,
        ReminderEntity::class,
        ContactEntity::class,
        ScheduleEntity::class,
        SecurityAuditLogEntity::class,
        TelegramBotChatEntity::class,
        TelegramUserChatEntity::class,
        TelegramMessageEntity::class
    ],
    version = 5,
    exportSchema = false
)
abstract class ThakkuDatabase : RoomDatabase() {
    abstract fun thakkuDao(): ThakkuDao

    companion object {
        @Volatile
        private var INSTANCE: ThakkuDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `reminders` (
                        `id` TEXT NOT NULL,
                        `contactId` TEXT NOT NULL,
                        `description` TEXT NOT NULL,
                        `scheduledEpochMs` INTEGER NOT NULL,
                        `timezone` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `status` TEXT NOT NULL,
                        `requestingContact` TEXT NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                """.trimIndent())
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `contacts` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `phoneNumber` TEXT NOT NULL,
                        `normalizedPhone` TEXT NOT NULL,
                        `normalizedName` TEXT NOT NULL,
                        `isAutoReplyEnabled` INTEGER NOT NULL,
                        `isPersonalChatActive` INTEGER NOT NULL,
                        `customContext` TEXT NOT NULL,
                        `isFromDevice` INTEGER NOT NULL,
                        `lastHandoverTime` INTEGER NOT NULL,
                        `lastHandoverMessage` TEXT NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_contacts_normalizedPhone` ON `contacts` (`normalizedPhone`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_contacts_normalizedName` ON `contacts` (`normalizedName`)")
            }
        }

        val MIGRATION_1_3 = object : Migration(1, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                MIGRATION_1_2.migrate(db)
                MIGRATION_2_3.migrate(db)
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `schedules` (
                        `id` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `description` TEXT NOT NULL,
                        `hour` INTEGER NOT NULL,
                        `minute` INTEGER NOT NULL,
                        `isRecurring` INTEGER NOT NULL,
                        `repeatDays` TEXT NOT NULL,
                        `targetDateEpochMs` INTEGER,
                        `destinationType` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `durationSeconds` INTEGER NOT NULL,
                        `notes` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                """.trimIndent())
            }
        }

        private fun addColumnIfNotExists(db: SupportSQLiteDatabase, table: String, column: String, typeAndConstraints: String) {
            val cursor = db.query("PRAGMA table_info(`$table`)")
            var exists = false
            while (cursor.moveToNext()) {
                val colName = cursor.getString(1)
                if (colName.equals(column, ignoreCase = true)) {
                    exists = true
                    break
                }
            }
            cursor.close()
            if (!exists) {
                db.execSQL("ALTER TABLE `$table` ADD COLUMN `$column` $typeAndConstraints")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Safely alter memories table to add hybrid memory properties
                addColumnIfNotExists(db, "memories", "contextBoundary", "TEXT NOT NULL DEFAULT 'GLOBAL'")
                addColumnIfNotExists(db, "memories", "sourceId", "TEXT NOT NULL DEFAULT ''")
                addColumnIfNotExists(db, "memories", "confidence", "REAL NOT NULL DEFAULT 1.0")
                addColumnIfNotExists(db, "memories", "isSensitive", "INTEGER NOT NULL DEFAULT 0")
                addColumnIfNotExists(db, "memories", "requiresApproval", "INTEGER NOT NULL DEFAULT 0")
                addColumnIfNotExists(db, "memories", "lastAccessedAt", "INTEGER NOT NULL DEFAULT 0")

                // Create security_audit_logs table
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `security_audit_logs` (
                        `id` TEXT NOT NULL,
                        `timestamp` INTEGER NOT NULL,
                        `actionType` TEXT NOT NULL,
                        `integration` TEXT NOT NULL,
                        `target` TEXT NOT NULL,
                        `details` TEXT NOT NULL,
                        `riskCategory` TEXT NOT NULL,
                        `outcome` TEXT NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                """.trimIndent())

                // Create telegram_bot_chats table
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `telegram_bot_chats` (
                        `chatId` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `chatType` TEXT NOT NULL,
                        `isAuthorized` INTEGER NOT NULL,
                        `isAutoReplyEnabled` INTEGER NOT NULL,
                        `customTone` TEXT NOT NULL,
                        `lastMessageId` INTEGER NOT NULL,
                        `lastMessageText` TEXT NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`chatId`)
                    )
                """.trimIndent())

                // Create telegram_user_chats table
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `telegram_user_chats` (
                        `chatId` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `chatType` TEXT NOT NULL,
                        `isAuthorized` INTEGER NOT NULL,
                        `isAutoReplyEnabled` INTEGER NOT NULL,
                        `customTone` TEXT NOT NULL,
                        `isExcludedFromMemory` INTEGER NOT NULL,
                        `lastMessageId` INTEGER NOT NULL,
                        `lastMessageText` TEXT NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`chatId`)
                    )
                """.trimIndent())

                // Create telegram_messages table
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `telegram_messages` (
                        `id` TEXT NOT NULL,
                        `sourceMode` TEXT NOT NULL,
                        `chatId` TEXT NOT NULL,
                        `telegramMessageId` INTEGER NOT NULL,
                        `senderId` TEXT NOT NULL,
                        `senderName` TEXT NOT NULL,
                        `text` TEXT NOT NULL,
                        `timestamp` INTEGER NOT NULL,
                        `isOutgoing` INTEGER NOT NULL,
                        `deliveryStatus` TEXT NOT NULL,
                        `replyToMessageId` INTEGER,
                        PRIMARY KEY(`id`)
                    )
                """.trimIndent())

                // Drop unexpected indices to strictly match Room's expected indices = { }
                db.execSQL("DROP INDEX IF EXISTS `index_telegram_messages_chatId`")
                db.execSQL("DROP INDEX IF EXISTS `index_telegram_messages_sourceMode`")
            }
        }

        val MIGRATION_1_5 = object : Migration(1, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                MIGRATION_1_2.migrate(db)
                MIGRATION_2_3.migrate(db)
                MIGRATION_3_4.migrate(db)
                MIGRATION_4_5.migrate(db)
            }
        }

        val MIGRATION_2_5 = object : Migration(2, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                MIGRATION_2_3.migrate(db)
                MIGRATION_3_4.migrate(db)
                MIGRATION_4_5.migrate(db)
            }
        }

        val MIGRATION_3_5 = object : Migration(3, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                MIGRATION_3_4.migrate(db)
                MIGRATION_4_5.migrate(db)
            }
        }

        val MIGRATION_1_4 = object : Migration(1, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                MIGRATION_1_2.migrate(db)
                MIGRATION_2_3.migrate(db)
                MIGRATION_3_4.migrate(db)
            }
        }

        val MIGRATION_2_4 = object : Migration(2, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                MIGRATION_2_3.migrate(db)
                MIGRATION_3_4.migrate(db)
            }
        }

        fun getDatabase(context: Context): ThakkuDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    ThakkuDatabase::class.java,
                    "thakku_database"
                )
                    .addMigrations(
                        MIGRATION_1_2, MIGRATION_2_3, MIGRATION_1_3,
                        MIGRATION_3_4, MIGRATION_1_4, MIGRATION_2_4,
                        MIGRATION_4_5, MIGRATION_1_5, MIGRATION_2_5, MIGRATION_3_5
                    )
                    .fallbackToDestructiveMigrationOnDowngrade()
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
