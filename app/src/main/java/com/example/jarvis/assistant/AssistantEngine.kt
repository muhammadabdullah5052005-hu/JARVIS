package com.example.jarvis.assistant

import com.example.jarvis.actions.IDeviceActionHandler
import com.example.jarvis.actions.IReminderScheduler
import com.example.jarvis.apps.AppLaunchResult
import com.example.jarvis.apps.IAppLauncherManager
import com.example.jarvis.data.model.MessageSender
import com.example.jarvis.data.model.TaskPriority
import com.example.jarvis.data.preferences.IUserPreferencesRepository
import com.example.jarvis.data.repository.IConversationRepository
import com.example.jarvis.data.repository.INoteRepository
import com.example.jarvis.data.repository.IReminderRepository
import com.example.jarvis.data.repository.ITaskRepository
import com.example.jarvis.files.FileMediaType
import com.example.jarvis.files.IFileManager
import kotlinx.coroutines.flow.first
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class AssistantResponse(
    val text: String,
    val category: String,
    val spokenText: String = text,
    val shouldSpeak: Boolean = true
)

class AssistantEngine(
    private val taskRepository: ITaskRepository,
    private val noteRepository: INoteRepository,
    private val reminderRepository: IReminderRepository,
    private val conversationRepository: IConversationRepository,
    private val preferencesRepository: IUserPreferencesRepository,
    private val deviceActionHandler: IDeviceActionHandler,
    private val reminderScheduler: IReminderScheduler,
    private val localLanguageModel: LocalLanguageModel,
    private val appLauncherManager: IAppLauncherManager,
    private val fileManager: IFileManager
) {

    suspend fun processCommand(input: String): AssistantResponse {
        val rawInput = input.trim()
        if (rawInput.isBlank()) {
            return AssistantResponse(
                text = "Sir, I didn't catch that. How may I assist you?",
                category = "EMPTY"
            )
        }

        val settings = preferencesRepository.userSettingsFlow.first()
        val userName = settings.userName.ifBlank { "Sir" }

        // Optionally record user message in local conversation history
        if (settings.storeConversationHistory) {
            conversationRepository.addMessage(MessageSender.USER, rawInput)
        }

        // Strip wake prefixes like "Jarvis, ", "Hey Jarvis, ", "Ok Jarvis "
        val cleanInput = rawInput
            .replaceFirst(Regex("""(?i)^(?:hey\s+|ok\s+|hi\s+)?jarvis[,:!\s]+"""), "")
            .trim()
            .ifBlank { rawInput }

        val lowerInput = cleanInput.lowercase(Locale.ROOT)

        val response = when {
            // 1. Greetings & Help
            isGreeting(rawInput.lowercase(Locale.ROOT)) -> handleGreeting(userName)
            isHelp(lowerInput) -> handleHelp(userName)

            // 2. Date and Time
            isTimeQuery(lowerInput) -> handleTimeQuery()
            isDateQuery(lowerInput) -> handleDateQuery()

            // 3. Math & Arithmetic
            isArithmetic(lowerInput) -> handleArithmetic(lowerInput)

            // 4. Agenda & Daily Overview
            isAgendaQuery(lowerInput) -> handleAgendaQuery(userName)

            // 5. Tasks Management
            lowerInput.startsWith("add task") || lowerInput.startsWith("create task") || lowerInput.startsWith("new task") ->
                handleAddTask(cleanInput)
            lowerInput.contains("task") && (lowerInput.startsWith("complete") || lowerInput.startsWith("finish") || lowerInput.startsWith("done")) ->
                handleCompleteTask(cleanInput)
            lowerInput.contains("task") && (lowerInput.startsWith("delete") || lowerInput.startsWith("remove")) ->
                handleDeleteTask(cleanInput)
            lowerInput == "tasks" || lowerInput == "list tasks" || lowerInput == "show tasks" || lowerInput == "my tasks" || lowerInput == "show my tasks" ->
                handleListTasks()

            // 6. Notes Management
            lowerInput.startsWith("take a note") || lowerInput.startsWith("take note") || lowerInput.startsWith("create note") || lowerInput.startsWith("write note") || lowerInput.startsWith("save note") ->
                handleCreateNote(cleanInput)
            lowerInput.startsWith("find note") || lowerInput.startsWith("search note") || lowerInput.startsWith("lookup note") ->
                handleSearchNotes(cleanInput)
            lowerInput == "notes" || lowerInput == "list notes" || lowerInput == "show notes" || lowerInput == "my notes" || lowerInput == "read notes" ->
                handleListNotes()
            lowerInput.contains("note") && (lowerInput.startsWith("delete") || lowerInput.startsWith("remove")) ->
                handleDeleteNote(cleanInput)

            // 7. Reminders Management
            lowerInput.startsWith("remind me in") || lowerInput.startsWith("set reminder") || lowerInput.startsWith("create reminder") || lowerInput.startsWith("add reminder") ->
                handleCreateReminder(cleanInput)
            lowerInput == "reminders" || lowerInput == "list reminders" || lowerInput == "show reminders" || lowerInput == "upcoming reminders" ->
                handleListReminders()
            lowerInput.startsWith("cancel reminder") || (lowerInput.contains("reminder") && (lowerInput.startsWith("delete") || lowerInput.startsWith("remove"))) ->
                handleCancelReminder(cleanInput)

            // 8. Device Actions: Settings
            lowerInput.contains("settings") -> handleSystemSettings(cleanInput)

            // 9. Device Actions: Camera
            lowerInput.contains("camera") || lowerInput.contains("take a photo") || lowerInput.contains("take a picture") ->
                handleCamera()

            // 10. Device Actions: Phone Dialer
            lowerInput.startsWith("call ") || lowerInput.startsWith("dial ") || lowerInput.startsWith("phone ") ->
                handleDialer(cleanInput)

            // 11. File Management: Folder Browsing
            lowerInput.contains("download") && (lowerInput.contains("folder") || lowerInput.startsWith("open") || lowerInput.startsWith("browse") || lowerInput.startsWith("list")) ->
                handleBrowseFolder("downloads")
            lowerInput.contains("document") && (lowerInput.contains("folder") || lowerInput.startsWith("open") || lowerInput.startsWith("browse") || lowerInput.startsWith("list")) ->
                handleBrowseFolder("documents")
            lowerInput == "browse files" || lowerInput == "list files" || lowerInput == "show files" || lowerInput == "show my files" ->
                handleBrowseFolder(null)

            // 12. File Management: Media Queries
            lowerInput.contains("photo") || lowerInput.contains("picture") || lowerInput.contains("gallery") ->
                if (lowerInput.startsWith("open") || lowerInput.startsWith("launch")) handleOpenApp(cleanInput) else handleMediaListing(FileMediaType.IMAGES)
            lowerInput.contains("video") -> handleMediaListing(FileMediaType.VIDEOS)
            lowerInput.contains("audio") || (lowerInput.contains("music") && !lowerInput.startsWith("open") && !lowerInput.startsWith("play")) ->
                handleMediaListing(FileMediaType.AUDIO)

            // 13. File Management: Create Text File
            lowerInput.startsWith("create a text file") || lowerInput.startsWith("create text file") || lowerInput.startsWith("create file") || lowerInput.startsWith("save text file") ->
                handleCreateTextFile(cleanInput)

            // 14. File Management: Read Text File Aloud
            lowerInput.startsWith("read this selected text file") || lowerInput.startsWith("read selected file") || lowerInput.startsWith("read text file") || lowerInput.startsWith("read file") || (lowerInput.startsWith("read ") && lowerInput.contains(".txt")) ->
                handleReadTextFile(cleanInput)

            // 15. File Management: Search Files by Extension or Name
            lowerInput.contains("pdf files") || lowerInput.contains("files with extension") || lowerInput.startsWith("find all") ->
                handleSearchFilesByExtension(cleanInput)
            lowerInput.startsWith("find file") || lowerInput.startsWith("search file") || (lowerInput.startsWith("find my ") && !lowerInput.contains("phone")) || lowerInput.startsWith("find document") ->
                handleSearchFiles(cleanInput)

            // 16. File Management: Open File
            lowerInput.startsWith("open file") || lowerInput.startsWith("open document") ->
                handleOpenFile(cleanInput)

            // 17. File Management: Delete File
            lowerInput.startsWith("delete file") || lowerInput.startsWith("remove file") ->
                handleDeleteFile(cleanInput)

            // 18. App Launcher: Discovery & Search
            lowerInput == "show me all installed apps" || lowerInput == "show all installed apps" || lowerInput == "show all apps" || lowerInput == "list apps" || lowerInput == "list installed apps" || lowerInput == "installed apps" || lowerInput == "what apps do i have" || lowerInput == "show apps" ->
                handleListInstalledApps()
            lowerInput.startsWith("find ") && (lowerInput.contains("on my phone") || lowerInput.contains("app")) ->
                handleFindApp(cleanInput)

            // 19. App Launcher: Launching
            lowerInput.startsWith("open ") || lowerInput.startsWith("launch ") || lowerInput.startsWith("start ") || lowerInput.startsWith("run ") ->
                handleOpenApp(cleanInput)

            // 20. General AI / Question fallback
            else -> handleGeneralFallback(cleanInput, userName)
        }

        // Record assistant response in local history
        if (settings.storeConversationHistory) {
            conversationRepository.addMessage(
                MessageSender.JARVIS,
                response.text,
                response.category
            )
        }

        return response.copy(shouldSpeak = settings.voiceResponseEnabled)
    }

    // Handlers

    private fun isGreeting(input: String): Boolean {
        val tokens = listOf("hello", "hi", "hey", "jarvis", "good morning", "good afternoon", "good evening", "greetings")
        return tokens.any { input == it || input.startsWith("$it ") || input.endsWith(" $it") }
    }

    private fun handleGreeting(userName: String): AssistantResponse {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val timeGreeting = when (hour) {
            in 4..11 -> "Good morning"
            in 12..16 -> "Good afternoon"
            else -> "Good evening"
        }
        val text = "$timeGreeting, $userName. Systems are nominal and all local protocols are online. How may I be of service?"
        return AssistantResponse(
            text = text,
            category = "GREETING"
        )
    }

    private fun isHelp(input: String): Boolean {
        val clean = input.trimEnd('?', '.', '!', ' ')
        return clean == "help" || clean == "what can you do" || clean == "commands" || clean == "who are you" || clean.contains("what can you do")
    }

    private fun handleHelp(userName: String): AssistantResponse {
        val helpText = """
            I am JARVIS, your private on-device intelligent assistant, $userName.
            
            Here is what I can do locally on this device:
            • Apps: "Launch YouTube", "Open WhatsApp", "Show all installed apps", "Find Chrome on my phone"
            • Files: "Open Downloads folder", "Find my project report", "Create text file ideas.txt", "Read ideas.txt aloud", "Show my photos", "Find all PDF files"
            • Tasks: "Add task finish quarterly report", "List tasks", "Complete task report"
            • Notes: "Take a note meeting notes", "Find note client", "List notes"
            • Reminders: "Remind me in 15 minutes to call David", "List reminders"
            • Calculations: "Calculate 340 * 15", "What is 15% of 4500?"
            • System Actions: "Open Camera", "Open Wi-Fi Settings"
            • Communications: "Dial 555-0199" (opens dialer safely)
            • Privacy: 100% on-device local storage. No remote servers required.
        """.trimIndent()
        return AssistantResponse(text = helpText, category = "HELP", spokenText = "Here are the local commands and capabilities I can assist you with, $userName.")
    }

    // Date & Time

    private fun isTimeQuery(input: String): Boolean {
        return input.contains("what time") || input.contains("current time") || input.contains("time is it") || input == "time"
    }

    private fun handleTimeQuery(): AssistantResponse {
        val format = SimpleDateFormat("h:mm a", Locale.getDefault())
        val time = format.format(Date())
        return AssistantResponse(
            text = "The current time is $time, Sir.",
            category = "TIME"
        )
    }

    private fun isDateQuery(input: String): Boolean {
        return input.contains("what date") || input.contains("what is today's date") || input.contains("today's date") || input.contains("current date") || input == "date" || input == "today"
    }

    private fun handleDateQuery(): AssistantResponse {
        val format = SimpleDateFormat("EEEE, MMMM d, yyyy", Locale.getDefault())
        val date = format.format(Date())
        return AssistantResponse(
            text = "Today is $date, Sir.",
            category = "DATE"
        )
    }

    // Arithmetic

    private fun isArithmetic(input: String): Boolean {
        if (input.startsWith("calculate ") || input.startsWith("compute ") || input.startsWith("what is ") && input.any { it.isDigit() }) {
            return true
        }
        val mathSymbols = listOf("+", "-", "*", "/", "%", "times", "divided by", "plus", "minus", "percent of")
        return mathSymbols.any { input.contains(it) } && input.any { it.isDigit() }
    }

    private fun handleArithmetic(input: String): AssistantResponse {
        try {
            var expr = input
                .replaceFirst(Regex("""(?i)^(calculate|compute|what\s+is|solve)\s+"""), "")
                .trimEnd('?', ' ', '.')
                .lowercase()
                .replace("times", "*")
                .replace("multiplied by", "*")
                .replace("divided by", "/")
                .replace("plus", "+")
                .replace("minus", "-")

            // Percent calculation: "15% of 200" or "15 percent of 200"
            val percentRegex = Regex("""(\d+(?:\.\d+)?)\s*(?:%|percent)\s*of\s*(\d+(?:\.\d+)?)""")
            val percentMatch = percentRegex.find(expr)
            if (percentMatch != null) {
                val p = percentMatch.groupValues[1].toDouble()
                val total = percentMatch.groupValues[2].toDouble()
                val res = (p / 100.0) * total
                val formatted = if (res % 1.0 == 0.0) res.toLong().toString() else String.format(Locale.US, "%.2f", res)
                return AssistantResponse(
                    text = "$p% of $total is $formatted, Sir.",
                    category = "CALCULATION"
                )
            }

            // Simple binary evaluation
            val cleanMath = expr.replace(Regex("""[^0-9+\-*/.]"""), "")
            val operatorMatch = Regex("""(\d+(?:\.\d+)?)\s*([+\-*/])\s*(\d+(?:\.\d+)?)""").find(cleanMath)
            if (operatorMatch != null) {
                val left = operatorMatch.groupValues[1].toDouble()
                val op = operatorMatch.groupValues[2]
                val right = operatorMatch.groupValues[3].toDouble()

                val result = when (op) {
                    "+" -> left + right
                    "-" -> left - right
                    "*" -> left * right
                    "/" -> if (right != 0.0) left / right else Double.NaN
                    else -> Double.NaN
                }

                if (result.isNaN()) {
                    return AssistantResponse(text = "Division by zero is undefined, Sir.", category = "CALCULATION")
                }

                val formatted = if (result % 1.0 == 0.0) result.toLong().toString() else String.format(Locale.US, "%.2f", result)
                return AssistantResponse(
                    text = "The result is $formatted, Sir.",
                    category = "CALCULATION"
                )
            }
        } catch (e: Exception) {
            // Fallthrough to general fallback
        }
        return AssistantResponse(
            text = "I couldn't evaluate that mathematical expression, Sir.",
            category = "CALCULATION"
        )
    }

    // Agenda / Daily Status

    private fun isAgendaQuery(input: String): Boolean {
        return input.contains("agenda") || input.contains("status report") || input.contains("summarize my day") || input.contains("summary") || input.contains("daily overview")
    }

    private suspend fun handleAgendaQuery(userName: String): AssistantResponse {
        val tasks = taskRepository.getPendingTasksSync()
        val reminders = reminderRepository.getActiveRemindersSync()
        val notes = noteRepository.getAllNotesSync()

        val text = buildString {
            append("Protocol Status Report for $userName:\n")
            append("• Active Tasks: ${tasks.size}\n")
            append("• Pending Reminders: ${reminders.size}\n")
            append("• Stored Notes: ${notes.size}\n")
            if (tasks.isNotEmpty()) {
                append("\nTop Priority Task: \"${tasks.first().title}\"")
            }
            if (reminders.isNotEmpty()) {
                val next = reminders.first()
                val timeStr = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(next.triggerTimeMillis))
                append("\nNext Reminder: \"${next.title}\" at $timeStr")
            }
        }

        val spoken = "You have ${tasks.size} active tasks and ${reminders.size} scheduled reminders on your agenda, $userName."
        return AssistantResponse(
            text = text,
            category = "AGENDA",
            spokenText = spoken
        )
    }

    // Tasks Handlers

    private suspend fun handleAddTask(input: String): AssistantResponse {
        val title = input
            .replaceFirst(Regex("""(?i)^(add|create|new)\s+task\s*"""), "")
            .trim()

        if (title.isBlank()) {
            return AssistantResponse(
                text = "Please specify a description for the task, Sir.",
                category = "TASK"
            )
        }

        val priority = when {
            title.contains("urgent", ignoreCase = true) || title.contains("high priority", ignoreCase = true) -> TaskPriority.HIGH
            title.contains("low priority", ignoreCase = true) -> TaskPriority.LOW
            else -> TaskPriority.MEDIUM
        }

        val cleanTitle = title
            .replace(Regex("""(?i)\s*(urgent|high priority|low priority)\s*"""), " ")
            .trim()

        val taskId = taskRepository.createTask(cleanTitle, priority = priority)
        return AssistantResponse(
            text = "Task #$taskId added: \"$cleanTitle\" (Priority: $priority)",
            category = "TASK",
            spokenText = "I have added task $cleanTitle to your list, Sir."
        )
    }

    private suspend fun handleListTasks(): AssistantResponse {
        val tasks = taskRepository.getPendingTasksSync()
        if (tasks.isEmpty()) {
            return AssistantResponse(
                text = "You have no pending tasks in your registry, Sir.",
                category = "TASK"
            )
        }

        val builder = StringBuilder("Here are your active tasks:\n")
        for ((index, t) in tasks.withIndex()) {
            val pIcon = when (t.priority) {
                TaskPriority.HIGH -> "🔴"
                TaskPriority.MEDIUM -> "🟡"
                TaskPriority.LOW -> "🟢"
            }
            builder.append("${index + 1}. $pIcon ${t.title} [ID: ${t.id}]\n")
        }

        return AssistantResponse(
            text = builder.toString().trim(),
            category = "TASK",
            spokenText = "You have ${tasks.size} active task(s), Sir."
        )
    }

    private suspend fun handleCompleteTask(input: String): AssistantResponse {
        val query = input
            .replaceFirst(Regex("""(?i)^(complete|finish|done)\s+(?:task\s+)?"""), "")
            .trim()

        val tasks = taskRepository.getPendingTasksSync()
        val target = tasks.firstOrNull {
            it.id.toString() == query || it.title.contains(query, ignoreCase = true)
        }

        if (target != null) {
            taskRepository.markTaskCompleted(target.id, true)
            return AssistantResponse(
                text = "Marked task as completed: \"${target.title}\"",
                category = "TASK",
                spokenText = "Task ${target.title} marked as completed, Sir."
            )
        }

        return AssistantResponse(
            text = "Could not locate a task matching \"$query\" to complete.",
            category = "TASK"
        )
    }

    private suspend fun handleDeleteTask(input: String): AssistantResponse {
        val query = input
            .replaceFirst(Regex("""(?i)^(delete|remove)\s+(?:task\s+)?"""), "")
            .trim()

        val tasks = taskRepository.getPendingTasksSync()
        val target = tasks.firstOrNull {
            it.id.toString() == query || it.title.contains(query, ignoreCase = true)
        }

        if (target != null) {
            taskRepository.deleteTaskById(target.id)
            return AssistantResponse(
                text = "Deleted task: \"${target.title}\"",
                category = "TASK",
                spokenText = "Task ${target.title} deleted, Sir."
            )
        }

        return AssistantResponse(
            text = "No matching task found to delete.",
            category = "TASK"
        )
    }

    // Notes Handlers

    private suspend fun handleCreateNote(input: String): AssistantResponse {
        val content = input
            .replaceFirst(Regex("""(?i)^(take\s+a\s+note|take\s+note|create\s+note|write\s+note|save\s+note)\s*"""), "")
            .trim()

        if (content.isBlank()) {
            return AssistantResponse(
                text = "What content would you like me to record in your note, Sir?",
                category = "NOTE"
            )
        }

        val title = if (content.length > 30) content.take(30) + "..." else content
        val noteId = noteRepository.createNote(title, content)

        return AssistantResponse(
            text = "Note #$noteId saved: \"$content\"",
            category = "NOTE",
            spokenText = "Note recorded, Sir."
        )
    }

    private suspend fun handleSearchNotes(input: String): AssistantResponse {
        val query = input
            .replaceFirst(Regex("""(?i)^(find|search|lookup)\s+note\s*"""), "")
            .trim()

        if (query.isBlank()) {
            return AssistantResponse(text = "Please specify a term to search for, Sir.", category = "NOTE")
        }

        val results = noteRepository.searchNotes(query)
        if (results.isEmpty()) {
            return AssistantResponse(
                text = "No notes found matching \"$query\", Sir.",
                category = "NOTE"
            )
        }

        val builder = StringBuilder("Found ${results.size} matching note(s):\n")
        for ((idx, n) in results.withIndex()) {
            builder.append("${idx + 1}. 📝 ${n.title}\n   ${n.content}\n")
        }

        return AssistantResponse(
            text = builder.toString().trim(),
            category = "NOTE",
            spokenText = "I found ${results.size} note(s) matching $query, Sir."
        )
    }

    private suspend fun handleListNotes(): AssistantResponse {
        val notes = noteRepository.getAllNotesSync()
        if (notes.isEmpty()) {
            return AssistantResponse(
                text = "Your note archive is currently empty, Sir.",
                category = "NOTE"
            )
        }

        val builder = StringBuilder("Here are your stored notes:\n")
        for ((idx, n) in notes.take(5).withIndex()) {
            builder.append("${idx + 1}. 📝 ${n.title} - ${n.content.take(40)}\n")
        }

        return AssistantResponse(
            text = builder.toString().trim(),
            category = "NOTE",
            spokenText = "You have ${notes.size} notes stored locally, Sir."
        )
    }

    private suspend fun handleDeleteNote(input: String): AssistantResponse {
        val query = input
            .replaceFirst(Regex("""(?i)^(delete|remove)\s+(?:note\s+)?"""), "")
            .trim()

        val notes = noteRepository.getAllNotesSync()
        val target = notes.firstOrNull {
            it.id.toString() == query || it.title.contains(query, ignoreCase = true)
        }

        if (target != null) {
            noteRepository.deleteNoteById(target.id)
            return AssistantResponse(
                text = "Deleted note: \"${target.title}\"",
                category = "NOTE",
                spokenText = "Note ${target.title} deleted, Sir."
            )
        }

        return AssistantResponse(
            text = "No matching note found to delete.",
            category = "NOTE"
        )
    }

    // Reminders Handlers

    private suspend fun handleCreateReminder(input: String): AssistantResponse {
        var minutes = 10L
        val minMatch = Regex("""(\d+)\s*(?:minute|min|m)""").find(input)
        if (minMatch != null) {
            minutes = minMatch.groupValues[1].toLongOrNull() ?: 10L
        }
        val hourMatch = Regex("""(\d+)\s*(?:hour|hr|h)""").find(input)
        if (hourMatch != null) {
            minutes = (hourMatch.groupValues[1].toLongOrNull() ?: 1L) * 60L
        }

        var title = input
            .replaceFirst(Regex("""(?i)^(remind\s+me\s+in\s+\d+\s*(?:minutes?|mins?|hours?|hrs?)\s+(?:to\s+)?|set\s+reminder\s+|create\s+reminder\s+|add\s+reminder\s+)"""), "")
            .trim()

        if (title.isBlank()) {
            title = "Reminder"
        }

        val triggerTime = System.currentTimeMillis() + (minutes * 60 * 1000)
        val reminder = reminderRepository.createReminder(title, "", triggerTime)
        val scheduled = reminderScheduler.scheduleReminder(reminder)
        val timeFormat = SimpleDateFormat("h:mm a", Locale.getDefault())
        val formattedTime = timeFormat.format(Date(triggerTime))

        return if (scheduled) {
            AssistantResponse(
                text = "Reminder set: \"$title\" for $formattedTime.",
                category = "REMINDER",
                spokenText = "I have scheduled a reminder for $title at $formattedTime, Sir."
            )
        } else {
            AssistantResponse(
                text = "Reminder saved in database, but exact alarm permission may need to be enabled in system settings.",
                category = "REMINDER"
            )
        }
    }

    private suspend fun handleListReminders(): AssistantResponse {
        val reminders = reminderRepository.getActiveRemindersSync()
        if (reminders.isEmpty()) {
            return AssistantResponse(
                text = "No active reminders are currently scheduled, Sir.",
                category = "REMINDER"
            )
        }

        val builder = StringBuilder("Here are your upcoming reminders:\n")
        val timeFormat = SimpleDateFormat("MMM dd, h:mm a", Locale.getDefault())
        for ((idx, rem) in reminders.withIndex()) {
            builder.append("${idx + 1}. ⏰ ${rem.title} (${timeFormat.format(Date(rem.triggerTimeMillis))})\n")
        }

        return AssistantResponse(
            text = builder.toString().trim(),
            category = "REMINDER",
            spokenText = "You have ${reminders.size} active reminder(s) scheduled, Sir."
        )
    }

    private suspend fun handleCancelReminder(input: String): AssistantResponse {
        val query = input
            .replaceFirst(Regex("""(?i)^(cancel|delete|remove)\s+reminder\s*"""), "")
            .trim()

        val reminders = reminderRepository.getActiveRemindersSync()
        val target = reminders.firstOrNull {
            it.id.toString() == query || it.title.contains(query, ignoreCase = true)
        }

        if (target != null) {
            reminderScheduler.cancelReminder(target.requestCode)
            reminderRepository.cancelReminder(target.id)
            return AssistantResponse(
                text = "Cancelled reminder: \"${target.title}\"",
                category = "REMINDER",
                spokenText = "Reminder for ${target.title} has been cancelled, Sir."
            )
        }

        return AssistantResponse(
            text = "No matching active reminder found to cancel.",
            category = "REMINDER"
        )
    }

    // App Discovery & Launching

    private fun handleListInstalledApps(): AssistantResponse {
        val apps = appLauncherManager.getInstalledApps()
        if (apps.isEmpty()) {
            return AssistantResponse(
                text = "No installed applications could be queried from PackageManager.",
                category = "APP_ACTION"
            )
        }

        val sample = apps.take(8).joinToString(", ") { it.appName }
        val text = "You have ${apps.size} installed applications accessible, Sir:\n\nIncluding: $sample...\n\nSay \"Open [app name]\" or \"Find [app name] on my phone\"."
        return AssistantResponse(
            text = text,
            category = "APP_ACTION",
            spokenText = "You have ${apps.size} applications installed on this device, Sir."
        )
    }

    private fun handleFindApp(input: String): AssistantResponse {
        val query = input
            .replaceFirst(Regex("""(?i)^(find|search|lookup)\s+(?:app\s+)?"""), "")
            .replace(Regex("""(?i)\s+(?:on\s+my\s+phone|installed)\s*"""), "")
            .trim()

        val results = appLauncherManager.searchApps(query)
        if (results.isEmpty()) {
            return AssistantResponse(
                text = "I could not find an installed application matching \"$query\" on your device.",
                category = "APP_ACTION"
            )
        }

        return if (results.size == 1) {
            val app = results.first()
            AssistantResponse(
                text = "Found application: ${app.appName} (${app.packageName}). Say \"Open ${app.appName}\" to launch it.",
                category = "APP_ACTION",
                spokenText = "I found ${app.appName} on your phone, Sir."
            )
        } else {
            val list = results.take(4).joinToString(", ") { it.appName }
            AssistantResponse(
                text = "Found ${results.size} applications matching \"$query\": $list.",
                category = "APP_ACTION",
                spokenText = "Found ${results.size} matching apps: $list, Sir."
            )
        }
    }

    private fun handleOpenApp(input: String): AssistantResponse {
        val appName = input
            .replaceFirst(Regex("""(?i)^(open|launch|start|run)\s+(?:app\s+)?"""), "")
            .trim()

        return when (val result = appLauncherManager.launchAppByQuery(appName)) {
            is AppLaunchResult.Success -> AssistantResponse(
                text = result.message,
                category = "APP_ACTION",
                spokenText = result.message
            )
            is AppLaunchResult.DisambiguationRequired -> AssistantResponse(
                text = result.promptMessage,
                category = "APP_ACTION",
                spokenText = result.promptMessage
            )
            is AppLaunchResult.NotFound -> {
                val sug = if (result.suggestions.isNotEmpty()) "\nAvailable apps: ${result.suggestions.take(3).joinToString(", ")}" else ""
                AssistantResponse(
                    text = "${result.message}$sug",
                    category = "APP_ACTION",
                    spokenText = result.message
                )
            }
            is AppLaunchResult.Error -> AssistantResponse(
                text = result.message,
                category = "APP_ACTION"
            )
        }
    }

    // File Management Handlers

    private suspend fun handleBrowseFolder(folderType: String?): AssistantResponse {
        val result = fileManager.listFiles(folderType)
        return result.fold(
            onSuccess = { files ->
                if (files.isEmpty()) {
                    AssistantResponse(
                        text = "The requested directory is empty or not yet authorized.",
                        category = "FILE_ACTION",
                        spokenText = "No files found in this directory, Sir."
                    )
                } else {
                    val builder = StringBuilder("Directory listing (${files.size} items):\n")
                    for ((idx, file) in files.take(6).withIndex()) {
                        val icon = if (file.isDirectory) "📁" else "📄"
                        builder.append("${idx + 1}. $icon ${file.name} (${file.formattedSize})\n")
                    }
                    if (files.size > 6) {
                        builder.append("... and ${files.size - 6} more item(s).")
                    }
                    AssistantResponse(
                        text = builder.toString().trim(),
                        category = "FILE_ACTION",
                        spokenText = "I found ${files.size} items in the folder, Sir."
                    )
                }
            },
            onFailure = { error ->
                AssistantResponse(
                    text = "Cannot access folder: ${error.localizedMessage}. Please authorize storage access in Settings.",
                    category = "FILE_ACTION"
                )
            }
        )
    }

    private suspend fun handleMediaListing(mediaType: FileMediaType): AssistantResponse {
        val items = fileManager.queryMediaFiles(mediaType)
        val typeName = when (mediaType) {
            FileMediaType.IMAGES -> "photos"
            FileMediaType.VIDEOS -> "videos"
            FileMediaType.AUDIO -> "audio files"
            else -> "media files"
        }

        if (items.isEmpty()) {
            return AssistantResponse(
                text = "No $typeName found on this device.",
                category = "FILE_ACTION",
                spokenText = "No $typeName were detected, Sir."
            )
        }

        val builder = StringBuilder("Found ${items.size} $typeName:\n")
        for ((idx, f) in items.take(5).withIndex()) {
            builder.append("${idx + 1}. 🖼️ ${f.name} (${f.formattedSize})\n")
        }

        return AssistantResponse(
            text = builder.toString().trim(),
            category = "FILE_ACTION",
            spokenText = "I located ${items.size} $typeName on your device, Sir."
        )
    }

    private suspend fun handleCreateTextFile(input: String): AssistantResponse {
        val parts = input
            .replaceFirst(Regex("""(?i)^(create\s+a\s+text\s+file\s+named|create\s+text\s+file\s+named|create\s+file\s+named|create\s+text\s+file|create\s+file|save\s+text\s+file)\s*"""), "")
            .trim()

        val withContentSplit = parts.split(Regex("""(?i)\s+(?:with\s+content|content|containing)\s+"""), limit = 2)
        val fileName = withContentSplit[0].trim().replace("\"", "")
        val content = if (withContentSplit.size > 1) withContentSplit[1].trim() else "Created by JARVIS on ${Date()}"

        val result = fileManager.createTextFile(null, fileName, content)
        return result.fold(
            onSuccess = { file ->
                AssistantResponse(
                    text = "Text file created successfully:\n• Name: ${file.name}\n• Location: ${file.path}",
                    category = "FILE_ACTION",
                    spokenText = "Created text file ${file.name}, Sir."
                )
            },
            onFailure = { error ->
                AssistantResponse(
                    text = "Failed to create file: ${error.localizedMessage}",
                    category = "FILE_ACTION"
                )
            }
        )
    }

    private suspend fun handleReadTextFile(input: String): AssistantResponse {
        val targetName = input
            .replaceFirst(Regex("""(?i)^(read\s+this\s+selected\s+text\s+file\s+aloud|read\s+selected\s+file\s+aloud|read\s+text\s+file|read\s+file)\s*"""), "")
            .replace(Regex("""(?i)\s*aloud$"""), "")
            .trim()
            .replace("\"", "")

        val searchMatches = fileManager.searchFiles(targetName)
        val targetFile = searchMatches.firstOrNull { it.name.contains(targetName, ignoreCase = true) }
            ?: return AssistantResponse(
                text = "Could not locate a text file matching \"$targetName\" to read.",
                category = "FILE_ACTION"
            )

        val readResult = fileManager.readTextFile(targetFile.id, maxChars = 2000)
        return readResult.fold(
            onSuccess = { content ->
                AssistantResponse(
                    text = "Content of ${targetFile.name}:\n\n$content",
                    category = "FILE_ACTION",
                    spokenText = "Reading ${targetFile.name} aloud: $content",
                    shouldSpeak = true
                )
            },
            onFailure = { error ->
                AssistantResponse(
                    text = "Could not read ${targetFile.name}: ${error.localizedMessage}",
                    category = "FILE_ACTION"
                )
            }
        )
    }

    private suspend fun handleSearchFiles(input: String): AssistantResponse {
        val query = input
            .replaceFirst(Regex("""(?i)^(find|search|lookup)\s+(?:file|document|my\s+file|my)\s*"""), "")
            .trim()
            .replace("\"", "")

        if (query.isBlank()) {
            return AssistantResponse(text = "Please specify a file name or keyword to search for, Sir.", category = "FILE_ACTION")
        }

        val results = fileManager.searchFiles(query)
        if (results.isEmpty()) {
            return AssistantResponse(
                text = "No files found matching \"$query\" in accessible directories.",
                category = "FILE_ACTION",
                spokenText = "No files matching $query were found, Sir."
            )
        }

        val builder = StringBuilder("Found ${results.size} file(s) matching \"$query\":\n")
        for ((idx, f) in results.take(5).withIndex()) {
            builder.append("${idx + 1}. 📄 ${f.name} (${f.formattedSize})\n")
        }

        return AssistantResponse(
            text = builder.toString().trim(),
            category = "FILE_ACTION",
            spokenText = "I found ${results.size} matching file(s), Sir."
        )
    }

    private suspend fun handleSearchFilesByExtension(input: String): AssistantResponse {
        val ext = when {
            input.contains("pdf") -> "pdf"
            input.contains("txt") || input.contains("text") -> "txt"
            input.contains("doc") || input.contains("docx") -> "docx"
            input.contains("image") || input.contains("jpg") || input.contains("png") -> "jpg"
            else -> {
                val match = Regex("""(?i)extension\s+([a-zA-Z0-9]+)""").find(input)
                match?.groupValues?.get(1) ?: "pdf"
            }
        }

        val results = fileManager.searchFiles(query = "", extension = ext)
        if (results.isEmpty()) {
            return AssistantResponse(
                text = "No files with extension \".$ext\" were found in authorized folders.",
                category = "FILE_ACTION",
                spokenText = "No $ext files were found, Sir."
            )
        }

        val builder = StringBuilder("Found ${results.size} \".$ext\" file(s):\n")
        for ((idx, f) in results.take(6).withIndex()) {
            builder.append("${idx + 1}. 📄 ${f.name} (${f.formattedSize})\n")
        }

        return AssistantResponse(
            text = builder.toString().trim(),
            category = "FILE_ACTION",
            spokenText = "Found ${results.size} $ext files, Sir."
        )
    }

    private fun handleOpenFile(input: String): AssistantResponse {
        val fileName = input
            .replaceFirst(Regex("""(?i)^(open|view)\s+(?:file|document)\s*"""), "")
            .trim()
            .replace("\"", "")

        val actionResult = fileManager.openFile(fileName)
        return AssistantResponse(
            text = actionResult.feedbackMessage,
            category = "FILE_ACTION"
        )
    }

    private suspend fun handleDeleteFile(input: String): AssistantResponse {
        val fileName = input
            .replaceFirst(Regex("""(?i)^(delete|remove)\s+(?:file|document)\s*"""), "")
            .trim()
            .replace("\"", "")

        val matches = fileManager.searchFiles(fileName)
        val target = matches.firstOrNull { it.name.equals(fileName, ignoreCase = true) }
            ?: return AssistantResponse(
                text = "Cannot find file \"$fileName\" to delete.",
                category = "FILE_ACTION"
            )

        val result = fileManager.deleteFile(target.id, confirmed = true)
        return result.fold(
            onSuccess = {
                AssistantResponse(
                    text = "File \"${target.name}\" has been deleted.",
                    category = "FILE_ACTION",
                    spokenText = "File ${target.name} deleted, Sir."
                )
            },
            onFailure = { error ->
                AssistantResponse(
                    text = "Could not delete ${target.name}: ${error.localizedMessage}",
                    category = "FILE_ACTION"
                )
            }
        )
    }

    // System Settings Handler

    private fun handleSystemSettings(input: String): AssistantResponse {
        val result = deviceActionHandler.openSystemSettings(input)
        return AssistantResponse(
            text = result.feedbackMessage,
            category = "SYSTEM_ACTION"
        )
    }

    // Camera Handler

    private fun handleCamera(): AssistantResponse {
        val result = deviceActionHandler.openCamera()
        return AssistantResponse(
            text = result.feedbackMessage,
            category = "SYSTEM_ACTION"
        )
    }

    // Phone Dialer Handler

    private fun handleDialer(input: String): AssistantResponse {
        val number = input
            .replaceFirst(Regex("""(?i)^(call|dial|phone)\s+"""), "")
            .trim()
        val result = deviceActionHandler.openDialer(number)
        return AssistantResponse(
            text = result.feedbackMessage,
            category = "SYSTEM_ACTION"
        )
    }

    // Fallback

    private suspend fun handleGeneralFallback(input: String, userName: String): AssistantResponse {
        // Query LocalLanguageModel
        val modelResult = localLanguageModel.generateResponse(input)

        if (modelResult.isAvailable) {
            return AssistantResponse(
                text = modelResult.responseText,
                category = "AI_GENERATIVE"
            )
        }

        // Deterministic helpful fallback explaining available capabilities
        val responseText = "I couldn't match a specific command for \"$input\", $userName. You can ask me to launch apps, manage files, add tasks, take notes, schedule reminders, solve calculations, or open settings.\n\n${modelResult.diagnosticInfo}"

        return AssistantResponse(
            text = responseText,
            category = "UNKNOWN",
            spokenText = "I am not certain how to process \"$input\", $userName. Please check the commands list."
        )
    }
}
