package com.example.nova.services.notifications

import android.content.Context
import com.example.nova.core.database.UserPreferences
import com.example.nova.core.permissions.PermissionManager
import com.example.nova.services.automation.AutomationOutcome
import com.example.nova.services.automation.SystemActionManager

/**
 * Coordinates permission-gated notification reading, call-notification filtering,
 * user-selected app filtering, and executing notification actions where Android allows.
 */
class NotificationController(
    private val context: Context,
    private val permissionManager: PermissionManager,
    private val preferencesProvider: () -> UserPreferences,
    private val systemActionManager: SystemActionManager = SystemActionManager(context)
) {
    private val appContext = context.applicationContext

    fun readNotifications(
        onlyCallRelated: Boolean = false,
        respectAppFilter: Boolean = true
    ): AutomationOutcome {
        val snap = permissionManager.snapshot()
        if (!snap.notificationListenerGranted) {
            val nav = systemActionManager.openNotificationAccessSettings()
            val msg = if (nav.success) {
                "Please enable NOVA Notification Reader in Android settings so I can read your notifications."
            } else {
                "Notification Reader permission is required. ${nav.message}"
            }
            return AutomationOutcome(
                handled = true,
                commandName = if (onlyCallRelated) "READ_CALL_NOTIFICATIONS" else "READ_NOTIFICATIONS",
                spokenResponse = msg
            )
        }

        val allActive = NovaNotificationListenerService.notifications.value
        val allowedPackages = preferencesProvider().allowedNotificationPackages
        val filtered = allActive.filter { item ->
            val callOk = !onlyCallRelated || item.isCallRelated
            val pkgOk = !respectAppFilter || allowedPackages.isEmpty() ||
                allowedPackages.contains(item.packageName)
            callOk && pkgOk
        }

        val reply = when {
            onlyCallRelated && filtered.isEmpty() ->
                "You have no active call or missed-call notifications right now."
            filtered.isEmpty() && allowedPackages.isNotEmpty() ->
                "No unread notifications from your selected notification apps."
            filtered.isEmpty() ->
                "You have no unread notifications right now."
            else -> {
                val summary = filtered.take(5).joinToString(". ") { item ->
                    val actionsHint = if (item.actions.isNotEmpty()) {
                        " (Actions: ${item.actions.joinToString(", ") { it.title }})"
                    } else ""
                    "${item.appName}: ${item.title} — ${item.text}$actionsHint"
                }
                val prefix = if (onlyCallRelated) "Call notifications: " else "Recent notifications: "
                prefix + summary
            }
        }
        return AutomationOutcome(
            handled = true,
            commandName = if (onlyCallRelated) "READ_CALL_NOTIFICATIONS" else "READ_NOTIFICATIONS",
            spokenResponse = reply
        )
    }

    fun dismissNotification(appOrTitleQuery: String): AutomationOutcome {
        val snap = permissionManager.snapshot()
        if (!snap.notificationListenerGranted) {
            val nav = systemActionManager.openNotificationAccessSettings()
            val msg = if (nav.success) {
                "Please enable NOVA Notification Reader in Android settings first."
            } else {
                "Notification Reader permission is required. ${nav.message}"
            }
            return AutomationOutcome(
                handled = true,
                commandName = "DISMISS_NOTIFICATION",
                spokenResponse = msg
            )
        }
        val service = NovaNotificationListenerService.instance
            ?: return AutomationOutcome(
                handled = true,
                commandName = "DISMISS_NOTIFICATION",
                spokenResponse = "Notification service is still connecting. Try again in a moment."
            )

        val q = appOrTitleQuery.trim()
        val match = NovaNotificationListenerService.notifications.value.firstOrNull {
            q.isBlank() ||
                it.appName.contains(q, ignoreCase = true) ||
                it.title.contains(q, ignoreCase = true)
        } ?: return AutomationOutcome(
            handled = true,
            commandName = "DISMISS_NOTIFICATION",
            spokenResponse = "No matching active notification found to dismiss."
        )

        val ok = service.dismissByKey(match.key)
        return AutomationOutcome(
            handled = true,
            commandName = "DISMISS_NOTIFICATION",
            spokenResponse = if (ok) {
                "Dismissed notification from ${match.appName}."
            } else {
                "Android did not allow dismissing that notification."
            }
        )
    }

    fun triggerNotificationAction(actionLabel: String, appFilter: String = ""): AutomationOutcome {
        val snap = permissionManager.snapshot()
        if (!snap.notificationListenerGranted) {
            val nav = systemActionManager.openNotificationAccessSettings()
            val msg = if (nav.success) {
                "Please enable NOVA Notification Reader in Android settings first."
            } else {
                "Notification Reader permission is required. ${nav.message}"
            }
            return AutomationOutcome(
                handled = true,
                commandName = "NOTIFICATION_ACTION",
                spokenResponse = msg
            )
        }
        val service = NovaNotificationListenerService.instance
            ?: return AutomationOutcome(
                handled = true,
                commandName = "NOTIFICATION_ACTION",
                spokenResponse = "Notification service is still connecting."
            )

        val active = NovaNotificationListenerService.notifications.value
        val candidate = active.firstOrNull { notif ->
            (appFilter.isBlank() || notif.appName.contains(appFilter, ignoreCase = true)) &&
                notif.actions.any { it.title.contains(actionLabel, ignoreCase = true) }
        } ?: return AutomationOutcome(
            handled = true,
            commandName = "NOTIFICATION_ACTION",
            spokenResponse = "Couldn't find an active notification with action \"$actionLabel\"."
        )

        val action = candidate.actions.first { it.title.contains(actionLabel, ignoreCase = true) }
        val ok = service.triggerActionByKey(candidate.key, action.index)
        return AutomationOutcome(
            handled = true,
            commandName = "NOTIFICATION_ACTION",
            spokenResponse = if (ok) {
                "Triggered \"${action.title}\" on ${candidate.appName} notification."
            } else {
                "Couldn't run \"${action.title}\" — Android may require direct interaction."
            }
        )
    }
}
