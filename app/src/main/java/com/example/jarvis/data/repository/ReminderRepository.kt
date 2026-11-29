package com.example.jarvis.data.repository

import com.example.jarvis.data.dao.ReminderDao
import com.example.jarvis.data.model.ReminderEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

interface IReminderRepository {
    fun getAllReminders(): Flow<List<ReminderEntity>>
    fun getActiveReminders(): Flow<List<ReminderEntity>>
    fun getActiveCount(): Flow<Int>
    suspend fun getActiveRemindersSync(): List<ReminderEntity>
    suspend fun getReminderById(reminderId: Long): ReminderEntity?
    suspend fun createReminder(title: String, description: String = "", triggerTimeMillis: Long): ReminderEntity
    suspend fun updateReminder(reminder: ReminderEntity)
    suspend fun cancelReminder(reminderId: Long): Boolean
    suspend fun markReminderCompleted(reminderId: Long): Boolean
    suspend fun deleteReminderById(reminderId: Long): Boolean
}

class ReminderRepository(private val reminderDao: ReminderDao) : IReminderRepository {

    override fun getAllReminders(): Flow<List<ReminderEntity>> = reminderDao.getAllRemindersFlow()

    override fun getActiveReminders(): Flow<List<ReminderEntity>> = reminderDao.getActiveRemindersFlow()

    override fun getActiveCount(): Flow<Int> = reminderDao.getActiveRemindersCountFlow()

    override suspend fun getActiveRemindersSync(): List<ReminderEntity> = withContext(Dispatchers.IO) {
        reminderDao.getActiveRemindersSync()
    }

    override suspend fun getReminderById(reminderId: Long): ReminderEntity? = withContext(Dispatchers.IO) {
        reminderDao.getReminderById(reminderId)
    }

    override suspend fun createReminder(
        title: String,
        description: String,
        triggerTimeMillis: Long
    ): ReminderEntity = withContext(Dispatchers.IO) {
        val requestCode = (System.currentTimeMillis() % 1000000).toInt() + (1..1000).random()
        val entity = ReminderEntity(
            title = title.trim(),
            description = description.trim(),
            triggerTimeMillis = triggerTimeMillis,
            requestCode = requestCode
        )
        val id = reminderDao.insertReminder(entity)
        entity.copy(id = id)
    }

    override suspend fun updateReminder(reminder: ReminderEntity): Unit = withContext(Dispatchers.IO) {
        reminderDao.updateReminder(reminder)
    }

    override suspend fun cancelReminder(reminderId: Long): Boolean = withContext(Dispatchers.IO) {
        reminderDao.markCancelled(reminderId) > 0
    }

    override suspend fun markReminderCompleted(reminderId: Long): Boolean = withContext(Dispatchers.IO) {
        reminderDao.markCompleted(reminderId) > 0
    }

    override suspend fun deleteReminderById(reminderId: Long): Boolean = withContext(Dispatchers.IO) {
        reminderDao.deleteReminderById(reminderId) > 0
    }
}
