package com.example.jarvis.apps

import android.graphics.drawable.Drawable

data class AppInfo(
    val packageName: String,
    val appName: String,
    val activityName: String,
    val icon: Drawable? = null,
    val versionName: String = "",
    val isSystemApp: Boolean = false
)

sealed class AppResolutionResult {
    data class SingleMatch(val app: AppInfo) : AppResolutionResult()
    data class MultipleMatches(val query: String, val matches: List<AppInfo>) : AppResolutionResult()
    data class NoMatch(val query: String, val suggestions: List<AppInfo> = emptyList()) : AppResolutionResult()
}

sealed class AppLaunchResult {
    data class Success(val appName: String, val message: String) : AppLaunchResult()
    data class DisambiguationRequired(
        val query: String,
        val matches: List<AppInfo>,
        val promptMessage: String
    ) : AppLaunchResult()
    data class NotFound(val message: String, val suggestions: List<String> = emptyList()) : AppLaunchResult()
    data class Error(val message: String) : AppLaunchResult()
}
