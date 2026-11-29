package com.example.jarvis.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class MessageSender {
    USER, JARVIS
}

@Entity(tableName = "conversation_messages")
data class ConversationMessageEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val sender: MessageSender,
    val text: String,
    val timestampMillis: Long = System.currentTimeMillis(),
    val commandCategory: String? = null
)
