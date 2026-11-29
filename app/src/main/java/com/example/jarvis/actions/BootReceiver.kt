package com.example.jarvis.actions

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.jarvis.JarvisApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            val app = context.applicationContext as? JarvisApplication ?: return
            val reminderRepo = app.reminderRepository
            val reminderScheduler = app.reminderScheduler

            CoroutineScope(Dispatchers.IO).launch {
                val activeReminders = reminderRepo.getActiveRemindersSync()
                for (reminder in activeReminders) {
                    if (reminder.triggerTimeMillis > System.currentTimeMillis()) {
                        reminderScheduler.scheduleReminder(reminder)
                    }
                }
            }
        }
    }
}
