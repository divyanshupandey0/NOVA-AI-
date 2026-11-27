package com.example.nova.services.automation

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import com.example.nova.core.permissions.PermissionManager
import java.net.URLEncoder
import java.util.Calendar
import java.util.Locale

data class InstalledAppInfo(
    val label: String,
    val packageName: String
)

data class ContactMatch(
    val displayName: String,
    val phoneNumber: String
)

/**
 * Discovers launchable Android applications, switches between apps, resolves contacts
 * when permitted, and performs app-specific intents (Camera, WhatsApp, YouTube, Spotify, Alarms).
 */
class AppLauncher(
    private val context: Context,
    private val permissionManager: PermissionManager
) {
    private val appContext = context.applicationContext

    fun getInstalledApps(): List<InstalledAppInfo> {
        val pm = appContext.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN, null).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(mainIntent, PackageManager.MATCH_ALL)
            .mapNotNull { info ->
                val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                if (pkg == appContext.packageName) return@mapNotNull null
                val label = info.loadLabel(pm)?.toString()?.trim().orEmpty()
                if (label.isBlank()) null else InstalledAppInfo(label = label, packageName = pkg)
            }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase(Locale.ROOT) }
    }

    fun openApp(rawName: String): AutomationOutcome {
        val appName = normalizeAppAlias(rawName.trim())
        if (appName.isBlank()) {
            return AutomationOutcome(true, "OPEN_APP", "Which app would you like me to open?")
        }
        val apps = getInstalledApps()
        val match = apps.firstOrNull { it.label.equals(appName, ignoreCase = true) }
            ?: apps.firstOrNull { it.label.startsWith(appName, ignoreCase = true) }
            ?: apps.firstOrNull {
                it.label.contains(appName, ignoreCase = true) ||
                    it.packageName.contains(appName, ignoreCase = true)
            }

        return if (match != null) {
            val launchIntent = appContext.packageManager
                .getLaunchIntentForPackage(match.packageName)
                ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (launchIntent != null) {
                appContext.startActivity(launchIntent)
                AutomationOutcome(true, "OPEN_APP", "Opening ${match.label}.")
            } else {
                AutomationOutcome(true, "OPEN_APP", "Unable to launch ${match.label}.")
            }
        } else {
            AutomationOutcome(true, "OPEN_APP", "I couldn't find an app named \"$rawName\" installed.")
        }
    }

    fun switchToApp(rawName: String, accessibilityController: AccessibilityController): AutomationOutcome {
        if (rawName.isNotBlank()) {
            val outcome = openApp(rawName)
            return outcome.copy(commandName = "SWITCH_APP")
        }
        return accessibilityController.navigate("recents").copy(commandName = "SWITCH_APP")
    }

    fun searchInstalledApps(query: String): AutomationOutcome {
        val q = query.trim()
        val apps = getInstalledApps()
        val matches = apps
            .filter { q.isBlank() || it.label.contains(q, ignoreCase = true) }
            .take(10)
            .map { it.label }
        val reply = if (matches.isEmpty()) {
            "No installed apps matched \"$q\"."
        } else {
            "Installed apps (${apps.size} total): ${matches.joinToString(", ")}."
        }
        return AutomationOutcome(true, "APP_SEARCH", reply)
    }

    fun openSystemCamera(): AutomationOutcome {
        val cameraIntent = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return if (cameraIntent.resolveActivity(appContext.packageManager) != null) {
            appContext.startActivity(cameraIntent)
            AutomationOutcome(true, "OPEN_CAMERA", "Opening Camera.")
        } else {
            val fallback = openApp("camera")
            if (fallback.handled) fallback.copy(commandName = "OPEN_CAMERA") else fallback
        }
    }

    fun closeAppGuidance(appName: String): AutomationOutcome {
        val clean = appName.trim()
        val match = getInstalledApps().firstOrNull { it.label.contains(clean, ignoreCase = true) }
        if (match != null) {
            val settingsIntent = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", match.packageName, null)
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            appContext.startActivity(settingsIntent)
            return AutomationOutcome(
                true,
                "CLOSE_APP",
                "Android restricts third-party apps from force-closing other apps directly, so I opened ${match.label} App Info where you can tap Force Stop."
            )
        }
        NovaAccessibilityService.instance?.performRecents()
        return AutomationOutcome(
            true,
            "CLOSE_APP",
            "Android requires user confirmation to close apps. Swipe the app away from Recents."
        )
    }

    fun searchContacts(query: String): List<ContactMatch> {
        if (!permissionManager.isGranted(android.Manifest.permission.READ_CONTACTS)) {
            return emptyList()
        }
        val clean = query.trim()
        val results = mutableListOf<ContactMatch>()
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )
        val selection = if (clean.isNotBlank()) {
            "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?"
        } else null
        val selectionArgs = if (clean.isNotBlank()) arrayOf("%$clean%") else null

        runCatching {
            appContext.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"
            )?.use { cursor ->
                val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                while (cursor.moveToNext() && results.size < 10) {
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else ""
                    val num = if (numIdx >= 0) cursor.getString(numIdx).orEmpty() else ""
                    if (name.isNotBlank() && num.isNotBlank()) {
                        results.add(ContactMatch(name.trim(), num.trim()))
                    }
                }
            }
        }
        return results.distinctBy { it.phoneNumber.filter { ch -> ch.isDigit() || ch == '+' } }
    }

    fun resolvePhoneTarget(rawTarget: String): ContactMatch? {
        val digits = rawTarget.filter { it.isDigit() || it == '+' }
        if (digits.length >= 3 && rawTarget.none { it.isLetter() }) {
            return ContactMatch(rawTarget.trim(), digits)
        }
        return searchContacts(rawTarget).firstOrNull()
    }

    fun openWhatsApp(contact: String, isCall: Boolean, message: String): AutomationOutcome {
        val pm = appContext.packageManager
        val installed = runCatching {
            pm.getPackageInfo("com.whatsapp", 0)
            true
        }.getOrDefault(false)
        if (!installed) {
            return AutomationOutcome(
                handled = true,
                commandName = if (isCall) "WHATSAPP_CALL" else "WHATSAPP_MSG",
                spokenResponse = "WhatsApp is not installed on this device."
            )
        }

        val resolvedDigits = resolvePhoneTarget(contact)?.phoneNumber
            ?.filter { it.isDigit() }
            .orEmpty()
        val intent = if (!isCall && resolvedDigits.isNotBlank()) {
            val encodedMsg = URLEncoder.encode(message, "UTF-8")
            Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://wa.me/$resolvedDigits?text=$encodedMsg")
            ).setPackage("com.whatsapp")
        } else {
            pm.getLaunchIntentForPackage("com.whatsapp")
                ?: Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/"))
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        appContext.startActivity(intent)
        val label = if (isCall) {
            "Opened WhatsApp. Tap the call icon for $contact."
        } else {
            "Opened WhatsApp chat for $contact."
        }
        return AutomationOutcome(true, if (isCall) "WHATSAPP_CALL" else "WHATSAPP_MSG", label)
    }

    fun openYouTubeSearch(query: String): AutomationOutcome {
        val q = URLEncoder.encode(query.ifBlank { "music" }, "UTF-8")
        val ytIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=$q"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        appContext.startActivity(ytIntent)
        return AutomationOutcome(true, "YOUTUBE_PLAY", "Searching YouTube for $query.")
    }

    fun openSpotifySearch(query: String): AutomationOutcome {
        val q = URLEncoder.encode(query.ifBlank { "top hits" }, "UTF-8")
        val spotifyIntent = Intent(Intent.ACTION_VIEW, Uri.parse("spotify:search:$q"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val canOpen = spotifyIntent.resolveActivity(appContext.packageManager) != null
        if (canOpen) {
            appContext.startActivity(spotifyIntent)
        } else {
            appContext.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse("https://open.spotify.com/search/$q"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
        return AutomationOutcome(true, "SPOTIFY_PLAY", "Opening Spotify for $query.")
    }

    fun createAlarm(hour: Int?, minute: Int?, label: String): AutomationOutcome {
        val cal = Calendar.getInstance()
        val h = hour ?: cal.get(Calendar.HOUR_OF_DAY)
        val m = minute ?: ((cal.get(Calendar.MINUTE) + 5) % 60)
        val alarmIntent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, h)
            putExtra(AlarmClock.EXTRA_MINUTES, m)
            putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        appContext.startActivity(alarmIntent)
        return AutomationOutcome(
            true,
            "CREATE_ALARM",
            String.format(Locale.US, "Opened alarm setup for %02d:%02d.", h, m)
        )
    }

    private fun normalizeAppAlias(raw: String): String {
        return when (raw.lowercase(Locale.ROOT)) {
            "cam" -> "camera"
            "calc" -> "calculator"
            "yt" -> "youtube"
            "wa" -> "whatsapp"
            "insta" -> "instagram"
            "browser" -> "chrome"
            else -> raw
        }
    }
}
