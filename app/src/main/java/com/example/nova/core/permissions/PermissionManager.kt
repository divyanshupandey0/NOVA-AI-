package com.example.nova.core.permissions

import android.Manifest
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.nova.services.automation.NovaAccessibilityService

data class PermissionSnapshot(
    val microphoneGranted: Boolean,
    val cameraGranted: Boolean,
    val notificationsGranted: Boolean,
    val phoneCallGranted: Boolean,
    val smsGranted: Boolean,
    val contactsGranted: Boolean,
    val locationGranted: Boolean,
    val writeSettingsGranted: Boolean,
    val notificationPolicyGranted: Boolean,
    val notificationListenerGranted: Boolean,
    val accessibilityGranted: Boolean
)

class PermissionManager(private val context: Context) {

    fun snapshot(): PermissionSnapshot {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        return PermissionSnapshot(
            microphoneGranted = isGranted(Manifest.permission.RECORD_AUDIO),
            cameraGranted = isGranted(Manifest.permission.CAMERA),
            notificationsGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                isGranted(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                true
            },
            phoneCallGranted = isGranted(Manifest.permission.CALL_PHONE),
            smsGranted = isGranted(Manifest.permission.SEND_SMS),
            contactsGranted = isGranted(Manifest.permission.READ_CONTACTS),
            locationGranted = isGranted(Manifest.permission.ACCESS_COARSE_LOCATION),
            writeSettingsGranted = Settings.System.canWrite(context),
            notificationPolicyGranted = nm.isNotificationPolicyAccessGranted,
            notificationListenerGranted = NotificationManagerCompat
                .getEnabledListenerPackages(context)
                .contains(context.packageName),
            accessibilityGranted = isAccessibilityServiceEnabled()
        )
    }

    fun isGranted(permission: String): Boolean {
        return ContextCompat.checkSelfPermission(context, permission) ==
            PackageManager.PERMISSION_GRANTED
    }

    fun isAccessibilityServiceEnabled(): Boolean {
        val expected = ComponentName(context, NovaAccessibilityService::class.java)
            .flattenToString()
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        return enabled.split(':').any { it.equals(expected, ignoreCase = true) }
    }

    fun openAppSettingsIntent(): Intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", context.packageName, null)
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun openWriteSettingsIntent(): Intent = Intent(
        Settings.ACTION_MANAGE_WRITE_SETTINGS,
        Uri.fromParts("package", context.packageName, null)
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun openNotificationListenerIntent(): Intent =
        Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun openNotificationPolicyIntent(): Intent =
        Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun openAccessibilitySettingsIntent(): Intent =
        Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}
