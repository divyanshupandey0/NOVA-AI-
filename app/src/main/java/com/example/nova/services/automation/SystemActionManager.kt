package com.example.nova.services.automation

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import java.util.Locale

/**
 * Supported Android system settings screens reachable via explicit intent navigation.
 */
enum class SystemSettingsDestination(
    val displayName: String,
    val primaryAction: String,
    val fallbackActions: List<String> = listOf(Settings.ACTION_SETTINGS)
) {
    WIFI(
        displayName = "Wi-Fi",
        primaryAction = Settings.ACTION_WIFI_SETTINGS,
        fallbackActions = listOf(Settings.ACTION_WIRELESS_SETTINGS, Settings.ACTION_SETTINGS)
    ),
    BLUETOOTH(
        displayName = "Bluetooth",
        primaryAction = Settings.ACTION_BLUETOOTH_SETTINGS,
        fallbackActions = listOf(Settings.ACTION_WIRELESS_SETTINGS, Settings.ACTION_SETTINGS)
    ),
    DISPLAY(
        displayName = "Display",
        primaryAction = Settings.ACTION_DISPLAY_SETTINGS,
        fallbackActions = listOf(Settings.ACTION_SETTINGS)
    ),
    SOUND(
        displayName = "Sound",
        primaryAction = Settings.ACTION_SOUND_SETTINGS,
        fallbackActions = listOf(Settings.ACTION_SETTINGS)
    ),
    HOTSPOT(
        displayName = "Hotspot",
        primaryAction = Settings.ACTION_WIRELESS_SETTINGS,
        fallbackActions = listOf(Settings.ACTION_SETTINGS)
    ),
    BATTERY(
        displayName = "Battery",
        primaryAction = Settings.ACTION_BATTERY_SAVER_SETTINGS,
        fallbackActions = listOf(Settings.ACTION_SETTINGS)
    ),
    STORAGE(
        displayName = "Storage",
        primaryAction = Settings.ACTION_INTERNAL_STORAGE_SETTINGS,
        fallbackActions = listOf(Settings.ACTION_MEMORY_CARD_SETTINGS, Settings.ACTION_SETTINGS)
    ),
    DND(
        displayName = "Do Not Disturb",
        primaryAction = Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS,
        fallbackActions = listOf(Settings.ACTION_SOUND_SETTINGS, Settings.ACTION_SETTINGS)
    ),
    ACCESSIBILITY(
        displayName = "Accessibility",
        primaryAction = Settings.ACTION_ACCESSIBILITY_SETTINGS,
        fallbackActions = listOf(Settings.ACTION_SETTINGS)
    ),
    NOTIFICATION_ACCESS(
        displayName = "Notification Access",
        primaryAction = Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS,
        fallbackActions = listOf(Settings.ACTION_SETTINGS)
    ),
    WRITE_SETTINGS(
        displayName = "Modify System Settings",
        primaryAction = Settings.ACTION_MANAGE_WRITE_SETTINGS,
        fallbackActions = listOf(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Settings.ACTION_SETTINGS)
    ),
    APP_DETAILS(
        displayName = "App Settings",
        primaryAction = Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        fallbackActions = listOf(Settings.ACTION_SETTINGS)
    ),
    LOCATION(
        displayName = "Location",
        primaryAction = Settings.ACTION_LOCATION_SOURCE_SETTINGS,
        fallbackActions = listOf(Settings.ACTION_SETTINGS)
    ),
    SECURITY(
        displayName = "Security",
        primaryAction = Settings.ACTION_SECURITY_SETTINGS,
        fallbackActions = listOf(Settings.ACTION_SETTINGS)
    ),
    DATE_TIME(
        displayName = "Date & Time",
        primaryAction = Settings.ACTION_DATE_SETTINGS,
        fallbackActions = listOf(Settings.ACTION_SETTINGS)
    ),
    AIRPLANE_MODE(
        displayName = "Airplane Mode",
        primaryAction = Settings.ACTION_AIRPLANE_MODE_SETTINGS,
        fallbackActions = listOf(Settings.ACTION_WIRELESS_SETTINGS, Settings.ACTION_SETTINGS)
    ),
    MOBILE_NETWORK(
        displayName = "Mobile Network",
        primaryAction = Settings.ACTION_DATA_ROAMING_SETTINGS,
        fallbackActions = listOf(Settings.ACTION_WIRELESS_SETTINGS, Settings.ACTION_SETTINGS)
    ),
    MAIN_SETTINGS(
        displayName = "System Settings",
        primaryAction = Settings.ACTION_SETTINGS,
        fallbackActions = emptyList()
    )
}

data class SystemActionResult(
    val success: Boolean,
    val destination: SystemSettingsDestination,
    val usedFallback: Boolean = false,
    val launchedAction: String? = null,
    val message: String,
    val errorCause: String? = null
)

/**
 * Handles intent-based navigation to Android system settings screens (Wi-Fi, Bluetooth, Display,
 * Sound, Hotspot, Battery, Storage, Accessibility, Notification Access, etc.) with ordered
 * fallback chains and safe ActivityNotFound / SecurityException error handling.
 */
class SystemActionManager(context: Context) {
    private val appContext = context.applicationContext

    fun openWifiSettings(): SystemActionResult = navigateTo(SystemSettingsDestination.WIFI)

    fun openBluetoothSettings(): SystemActionResult = navigateTo(SystemSettingsDestination.BLUETOOTH)

    fun openDisplaySettings(): SystemActionResult = navigateTo(SystemSettingsDestination.DISPLAY)

    fun openSoundSettings(): SystemActionResult = navigateTo(SystemSettingsDestination.SOUND)

    fun openHotspotSettings(): SystemActionResult = navigateTo(SystemSettingsDestination.HOTSPOT)

    fun openBatterySettings(): SystemActionResult = navigateTo(SystemSettingsDestination.BATTERY)

    fun openStorageSettings(): SystemActionResult = navigateTo(SystemSettingsDestination.STORAGE)

    fun openDndPolicySettings(): SystemActionResult = navigateTo(SystemSettingsDestination.DND)

    fun openAccessibilitySettings(): SystemActionResult = navigateTo(SystemSettingsDestination.ACCESSIBILITY)

    fun openNotificationAccessSettings(): SystemActionResult = navigateTo(SystemSettingsDestination.NOTIFICATION_ACCESS)

    fun openWriteSettings(): SystemActionResult = navigateTo(SystemSettingsDestination.WRITE_SETTINGS)

    fun openAppDetailsSettings(): SystemActionResult = navigateTo(SystemSettingsDestination.APP_DETAILS)

    fun navigateToSection(section: String): AutomationOutcome {
        val destination = resolveDestination(section)
        val result = navigateTo(destination)
        return AutomationOutcome(
            handled = true,
            commandName = "OPEN_SETTINGS",
            spokenResponse = result.message
        )
    }

    fun navigateTo(destination: SystemSettingsDestination): SystemActionResult {
        val candidates = buildIntentCandidates(destination)
        return executeFallbackChain(
            items = candidates,
            destination = destination,
            canResolve = { candidate ->
                candidate.intent.resolveActivity(appContext.packageManager) != null
            },
            launcher = { candidate ->
                runCatching {
                    appContext.startActivity(candidate.intent)
                }
            }
        )
    }

    /**
     * Launches any external [Intent] safely with optional fallback intent, catching
     * [ActivityNotFoundException], [SecurityException], and unexpected launch failures.
     */
    fun launchIntentSafely(
        intent: Intent,
        actionLabel: String,
        fallbackIntent: Intent? = null
    ): Result<String> {
        val primaryAttempt = tryStart(intent)
        if (primaryAttempt.isSuccess) {
            return Result.success("Opened $actionLabel.")
        }
        if (fallbackIntent != null) {
            val fallbackAttempt = tryStart(fallbackIntent)
            if (fallbackAttempt.isSuccess) {
                return Result.success("Opened fallback screen for $actionLabel.")
            }
            val err = fallbackAttempt.exceptionOrNull() ?: primaryAttempt.exceptionOrNull()
            return Result.failure(
                IllegalStateException(
                    "Unable to open $actionLabel: ${describeException(err)}",
                    err
                )
            )
        }
        val err = primaryAttempt.exceptionOrNull()
        return Result.failure(
            IllegalStateException(
                "Unable to open $actionLabel: ${describeException(err)}",
                err
            )
        )
    }

    private fun tryStart(intent: Intent): Result<Unit> {
        return try {
            val prepared = Intent(intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val pm: PackageManager = appContext.packageManager
            if (prepared.resolveActivity(pm) == null) {
                return Result.failure(ActivityNotFoundException("No activity found to handle ${prepared.action ?: prepared.component}"))
            }
            appContext.startActivity(prepared)
            Result.success(Unit)
        } catch (e: ActivityNotFoundException) {
            Result.failure(e)
        } catch (e: SecurityException) {
            Result.failure(e)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private data class IntentCandidate(
        val actionName: String,
        val isFallback: Boolean,
        val intent: Intent
    )

    private fun buildIntentCandidates(destination: SystemSettingsDestination): List<IntentCandidate> {
        val candidates = mutableListOf<IntentCandidate>()

        if (destination == SystemSettingsDestination.HOTSPOT) {
            candidates += IntentCandidate(
                actionName = "com.android.settings.TetherSettings",
                isFallback = false,
                intent = Intent().setClassName(
                    "com.android.settings",
                    "com.android.settings.TetherSettings"
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }

        val actions = actionSequenceFor(destination)
        actions.forEachIndexed { index, action ->
            val isFallback = if (destination == SystemSettingsDestination.HOTSPOT) true else index > 0
            candidates += IntentCandidate(
                actionName = action,
                isFallback = isFallback,
                intent = createIntentForAction(action)
            )
        }
        return candidates
    }

    private fun createIntentForAction(action: String): Intent {
        val needsPackageUri = action == Settings.ACTION_MANAGE_WRITE_SETTINGS ||
            action == Settings.ACTION_APPLICATION_DETAILS_SETTINGS
        val intent = if (needsPackageUri) {
            Intent(action, Uri.fromParts("package", appContext.packageName, null))
        } else {
            Intent(action)
        }
        return intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    private fun executeFallbackChain(
        items: List<IntentCandidate>,
        destination: SystemSettingsDestination,
        canResolve: (IntentCandidate) -> Boolean,
        launcher: (IntentCandidate) -> Result<Unit>
    ): SystemActionResult {
        var lastError: Throwable? = null
        for (candidate in items) {
            val resolvable = try {
                canResolve(candidate)
            } catch (e: Exception) {
                lastError = e
                false
            }
            if (!resolvable) {
                if (lastError == null) {
                    lastError = ActivityNotFoundException("No handler resolved for ${candidate.actionName}")
                }
                continue
            }

            val result = launcher(candidate)
            if (result.isSuccess) {
                val msg = if (!candidate.isFallback) {
                    "Opened ${destination.displayName} settings."
                } else {
                    "${destination.displayName} settings unavailable directly; opened fallback system settings."
                }
                return SystemActionResult(
                    success = true,
                    destination = destination,
                    usedFallback = candidate.isFallback,
                    launchedAction = candidate.actionName,
                    message = msg
                )
            } else {
                lastError = result.exceptionOrNull() ?: lastError
            }
        }

        val reason = describeException(lastError)
        return SystemActionResult(
            success = false,
            destination = destination,
            usedFallback = false,
            launchedAction = null,
            message = "Could not open ${destination.displayName} settings ($reason).",
            errorCause = reason
        )
    }

    companion object {
        fun resolveDestination(section: String): SystemSettingsDestination {
            val normalized = section
                .lowercase(Locale.ROOT)
                .replace("settings", "")
                .replace("open ", "")
                .trim()

            return when {
                normalized in setOf("wifi", "wi-fi", "wi fi", "wlan") -> SystemSettingsDestination.WIFI
                normalized in setOf("bluetooth", "bt") -> SystemSettingsDestination.BLUETOOTH
                normalized in setOf("display", "brightness", "rotation", "screen") -> SystemSettingsDestination.DISPLAY
                normalized in setOf("sound", "volume", "audio", "ringtone") -> SystemSettingsDestination.SOUND
                normalized in setOf("hotspot", "tether", "tethering") -> SystemSettingsDestination.HOTSPOT
                normalized in setOf("battery", "power", "battery saver") -> SystemSettingsDestination.BATTERY
                normalized in setOf("storage", "disk", "memory") -> SystemSettingsDestination.STORAGE
                normalized in setOf("dnd", "do not disturb", "notification_policy", "notification policy") ->
                    SystemSettingsDestination.DND
                normalized in setOf("accessibility", "a11y") -> SystemSettingsDestination.ACCESSIBILITY
                normalized in setOf("notification_listener", "notification access", "notifications") ->
                    SystemSettingsDestination.NOTIFICATION_ACCESS
                normalized in setOf("write_settings", "write settings", "modify settings") ->
                    SystemSettingsDestination.WRITE_SETTINGS
                normalized in setOf("app", "app_details", "app details", "permissions") ->
                    SystemSettingsDestination.APP_DETAILS
                normalized in setOf("location", "gps") -> SystemSettingsDestination.LOCATION
                normalized in setOf("security", "privacy", "lock") -> SystemSettingsDestination.SECURITY
                normalized in setOf("date", "time", "date and time", "date & time") ->
                    SystemSettingsDestination.DATE_TIME
                normalized in setOf("airplane", "airplane mode", "flight mode") ->
                    SystemSettingsDestination.AIRPLANE_MODE
                normalized in setOf("mobile", "mobile network", "cellular", "mobile data", "sim") ->
                    SystemSettingsDestination.MOBILE_NETWORK
                else -> SystemSettingsDestination.MAIN_SETTINGS
            }
        }

        fun actionSequenceFor(destination: SystemSettingsDestination): List<String> {
            return (listOf(destination.primaryAction) + destination.fallbackActions).distinct()
        }

        /**
         * Pure-Kotlin fallback-chain evaluator so intent resolution and error recovery logic can
         * be verified directly in JVM unit tests without an Android framework dependency.
         */
        fun evaluateNavigationChain(
            destination: SystemSettingsDestination,
            tryLaunch: (action: String) -> Result<Unit>
        ): SystemActionResult {
            val actions = actionSequenceFor(destination)
            var lastError: Throwable? = null
            actions.forEachIndexed { index, action ->
                val attempt = tryLaunch(action)
                if (attempt.isSuccess) {
                    val isFallback = index > 0
                    val msg = if (!isFallback) {
                        "Opened ${destination.displayName} settings."
                    } else {
                        "${destination.displayName} settings unavailable directly; opened fallback system settings."
                    }
                    return SystemActionResult(
                        success = true,
                        destination = destination,
                        usedFallback = isFallback,
                        launchedAction = action,
                        message = msg
                    )
                }
                lastError = attempt.exceptionOrNull()
            }
            val reason = describeException(lastError)
            return SystemActionResult(
                success = false,
                destination = destination,
                usedFallback = false,
                launchedAction = null,
                message = "Could not open ${destination.displayName} settings ($reason).",
                errorCause = reason
            )
        }

        private fun describeException(error: Throwable?): String {
            return when (error) {
                is ActivityNotFoundException -> "settings screen not supported on this device"
                is SecurityException -> "permission denied by system"
                null -> "no compatible settings screen found"
                else -> error.localizedMessage?.takeIf { it.isNotBlank() } ?: error::class.java.simpleName
            }
        }
    }
}
