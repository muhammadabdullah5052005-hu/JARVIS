package com.example.jarvis.data.repository

import com.example.jarvis.data.dao.TaskDao
import com.example.jarvis.data.model.TaskEntity
import com.example.jarvis.data.model.TaskPriority
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

import kotlinx.coroutines.flow.first

interface ITaskRepository {
    fun getAllTasks(): Flow<List<TaskEntity>>
    fun getPendingTasks(): Flow<List<TaskEntity>>
    fun getPendingCount(): Flow<Int>
    suspend fun getPendingTasksSync(): List<TaskEntity>
    suspend fun getTaskById(taskId: Long): TaskEntity?
    suspend fun createTask(title: String, description: String = "", priority: TaskPriority = TaskPriority.MEDIUM, dueDateMillis: Long? = null): Long
    suspend fun updateTask(task: TaskEntity)
    suspend fun markTaskCompleted(taskId: Long, isCompleted: Boolean)
    suspend fun deleteTask(task: TaskEntity)
    suspend fun deleteTaskById(taskId: Long): Boolean
    suspend fun searchTasks(query: String): List<TaskEntity>
}

class TaskRepository(private val taskDao: TaskDao) : ITaskRepository {

    override fun getAllTasks(): Flow<List<TaskEntity>> = taskDao.getAllTasksFlow()

    override fun getPendingTasks(): Flow<List<TaskEntity>> = taskDao.getPendingTasksFlow()

    override fun getPendingCount(): Flow<Int> = taskDao.getPendingTaskCountFlow()

    override suspend fun getPendingTasksSync(): List<TaskEntity> = getPendingTasks().first()

    override suspend fun getTaskById(taskId: Long): TaskEntity? = withContext(Dispatchers.IO) {
        taskDao.getTaskById(taskId)
    }

    override suspend fun createTask(
        title: String,
        description: String,
        priority: TaskPriority,
        dueDateMillis: Long?
    ): Long = withContext(Dispatchers.IO) {
        val entity = TaskEntity(
            title = title.trim(),
            description = description.trim(),
            priority = priority,
            dueDateMillis = dueDateMillis
        )
        taskDao.insertTask(entity)
    }

    override suspend fun updateTask(task: TaskEntity): Unit = withContext(Dispatchers.IO) {
        taskDao.updateTask(task)
    }

    override suspend fun markTaskCompleted(taskId: Long, isCompleted: Boolean): Unit = withContext(Dispatchers.IO) {
        val task = taskDao.getTaskById(taskId)
        if (task != null) {
            taskDao.updateTask(task.copy(isCompleted = isCompleted))
        }
    }

    override suspend fun deleteTask(task: TaskEntity): Unit = withContext(Dispatchers.IO) {
        taskDao.deleteTask(task)
    }

    override suspend fun deleteTaskById(taskId: Long): Boolean = withContext(Dispatchers.IO) {
        taskDao.deleteTaskById(taskId) > 0
    }

    override suspend fun searchTasks(query: String): List<TaskEntity> = withContext(Dispatchers.IO) {
        taskDao.searchTasks(query)
    }
}
