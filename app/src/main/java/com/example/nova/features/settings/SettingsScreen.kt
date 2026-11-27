package com.example.nova.features.settings

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.PhonelinkSetup
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.nova.core.common.NovaConfig
import com.example.nova.core.database.NovaThemeMode
import com.example.nova.engines.vosk.VoskDownloadState
import com.example.nova.features.home.NovaViewModel
import com.example.ui.theme.NovaDarkGreenContainer
import com.example.ui.theme.NovaMatteBlack
import com.example.ui.theme.NovaNeonGreen
import com.example.ui.theme.NovaOutlineDark
import com.example.ui.theme.NovaOutlineGreenSubtle
import com.example.ui.theme.NovaSuccessEmerald
import com.example.ui.theme.NovaSurfaceCard
import com.example.ui.theme.NovaSurfaceElevated

@Composable
fun SettingsScreen(
    viewModel: NovaViewModel,
    onBack: () -> Unit,
    onNavigateToScreenShare: () -> Unit,
    modifier: Modifier = Modifier
) {
    NovaSettingsScreen(
        viewModel = viewModel,
        onBack = onBack,
        onNavigateToScreenShare = onNavigateToScreenShare,
        modifier = modifier
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NovaSettingsScreen(
    viewModel: NovaViewModel,
    onBack: () -> Unit,
    onNavigateToScreenShare: () -> Unit,
    modifier: Modifier = Modifier
) {
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val perms by viewModel.permissionSnapshot.collectAsStateWithLifecycle()
    val testResult by viewModel.connectionTestResult.collectAsStateWithLifecycle()
    val isTesting by viewModel.isTestingConnection.collectAsStateWithLifecycle()
    val voskModels by viewModel.voskModels.collectAsStateWithLifecycle()
    val voskDownloadState by viewModel.voskDownloadState.collectAsStateWithLifecycle()
    val installedApps by viewModel.installedApps.collectAsStateWithLifecycle()

    var apiKeyDraft by remember { mutableStateOf("") }
    var hasStoredKey by remember { mutableStateOf(viewModel.hasCustomApiKey()) }
    var showWipeConfirm by remember { mutableStateOf(false) }
    var showNotifAppsDialog by remember { mutableStateOf(false) }

    val runtimePermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { viewModel.refreshPermissions() }

    val importVoskZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importVoskZip(uri, prefs.voskLanguage)
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshPermissions()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.refreshPermissions()
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Settings",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground
                ),
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("settings_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 600.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // SECTION 1: GENERAL & VOICE
                SectionHeader(title = "GENERAL & VOICE", icon = Icons.Outlined.Tune)
                SettingsCard {
                    Text("Language", style = MaterialTheme.typography.titleMedium)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        NovaConfig.SUPPORTED_LANGUAGES.forEach { lang ->
                            NovaFilterChip(
                                selected = prefs.language == lang,
                                label = lang,
                                onClick = { viewModel.setLanguage(lang) }
                            )
                        }
                    }

                    SettingsDivider()

                    Text("Theme", style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NovaThemeMode.entries.forEach { mode ->
                            NovaFilterChip(
                                selected = prefs.themeMode == mode,
                                label = mode.name.lowercase().replaceFirstChar { it.uppercase() },
                                onClick = { viewModel.setThemeMode(mode) }
                            )
                        }
                    }

                    SettingsDivider()

                    Text("Voice Personality", style = MaterialTheme.typography.titleMedium)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        NovaConfig.AVAILABLE_VOICES.forEach { voice ->
                            NovaFilterChip(
                                selected = prefs.voiceName == voice,
                                label = voice,
                                onClick = { viewModel.setVoiceName(voice) }
                            )
                        }
                    }

                    SettingsDivider()

                    Text(
                        text = "Speech Speed (${String.format("%.2fx", prefs.speechSpeed)})",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Slider(
                        value = prefs.speechSpeed,
                        onValueChange = { viewModel.setSpeechSpeed(it) },
                        valueRange = 0.6f..1.6f,
                        colors = SliderDefaults.colors(
                            thumbColor = NovaNeonGreen,
                            activeTrackColor = NovaNeonGreen,
                            inactiveTrackColor = NovaOutlineDark
                        )
                    )

                    SettingsSwitchRow(
                        title = "Auto-Speak Assistant Replies",
                        subtitle = "Read text & vision responses aloud",
                        checked = prefs.autoSpeakResponses,
                        onCheckedChange = { viewModel.setAutoSpeak(it) }
                    )
                    SettingsSwitchRow(
                        title = "Prefer Offline Speech Recognition",
                        subtitle = "Default the microphone button to local Vosk recognition",
                        checked = prefs.preferOfflineSpeech,
                        onCheckedChange = { viewModel.setPreferOfflineSpeech(it) }
                    )
                    SettingsSwitchRow(
                        title = "Startup Live Preference",
                        subtitle = "Prefer instant voice mode on launch",
                        checked = prefs.autoListenOnLaunch,
                        onCheckedChange = { viewModel.setAutoListenOnLaunch(it) }
                    )
                    SettingsSwitchRow(
                        title = "Reminder & Assistant Notifications",
                        subtitle = "Show notifications for reminders and active sessions",
                        checked = prefs.notificationsEnabled,
                        onCheckedChange = { viewModel.setNotificationsEnabled(it) }
                    )
                    SettingsSwitchRow(
                        title = "Battery-Saving Orb Mode",
                        subtitle = "Reduce NOVA Orb animation frame rate (15 FPS) to save power",
                        checked = prefs.batterySaverMode,
                        onCheckedChange = { viewModel.setBatterySaverMode(it) },
                        switchTestTag = "battery_saver_switch"
                    )
                }

                // SECTION 2: AI ENGINE & OFFLINE RECOGNITION
                SectionHeader(title = "AI ENGINE & SPEECH", icon = Icons.Outlined.Memory)
                SettingsCard {
                    Text(
                        text = "Default AI Provider: Firebase AI Logic (Keyless + App Check)",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "NOVA works out of the box via Firebase AI Logic. Optionally supply your own encrypted Gemini API key below.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    SettingsSwitchRow(
                        title = "Use Custom Gemini API Key",
                        subtitle = if (hasStoredKey) "Encrypted key stored in Android Keystore" else "No custom key stored",
                        checked = prefs.useCustomApiKey,
                        onCheckedChange = { viewModel.setUseCustomApiKey(it) }
                    )

                    OutlinedTextField(
                        value = apiKeyDraft,
                        onValueChange = { apiKeyDraft = it },
                        label = { Text("Optional Gemini API Key") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = NovaNeonGreen,
                            unfocusedBorderColor = NovaOutlineDark,
                            focusedLabelColor = NovaNeonGreen
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("custom_api_key_input")
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                viewModel.saveCustomApiKey(apiKeyDraft)
                                hasStoredKey = viewModel.hasCustomApiKey()
                                apiKeyDraft = ""
                            },
                            modifier = Modifier.testTag("save_api_key_button")
                        ) {
                            Text("Save Encrypted")
                        }
                        if (hasStoredKey) {
                            OutlinedButton(
                                onClick = {
                                    viewModel.saveCustomApiKey("")
                                    viewModel.setUseCustomApiKey(false)
                                    hasStoredKey = false
                                }
                            ) {
                                Text("Remove Key")
                            }
                        }
                    }

                    SettingsDivider()

                    Text("Text & Vision Model", style = MaterialTheme.typography.titleMedium)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        NovaConfig.AVAILABLE_TEXT_MODELS.forEach { m ->
                            NovaFilterChip(
                                selected = prefs.textModel == m,
                                label = m,
                                onClick = { viewModel.setTextModel(m) }
                            )
                        }
                    }

                    Text("Gemini Live Model", style = MaterialTheme.typography.titleMedium)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        NovaConfig.AVAILABLE_LIVE_MODELS.forEach { m ->
                            NovaFilterChip(
                                selected = prefs.liveModel == m,
                                label = m,
                                onClick = { viewModel.setLiveModel(m) }
                            )
                        }
                    }

                    Button(
                        onClick = { viewModel.testAiConnection() },
                        enabled = !isTesting,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("test_api_connection_button")
                    ) {
                        Text(if (isTesting) "Testing Connection..." else "Test AI Connection")
                    }

                    testResult?.let { res ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (res.success) {
                                NovaSuccessEmerald.copy(alpha = 0.12f)
                            } else {
                                MaterialTheme.colorScheme.error.copy(alpha = 0.12f)
                            },
                            border = BorderStroke(
                                1.dp,
                                if (res.success) NovaSuccessEmerald.copy(alpha = 0.4f)
                                else MaterialTheme.colorScheme.error.copy(alpha = 0.4f)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "${res.providerLabel}: ${res.message}",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }

                    SettingsDivider()

                    Text("Offline Speech Recognition (Vosk)", style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NovaFilterChip(
                            selected = prefs.voskLanguage == "en-in",
                            label = "English (IN)",
                            onClick = { viewModel.setVoskLanguage("en-in") }
                        )
                        NovaFilterChip(
                            selected = prefs.voskLanguage == "hi",
                            label = "Hindi (HI)",
                            onClick = { viewModel.setVoskLanguage("hi") }
                        )
                    }

                    voskModels.forEach { modelInfo ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(modelInfo.displayName, style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    text = if (modelInfo.installed) "Installed locally" else "Size: ${modelInfo.sizeLabel}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (modelInfo.installed) NovaSuccessEmerald else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (modelInfo.installed) {
                                TextButton(onClick = { viewModel.deleteVoskModel(modelInfo.code) }) {
                                    Text("Delete")
                                }
                            } else {
                                OutlinedButton(onClick = { viewModel.downloadVoskModel(modelInfo) }) {
                                    Icon(Icons.Outlined.CloudDownload, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Download")
                                }
                            }
                        }
                    }

                    when (val dl = voskDownloadState) {
                        is VoskDownloadState.Downloading -> {
                            LinearProgressIndicator(
                                progress = { dl.progress },
                                color = NovaNeonGreen,
                                trackColor = NovaOutlineDark,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        is VoskDownloadState.Error -> {
                            Text(dl.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                        }
                        else -> Unit
                    }

                    OutlinedButton(
                        onClick = { importVoskZipLauncher.launch(arrayOf("application/zip")) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Outlined.FolderOpen, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Import Offline Vosk Model (.zip)")
                    }
                }

                // SECTION 3: PHONE CONTROL & CONSENT
                SectionHeader(title = "PHONE CONTROL & CONSENT", icon = Icons.Outlined.PhonelinkSetup)
                SettingsCard {
                    SettingsSwitchRow(
                        title = "Accessibility UI Automation",
                        subtitle = "Allow voice scrolling, screen reading, text input, and tapping when Android Accessibility is enabled (never performs payments or deletes without confirmation)",
                        checked = prefs.accessibilityAutomationEnabled,
                        onCheckedChange = { enabled ->
                            viewModel.setAccessibilityAutomationEnabled(enabled)
                            if (enabled && !perms.accessibilityGranted) {
                                viewModel.openSystemPermissionScreen("accessibility")
                            }
                        },
                        switchTestTag = "accessibility_automation_switch"
                    )

                    SettingsSwitchRow(
                        title = "Announce Incoming Notifications",
                        subtitle = "Read new notifications aloud automatically when idle",
                        checked = prefs.announceNotificationsAutomatically,
                        onCheckedChange = { enabled ->
                            viewModel.setAnnounceNotificationsAutomatically(enabled)
                            if (enabled && !perms.notificationListenerGranted) {
                                viewModel.openSystemPermissionScreen("notification_listener")
                            }
                        },
                        switchTestTag = "announce_notifications_switch"
                    )

                    OutlinedButton(
                        onClick = {
                            viewModel.refreshInstalledApps()
                            showNotifAppsDialog = true
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("select_notification_apps_button")
                    ) {
                        val count = prefs.allowedNotificationPackages.size
                        Text(
                            if (count == 0) "Notification App Filter: All Apps"
                            else "Notification App Filter: $count Selected"
                        )
                    }

                    SettingsDivider()

                    Text("Quick System Controls", style = MaterialTheme.typography.titleMedium)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(onClick = { viewModel.executeQuickControl("BATTERY_STATUS") }) {
                            Text("Battery Info")
                        }
                        OutlinedButton(onClick = { viewModel.executeQuickControl("STORAGE_STATUS") }) {
                            Text("Storage Info")
                        }
                        OutlinedButton(onClick = { viewModel.executeQuickControl("TOGGLE_DND") }) {
                            Text("Toggle DND")
                        }
                        OutlinedButton(onClick = { viewModel.executeQuickControl("TOGGLE_ROTATION") }) {
                            Text("Auto-Rotate")
                        }
                        OutlinedButton(onClick = {
                            viewModel.executeQuickControl("OPEN_SETTINGS", mapOf("section" to "hotspot"))
                        }) {
                            Text("Hotspot Settings")
                        }
                    }
                }

                // SECTION 4: PRIVACY & PERMISSIONS
                SectionHeader(title = "PRIVACY & PERMISSIONS", icon = Icons.Outlined.Security)
                SettingsCard {
                    PermissionRow(
                        title = "Microphone Permission",
                        granted = perms.microphoneGranted,
                        onAction = { runtimePermLauncher.launch(Manifest.permission.RECORD_AUDIO) }
                    )
                    PermissionRow(
                        title = "Camera Permission",
                        granted = perms.cameraGranted,
                        onAction = { runtimePermLauncher.launch(Manifest.permission.CAMERA) }
                    )
                    PermissionRow(
                        title = "Contacts Lookup",
                        granted = perms.contactsGranted,
                        onAction = { runtimePermLauncher.launch(Manifest.permission.READ_CONTACTS) }
                    )
                    PermissionRow(
                        title = "Phone Call Permission",
                        granted = perms.phoneCallGranted,
                        onAction = { runtimePermLauncher.launch(Manifest.permission.CALL_PHONE) }
                    )
                    PermissionRow(
                        title = "SMS Permission",
                        granted = perms.smsGranted,
                        onAction = { runtimePermLauncher.launch(Manifest.permission.SEND_SMS) }
                    )
                    PermissionRow(
                        title = "Screen Capture (MediaProjection)",
                        granted = true,
                        statusOverride = "Per-session consent",
                        onAction = onNavigateToScreenShare
                    )
                    PermissionRow(
                        title = "Notification Reader Access",
                        granted = perms.notificationListenerGranted,
                        onAction = { viewModel.openSystemPermissionScreen("notification_listener") }
                    )
                    PermissionRow(
                        title = "Do Not Disturb Policy Access",
                        granted = perms.notificationPolicyGranted,
                        onAction = { viewModel.openSystemPermissionScreen("notification_policy") }
                    )
                    PermissionRow(
                        title = "Accessibility Voice Automation",
                        granted = perms.accessibilityGranted,
                        onAction = { viewModel.openSystemPermissionScreen("accessibility") }
                    )
                    PermissionRow(
                        title = "System Brightness & Rotation",
                        granted = perms.writeSettingsGranted,
                        onAction = { viewModel.openSystemPermissionScreen("write_settings") }
                    )

                    SettingsDivider()

                    OutlinedButton(
                        onClick = { showWipeConfirm = true },
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("wipe_all_data_button")
                    ) {
                        Icon(Icons.Outlined.DeleteForever, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Clear All History, Memory & Encrypted Secrets")
                    }
                }

                // SECTION 4: ABOUT NOVA
                SectionHeader(title = "ABOUT NOVA", icon = Icons.Outlined.Info)
                SettingsCard {
                    Text("NOVA Version ${NovaConfig.APP_VERSION}", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Built with Jetpack Compose, Material 3, Firebase AI Logic, CameraX, MediaProjection, Vosk, and Android Keystore security.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Open-source components: AndroidX Jetpack, OkHttp, Vosk (Apache 2.0), Room.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }

    if (showWipeConfirm) {
        AlertDialog(
            onDismissRequest = { showWipeConfirm = false },
            title = { Text("Wipe All Local Data?") },
            text = { Text("This deletes all chat sessions, assistant memory, reminders, and custom API key from this device.") },
            confirmButton = {
                Button(
                    onClick = {
                        showWipeConfirm = false
                        viewModel.wipeAllUserData()
                        hasStoredKey = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Wipe Data")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showWipeConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showNotifAppsDialog) {
        AlertDialog(
            onDismissRequest = { showNotifAppsDialog = false },
            title = { Text("Select Notification Apps") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Choose specific apps NOVA reads & announces, or leave all unchecked to allow all apps.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .size(width = 320.dp, height = 280.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(installedApps, key = { it.packageName }) { app ->
                            val selected = prefs.allowedNotificationPackages.contains(app.packageName)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = selected,
                                    onCheckedChange = {
                                        viewModel.toggleNotificationAllowedPackage(app.packageName)
                                    }
                                )
                                Text(
                                    text = app.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = { showNotifAppsDialog = false }) {
                    Text("Done")
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.clearNotificationPackageFilter() }) {
                    Text("Allow All")
                }
            }
        )
    }
}

@Composable
private fun SectionHeader(title: String, icon: ImageVector) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
private fun SettingsCard(content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = NovaSurfaceCard,
        border = BorderStroke(1.dp, NovaOutlineDark),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            content()
        }
    }
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(vertical = 6.dp),
        color = NovaOutlineDark
    )
}

@Composable
private fun NovaFilterChip(
    selected: Boolean,
    label: String,
    onClick: () -> Unit
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = NovaDarkGreenContainer,
            selectedLabelColor = NovaNeonGreen,
            containerColor = NovaSurfaceElevated,
            labelColor = MaterialTheme.colorScheme.onSurfaceVariant
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = NovaOutlineDark,
            selectedBorderColor = NovaOutlineGreenSubtle
        )
    )
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    switchTestTag: String? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = NovaMatteBlack,
                checkedTrackColor = NovaNeonGreen,
                uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                uncheckedTrackColor = NovaSurfaceElevated,
                uncheckedBorderColor = NovaOutlineDark
            ),
            modifier = if (switchTestTag != null) Modifier.testTag(switchTestTag) else Modifier
        )
    }
}

@Composable
private fun PermissionRow(
    title: String,
    granted: Boolean,
    statusOverride: String? = null,
    onAction: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = statusOverride ?: if (granted) "Granted" else "Not granted",
                style = MaterialTheme.typography.labelSmall,
                color = if (granted) NovaSuccessEmerald else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (granted && statusOverride == null) {
            Icon(
                Icons.Outlined.CheckCircle,
                contentDescription = "Granted",
                tint = NovaSuccessEmerald
            )
        } else {
            TextButton(onClick = onAction) {
                Text(if (statusOverride != null) "Open" else "Allow")
            }
        }
    }
}
