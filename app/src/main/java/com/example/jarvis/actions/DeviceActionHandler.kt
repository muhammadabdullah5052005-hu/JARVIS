package com.example.jarvis.actions

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.MediaStore
import android.provider.Settings
import java.net.URLEncoder

data class ActionResult(
    val success: Boolean,
    val feedbackMessage: String
)

interface IDeviceActionHandler {
    fun openApplication(appNameQuery: String): ActionResult
    fun openSystemSettings(settingType: String): ActionResult
    fun openDialer(phoneNumber: String): ActionResult
    fun openCamera(): ActionResult
}

open class DeviceActionHandler(
    private val context: Context,
    private val appLauncherManager: com.example.jarvis.apps.IAppLauncherManager = com.example.jarvis.apps.AppLauncherManager(context)
) : IDeviceActionHandler {

    override fun openApplication(appNameQuery: String): ActionResult {
        return when (val result = appLauncherManager.launchAppByQuery(appNameQuery)) {
            is com.example.jarvis.apps.AppLaunchResult.Success -> ActionResult(true, result.message)
            is com.example.jarvis.apps.AppLaunchResult.DisambiguationRequired -> ActionResult(false, result.promptMessage)
            is com.example.jarvis.apps.AppLaunchResult.NotFound -> ActionResult(false, result.message)
            is com.example.jarvis.apps.AppLaunchResult.Error -> ActionResult(false, result.message)
        }
    }

    override fun openSystemSettings(settingType: String): ActionResult {
        val cleanType = settingType.trim().lowercase()
        val action = when {
            cleanType.contains("wifi") || cleanType.contains("wi-fi") || cleanType.contains("internet") ->
                Settings.ACTION_WIFI_SETTINGS
            cleanType.contains("bluetooth") ->
                Settings.ACTION_BLUETOOTH_SETTINGS
            cleanType.contains("display") || cleanType.contains("brightness") || cleanType.contains("screen") ->
                Settings.ACTION_DISPLAY_SETTINGS
            cleanType.contains("sound") || cleanType.contains("volume") || cleanType.contains("audio") ->
                Settings.ACTION_SOUND_SETTINGS
            cleanType.contains("location") || cleanType.contains("gps") ->
                Settings.ACTION_LOCATION_SOURCE_SETTINGS
            cleanType.contains("app") || cleanType.contains("application") ->
                Settings.ACTION_APPLICATION_SETTINGS
            cleanType.contains("battery") || cleanType.contains("power") ->
                Intent.ACTION_POWER_USAGE_SUMMARY
            else ->
                Settings.ACTION_SETTINGS
        }

        return try {
            val intent = Intent(action).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            ActionResult(true, "Opening $cleanType settings, Sir.")
        } catch (e: Exception) {
            // Fallback to main settings
            try {
                val fallbackIntent = Intent(Settings.ACTION_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(fallbackIntent)
                ActionResult(true, "Opening device settings, Sir.")
            } catch (fallbackError: Exception) {
                ActionResult(false, "Unable to open system settings: ${e.localizedMessage}")
            }
        }
    }

    override fun openDialer(phoneNumber: String): ActionResult {
        val cleanNumber = phoneNumber.filter { it.isDigit() || it == '+' || it == '*' || it == '#' }
        if (cleanNumber.isBlank()) {
            return ActionResult(false, "No valid phone number was provided to dial.")
        }

        return try {
            // Use ACTION_DIAL so it opens the dialer without placing calls automatically
            val intent = Intent(Intent.ACTION_DIAL).apply {
                data = Uri.parse("tel:$cleanNumber")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            ActionResult(true, "Opening phone dialer with $cleanNumber, Sir.")
        } catch (e: Exception) {
            ActionResult(false, "Could not open the dialer: ${e.localizedMessage}")
        }
    }

    override fun openCamera(): ActionResult {
        return try {
            val intent = Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (intent.resolveActivity(context.packageManager) != null) {
                context.startActivity(intent)
                ActionResult(true, "Opening camera, Sir.")
            } else {
                // Fallback to launch camera app by name
                openApplication("camera")
            }
        } catch (e: Exception) {
            ActionResult(false, "Could not open camera: ${e.localizedMessage}")
        }
    }
}
