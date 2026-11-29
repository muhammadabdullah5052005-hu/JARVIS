package com.example.jarvis

import android.app.Application
import com.example.jarvis.actions.DeviceActionHandler
import com.example.jarvis.actions.ReminderBroadcastReceiver
import com.example.jarvis.actions.ReminderScheduler
import com.example.jarvis.assistant.AssistantEngine
import com.example.jarvis.assistant.DefaultLocalLanguageModel
import com.example.jarvis.assistant.LocalLanguageModel
import com.example.jarvis.data.JarvisDatabase
import com.example.jarvis.data.preferences.UserPreferencesRepository
import com.example.jarvis.data.repository.ConversationRepository
import com.example.jarvis.data.repository.NoteRepository
import com.example.jarvis.data.repository.ReminderRepository
import com.example.jarvis.data.repository.TaskRepository
import com.example.jarvis.voice.JarvisSpeechRecognizer
import com.example.jarvis.voice.JarvisTextToSpeech

class JarvisApplication : Application() {

    val database by lazy { JarvisDatabase.getInstance(this) }
    val taskRepository by lazy { TaskRepository(database.taskDao()) }
    val noteRepository by lazy { NoteRepository(database.noteDao()) }
    val reminderRepository by lazy { ReminderRepository(database.reminderDao()) }
    val conversationRepository by lazy { ConversationRepository(database.conversationDao()) }
    val preferencesRepository by lazy { UserPreferencesRepository(this) }

    val appLauncherManager: com.example.jarvis.apps.IAppLauncherManager by lazy { com.example.jarvis.apps.AppLauncherManager(this) }
    val fileManager: com.example.jarvis.files.IFileManager by lazy { com.example.jarvis.files.FileManager(this) }

    val deviceActionHandler by lazy { DeviceActionHandler(this, appLauncherManager) }
    val reminderScheduler by lazy { ReminderScheduler(this) }
    val localLanguageModel: LocalLanguageModel by lazy { DefaultLocalLanguageModel(this) }

    val assistantEngine by lazy {
        AssistantEngine(
            taskRepository = taskRepository,
            noteRepository = noteRepository,
            reminderRepository = reminderRepository,
            conversationRepository = conversationRepository,
            preferencesRepository = preferencesRepository,
            deviceActionHandler = deviceActionHandler,
            reminderScheduler = reminderScheduler,
            localLanguageModel = localLanguageModel,
            appLauncherManager = appLauncherManager,
            fileManager = fileManager
        )
    }

    val speechRecognizer by lazy { JarvisSpeechRecognizer(this) }
    val textToSpeech by lazy { JarvisTextToSpeech(this) }

    override fun onCreate() {
        super.onCreate()
        ReminderBroadcastReceiver.ensureNotificationChannel(this)
    }
}
