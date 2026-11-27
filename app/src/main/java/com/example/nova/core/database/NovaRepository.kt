package com.example.nova.core.database

import kotlinx.coroutines.flow.Flow

class NovaRepository(private val dao: NovaDao) {

    fun observeSessions(): Flow<List<ChatSessionEntity>> = dao.observeSessions()

    fun searchSessions(query: String): Flow<List<ChatSessionEntity>> =
        if (query.isBlank()) dao.observeSessions() else dao.searchSessions(query.trim())

    fun searchMessages(query: String): Flow<List<ChatMessageEntity>> =
        dao.searchMessages(query.trim())

    fun observeMessages(sessionId: Long): Flow<List<ChatMessageEntity>> =
        dao.observeMessages(sessionId)

    fun observeMemories(): Flow<List<MemoryFactEntity>> = dao.observeMemories()

    fun observeReminders(): Flow<List<ReminderEntity>> = dao.observeReminders()

    fun observeAutomationHistory(): Flow<List<AutomationHistoryEntity>> =
        dao.observeAutomationHistory()

    suspend fun getOrCreateActiveSession(): ChatSessionEntity {
        return dao.getLatestSession() ?: createNewSession("New Conversation")
    }

    suspend fun createNewSession(title: String = "New Conversation"): ChatSessionEntity {
        val now = System.currentTimeMillis()
        val id = dao.insertSession(
            ChatSessionEntity(
                title = title,
                createdAt = now,
                updatedAt = now
            )
        )
        return ChatSessionEntity(id = id, title = title, createdAt = now, updatedAt = now)
    }

    suspend fun appendMessage(
        sessionId: Long,
        role: String,
        content: String,
        source: String = "text",
        commandBadge: String? = null
    ) {
        val now = System.currentTimeMillis()
        dao.insertMessage(
            ChatMessageEntity(
                sessionId = sessionId,
                role = role,
                content = content,
                source = source,
                commandBadge = commandBadge,
                timestamp = now
            )
        )
        val existing = dao.getMessagesSnapshot(sessionId)
        if (role == "user" && existing.count { it.role == "user" } <= 1) {
            val snippet = content.trim().replace('\n', ' ').take(42).ifBlank { "Conversation" }
            dao.updateSession(sessionId, snippet, now)
        } else {
            dao.touchSession(sessionId, now)
        }
    }

    suspend fun getMessagesSnapshot(sessionId: Long): List<ChatMessageEntity> =
        dao.getMessagesSnapshot(sessionId)

    suspend fun deleteSession(sessionId: Long) = dao.deleteSession(sessionId)

    suspend fun clearAllSessions() = dao.deleteAllSessions()

    suspend fun getMemoriesSnapshot(): List<MemoryFactEntity> = dao.getMemoriesSnapshot()

    suspend fun saveMemory(category: String, content: String) {
        val trimmed = content.trim()
        if (trimmed.isBlank()) return
        val existing = dao.getMemoriesSnapshot()
        if (existing.any { it.content.equals(trimmed, ignoreCase = true) }) return
        dao.insertMemory(
            MemoryFactEntity(
                category = category,
                content = trimmed,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun deleteMemory(id: Long) = dao.deleteMemory(id)

    suspend fun clearAllMemories() = dao.deleteAllMemories()

    suspend fun addReminder(title: String, triggerAtMillis: Long): Long {
        return dao.insertReminder(
            ReminderEntity(
                title = title.trim(),
                triggerAtMillis = triggerAtMillis
            )
        )
    }

    suspend fun toggleReminder(id: Long, completed: Boolean) =
        dao.setReminderCompleted(id, completed)

    suspend fun deleteReminder(id: Long) = dao.deleteReminder(id)

    suspend fun recordAutomationHistory(
        commandId: String,
        rawInput: String,
        status: String,
        outcomeSummary: String,
        source: String
    ) {
        dao.insertAutomationHistory(
            AutomationHistoryEntity(
                commandId = commandId,
                rawInput = rawInput,
                status = status,
                outcomeSummary = outcomeSummary,
                source = source
            )
        )
    }

    suspend fun clearAutomationHistory() = dao.deleteAllAutomationHistory()

    suspend fun clearAllData() {
        dao.deleteAllSessions()
        dao.deleteAllMemories()
        dao.deleteAllReminders()
        dao.deleteAllAutomationHistory()
    }
}
