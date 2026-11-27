package com.example.nova.services.automation

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.Settings
import android.view.KeyEvent
import com.example.nova.core.permissions.PermissionManager
import com.example.nova.services.notifications.NovaNotificationListenerService
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Real Android system hardware & settings control manager.
 * Verifies permissions/capabilities before executing and opens exact system settings
 * when direct OS modification is restricted.
 */
class DeviceControlManager(
    private val context: Context,
    private val permissionManager: PermissionManager,
    private val systemActionManager: SystemActionManager = SystemActionManager(context)
) {
    private val appContext = context.applicationContext

    fun setFlashlight(on: Boolean): AutomationOutcome {
        val cm = appContext.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val cameraId = runCatching {
            cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        }.getOrNull() ?: return AutomationOutcome(
            handled = true,
            commandName = if (on) "FLASHLIGHT_ON" else "FLASHLIGHT_OFF",
            spokenResponse = "No camera flash hardware found on this device."
        )

        return runCatching {
            cm.setTorchMode(cameraId, on)
            AutomationOutcome(
                handled = true,
                commandName = if (on) "FLASHLIGHT_ON" else "FLASHLIGHT_OFF",
                spokenResponse = if (on) "Flashlight turned on." else "Flashlight turned off."
            )
        }.getOrElse { err ->
            AutomationOutcome(
                handled = true,
                commandName = if (on) "FLASHLIGHT_ON" else "FLASHLIGHT_OFF",
                spokenResponse = "Could not toggle flashlight: ${err.localizedMessage}"
            )
        }
    }

    fun adjustVolume(direction: Int): AutomationOutcome {
        val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audioManager.adjustStreamVolume(
            AudioManager.STREAM_MUSIC,
            direction,
            AudioManager.FLAG_SHOW_UI
        )
        val (commandName, response) = when (direction) {
            AudioManager.ADJUST_RAISE -> "VOLUME_UP" to "Volume increased."
            AudioManager.ADJUST_LOWER -> "VOLUME_DOWN" to "Volume decreased."
            AudioManager.ADJUST_MUTE -> "VOLUME_MUTE" to "Volume muted."
            AudioManager.ADJUST_UNMUTE -> "VOLUME_UNMUTE" to "Volume unmuted."
            else -> "VOLUME" to "Volume adjusted."
        }
        return AutomationOutcome(true, commandName, response)
    }

    fun setVolumePercent(percent: Int): AutomationOutcome {
        val clamped = percent.coerceIn(0, 100)
        val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val targetLevel = ((clamped / 100f) * max).roundToInt().coerceIn(0, max)
        audioManager.setStreamVolume(
            AudioManager.STREAM_MUSIC,
            targetLevel,
            AudioManager.FLAG_SHOW_UI
        )
        return AutomationOutcome(
            handled = true,
            commandName = "SET_VOLUME",
            spokenResponse = "Media volume set to $clamped percent."
        )
    }

    fun adjustBrightness(delta: Int): AutomationOutcome {
        if (!Settings.System.canWrite(appContext)) {
            val nav = systemActionManager.openWriteSettings()
            val msg = if (nav.success) {
                "Please allow Modify System Settings so I can adjust screen brightness."
            } else {
                "Modify System Settings permission is required to adjust brightness. ${nav.message}"
            }
            return AutomationOutcome(
                handled = true,
                commandName = if (delta > 0) "BRIGHTNESS_UP" else "BRIGHTNESS_DOWN",
                spokenResponse = msg
            )
        }
        val current = Settings.System.getInt(
            appContext.contentResolver,
            Settings.System.SCREEN_BRIGHTNESS,
            128
        )
        val next = (current + delta).coerceIn(15, 255)
        Settings.System.putInt(
            appContext.contentResolver,
            Settings.System.SCREEN_BRIGHTNESS_MODE,
            Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
        )
        Settings.System.putInt(appContext.contentResolver, Settings.System.SCREEN_BRIGHTNESS, next)
        return AutomationOutcome(
            handled = true,
            commandName = if (delta > 0) "BRIGHTNESS_UP" else "BRIGHTNESS_DOWN",
            spokenResponse = if (delta > 0) "Brightness increased." else "Brightness decreased."
        )
    }

    fun setBrightnessPercent(percent: Int): AutomationOutcome {
        val clamped = percent.coerceIn(5, 100)
        if (!Settings.System.canWrite(appContext)) {
            val nav = systemActionManager.openWriteSettings()
            val msg = if (nav.success) {
                "Please allow Modify System Settings so I can set brightness to $clamped percent."
            } else {
                "Modify System Settings permission is required to set brightness. ${nav.message}"
            }
            return AutomationOutcome(
                handled = true,
                commandName = "SET_BRIGHTNESS",
                spokenResponse = msg
            )
        }
        val value = ((clamped / 100f) * 255f).roundToInt().coerceIn(10, 255)
        Settings.System.putInt(
            appContext.contentResolver,
            Settings.System.SCREEN_BRIGHTNESS_MODE,
            Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
        )
        Settings.System.putInt(appContext.contentResolver, Settings.System.SCREEN_BRIGHTNESS, value)
        return AutomationOutcome(
            handled = true,
            commandName = "SET_BRIGHTNESS",
            spokenResponse = "Screen brightness set to $clamped percent."
        )
    }

    fun getBatteryStatus(): AutomationOutcome {
        val intent = appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val bm = appContext.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val levelFromIntent = intent?.let {
            val lvl = it.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = it.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            if (lvl >= 0 && scale > 0) ((lvl * 100f) / scale).roundToInt() else null
        }
        val level = levelFromIntent ?: bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val tempTenths = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) ?: -1
        val tempPart = if (tempTenths > 0) {
            String.format(Locale.US, " Battery temperature is %.1f°C.", tempTenths / 10f)
        } else ""
        val stateLabel = if (status == BatteryManager.BATTERY_STATUS_FULL) {
            "fully charged"
        } else if (isCharging) {
            "charging"
        } else {
            "discharging"
        }
        return AutomationOutcome(
            handled = true,
            commandName = "BATTERY_STATUS",
            spokenResponse = "Battery is at $level percent and currently $stateLabel.$tempPart"
        )
    }

    fun getStorageStatus(): AutomationOutcome {
        val stat = StatFs(Environment.getDataDirectory().path)
        val totalBytes = stat.blockSizeLong * stat.blockCountLong
        val availableBytes = stat.blockSizeLong * stat.availableBlocksLong
        val usedBytes = (totalBytes - availableBytes).coerceAtLeast(0L)
        val totalGb = totalBytes / (1024.0 * 1024.0 * 1024.0)
        val freeGb = availableBytes / (1024.0 * 1024.0 * 1024.0)
        val usedPercent = if (totalBytes > 0) ((usedBytes * 100.0) / totalBytes).roundToInt() else 0
        return AutomationOutcome(
            handled = true,
            commandName = "STORAGE_STATUS",
            spokenResponse = String.format(
                Locale.US,
                "Internal storage: %.1f GB available out of %.1f GB (%d%% used).",
                freeGb,
                totalGb,
                usedPercent
            )
        )
    }

    fun setDoNotDisturb(enable: Boolean?): AutomationOutcome {
        val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (!nm.isNotificationPolicyAccessGranted) {
            val nav = systemActionManager.openDndPolicySettings()
            val msg = if (nav.success) {
                "Please grant Do Not Disturb access to NOVA in Notification Policy settings."
            } else {
                "Do Not Disturb policy access is required. ${nav.message}"
            }
            return AutomationOutcome(
                handled = true,
                commandName = "TOGGLE_DND",
                spokenResponse = msg
            )
        }
        val currentFilter = nm.currentInterruptionFilter
        val targetOn = enable ?: (currentFilter == NotificationManager.INTERRUPTION_FILTER_ALL)
        val nextFilter = if (targetOn) {
            NotificationManager.INTERRUPTION_FILTER_PRIORITY
        } else {
            NotificationManager.INTERRUPTION_FILTER_ALL
        }
        nm.setInterruptionFilter(nextFilter)
        return AutomationOutcome(
            handled = true,
            commandName = "TOGGLE_DND",
            spokenResponse = if (targetOn) "Do Not Disturb turned on." else "Do Not Disturb turned off."
        )
    }

    fun setAutoRotation(enable: Boolean?): AutomationOutcome {
        if (!Settings.System.canWrite(appContext)) {
            val nav = systemActionManager.openWriteSettings()
            val msg = if (nav.success) {
                "Please allow Modify System Settings so I can change screen rotation."
            } else {
                "Modify System Settings permission is required to change rotation. ${nav.message}"
            }
            return AutomationOutcome(
                handled = true,
                commandName = "TOGGLE_ROTATION",
                spokenResponse = msg
            )
        }
        val current = Settings.System.getInt(
            appContext.contentResolver,
            Settings.System.ACCELEROMETER_ROTATION,
            1
        )
        val targetOn = enable ?: (current == 0)
        Settings.System.putInt(
            appContext.contentResolver,
            Settings.System.ACCELEROMETER_ROTATION,
            if (targetOn) 1 else 0
        )
        return AutomationOutcome(
            handled = true,
            commandName = "TOGGLE_ROTATION",
            spokenResponse = if (targetOn) "Auto-rotate turned on." else "Screen rotation locked."
        )
    }

    fun openSettings(section: String): AutomationOutcome {
        return systemActionManager.navigateToSection(section)
    }

    fun controlMedia(action: String): AutomationOutcome {
        val snap = permissionManager.snapshot()
        if (snap.notificationListenerGranted) {
            val sessionMgr = appContext.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
            val listener = ComponentName(appContext, NovaNotificationListenerService::class.java)
            val controllers = runCatching { sessionMgr.getActiveSessions(listener) }.getOrDefault(emptyList())
            val primary = controllers.firstOrNull { controller ->
                val state = controller.playbackState?.state
                state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_PAUSED
            } ?: controllers.firstOrNull()

            if (primary != null) {
                val controls = primary.transportControls
                val title = primary.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
                val suffix = if (!title.isNullOrBlank()) " ($title)" else ""
                when (action) {
                    "PLAY_MEDIA" -> {
                        controls.play()
                        return AutomationOutcome(true, "PLAY_MEDIA", "Resumed media playback$suffix.")
                    }
                    "PAUSE_MEDIA" -> {
                        controls.pause()
                        return AutomationOutcome(true, "PAUSE_MEDIA", "Paused media playback$suffix.")
                    }
                    "NEXT_TRACK" -> {
                        controls.skipToNext()
                        return AutomationOutcome(true, "NEXT_TRACK", "Skipped to next track.")
                    }
                    "PREVIOUS_TRACK" -> {
                        controls.skipToPrevious()
                        return AutomationOutcome(true, "PREVIOUS_TRACK", "Returned to previous track.")
                    }
                    "NOW_PLAYING" -> {
                        val artist = primary.metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST).orEmpty()
                        val msg = if (!title.isNullOrBlank()) {
                            if (artist.isNotBlank()) "Now playing: $title by $artist." else "Now playing: $title."
                        } else {
                            "An active media session (${primary.packageName}) is running."
                        }
                        return AutomationOutcome(true, "NOW_PLAYING", msg)
                    }
                }
            } else if (action == "NOW_PLAYING") {
                return AutomationOutcome(true, "NOW_PLAYING", "No active media playback detected.")
            }
        } else if (action == "NOW_PLAYING") {
            val nav = systemActionManager.openNotificationAccessSettings()
            val msg = if (nav.success) {
                "Enable Notification Access so NOVA can read active Android media sessions."
            } else {
                "Notification Access is required to read active media sessions. ${nav.message}"
            }
            return AutomationOutcome(
                handled = true,
                commandName = "NOW_PLAYING",
                spokenResponse = msg
            )
        }

        // Fallback to standard Android AudioManager hardware media key dispatch
        val (keyCode, reply) = when (action) {
            "PLAY_MEDIA" -> KeyEvent.KEYCODE_MEDIA_PLAY to "Resumed media playback."
            "PAUSE_MEDIA" -> KeyEvent.KEYCODE_MEDIA_PAUSE to "Paused media playback."
            "NEXT_TRACK" -> KeyEvent.KEYCODE_MEDIA_NEXT to "Skipped to next track."
            "PREVIOUS_TRACK" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS to "Returned to previous track."
            else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE to "Toggled media playback."
        }
        val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        return AutomationOutcome(true, action, reply)
    }

    fun capabilitySummary(): String {
        val snap = permissionManager.snapshot()
        return buildString {
            append("Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT}) • ")
            append("WriteSettings=${snap.writeSettingsGranted}, ")
            append("DND=${snap.notificationPolicyGranted}, ")
            append("Accessibility=${snap.accessibilityGranted}, ")
            append("NotifAccess=${snap.notificationListenerGranted}")
        }
    }
}
