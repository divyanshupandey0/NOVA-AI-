package com.example.nova.services.automation

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.telephony.SmsManager
import com.example.nova.core.database.NovaRepository
import com.example.nova.core.network.WeatherService
import com.example.nova.core.network.WebSearchService
import com.example.nova.core.permissions.PermissionManager
import com.example.nova.services.notifications.NotificationController
import com.example.nova.services.screen.ScreenCaptureService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Central action execution engine connecting [DeviceControlManager], [AppLauncher],
 * [AccessibilityController], [NotificationController], and [AutomationHistoryManager]
 * with capability verification and explicit user consent for sensitive operations.
 */
class ActionExecutor(
    private val context: Context,
    private val repository: NovaRepository,
    private val permissionManager: PermissionManager,
    private val deviceControlManager: DeviceControlManager,
    private val appLauncher: AppLauncher,
    private val accessibilityController: AccessibilityController,
    private val notificationController: NotificationController,
    private val historyManager: AutomationHistoryManager,
    private val weatherService: WeatherService = WeatherService(),
    private val webSearchService: WebSearchService = WebSearchService()
) {
    private val appContext = context.applicationContext

    suspend fun executeParsed(
        parsed: ParsedAutomationCommand,
        source: String = "voice"
    ): AutomationOutcome {
        val outcome = if (parsed.commandId == "ACCESSIBILITY_WORKFLOW" && parsed.workflowSteps.isNotEmpty()) {
            accessibilityController.executeWorkflow(parsed.workflowSteps) { step ->
                executeCommandInternal(step.commandId, step.args)
            }
        } else {
            executeCommandInternal(parsed.commandId, parsed.args)
        }
        historyManager.record(
            commandId = parsed.commandId,
            rawInput = parsed.rawInput,
            outcome = outcome,
            source = source
        )
        return outcome
    }

    suspend fun executeCommand(
        command: String,
        args: Map<String, String>,
        rawInput: String = command,
        source: String = "tool"
    ): AutomationOutcome {
        val outcome = executeCommandInternal(command, args)
        historyManager.record(
            commandId = command.uppercase(Locale.ROOT),
            rawInput = rawInput,
            outcome = outcome,
            source = source
        )
        return outcome
    }

    private suspend fun executeCommandInternal(
        command: String,
        args: Map<String, String>
    ): AutomationOutcome = withContext(Dispatchers.Main) {
        when (command.uppercase(Locale.ROOT)) {
            // System Control
            "FLASHLIGHT_ON" -> deviceControlManager.setFlashlight(true)
            "FLASHLIGHT_OFF" -> deviceControlManager.setFlashlight(false)
            "VOLUME_UP" -> deviceControlManager.adjustVolume(AudioManager.ADJUST_RAISE)
            "VOLUME_DOWN" -> deviceControlManager.adjustVolume(AudioManager.ADJUST_LOWER)
            "VOLUME_MUTE" -> deviceControlManager.adjustVolume(AudioManager.ADJUST_MUTE)
            "VOLUME_UNMUTE" -> deviceControlManager.adjustVolume(AudioManager.ADJUST_UNMUTE)
            "SET_VOLUME" -> deviceControlManager.setVolumePercent(args["percent"]?.toIntOrNull() ?: 50)
            "BRIGHTNESS_UP" -> deviceControlManager.adjustBrightness(delta = 45)
            "BRIGHTNESS_DOWN" -> deviceControlManager.adjustBrightness(delta = -45)
            "SET_BRIGHTNESS" -> deviceControlManager.setBrightnessPercent(args["percent"]?.toIntOrNull() ?: 50)
            "BATTERY_STATUS" -> deviceControlManager.getBatteryStatus()
            "STORAGE_STATUS" -> deviceControlManager.getStorageStatus()
            "TOGGLE_DND" -> {
                val enable = when (args["state"]?.lowercase(Locale.ROOT)) {
                    "on" -> true
                    "off" -> false
                    else -> null
                }
                deviceControlManager.setDoNotDisturb(enable)
            }
            "TOGGLE_ROTATION" -> {
                val enable = when (args["state"]?.lowercase(Locale.ROOT)) {
                    "on" -> true
                    "off" -> false
                    else -> null
                }
                deviceControlManager.setAutoRotation(enable)
            }
            "OPEN_SETTINGS" -> deviceControlManager.openSettings(args["section"] ?: args["target"] ?: "main")

            // Application Control
            "OPEN_CAMERA" -> appLauncher.openSystemCamera()
            "OPEN_APP" -> appLauncher.openApp(args["app_name"] ?: args["target"].orEmpty())
            "SWITCH_APP" -> appLauncher.switchToApp(
                args["app_name"] ?: args["target"].orEmpty(),
                accessibilityController
            )
            "CLOSE_APP" -> appLauncher.closeAppGuidance(args["app_name"] ?: args["target"].orEmpty())
            "APP_SEARCH" -> appLauncher.searchInstalledApps(args["query"] ?: args["target"].orEmpty())

            // Media Control
            "YOUTUBE_PLAY" -> appLauncher.openYouTubeSearch(args["query"] ?: args["target"].orEmpty())
            "SPOTIFY_PLAY" -> appLauncher.openSpotifySearch(args["query"] ?: args["target"].orEmpty())
            "PLAY_MEDIA", "PAUSE_MEDIA", "NEXT_TRACK", "PREVIOUS_TRACK", "NOW_PLAYING" ->
                deviceControlManager.controlMedia(command.uppercase(Locale.ROOT))

            // Communication (Contact search + consent-gated Calls, SMS, WhatsApp)
            "SEARCH_CONTACTS" -> searchContactsOutcome(args["query"] ?: args["target"].orEmpty())
            "CALL", "CALL_CONTACT" -> requestPhoneCall(args["target"].orEmpty())
            "SMS" -> requestSms(args["recipient"] ?: args["target"].orEmpty(), args["message"].orEmpty())
            "WHATSAPP_CALL" -> requestWhatsApp(
                contact = args["contact"] ?: args["target"].orEmpty(),
                isCall = true,
                message = ""
            )
            "WHATSAPP_MSG" -> requestWhatsApp(
                contact = args["contact"] ?: args["target"].orEmpty(),
                isCall = false,
                message = args["message"].orEmpty()
            )

            // Notifications
            "READ_NOTIFICATIONS" -> notificationController.readNotifications(onlyCallRelated = false)
            "READ_CALL_NOTIFICATIONS" -> notificationController.readNotifications(onlyCallRelated = true)
            "DISMISS_NOTIFICATION" -> notificationController.dismissNotification(args["query"] ?: args["target"].orEmpty())
            "NOTIFICATION_ACTION" -> notificationController.triggerNotificationAction(
                actionLabel = args["action"] ?: args["target"].orEmpty(),
                appFilter = args["app_name"].orEmpty()
            )

            // Accessibility UI Automation & Global Nav
            "VOICE_NAV_BACK" -> accessibilityController.navigate("back")
            "VOICE_NAV_HOME" -> accessibilityController.navigate("home")
            "VOICE_NAV_RECENTS" -> accessibilityController.navigate("recents")
            "VOICE_NAV_NOTIFICATIONS" -> accessibilityController.navigate("notifications")
            "VOICE_NAV_QUICK_SETTINGS" -> accessibilityController.navigate("quick_settings")
            "ACCESSIBILITY_INSPECT" -> accessibilityController.inspectScreen()
            "ACCESSIBILITY_TAP" -> accessibilityController.tapElement(args["target"].orEmpty())
            "ACCESSIBILITY_SCROLL" -> accessibilityController.scroll(args["direction"] ?: args["target"] ?: "down")
            "ACCESSIBILITY_TYPE" -> accessibilityController.typeText(args["text"] ?: args["message"] ?: args["target"].orEmpty())

            // CameraX & Screen OCR
            "LAUNCH_CAMERA_VISION" -> AutomationOutcome(
                handled = true,
                commandName = "LAUNCH_CAMERA_VISION",
                spokenResponse = "Opening NOVA CameraX Vision.",
                navigationTarget = "vision"
            )
            "OPEN_SCREEN_SHARE" -> AutomationOutcome(
                handled = true,
                commandName = "OPEN_SCREEN_SHARE",
                spokenResponse = "Opening Screen Sharing & Analysis.",
                navigationTarget = "screen_share"
            )
            "EXTRACT_SCREEN_TEXT" -> extractScreenTextOutcome()

            // Utilities, Reminders, Alarms, Weather, Web, Clipboard, SOS
            "SET_REMINDER" -> createReminder(args["title"].orEmpty(), args["minutes"]?.toLongOrNull() ?: 15L)
            "CREATE_ALARM" -> appLauncher.createAlarm(
                hour = args["hour"]?.toIntOrNull(),
                minute = args["minute"]?.toIntOrNull(),
                label = args["label"] ?: "NOVA Alarm"
            )
            "CLIPBOARD_ACTION" -> handleClipboard(args["action"] ?: "read", args["text"].orEmpty())
            "WEATHER" -> fetchWeather(args["city"] ?: args["target"].orEmpty())
            "WEB_SEARCH" -> searchWeb(args["query"] ?: args["target"].orEmpty())
            "TIME_DATE" -> currentTimeAndDate()
            "SOS_EMERGENCY" -> AutomationOutcome(
                handled = true,
                commandName = "SOS_EMERGENCY",
                spokenResponse = "Please confirm if you want to trigger Emergency SOS.",
                requiresConfirmation = PendingSensitiveAction.EmergencySos(args["number"] ?: "112")
            )
            else -> AutomationOutcome(false, command, "Command $command is not supported.")
        }
    }

    fun confirmAndExecuteSensitiveAction(action: PendingSensitiveAction): String {
        return when (action) {
            is PendingSensitiveAction.EmergencySos -> {
                val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${action.number}")).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                appContext.startActivity(dialIntent)
                "Opened emergency dialer for ${action.number}."
            }
            is PendingSensitiveAction.PlaceCall -> {
                val clean = action.target.filter { it.isDigit() || it == '+' }
                val label = action.resolvedName ?: clean
                if (clean.isBlank()) {
                    "Please provide a valid phone number or grant Contacts access to call \"$label\"."
                } else if (permissionManager.isGranted(android.Manifest.permission.CALL_PHONE)) {
                    val intent = Intent(Intent.ACTION_CALL, Uri.parse("tel:$clean")).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    appContext.startActivity(intent)
                    "Calling $label now."
                } else {
                    val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$clean")).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    appContext.startActivity(intent)
                    "Opened dialer for $label."
                }
            }
            is PendingSensitiveAction.SendSms -> {
                val clean = action.recipient.filter { it.isDigit() || it == '+' }
                val label = action.resolvedName ?: clean
                if (clean.isBlank()) {
                    "Please provide a valid phone number for SMS."
                } else if (permissionManager.isGranted(android.Manifest.permission.SEND_SMS)) {
                    @Suppress("DEPRECATION")
                    val smsManager = appContext.getSystemService(SmsManager::class.java)
                        ?: SmsManager.getDefault()
                    smsManager.sendTextMessage(clean, null, action.body, null, null)
                    "Sent SMS to $label."
                } else {
                    val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$clean")).apply {
                        putExtra("sms_body", action.body)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    appContext.startActivity(intent)
                    "Opened SMS composer for $label."
                }
            }
            is PendingSensitiveAction.SendWhatsApp -> {
                appLauncher.openWhatsApp(action.contact, action.isCall, action.message).spokenResponse
            }
            is PendingSensitiveAction.ClipboardRead -> {
                "Clipboard content: ${action.preview}"
            }
            is PendingSensitiveAction.AccessibilityTap -> {
                accessibilityController.tapElement(action.elementLabel, bypassConfirmation = true).spokenResponse
            }
        }
    }

    private fun searchContactsOutcome(query: String): AutomationOutcome {
        if (!permissionManager.isGranted(android.Manifest.permission.READ_CONTACTS)) {
            return AutomationOutcome(
                handled = true,
                commandName = "SEARCH_CONTACTS",
                spokenResponse = "Contacts permission is needed to search your contacts. Allow Contacts in NOVA Settings."
            )
        }
        val matches = appLauncher.searchContacts(query)
        val reply = if (matches.isEmpty()) {
            "No contacts matched \"$query\"."
        } else {
            "Contacts: ${matches.take(6).joinToString("; ") { "${it.displayName} (${it.phoneNumber})" }}."
        }
        return AutomationOutcome(true, "SEARCH_CONTACTS", reply)
    }

    private fun requestPhoneCall(target: String): AutomationOutcome {
        if (target.isBlank()) {
            return AutomationOutcome(true, "CALL", "Who would you like me to call?")
        }
        val resolved = appLauncher.resolvePhoneTarget(target)
        val number = resolved?.phoneNumber ?: target.filter { it.isDigit() || it == '+' }
        if (number.isBlank()) {
            val hint = if (!permissionManager.isGranted(android.Manifest.permission.READ_CONTACTS)) {
                "Grant Contacts permission in Settings or provide the phone number for \"$target\"."
            } else {
                "Couldn't find a phone number for \"$target\" in your contacts."
            }
            return AutomationOutcome(true, "CALL", hint)
        }
        val display = resolved?.displayName ?: target
        return AutomationOutcome(
            handled = true,
            commandName = "CALL",
            spokenResponse = "Confirm placing a phone call to $display ($number).",
            requiresConfirmation = PendingSensitiveAction.PlaceCall(number, resolved?.displayName)
        )
    }

    private fun requestSms(recipient: String, message: String): AutomationOutcome {
        if (recipient.isBlank()) {
            return AutomationOutcome(true, "SMS", "Who should I send the SMS to?")
        }
        val resolved = appLauncher.resolvePhoneTarget(recipient)
        val number = resolved?.phoneNumber ?: recipient.filter { it.isDigit() || it == '+' }
        if (number.isBlank()) {
            val hint = if (!permissionManager.isGranted(android.Manifest.permission.READ_CONTACTS)) {
                "Grant Contacts permission in Settings or provide the phone number for \"$recipient\"."
            } else {
                "Couldn't find a contact number for \"$recipient\"."
            }
            return AutomationOutcome(true, "SMS", hint)
        }
        val display = resolved?.displayName ?: recipient
        return AutomationOutcome(
            handled = true,
            commandName = "SMS",
            spokenResponse = "Confirm sending SMS to $display: \"$message\".",
            requiresConfirmation = PendingSensitiveAction.SendSms(number, message, resolved?.displayName)
        )
    }

    private fun requestWhatsApp(contact: String, isCall: Boolean, message: String): AutomationOutcome {
        val label = contact.ifBlank { "WhatsApp contact" }
        val prompt = if (isCall) {
            "Confirm opening WhatsApp call for $label."
        } else {
            "Confirm preparing WhatsApp message to $label" +
                if (message.isNotBlank()) ": \"$message\"." else "."
        }
        return AutomationOutcome(
            handled = true,
            commandName = if (isCall) "WHATSAPP_CALL" else "WHATSAPP_MSG",
            spokenResponse = prompt,
            requiresConfirmation = PendingSensitiveAction.SendWhatsApp(contact, message, isCall)
        )
    }

    private fun extractScreenTextOutcome(): AutomationOutcome {
        // 1. If MediaProjection already captured a frame, trigger Gemini OCR on the screen frame
        if (ScreenCaptureService.latestFrame.value != null) {
            return AutomationOutcome(
                handled = true,
                commandName = "EXTRACT_SCREEN_TEXT",
                spokenResponse = "Extracting visible text from the captured screen...",
                ocrRequestedOnScreen = true
            )
        }
        // 2. Fallback to on-device Accessibility UI text extraction if enabled & consented
        val a11yTexts = accessibilityController.inspectVisibleTextList()
        if (a11yTexts.isNotEmpty()) {
            return AutomationOutcome(
                handled = true,
                commandName = "EXTRACT_SCREEN_TEXT",
                spokenResponse = "Extracted visible UI text: ${a11yTexts.take(15).joinToString(" | ")}"
            )
        }
        // 3. Otherwise open Screen Share flow so the user can consent to MediaProjection
        return AutomationOutcome(
            handled = true,
            commandName = "EXTRACT_SCREEN_TEXT",
            spokenResponse = "Start Screen Sharing with your consent or enable Accessibility Automation to extract text from the screen.",
            navigationTarget = "screen_share"
        )
    }

    private suspend fun createReminder(title: String, minutesFromNow: Long): AutomationOutcome {
        val cleanTitle = title.ifBlank { "NOVA Reminder" }
        val trigger = System.currentTimeMillis() + minutesFromNow.coerceAtLeast(1L) * 60_000L
        repository.addReminder(cleanTitle, trigger)
        return AutomationOutcome(
            handled = true,
            commandName = "SET_REMINDER",
            spokenResponse = "Saved reminder \"$cleanTitle\" for $minutesFromNow minutes from now."
        )
    }

    private fun handleClipboard(action: String, text: String): AutomationOutcome {
        val cm = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        return if (action.equals("copy", ignoreCase = true) && text.isNotBlank()) {
            cm.setPrimaryClip(ClipData.newPlainText("NOVA", text))
            AutomationOutcome(true, "CLIPBOARD_ACTION", "Copied text to clipboard.")
        } else {
            val clipText = cm.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
            if (clipText.isBlank()) {
                AutomationOutcome(true, "CLIPBOARD_ACTION", "Your clipboard is currently empty.")
            } else {
                AutomationOutcome(
                    handled = true,
                    commandName = "CLIPBOARD_ACTION",
                    spokenResponse = "Confirm reading your current clipboard content.",
                    requiresConfirmation = PendingSensitiveAction.ClipboardRead(clipText.take(240))
                )
            }
        }
    }

    private suspend fun fetchWeather(city: String): AutomationOutcome {
        val queryCity = city.ifBlank { "New Delhi" }
        val res = weatherService.fetchWeather(queryCity)
        return res.fold(
            onSuccess = { report ->
                AutomationOutcome(
                    handled = true,
                    commandName = "WEATHER",
                    spokenResponse = "In ${report.city}, it's ${report.condition} at ${report.temperatureCelsius}°C " +
                        "(feels like ${report.apparentCelsius}°C), humidity ${report.humidityPercent}% and wind ${report.windKmh} km/h."
                )
            },
            onFailure = { err ->
                AutomationOutcome(true, "WEATHER", err.localizedMessage ?: "Couldn't fetch weather right now.")
            }
        )
    }

    private suspend fun searchWeb(query: String): AutomationOutcome {
        if (query.isBlank()) {
            return AutomationOutcome(true, "WEB_SEARCH", "What would you like me to search for?")
        }
        val res = webSearchService.search(query)
        return res.fold(
            onSuccess = { item ->
                AutomationOutcome(true, "WEB_SEARCH", "${item.title}: ${item.summary}")
            },
            onFailure = {
                val url = "https://duckduckgo.com/?q=${URLEncoder.encode(query, "UTF-8")}"
                appContext.startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
                AutomationOutcome(true, "WEB_SEARCH", "Opened web search for \"$query\".")
            }
        )
    }

    private fun currentTimeAndDate(): AutomationOutcome {
        val now = Date()
        val timeFmt = SimpleDateFormat("h:mm a", Locale.getDefault()).format(now)
        val dateFmt = SimpleDateFormat("EEEE, MMMM d, yyyy", Locale.getDefault()).format(now)
        return AutomationOutcome(true, "TIME_DATE", "It is $timeFmt on $dateFmt.")
    }
}
