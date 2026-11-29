package com.example.jarvis.data.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.jarvis.data.model.ReminderEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ReminderDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReminder(reminder: ReminderEntity): Long

    @Update
    suspend fun updateReminder(reminder: ReminderEntity): Int

    @Delete
    suspend fun deleteReminder(reminder: ReminderEntity): Int

    @Query("DELETE FROM reminders WHERE id = :reminderId")
    suspend fun deleteReminderById(reminderId: Long): Int

    @Query("SELECT * FROM reminders WHERE id = :reminderId LIMIT 1")
    suspend fun getReminderById(reminderId: Long): ReminderEntity?

    @Query("SELECT * FROM reminders WHERE requestCode = :requestCode LIMIT 1")
    suspend fun getReminderByRequestCode(requestCode: Int): ReminderEntity?

    @Query("SELECT * FROM reminders ORDER BY triggerTimeMillis ASC")
    fun getAllRemindersFlow(): Flow<List<ReminderEntity>>

    @Query("SELECT * FROM reminders WHERE isCompleted = 0 AND isCancelled = 0 AND triggerTimeMillis > :currentTimeMillis ORDER BY triggerTimeMillis ASC")
    fun getActiveRemindersFlow(currentTimeMillis: Long = System.currentTimeMillis()): Flow<List<ReminderEntity>>

    @Query("SELECT * FROM reminders WHERE isCompleted = 0 AND isCancelled = 0 AND triggerTimeMillis > :currentTimeMillis ORDER BY triggerTimeMillis ASC")
    suspend fun getActiveRemindersSync(currentTimeMillis: Long = System.currentTimeMillis()): List<ReminderEntity>

    @Query("UPDATE reminders SET isCancelled = 1 WHERE id = :reminderId")
    suspend fun markCancelled(reminderId: Long): Int

    @Query("UPDATE reminders SET isCompleted = 1 WHERE id = :reminderId")
    suspend fun markCompleted(reminderId: Long): Int

    @Query("SELECT COUNT(*) FROM reminders WHERE isCompleted = 0 AND isCancelled = 0 AND triggerTimeMillis > :currentTimeMillis")
    fun getActiveRemindersCountFlow(currentTimeMillis: Long = System.currentTimeMillis()): Flow<Int>
}
