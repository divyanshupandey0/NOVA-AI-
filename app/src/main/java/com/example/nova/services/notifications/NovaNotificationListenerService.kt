package com.example.nova.services.notifications

import android.app.Notification
import android.app.PendingIntent
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap

data class CapturedNotificationAction(
    val index: Int,
    val title: String
)

data class CapturedNotification(
    val key: String,
    val packageName: String,
    val appName: String,
    val title: String,
    val text: String,
    val isCallRelated: Boolean,
    val actions: List<CapturedNotificationAction>,
    val postedTime: Long
)

/**
 * Opt-in NotificationListenerService enabled only with explicit user consent
 * in Android Notification Access settings. Stores recent notification summaries
 * and allowed action PendingIntents in memory.
 */
class NovaNotificationListenerService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        instance = this
        refreshActive()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        refreshActive()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        if (sbn != null) {
            actionIntents.keys.filter { it.startsWith("${sbn.key}::") }
                .forEach { actionIntents.remove(it) }
        }
        refreshActive()
    }

    override fun onDestroy() {
        if (instance === this) {
            instance = null
        }
        super.onDestroy()
    }

    fun dismissByKey(key: String): Boolean {
        return runCatching {
            cancelNotification(key)
            true
        }.getOrDefault(false)
    }

    fun triggerActionByKey(key: String, actionIndex: Int): Boolean {
        val pending = actionIntents["$key::$actionIndex"] ?: return false
        return runCatching {
            pending.send()
            true
        }.getOrDefault(false)
    }

    private fun refreshActive() {
        val freshActions = ConcurrentHashMap<String, PendingIntent>()
        val list = runCatching {
            activeNotifications
                ?.filter { it.packageName != packageName }
                ?.take(20)
                ?.mapNotNull { sbn ->
                    val notif = sbn.notification
                    val extras = notif.extras
                    val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
                    val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
                    if (title.isBlank() && text.isBlank()) return@mapNotNull null

                    val appLabel = runCatching {
                        val ai = packageManager.getApplicationInfo(sbn.packageName, 0)
                        packageManager.getApplicationLabel(ai).toString()
                    }.getOrDefault(sbn.packageName)

                    val isCall = notif.category == Notification.CATEGORY_CALL ||
                        notif.category == Notification.CATEGORY_MISSED_CALL ||
                        sbn.packageName.contains("dialer", ignoreCase = true) ||
                        sbn.packageName.contains("telecom", ignoreCase = true) ||
                        title.contains("missed call", ignoreCase = true) ||
                        title.contains("incoming call", ignoreCase = true)

                    val capturedActions = notif.actions.orEmpty().mapIndexedNotNull { idx, act ->
                        val actTitle = act.title?.toString()?.trim().orEmpty()
                        val intent = act.actionIntent
                        if (actTitle.isBlank() || intent == null) {
                            null
                        } else {
                            freshActions["${sbn.key}::$idx"] = intent
                            CapturedNotificationAction(index = idx, title = actTitle)
                        }
                    }

                    CapturedNotification(
                        key = sbn.key,
                        packageName = sbn.packageName,
                        appName = appLabel,
                        title = title,
                        text = text,
                        isCallRelated = isCall,
                        actions = capturedActions,
                        postedTime = sbn.postTime
                    )
                }.orEmpty()
        }.getOrDefault(emptyList())

        actionIntents.clear()
        actionIntents.putAll(freshActions)
        _notifications.value = list
    }

    companion object {
        @Volatile
        var instance: NovaNotificationListenerService? = null
            private set

        private val actionIntents = ConcurrentHashMap<String, PendingIntent>()
        private val _notifications = MutableStateFlow<List<CapturedNotification>>(emptyList())
        val notifications: StateFlow<List<CapturedNotification>> = _notifications.asStateFlow()
    }
}
