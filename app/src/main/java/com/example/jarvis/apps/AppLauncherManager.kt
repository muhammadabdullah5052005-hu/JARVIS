package com.example.jarvis.apps

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import com.example.jarvis.actions.ActionResult
import java.util.Locale
import kotlin.math.min

open class AppLauncherManager(private val context: Context) : IAppLauncherManager {

    private val cachedApps = mutableListOf<AppInfo>()
    private var lastCacheTime: Long = 0
    private val cacheTtlMillis = 60_000L // 1 minute cache

    // Speech-recognition aliases and common corrections
    private val speechAliases = mapOf(
        "whats app" to "whatsapp",
        "what's up" to "whatsapp",
        "watsapp" to "whatsapp",
        "wats app" to "whatsapp",
        "you tube" to "youtube",
        "u tube" to "youtube",
        "yt" to "youtube",
        "google chrome" to "chrome",
        "internet browser" to "chrome",
        "web browser" to "chrome",
        "google photos" to "photos",
        "camera roll" to "gallery",
        "my gallery" to "gallery",
        "calc" to "calculator",
        "cam" to "camera",
        "device settings" to "settings",
        "system settings" to "settings",
        "phone settings" to "settings",
        "google maps" to "maps",
        "gps" to "maps",
        "navigation" to "maps",
        "email" to "gmail",
        "mail" to "gmail",
        "google mail" to "gmail",
        "my files" to "files",
        "file manager" to "files",
        "file explorer" to "files",
        "sound" to "music",
        "audio player" to "music",
        "alarm" to "clock",
        "stopwatch" to "clock",
        "timer" to "clock",
        "schedule" to "calendar",
        "events" to "calendar",
        "address book" to "contacts",
        "people" to "contacts",
        "sms" to "messages",
        "texting" to "messages",
        "text messages" to "messages"
    )

    // Common fallback package identifiers
    private val commonPackageMap = mapOf(
        "youtube" to listOf("com.google.android.youtube"),
        "chrome" to listOf("com.android.chrome"),
        "camera" to listOf("com.android.camera", "com.google.android.GoogleCamera"),
        "calculator" to listOf("com.google.android.calculator", "com.android.calculator2", "com.sec.android.app.popupcalculator"),
        "clock" to listOf("com.google.android.deskclock", "com.sec.android.app.clockpackage"),
        "maps" to listOf("com.google.android.apps.maps"),
        "gallery" to listOf("com.google.android.apps.photos", "com.sec.android.gallery3d"),
        "photos" to listOf("com.google.android.apps.photos", "com.sec.android.gallery3d"),
        "calendar" to listOf("com.google.android.calendar"),
        "gmail" to listOf("com.google.android.gm"),
        "whatsapp" to listOf("com.whatsapp"),
        "spotify" to listOf("com.spotify.music"),
        "settings" to listOf("com.android.settings"),
        "files" to listOf("com.google.android.documentsui", "com.android.documentsui", "com.sec.android.app.myfiles")
    )

    @Synchronized
    override fun getInstalledApps(forceRefresh: Boolean): List<AppInfo> {
        val now = System.currentTimeMillis()
        if (!forceRefresh && cachedApps.isNotEmpty() && (now - lastCacheTime < cacheTtlMillis)) {
            return cachedApps.toList()
        }

        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }

        val resolveInfos = try {
            pm.queryIntentActivities(mainIntent, 0)
        } catch (e: Exception) {
            emptyList()
        }

        val apps = mutableListOf<AppInfo>()
        for (info in resolveInfos) {
            val packageName = info.activityInfo.packageName
            val appName = try {
                info.loadLabel(pm).toString()
            } catch (e: Exception) {
                packageName
            }
            val isSystem = (info.activityInfo.applicationInfo?.flags?.and(ApplicationInfo.FLAG_SYSTEM)) != 0
            val versionName = try {
                pm.getPackageInfo(packageName, 0).versionName ?: ""
            } catch (e: Exception) {
                ""
            }
            val icon = try {
                info.loadIcon(pm)
            } catch (e: Exception) {
                null
            }

            apps.add(
                AppInfo(
                    packageName = packageName,
                    appName = appName,
                    activityName = info.activityInfo.name,
                    icon = icon,
                    versionName = versionName,
                    isSystemApp = isSystem
                )
            )
        }

        apps.sortBy { it.appName.lowercase(Locale.ROOT) }
        cachedApps.clear()
        cachedApps.addAll(apps)
        lastCacheTime = now
        return apps
    }

    override fun searchApps(query: String): List<AppInfo> {
        val clean = query.trim().lowercase(Locale.ROOT)
        if (clean.isBlank()) return getInstalledApps()

        return getInstalledApps().filter {
            it.appName.lowercase(Locale.ROOT).contains(clean) ||
                    it.packageName.lowercase(Locale.ROOT).contains(clean)
        }
    }

    override fun resolveApp(appNameQuery: String): AppResolutionResult {
        var clean = appNameQuery.trim().lowercase(Locale.ROOT)
        clean = clean.removePrefix("my ")

        // Check speech aliases first
        val canonicalQuery = speechAliases[clean] ?: clean

        val apps = getInstalledApps()
        if (apps.isEmpty()) {
            return AppResolutionResult.NoMatch(clean)
        }

        // 1. Exact name match
        val exactMatches = apps.filter { it.appName.lowercase(Locale.ROOT) == canonicalQuery || it.appName.lowercase(Locale.ROOT) == clean }
        if (exactMatches.size == 1) {
            return AppResolutionResult.SingleMatch(exactMatches.first())
        } else if (exactMatches.size > 1) {
            return AppResolutionResult.MultipleMatches(appNameQuery, exactMatches)
        }

        // 2. Known package fallback matching
        val candidatePkgs = commonPackageMap[canonicalQuery] ?: commonPackageMap[clean]
        if (candidatePkgs != null) {
            for (pkg in candidatePkgs) {
                val matched = apps.firstOrNull { it.packageName == pkg }
                if (matched != null) {
                    return AppResolutionResult.SingleMatch(matched)
                }
            }
        }

        // 3. Substring matching
        val substringMatches = apps.filter {
            it.appName.lowercase(Locale.ROOT).contains(canonicalQuery) ||
                    canonicalQuery.contains(it.appName.lowercase(Locale.ROOT))
        }

        if (substringMatches.size == 1) {
            return AppResolutionResult.SingleMatch(substringMatches.first())
        } else if (substringMatches.size > 1) {
            // Disambiguation needed
            return AppResolutionResult.MultipleMatches(appNameQuery, substringMatches)
        }

        // 4. Fuzzy Levenshtein matching for minor speech recognition errors
        val fuzzyMatches = apps.map { app ->
            val distance = levenshteinDistance(canonicalQuery, app.appName.lowercase(Locale.ROOT))
            Pair(app, distance)
        }.filter { it.second <= 2 } // Allow up to 2 character edits
            .sortedBy { it.second }

        if (fuzzyMatches.isNotEmpty()) {
            val bestScore = fuzzyMatches.first().second
            val bestMatches = fuzzyMatches.filter { it.second == bestScore }.map { it.first }
            return if (bestMatches.size == 1) {
                AppResolutionResult.SingleMatch(bestMatches.first())
            } else {
                AppResolutionResult.MultipleMatches(appNameQuery, bestMatches)
            }
        }

        // 5. Suggest closest apps
        val suggestions = apps.take(3)
        return AppResolutionResult.NoMatch(appNameQuery, suggestions)
    }

    override fun launchAppByPackage(packageName: String): ActionResult {
        val pm = context.packageManager
        val launchIntent = pm.getLaunchIntentForPackage(packageName)
            ?: return ActionResult(false, "Application \"$packageName\" has no launchable activity.")

        return try {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launchIntent)
            val appLabel = try {
                val info = pm.getApplicationInfo(packageName, 0)
                pm.getApplicationLabel(info).toString()
            } catch (e: Exception) {
                packageName
            }
            ActionResult(true, "Launching $appLabel, Sir.")
        } catch (e: Exception) {
            ActionResult(false, "Unable to launch application: ${e.localizedMessage}")
        }
    }

    override fun launchAppByQuery(appNameQuery: String): AppLaunchResult {
        return when (val resolution = resolveApp(appNameQuery)) {
            is AppResolutionResult.SingleMatch -> {
                val launchResult = launchAppByPackage(resolution.app.packageName)
                if (launchResult.success) {
                    AppLaunchResult.Success(resolution.app.appName, launchResult.feedbackMessage)
                } else {
                    AppLaunchResult.Error(launchResult.feedbackMessage)
                }
            }
            is AppResolutionResult.MultipleMatches -> {
                val candidateList = resolution.matches.take(4).joinToString(", ") { it.appName }
                val prompt = "I found multiple apps matching \"$appNameQuery\": $candidateList. Which one would you like me to open, Sir?"
                AppLaunchResult.DisambiguationRequired(appNameQuery, resolution.matches, prompt)
            }
            is AppResolutionResult.NoMatch -> {
                val suggestions = resolution.suggestions.map { it.appName }
                val msg = "I could not find an installed application matching \"$appNameQuery\"."
                AppLaunchResult.NotFound(msg, suggestions)
            }
        }
    }

    private fun levenshteinDistance(s1: String, s2: String): Int {
        val dp = Array(s1.length + 1) { IntArray(s2.length + 1) }
        for (i in 0..s1.length) dp[i][0] = i
        for (j in 0..s2.length) dp[0][j] = j

        for (i in 1..s1.length) {
            for (j in 1..s2.length) {
                val cost = if (s1[i - 1] == s2[j - 1]) 0 else 1
                dp[i][j] = min(
                    dp[i - 1][j] + 1,
                    min(dp[i][j - 1] + 1, dp[i - 1][j - 1] + cost)
                )
            }
        }
        return dp[s1.length][s2.length]
    }
}
