package com.example.jarvis.data.repository

import com.example.jarvis.data.dao.ConversationDao
import com.example.jarvis.data.model.ConversationMessageEntity
import com.example.jarvis.data.model.MessageSender
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

interface IConversationRepository {
    fun getAllMessages(): Flow<List<ConversationMessageEntity>>
    suspend fun addMessage(sender: MessageSender, text: String, commandCategory: String? = null): Long
    suspend fun clearHistory(): Boolean
    suspend fun getRecentMessages(limit: Int = 10): List<ConversationMessageEntity>
}

class ConversationRepository(private val conversationDao: ConversationDao) : IConversationRepository {

    override fun getAllMessages(): Flow<List<ConversationMessageEntity>> = conversationDao.getAllMessagesFlow()

    override suspend fun addMessage(
        sender: MessageSender,
        text: String,
        commandCategory: String?
    ): Long = withContext(Dispatchers.IO) {
        val entity = ConversationMessageEntity(
            sender = sender,
            text = text,
            commandCategory = commandCategory
        )
        conversationDao.insertMessage(entity)
    }

    override suspend fun clearHistory(): Boolean = withContext(Dispatchers.IO) {
        conversationDao.clearAllMessages() >= 0
    }

    override suspend fun getRecentMessages(limit: Int): List<ConversationMessageEntity> = withContext(Dispatchers.IO) {
        conversationDao.getRecentMessages(limit)
    }
}
