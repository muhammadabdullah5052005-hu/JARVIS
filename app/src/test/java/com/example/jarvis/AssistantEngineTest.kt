package com.example.jarvis

import android.content.Intent
import android.net.Uri
import com.example.jarvis.actions.ActionResult
import com.example.jarvis.actions.IDeviceActionHandler
import com.example.jarvis.actions.IReminderScheduler
import com.example.jarvis.apps.AppInfo
import com.example.jarvis.apps.AppLaunchResult
import com.example.jarvis.apps.AppResolutionResult
import com.example.jarvis.apps.IAppLauncherManager
import com.example.jarvis.assistant.AssistantEngine
import com.example.jarvis.assistant.LanguageModelResult
import com.example.jarvis.assistant.LocalLanguageModel
import com.example.jarvis.data.dao.ConversationDao
import com.example.jarvis.data.dao.NoteDao
import com.example.jarvis.data.dao.ReminderDao
import com.example.jarvis.data.dao.TaskDao
import com.example.jarvis.data.model.ConversationMessageEntity
import com.example.jarvis.data.model.NoteEntity
import com.example.jarvis.data.model.ReminderEntity
import com.example.jarvis.data.model.TaskEntity
import com.example.jarvis.data.preferences.IUserPreferencesRepository
import com.example.jarvis.data.preferences.UserSettings
import com.example.jarvis.data.repository.ConversationRepository
import com.example.jarvis.data.repository.NoteRepository
import com.example.jarvis.data.repository.ReminderRepository
import com.example.jarvis.data.repository.TaskRepository
import com.example.jarvis.files.AuthorizedFolder
import com.example.jarvis.files.FileItem
import com.example.jarvis.files.FileMediaType
import com.example.jarvis.files.IFileManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AssistantEngineTest {

    private lateinit var assistantEngine: AssistantEngine
    private lateinit var fakeTaskDao: FakeTaskDao
    private lateinit var fakeNoteDao: FakeNoteDao
    private lateinit var fakeReminderDao: FakeReminderDao
    private lateinit var fakeConversationDao: FakeConversationDao
    private lateinit var fakeAppLauncher: FakeAppLauncherManager
    private lateinit var fakeFileManager: FakeFileManager

    @Before
    fun setup() {
        fakeTaskDao = FakeTaskDao()
        fakeNoteDao = FakeNoteDao()
        fakeReminderDao = FakeReminderDao()
        fakeConversationDao = FakeConversationDao()
        fakeAppLauncher = FakeAppLauncherManager()
        fakeFileManager = FakeFileManager()

        val taskRepo = TaskRepository(fakeTaskDao)
        val noteRepo = NoteRepository(fakeNoteDao)
        val reminderRepo = ReminderRepository(fakeReminderDao)
        val convRepo = ConversationRepository(fakeConversationDao)

        val fakeLocalLanguageModel = object : LocalLanguageModel {
            override val isModelInstalled: Boolean = false
            override val modelName: String = "TestModel"
            override suspend fun generateResponse(prompt: String): LanguageModelResult {
                return LanguageModelResult(
                    isAvailable = false,
                    responseText = "Test response",
                    diagnosticInfo = "Test diagnostics"
                )
            }
            override fun getHardwareRequirementsInfo(): String = "Test Requirements"
        }

        assistantEngine = AssistantEngine(
            taskRepository = taskRepo,
            noteRepository = noteRepo,
            reminderRepository = reminderRepo,
            conversationRepository = convRepo,
            preferencesRepository = FakePreferencesRepository(),
            deviceActionHandler = FakeDeviceActionHandler(),
            reminderScheduler = FakeReminderScheduler(),
            localLanguageModel = fakeLocalLanguageModel,
            appLauncherManager = fakeAppLauncher,
            fileManager = fakeFileManager
        )
    }

    @Test
    fun testGreetingCommand() = runBlocking {
        val response = assistantEngine.processCommand("Hello JARVIS")
        assertEquals("GREETING", response.category)
        assertTrue(response.text.contains("JARVIS") || response.text.contains("Sir") || response.text.contains("nominal"))
    }

    @Test
    fun testHelpCommand() = runBlocking {
        val response = assistantEngine.processCommand("What can you do?")
        assertEquals("HELP", response.category)
        assertTrue(response.text.contains("Apps"))
        assertTrue(response.text.contains("Files"))
        assertTrue(response.text.contains("Tasks"))
    }

    @Test
    fun testTimeCommand() = runBlocking {
        val response = assistantEngine.processCommand("What time is it?")
        assertEquals("TIME", response.category)
        assertTrue(response.text.contains("current time is"))
    }

    @Test
    fun testDateCommand() = runBlocking {
        val response = assistantEngine.processCommand("What is today's date?")
        assertEquals("DATE", response.category)
        assertTrue(response.text.contains("Today is"))
    }

    @Test
    fun testArithmeticAddition() = runBlocking {
        val response = assistantEngine.processCommand("Calculate 25 + 75")
        assertEquals("CALCULATION", response.category)
        assertTrue(response.text.contains("100"))
    }

    @Test
    fun testArithmeticMultiplication() = runBlocking {
        val response = assistantEngine.processCommand("Calculate 12 * 8")
        assertEquals("CALCULATION", response.category)
        assertTrue(response.text.contains("96"))
    }

    @Test
    fun testArithmeticPercentage() = runBlocking {
        val response = assistantEngine.processCommand("What is 15% of 200?")
        assertEquals("CALCULATION", response.category)
        assertTrue(response.text.contains("30"))
    }

    @Test
    fun testTaskCreationAndCompletion() = runBlocking {
        val addResponse = assistantEngine.processCommand("Add task Submit research project")
        assertEquals("TASK", addResponse.category)
        assertTrue(addResponse.text.contains("Submit research project"))

        val tasks = fakeTaskDao.getAllTasksList()
        assertEquals(1, tasks.size)
        assertEquals("Submit research project", tasks[0].title)
        assertFalse(tasks[0].isCompleted)

        val completeResponse = assistantEngine.processCommand("Complete task Submit research project")
        assertEquals("TASK", completeResponse.category)
        assertTrue(fakeTaskDao.getAllTasksList()[0].isCompleted)
    }

    @Test
    fun testNoteCreationAndSearch() = runBlocking {
        val addResponse = assistantEngine.processCommand("Take a note: Buy new server rack")
        assertEquals("NOTE", addResponse.category)

        val searchResponse = assistantEngine.processCommand("Find note server")
        assertEquals("NOTE", searchResponse.category)
        assertTrue(searchResponse.text.contains("Buy new server rack"))
    }

    @Test
    fun testReminderCreationInMinutes() = runBlocking {
        val response = assistantEngine.processCommand("Remind me in 15 minutes to call Sarah")
        assertEquals("REMINDER", response.category)
        assertTrue(response.text.contains("call Sarah"))
        val reminders = fakeReminderDao.getAllRemindersList()
        assertEquals(1, reminders.size)
        assertEquals("call Sarah", reminders[0].title)
    }

    // --- New App Launcher Tests ---

    @Test
    fun testAppLaunchCommand() = runBlocking {
        val response = assistantEngine.processCommand("Jarvis, open WhatsApp")
        assertEquals("APP_ACTION", response.category)
        assertTrue(response.text.contains("Launching WhatsApp") || response.text.contains("Opening WhatsApp"))
    }

    @Test
    fun testAppListCommand() = runBlocking {
        val response = assistantEngine.processCommand("Jarvis, show me all installed apps")
        assertEquals("APP_ACTION", response.category)
        assertTrue(response.text.contains("installed applications"))
        assertTrue(response.text.contains("WhatsApp"))
    }

    @Test
    fun testFindAppCommand() = runBlocking {
        val response = assistantEngine.processCommand("Jarvis, find Chrome on my phone")
        assertEquals("APP_ACTION", response.category)
        assertTrue(response.text.contains("Chrome"))
    }

    @Test
    fun testAppDisambiguationCommand() = runBlocking {
        // "editor" matches Photo Editor Pro and Photo Editor Lite in fake
        val response = assistantEngine.processCommand("Jarvis, open editor")
        assertEquals("APP_ACTION", response.category)
        assertTrue(response.text.contains("multiple") || response.text.contains("Which one"))
    }

    // --- New File Manager Tests ---

    @Test
    fun testBrowseDownloadsFolder() = runBlocking {
        val response = assistantEngine.processCommand("Jarvis, open my Downloads folder")
        assertEquals("FILE_ACTION", response.category)
        assertTrue(response.text.contains("Directory listing"))
        assertTrue(response.text.contains("report.pdf"))
    }

    @Test
    fun testSearchFilesByExtension() = runBlocking {
        val response = assistantEngine.processCommand("Jarvis, find all PDF files in the folder I authorized")
        assertEquals("FILE_ACTION", response.category)
        assertTrue(response.text.contains("report.pdf"))
    }

    @Test
    fun testCreateTextFile() = runBlocking {
        val response = assistantEngine.processCommand("Jarvis, create a text file named ideas.txt with content build quantum computer")
        assertEquals("FILE_ACTION", response.category)
        assertTrue(response.text.contains("ideas.txt"))
        assertTrue(fakeFileManager.createdFiles.any { it.name == "ideas.txt" })
    }

    @Test
    fun testReadTextFileAloud() = runBlocking {
        val response = assistantEngine.processCommand("Jarvis, read this selected text file aloud")
        assertEquals("FILE_ACTION", response.category)
        assertTrue(response.shouldSpeak)
        assertTrue(response.spokenText.contains("Reading") || response.text.contains("Content"))
    }

    @Test
    fun testMediaPhotosCommand() = runBlocking {
        val response = assistantEngine.processCommand("Jarvis, show my photos")
        assertEquals("FILE_ACTION", response.category)
        assertTrue(response.text.contains("photo") || response.text.contains("IMG"))
    }

    // --- Fake DAOs and dependencies for isolated unit testing ---

    private class FakeTaskDao : TaskDao {
        private val list = mutableListOf<TaskEntity>()
        private var idCounter = 1L

        fun getAllTasksList() = list.toList()

        override suspend fun insertTask(task: TaskEntity): Long {
            val id = if (task.id == 0L) idCounter++ else task.id
            list.removeAll { it.id == id }
            list.add(task.copy(id = id))
            return id
        }

        override suspend fun updateTask(task: TaskEntity): Int {
            val idx = list.indexOfFirst { it.id == task.id }
            return if (idx != -1) {
                list[idx] = task
                1
            } else 0
        }

        override suspend fun deleteTask(task: TaskEntity): Int {
            return if (list.removeAll { it.id == task.id }) 1 else 0
        }

        override suspend fun getTaskById(taskId: Long): TaskEntity? = list.firstOrNull { it.id == taskId }

        override fun getAllTasksFlow(): Flow<List<TaskEntity>> = flowOf(list)

        override fun getPendingTasksFlow(): Flow<List<TaskEntity>> = flowOf(list.filter { !it.isCompleted })

        override fun getCompletedTasksFlow(): Flow<List<TaskEntity>> = flowOf(list.filter { it.isCompleted })

        override suspend fun deleteTaskById(taskId: Long): Int {
            return if (list.removeAll { it.id == taskId }) 1 else 0
        }

        override fun getPendingTaskCountFlow(): Flow<Int> = flowOf(list.count { !it.isCompleted })

        override fun getTotalTaskCountFlow(): Flow<Int> = flowOf(list.size)

        override suspend fun searchTasks(query: String): List<TaskEntity> =
            list.filter { it.title.contains(query, ignoreCase = true) }
    }

    private class FakeNoteDao : NoteDao {
        private val list = mutableListOf<NoteEntity>()
        private var idCounter = 1L

        fun getAllNotesList() = list.toList()

        override suspend fun insertNote(note: NoteEntity): Long {
            val id = if (note.id == 0L) idCounter++ else note.id
            list.removeAll { it.id == id }
            list.add(note.copy(id = id))
            return id
        }

        override suspend fun updateNote(note: NoteEntity): Int {
            val idx = list.indexOfFirst { it.id == note.id }
            return if (idx != -1) {
                list[idx] = note
                1
            } else 0
        }

        override suspend fun deleteNote(note: NoteEntity): Int {
            return if (list.removeAll { it.id == note.id }) 1 else 0
        }

        override suspend fun getNoteById(noteId: Long): NoteEntity? = list.firstOrNull { it.id == noteId }

        override fun getAllNotesFlow(): Flow<List<NoteEntity>> = flowOf(list)

        override suspend fun searchNotes(query: String): List<NoteEntity> =
            list.filter { it.title.contains(query, ignoreCase = true) || it.content.contains(query, ignoreCase = true) }

        override fun searchNotesFlow(query: String): Flow<List<NoteEntity>> =
            flowOf(list.filter { it.title.contains(query, ignoreCase = true) || it.content.contains(query, ignoreCase = true) })

        override suspend fun deleteNoteById(noteId: Long): Int {
            return if (list.removeAll { it.id == noteId }) 1 else 0
        }

        override fun getTotalNotesCountFlow(): Flow<Int> = flowOf(list.size)
    }

    private class FakeReminderDao : ReminderDao {
        private val list = mutableListOf<ReminderEntity>()
        private var idCounter = 1L

        fun getAllRemindersList() = list.toList()

        override suspend fun insertReminder(reminder: ReminderEntity): Long {
            val id = if (reminder.id == 0L) idCounter++ else reminder.id
            list.removeAll { it.id == id }
            list.add(reminder.copy(id = id))
            return id
        }

        override suspend fun updateReminder(reminder: ReminderEntity): Int {
            val idx = list.indexOfFirst { it.id == reminder.id }
            return if (idx != -1) {
                list[idx] = reminder
                1
            } else 0
        }

        override suspend fun deleteReminder(reminder: ReminderEntity): Int {
            return if (list.removeAll { it.id == reminder.id }) 1 else 0
        }

        override suspend fun deleteReminderById(reminderId: Long): Int {
            return if (list.removeAll { it.id == reminderId }) 1 else 0
        }

        override suspend fun getReminderById(reminderId: Long): ReminderEntity? = list.firstOrNull { it.id == reminderId }

        override suspend fun getReminderByRequestCode(requestCode: Int): ReminderEntity? =
            list.firstOrNull { it.requestCode == requestCode }

        override fun getAllRemindersFlow(): Flow<List<ReminderEntity>> = flowOf(list)

        override fun getActiveRemindersFlow(currentTimeMillis: Long): Flow<List<ReminderEntity>> =
            flowOf(list.filter { !it.isCompleted && !it.isCancelled && it.triggerTimeMillis > currentTimeMillis })

        override suspend fun getActiveRemindersSync(currentTimeMillis: Long): List<ReminderEntity> =
            list.filter { !it.isCompleted && !it.isCancelled && it.triggerTimeMillis > currentTimeMillis }

        override suspend fun markCancelled(reminderId: Long): Int {
            val idx = list.indexOfFirst { it.id == reminderId }
            if (idx != -1) {
                list[idx] = list[idx].copy(isCancelled = true)
                return 1
            }
            return 0
        }

        override suspend fun markCompleted(reminderId: Long): Int {
            val idx = list.indexOfFirst { it.id == reminderId }
            if (idx != -1) {
                list[idx] = list[idx].copy(isCompleted = true)
                return 1
            }
            return 0
        }

        override fun getActiveRemindersCountFlow(currentTimeMillis: Long): Flow<Int> =
            flowOf(list.count { !it.isCompleted && !it.isCancelled && it.triggerTimeMillis > currentTimeMillis })
    }

    private class FakeConversationDao : ConversationDao {
        private val list = mutableListOf<ConversationMessageEntity>()
        private var idCounter = 1L

        override suspend fun insertMessage(message: ConversationMessageEntity): Long {
            val id = if (message.id == 0L) idCounter++ else message.id
            list.add(message.copy(id = id))
            return id
        }

        override fun getAllMessagesFlow(): Flow<List<ConversationMessageEntity>> = flowOf(list)

        override suspend fun getRecentMessages(limit: Int): List<ConversationMessageEntity> =
            list.takeLast(limit)

        override suspend fun clearAllMessages(): Int {
            val count = list.size
            list.clear()
            return count
        }

        override fun getMessageCountFlow(): Flow<Int> = flowOf(list.size)
    }

    private class FakePreferencesRepository : IUserPreferencesRepository {
        override val userSettingsFlow: Flow<UserSettings> = flowOf(UserSettings())
        override suspend fun setVoiceResponseEnabled(enabled: Boolean) {}
        override suspend fun setSpeechRate(rate: Float) {}
        override suspend fun setSpeechPitch(pitch: Float) {}
        override suspend fun setStoreConversationHistory(enabled: Boolean) {}
        override suspend fun setPreferOfflineSpeech(enabled: Boolean) {}
        override suspend fun setUserName(name: String) {}
        override suspend fun setAiGenerativeModelEnabled(enabled: Boolean) {}
    }

    private class FakeDeviceActionHandler : IDeviceActionHandler {
        override fun openApplication(appNameQuery: String) = ActionResult(true, "Opening $appNameQuery")
        override fun openSystemSettings(settingType: String) = ActionResult(true, "Opening settings")
        override fun openDialer(phoneNumber: String) = ActionResult(true, "Opening dialer")
        override fun openCamera() = ActionResult(true, "Opening camera")
    }

    private class FakeReminderScheduler : IReminderScheduler {
        override fun scheduleReminder(reminder: ReminderEntity): Boolean = true
        override fun cancelReminder(requestCode: Int) {}
    }

    private class FakeAppLauncherManager : IAppLauncherManager {
        val testApps = listOf(
            AppInfo("com.whatsapp", "WhatsApp", "com.whatsapp.Main"),
            AppInfo("com.android.chrome", "Chrome", "com.android.chrome.Main"),
            AppInfo("com.google.android.youtube", "YouTube", "com.google.android.youtube.Main"),
            AppInfo("com.android.camera", "Camera", "com.android.camera.Main"),
            AppInfo("net.sourceforge.opencamera", "Open Camera", "net.sourceforge.opencamera.Main"),
            AppInfo("com.example.editor.pro", "Photo Editor Pro", "com.example.editor.Main"),
            AppInfo("com.example.editor.lite", "Photo Editor Lite", "com.example.editor.Lite")
        )

        override fun getInstalledApps(forceRefresh: Boolean): List<AppInfo> = testApps

        override fun searchApps(query: String): List<AppInfo> =
            testApps.filter { it.appName.contains(query, ignoreCase = true) }

        override fun resolveApp(appNameQuery: String): AppResolutionResult {
            val matches = searchApps(appNameQuery)
            return when {
                matches.size == 1 -> AppResolutionResult.SingleMatch(matches.first())
                matches.size > 1 -> AppResolutionResult.MultipleMatches(appNameQuery, matches)
                else -> AppResolutionResult.NoMatch(appNameQuery)
            }
        }

        override fun launchAppByPackage(packageName: String): ActionResult {
            val app = testApps.firstOrNull { it.packageName == packageName }
            return if (app != null) ActionResult(true, "Launching ${app.appName}, Sir.")
            else ActionResult(false, "App not found.")
        }

        override fun launchAppByQuery(appNameQuery: String): AppLaunchResult {
            val matches = searchApps(appNameQuery)
            return when {
                matches.size == 1 -> AppLaunchResult.Success(matches.first().appName, "Launching ${matches.first().appName}, Sir.")
                matches.size > 1 -> AppLaunchResult.DisambiguationRequired(appNameQuery, matches, "I found multiple apps matching \"$appNameQuery\": ${matches.joinToString { it.appName }}. Which one would you like me to open, Sir?")
                else -> AppLaunchResult.NotFound("App \"$appNameQuery\" not found.")
            }
        }
    }

    private class FakeFileManager : IFileManager {
        val createdFiles = mutableListOf<FileItem>()

        val sampleFiles = mutableListOf(
            FileItem(id = "/storage/downloads/report.pdf", name = "report.pdf", path = "/storage/downloads/report.pdf", sizeBytes = 1024000, extension = "pdf"),
            FileItem(id = "/storage/downloads/notes.txt", name = "notes.txt", path = "/storage/downloads/notes.txt", sizeBytes = 500, extension = "txt")
        )

        override suspend fun listFiles(pathOrUri: String?): Result<List<FileItem>> =
            Result.success(sampleFiles + createdFiles)

        override suspend fun searchFiles(query: String, extension: String?): List<FileItem> {
            val all = sampleFiles + createdFiles
            return all.filter {
                (query.isBlank() || it.name.contains(query, ignoreCase = true)) &&
                        (extension == null || it.extension.equals(extension, ignoreCase = true))
            }
        }

        override suspend fun readTextFile(identifier: String, maxChars: Int): Result<String> =
            Result.success("Sample text document content for testing.")

        override suspend fun createTextFile(
            folderOrPath: String?,
            fileName: String,
            content: String
        ): Result<FileItem> {
            val item = FileItem(id = "/storage/documents/$fileName", name = fileName, path = "/storage/documents/$fileName", sizeBytes = content.length.toLong(), extension = fileName.substringAfterLast('.', "txt"))
            createdFiles.add(item)
            return Result.success(item)
        }

        override suspend fun renameFile(identifier: String, newName: String): Result<FileItem> =
            Result.success(FileItem(id = identifier, name = newName, path = identifier))

        override suspend fun copyFile(sourceId: String, destFolderId: String): Result<FileItem> =
            Result.success(FileItem(id = "$destFolderId/copy", name = "copy", path = destFolderId))

        override suspend fun moveFile(sourceId: String, destFolderId: String): Result<FileItem> =
            Result.success(FileItem(id = "$destFolderId/moved", name = "moved", path = destFolderId))

        override suspend fun deleteFile(identifier: String, confirmed: Boolean): Result<Boolean> =
            Result.success(true)

        override fun openFile(identifier: String): ActionResult =
            ActionResult(true, "Opening file with supported app, Sir.")

        override suspend fun queryMediaFiles(mediaType: FileMediaType): List<FileItem> =
            listOf(FileItem(id = "content://media/1", name = "IMG_20261023.jpg", path = "content://media/1", extension = "jpg"))

        override fun getAuthorizedFolders(): List<AuthorizedFolder> =
            listOf(AuthorizedFolder("MyDocs", "content://tree/docs"))

        override fun persistAuthorizedFolder(uri: Uri): AuthorizedFolder =
            AuthorizedFolder("AuthFolder", uri.toString())

        override fun revokeAuthorizedFolder(uriString: String) {}

        override fun isManageExternalStorageGranted(): Boolean = true

        override fun getManageExternalStorageIntent(): Intent = Intent()
    }
}
