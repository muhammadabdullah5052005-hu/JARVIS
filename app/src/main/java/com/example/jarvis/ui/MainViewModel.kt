package com.example.jarvis.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.jarvis.JarvisApplication
import com.example.jarvis.actions.ReminderScheduler
import com.example.jarvis.apps.AppInfo
import com.example.jarvis.apps.IAppLauncherManager
import com.example.jarvis.assistant.AssistantEngine
import com.example.jarvis.assistant.LocalLanguageModel
import com.example.jarvis.data.model.ConversationMessageEntity
import com.example.jarvis.data.model.NoteEntity
import com.example.jarvis.data.model.ReminderEntity
import com.example.jarvis.data.model.TaskEntity
import com.example.jarvis.data.model.TaskPriority
import com.example.jarvis.data.preferences.UserPreferencesRepository
import com.example.jarvis.data.preferences.UserSettings
import com.example.jarvis.data.repository.ConversationRepository
import com.example.jarvis.data.repository.NoteRepository
import com.example.jarvis.data.repository.ReminderRepository
import com.example.jarvis.data.repository.TaskRepository
import com.example.jarvis.files.AuthorizedFolder
import com.example.jarvis.files.FileItem
import com.example.jarvis.files.FileMediaType
import com.example.jarvis.files.IFileManager
import com.example.jarvis.voice.JarvisSpeechRecognizer
import com.example.jarvis.voice.JarvisTextToSpeech
import com.example.jarvis.voice.VoiceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainViewModel(
    private val taskRepository: TaskRepository,
    private val noteRepository: NoteRepository,
    private val reminderRepository: ReminderRepository,
    private val conversationRepository: ConversationRepository,
    private val preferencesRepository: UserPreferencesRepository,
    private val assistantEngine: AssistantEngine,
    val speechRecognizer: JarvisSpeechRecognizer,
    val textToSpeech: JarvisTextToSpeech,
    val reminderScheduler: ReminderScheduler,
    val localLanguageModel: LocalLanguageModel,
    val appLauncherManager: IAppLauncherManager? = null,
    val fileManager: IFileManager? = null
) : ViewModel() {

    val tasksFlow: StateFlow<List<TaskEntity>> = taskRepository.getAllTasks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val pendingTasksCount: StateFlow<Int> = taskRepository.getPendingCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    private val _notesSearchQuery = MutableStateFlow("")
    val notesFlow: StateFlow<List<NoteEntity>> = _notesSearchQuery.flatMapLatest { query ->
        if (query.isBlank()) {
            noteRepository.getAllNotes()
        } else {
            noteRepository.searchNotesFlow(query)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val totalNotesCount: StateFlow<Int> = noteRepository.getTotalNotesCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val remindersFlow: StateFlow<List<ReminderEntity>> = reminderRepository.getActiveReminders()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeRemindersCount: StateFlow<Int> = reminderRepository.getActiveCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val conversationFlow: StateFlow<List<ConversationMessageEntity>> = conversationRepository.getAllMessages()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val userSettings: StateFlow<UserSettings> = preferencesRepository.userSettingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserSettings())

    val voiceState: StateFlow<VoiceState> = speechRecognizer.voiceState
    val rmsVolume: StateFlow<Float> = speechRecognizer.rmsVolume
    val partialTranscript: StateFlow<String> = speechRecognizer.partialText
    val isSpeaking: StateFlow<Boolean> = textToSpeech.isSpeaking

    private val _systemStatusMessage = MutableStateFlow<String?>(null)
    val systemStatusMessage: StateFlow<String?> = _systemStatusMessage.asStateFlow()

    // App Launcher State
    private val _installedApps = MutableStateFlow<List<AppInfo>>(emptyList())
    val installedApps: StateFlow<List<AppInfo>> = _installedApps.asStateFlow()

    // File Manager State
    private val _fileList = MutableStateFlow<List<FileItem>>(emptyList())
    val fileList: StateFlow<List<FileItem>> = _fileList.asStateFlow()

    private val _authorizedFolders = MutableStateFlow<List<AuthorizedFolder>>(emptyList())
    val authorizedFolders: StateFlow<List<AuthorizedFolder>> = _authorizedFolders.asStateFlow()

    private val _isStorageManagerGranted = MutableStateFlow(false)
    val isStorageManagerGranted: StateFlow<Boolean> = _isStorageManagerGranted.asStateFlow()

    init {
        // Collect speech recognition results and process commands
        viewModelScope.launch {
            speechRecognizer.finalText.collect { text ->
                if (text.isNotBlank()) {
                    sendCommand(text)
                }
            }
        }

        viewModelScope.launch {
            speechRecognizer.errorMessage.collect { errorMsg ->
                _systemStatusMessage.value = errorMsg
            }
        }

        refreshInstalledApps()
        refreshAuthorizedFolders()
        checkStoragePermission()
    }

    fun sendCommand(commandText: String) {
        val trimmed = commandText.trim()
        if (trimmed.isBlank()) return

        viewModelScope.launch {
            val response = assistantEngine.processCommand(trimmed)
            val settings = userSettings.value
            if (response.shouldSpeak && settings.voiceResponseEnabled) {
                textToSpeech.speak(
                    text = response.spokenText,
                    rate = settings.speechRate,
                    pitch = settings.speechPitch
                )
            }
        }
    }

    fun startListening() {
        textToSpeech.stop()
        val preferOffline = userSettings.value.preferOfflineSpeech
        speechRecognizer.startListening(preferOffline)
    }

    fun stopListening() {
        speechRecognizer.stopListening()
    }

    fun stopSpeaking() {
        textToSpeech.stop()
        speechRecognizer.cancel()
    }

    fun toggleSpeechOutput() {
        viewModelScope.launch {
            val current = userSettings.value.voiceResponseEnabled
            preferencesRepository.setVoiceResponseEnabled(!current)
            if (current) {
                textToSpeech.stop()
            }
        }
    }

    // App Launcher Actions

    fun refreshInstalledApps() {
        viewModelScope.launch(Dispatchers.IO) {
            val apps = appLauncherManager?.getInstalledApps(forceRefresh = true) ?: emptyList()
            _installedApps.value = apps
        }
    }

    fun searchInstalledApps(query: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val filtered = appLauncherManager?.searchApps(query) ?: emptyList()
            _installedApps.value = filtered
        }
    }

    fun launchAppByPackage(packageName: String) {
        viewModelScope.launch {
            val result = appLauncherManager?.launchAppByPackage(packageName)
            if (result != null && !result.success) {
                _systemStatusMessage.value = result.feedbackMessage
            }
        }
    }

    // File Manager Actions

    fun refreshAuthorizedFolders() {
        _authorizedFolders.value = fileManager?.getAuthorizedFolders() ?: emptyList()
    }

    fun checkStoragePermission() {
        _isStorageManagerGranted.value = fileManager?.isManageExternalStorageGranted() ?: false
    }

    fun authorizeFolder(uri: Uri) {
        fileManager?.persistAuthorizedFolder(uri)
        refreshAuthorizedFolders()
        loadFiles(uri.toString())
    }

    fun loadFiles(pathOrUri: String? = null) {
        viewModelScope.launch {
            val result = fileManager?.listFiles(pathOrUri)
            result?.onSuccess {
                _fileList.value = it
            }?.onFailure {
                _systemStatusMessage.value = "Failed to list files: ${it.localizedMessage}"
            }
        }
    }

    fun searchFiles(query: String, ext: String? = null) {
        viewModelScope.launch {
            val results = fileManager?.searchFiles(query, ext) ?: emptyList()
            _fileList.value = results
        }
    }

    fun queryMediaFiles(mediaType: FileMediaType) {
        viewModelScope.launch {
            val items = fileManager?.queryMediaFiles(mediaType) ?: emptyList()
            _fileList.value = items
        }
    }

    fun openFile(fileId: String) {
        val action = fileManager?.openFile(fileId)
        if (action != null && !action.success) {
            _systemStatusMessage.value = action.feedbackMessage
        }
    }

    fun createTextFile(folderOrPath: String?, fileName: String, content: String, onDone: (Boolean) -> Unit) {
        viewModelScope.launch {
            val result = fileManager?.createTextFile(folderOrPath, fileName, content)
            val success = result?.isSuccess == true
            if (success) {
                loadFiles(folderOrPath)
            } else {
                _systemStatusMessage.value = "Failed to create file: ${result?.exceptionOrNull()?.localizedMessage}"
            }
            onDone(success)
        }
    }

    fun deleteFile(fileId: String, onDone: (Boolean) -> Unit) {
        viewModelScope.launch {
            val result = fileManager?.deleteFile(fileId, confirmed = true)
            val success = result?.getOrDefault(false) == true
            if (success) {
                _fileList.value = _fileList.value.filter { it.id != fileId }
            } else {
                _systemStatusMessage.value = "Could not delete file: ${result?.exceptionOrNull()?.localizedMessage}"
            }
            onDone(success)
        }
    }

    fun readTextFileAloud(fileId: String) {
        viewModelScope.launch {
            val result = fileManager?.readTextFile(fileId, maxChars = 2000)
            result?.onSuccess { content ->
                val settings = userSettings.value
                if (settings.voiceResponseEnabled) {
                    textToSpeech.speak(
                        text = "Reading file content: $content",
                        rate = settings.speechRate,
                        pitch = settings.speechPitch
                    )
                }
            }?.onFailure {
                _systemStatusMessage.value = "Could not read file: ${it.localizedMessage}"
            }
        }
    }

    // Tasks & Notes

    fun createTask(title: String, description: String = "", priority: TaskPriority = TaskPriority.MEDIUM) {
        viewModelScope.launch {
            taskRepository.createTask(title = title, description = description, priority = priority)
        }
    }

    fun toggleTaskCompleted(task: TaskEntity, isCompleted: Boolean) {
        viewModelScope.launch {
            taskRepository.markTaskCompleted(task.id, isCompleted)
        }
    }

    fun deleteTask(task: TaskEntity) {
        viewModelScope.launch {
            taskRepository.deleteTask(task)
        }
    }

    fun createNote(title: String, content: String) {
        viewModelScope.launch {
            noteRepository.createNote(title = title, content = content)
        }
    }

    fun searchNotes(query: String) {
        _notesSearchQuery.value = query
    }

    fun deleteNote(note: NoteEntity) {
        viewModelScope.launch {
            noteRepository.deleteNote(note)
        }
    }

    fun createReminder(title: String, description: String, delayMinutes: Long) {
        viewModelScope.launch {
            val triggerTime = System.currentTimeMillis() + (delayMinutes * 60 * 1000)
            val reminder = reminderRepository.createReminder(
                title = title,
                description = description,
                triggerTimeMillis = triggerTime
            )
            reminderScheduler.scheduleReminder(reminder)
        }
    }

    fun cancelReminder(reminder: ReminderEntity) {
        viewModelScope.launch {
            reminderScheduler.cancelReminder(reminder.requestCode)
            reminderRepository.cancelReminder(reminder.id)
        }
    }

    fun clearConversationHistory() {
        viewModelScope.launch {
            conversationRepository.clearHistory()
        }
    }

    fun updateSpeechRate(rate: Float) {
        viewModelScope.launch {
            preferencesRepository.setSpeechRate(rate)
        }
    }

    fun updateSpeechPitch(pitch: Float) {
        viewModelScope.launch {
            preferencesRepository.setSpeechPitch(pitch)
        }
    }

    fun setPreferOfflineSpeech(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setPreferOfflineSpeech(enabled)
        }
    }

    fun setStoreConversationHistory(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setStoreConversationHistory(enabled)
        }
    }

    fun setVoiceOutputEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setVoiceResponseEnabled(enabled)
            if (!enabled) textToSpeech.stop()
        }
    }

    fun dismissStatusMessage() {
        _systemStatusMessage.value = null
    }

    override fun onCleared() {
        super.onCleared()
        textToSpeech.stop()
        speechRecognizer.cancel()
    }
}

class MainViewModelFactory(
    private val taskRepository: TaskRepository,
    private val noteRepository: NoteRepository,
    private val reminderRepository: ReminderRepository,
    private val conversationRepository: ConversationRepository,
    private val preferencesRepository: UserPreferencesRepository,
    private val assistantEngine: AssistantEngine,
    private val speechRecognizer: JarvisSpeechRecognizer,
    private val textToSpeech: JarvisTextToSpeech,
    private val reminderScheduler: ReminderScheduler,
    private val localLanguageModel: LocalLanguageModel,
    private val appLauncherManager: IAppLauncherManager? = null,
    private val fileManager: IFileManager? = null
) : ViewModelProvider.Factory {

    companion object {
        fun from(app: JarvisApplication): MainViewModelFactory {
            return MainViewModelFactory(
                app.taskRepository,
                app.noteRepository,
                app.reminderRepository,
                app.conversationRepository,
                app.preferencesRepository,
                app.assistantEngine,
                app.speechRecognizer,
                app.textToSpeech,
                app.reminderScheduler,
                app.localLanguageModel,
                app.appLauncherManager,
                app.fileManager
            )
        }
    }

    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(MainViewModel::class.java)) {
            return MainViewModel(
                taskRepository,
                noteRepository,
                reminderRepository,
                conversationRepository,
                preferencesRepository,
                assistantEngine,
                speechRecognizer,
                textToSpeech,
                reminderScheduler,
                localLanguageModel,
                appLauncherManager,
                fileManager
            ) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}
