package com.example.jarvis.apps

import com.example.jarvis.actions.ActionResult

interface IAppLauncherManager {
    /**
     * Retrieves all installed launchable applications.
     */
    fun getInstalledApps(forceRefresh: Boolean = false): List<AppInfo>

    /**
     * Filters installed applications by search query.
     */
    fun searchApps(query: String): List<AppInfo>

    /**
     * Resolves an app name or voice query to matching installed application(s).
     */
    fun resolveApp(appNameQuery: String): AppResolutionResult

    /**
     * Launches an application directly by package name.
     */
    fun launchAppByPackage(packageName: String): ActionResult

    /**
     * Resolves and launches an application by user voice query, with disambiguation if multiple apps match.
     */
    fun launchAppByQuery(appNameQuery: String): AppLaunchResult
}
