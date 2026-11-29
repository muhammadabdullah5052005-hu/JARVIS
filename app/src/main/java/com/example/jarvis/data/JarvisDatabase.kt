package com.example.jarvis.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.example.jarvis.data.dao.ConversationDao
import com.example.jarvis.data.dao.NoteDao
import com.example.jarvis.data.dao.ReminderDao
import com.example.jarvis.data.dao.TaskDao
import com.example.jarvis.data.model.ConversationMessageEntity
import com.example.jarvis.data.model.NoteEntity
import com.example.jarvis.data.model.ReminderEntity
import com.example.jarvis.data.model.TaskEntity

@Database(
    entities = [
        TaskEntity::class,
        NoteEntity::class,
        ReminderEntity::class,
        ConversationMessageEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class JarvisDatabase : RoomDatabase() {

    abstract fun taskDao(): TaskDao
    abstract fun noteDao(): NoteDao
    abstract fun reminderDao(): ReminderDao
    abstract fun conversationDao(): ConversationDao

    companion object {
        @Volatile
        private var INSTANCE: JarvisDatabase? = null

        fun getInstance(context: Context): JarvisDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    JarvisDatabase::class.java,
                    "jarvis_local_database.db"
                ).build()
                INSTANCE = instance
                instance
            }
        }
    }
}
