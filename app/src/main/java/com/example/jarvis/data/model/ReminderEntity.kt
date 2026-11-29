package com.example.jarvis.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "reminders")
data class ReminderEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val title: String,
    val description: String = "",
    val triggerTimeMillis: Long,
    val isCompleted: Boolean = false,
    val isCancelled: Boolean = false,
    val requestCode: Int = (System.currentTimeMillis() % 1000000).toInt(),
    val createdAtMillis: Long = System.currentTimeMillis()
)
