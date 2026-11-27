package com.example

import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.PresentToAll
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.nova.core.database.NovaThemeMode
import com.example.nova.core.security.configureAppCheck
import com.example.nova.features.chat.NovaChatScreen
import com.example.nova.features.history.HistoryMemoryScreen
import com.example.nova.features.home.HomeScreen
import com.example.nova.features.home.NovaViewModel
import com.example.nova.features.home.VoiceOrbScreen
import com.example.nova.features.screen_analysis.ScreenAnalysisScreen
import com.example.nova.features.settings.NovaSettingsScreen
import com.example.nova.features.vision.VisionScreen
import com.example.nova.services.automation.PendingSensitiveAction
import com.example.ui.theme.NovaDarkGreenContainer
import com.example.ui.theme.NovaInkLight
import com.example.ui.theme.NovaInkMuted
import com.example.ui.theme.NovaNeonGreen
import com.example.ui.theme.NovaOutlineDark
import com.example.ui.theme.NovaSurfaceDark
import com.example.ui.theme.NovaTheme
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable object HomeRoute
@Serializable data class VoiceOrbRoute(val autoStart: Boolean = false)
@Serializable object ChatRoute
@Serializable object VisionRoute
@Serializable object ScreenShareRoute
@Serializable object HistoryRoute
@Serializable object SettingsRoute

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure App Check with launch intent before any UI or Firebase operations
        configureAppCheck(this, intent)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )
        setContent {
            val viewModel: NovaViewModel = viewModel()
            val preferences by viewModel.preferences.collectAsStateWithLifecycle()
            val systemDark = isSystemInDarkTheme()
            val isDark = when (preferences.themeMode) {
                NovaThemeMode.DARK -> true
                NovaThemeMode.LIGHT -> false
                NovaThemeMode.SYSTEM -> systemDark
            }

            LaunchedEffect(isDark) {
                if (isDark) {
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
                        navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    )
                } else {
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
                        navigationBarStyle = SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    )
                }
            }

            NovaTheme(themeMode = preferences.themeMode) {
                NovaAppRoot(viewModel = viewModel)
            }
        }
    }
}

private data class DrawerDestination(
    val label: String,
    val icon: ImageVector,
    val routeKey: String,
    val onClick: () -> Unit
)

@Composable
fun NovaAppRoot(viewModel: NovaViewModel) {
    val navController = rememberNavController()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val snackbarMessage by viewModel.snackbarMessage.collectAsStateWithLifecycle()
    val pendingAction by viewModel.pendingSensitiveAction.collectAsStateWithLifecycle()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route.orEmpty()

    LaunchedEffect(snackbarMessage) {
        val msg = snackbarMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeSnackbar()
        }
    }

    LaunchedEffect(Unit) {
        viewModel.navigationEvents.collect { target ->
            when (target) {
                "vision" -> navController.navigate(VisionRoute) { launchSingleTop = true }
                "screen_share" -> navController.navigate(ScreenShareRoute) { launchSingleTop = true }
                "settings" -> navController.navigate(SettingsRoute) { launchSingleTop = true }
                "history" -> navController.navigate(HistoryRoute) { launchSingleTop = true }
            }
        }
    }

    fun navigateAndCloseDrawer(action: () -> Unit) {
        scope.launch {
            drawerState.close()
            action()
        }
    }

    val drawerItems = listOf(
        DrawerDestination("Home Hub", Icons.Outlined.Home, "HomeRoute") {
            navController.navigate(HomeRoute) { launchSingleTop = true }
        },
        DrawerDestination("Voice Orb", Icons.Outlined.GraphicEq, "VoiceOrbRoute") {
            navController.navigate(VoiceOrbRoute(autoStart = false)) { launchSingleTop = true }
        },
        DrawerDestination("Conversation", Icons.AutoMirrored.Outlined.Chat, "ChatRoute") {
            navController.navigate(ChatRoute) { launchSingleTop = true }
        },
        DrawerDestination("Camera Vision", Icons.Outlined.CameraAlt, "VisionRoute") {
            navController.navigate(VisionRoute) { launchSingleTop = true }
        },
        DrawerDestination("Screen Share", Icons.Outlined.PresentToAll, "ScreenShareRoute") {
            navController.navigate(ScreenShareRoute) { launchSingleTop = true }
        },
        DrawerDestination("History & Memory", Icons.Outlined.History, "HistoryRoute") {
            navController.navigate(HistoryRoute) { launchSingleTop = true }
        },
        DrawerDestination("Settings", Icons.Outlined.Settings, "SettingsRoute") {
            navController.navigate(SettingsRoute) { launchSingleTop = true }
        }
    )

    val drawerItemColors = NavigationDrawerItemDefaults.colors(
        selectedContainerColor = NovaDarkGreenContainer,
        selectedIconColor = NovaNeonGreen,
        selectedTextColor = NovaNeonGreen,
        unselectedIconColor = NovaInkMuted,
        unselectedTextColor = NovaInkLight
    )

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = NovaSurfaceDark,
                drawerContentColor = NovaInkLight,
                modifier = Modifier.width(280.dp)
            ) {
                Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 20.dp)) {
                    Text(
                        text = "NOVA",
                        style = MaterialTheme.typography.headlineMedium.copy(
                            letterSpacing = 3.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = NovaNeonGreen
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Personal AI Assistant",
                        style = MaterialTheme.typography.labelLarge,
                        color = NovaInkMuted
                    )
                }
                HorizontalDivider(color = NovaOutlineDark)
                Spacer(modifier = Modifier.height(8.dp))
                drawerItems.forEach { item ->
                    NavigationDrawerItem(
                        selected = currentRoute.contains(item.routeKey),
                        onClick = { navigateAndCloseDrawer(item.onClick) },
                        icon = { Icon(item.icon, contentDescription = null) },
                        label = { Text(item.label) },
                        colors = drawerItemColors,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp)
                    )
                }
            }
        }
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
        ) { innerPadding ->
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                val isExpandedScreen = maxWidth >= 840.dp
                val railItemColors = NavigationRailItemDefaults.colors(
                    selectedIconColor = NovaNeonGreen,
                    selectedTextColor = NovaNeonGreen,
                    indicatorColor = NovaDarkGreenContainer,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(modifier = Modifier.fillMaxSize()) {
                    if (isExpandedScreen) {
                        NavigationRail(containerColor = NovaSurfaceDark) {
                            NavigationRailItem(
                                selected = currentRoute.contains("HomeRoute"),
                                onClick = { navController.navigate(HomeRoute) { launchSingleTop = true } },
                                icon = { Icon(Icons.Outlined.Home, contentDescription = "Home") },
                                label = { Text("Home") },
                                colors = railItemColors
                            )
                            NavigationRailItem(
                                selected = currentRoute.contains("VoiceOrbRoute"),
                                onClick = { navController.navigate(VoiceOrbRoute(false)) { launchSingleTop = true } },
                                icon = { Icon(Icons.Outlined.GraphicEq, contentDescription = "Voice") },
                                label = { Text("Voice") },
                                colors = railItemColors
                            )
                            NavigationRailItem(
                                selected = currentRoute.contains("ChatRoute"),
                                onClick = { navController.navigate(ChatRoute) { launchSingleTop = true } },
                                icon = { Icon(Icons.AutoMirrored.Outlined.Chat, contentDescription = "Chat") },
                                label = { Text("Chat") },
                                colors = railItemColors
                            )
                            NavigationRailItem(
                                selected = currentRoute.contains("VisionRoute"),
                                onClick = { navController.navigate(VisionRoute) { launchSingleTop = true } },
                                icon = { Icon(Icons.Outlined.CameraAlt, contentDescription = "Vision") },
                                label = { Text("Vision") },
                                colors = railItemColors
                            )
                            NavigationRailItem(
                                selected = currentRoute.contains("ScreenShareRoute"),
                                onClick = { navController.navigate(ScreenShareRoute) { launchSingleTop = true } },
                                icon = { Icon(Icons.Outlined.PresentToAll, contentDescription = "Screen") },
                                label = { Text("Screen") },
                                colors = railItemColors
                            )
                            NavigationRailItem(
                                selected = currentRoute.contains("HistoryRoute"),
                                onClick = { navController.navigate(HistoryRoute) { launchSingleTop = true } },
                                icon = { Icon(Icons.Outlined.History, contentDescription = "History") },
                                label = { Text("History") },
                                colors = railItemColors
                            )
                            NavigationRailItem(
                                selected = currentRoute.contains("SettingsRoute"),
                                onClick = { navController.navigate(SettingsRoute) { launchSingleTop = true } },
                                icon = { Icon(Icons.Outlined.Settings, contentDescription = "Settings") },
                                label = { Text("Settings") },
                                colors = railItemColors
                            )
                        }
                    }

                    NavHost(
                        navController = navController,
                        startDestination = VoiceOrbRoute(autoStart = false),
                        enterTransition = { fadeIn(animationSpec = tween(220)) },
                        exitTransition = { fadeOut(animationSpec = tween(180)) },
                        popEnterTransition = { fadeIn(animationSpec = tween(220)) },
                        popExitTransition = { fadeOut(animationSpec = tween(180)) },
                        modifier = Modifier.weight(1f)
                    ) {
                        composable<HomeRoute> {
                            HomeScreen(
                                viewModel = viewModel,
                                onOpenMenu = { scope.launch { drawerState.open() } },
                                onNavigateToVoiceOrb = { autoStart ->
                                    navController.navigate(VoiceOrbRoute(autoStart = autoStart))
                                },
                                onNavigateToChat = { navController.navigate(ChatRoute) },
                                onNavigateToVision = { navController.navigate(VisionRoute) },
                                onNavigateToScreenShare = { navController.navigate(ScreenShareRoute) },
                                onNavigateToHistory = { navController.navigate(HistoryRoute) }
                            )
                        }
                        composable<VoiceOrbRoute> { entry ->
                            val args = entry.toRoute<VoiceOrbRoute>()
                            VoiceOrbScreen(
                                viewModel = viewModel,
                                autoStartListening = args.autoStart,
                                onOpenMenu = { scope.launch { drawerState.open() } },
                                onNavigateToChat = { navController.navigate(ChatRoute) },
                                onNavigateToScreenShare = { navController.navigate(ScreenShareRoute) },
                                onBack = {
                                    if (!navController.popBackStack()) {
                                        navController.navigate(HomeRoute) { launchSingleTop = true }
                                    }
                                }
                            )
                        }
                        composable<ChatRoute> {
                            NovaChatScreen(
                                viewModel = viewModel,
                                onOpenMenu = { scope.launch { drawerState.open() } },
                                onNavigateToVoiceOrb = {
                                    navController.navigate(VoiceOrbRoute(autoStart = true))
                                },
                                onNavigateToVision = { navController.navigate(VisionRoute) },
                                onNavigateToScreenShare = { navController.navigate(ScreenShareRoute) }
                            )
                        }
                        composable<VisionRoute> {
                            VisionScreen(
                                viewModel = viewModel,
                                onBack = { navController.popBackStack() }
                            )
                        }
                        composable<ScreenShareRoute> {
                            ScreenAnalysisScreen(
                                viewModel = viewModel,
                                onBack = { navController.popBackStack() }
                            )
                        }
                        composable<HistoryRoute> {
                            HistoryMemoryScreen(
                                viewModel = viewModel,
                                onBack = { navController.popBackStack() },
                                onSessionSelected = { navController.navigate(ChatRoute) }
                            )
                        }
                        composable<SettingsRoute> {
                            NovaSettingsScreen(
                                viewModel = viewModel,
                                onBack = { navController.popBackStack() },
                                onNavigateToScreenShare = { navController.navigate(ScreenShareRoute) }
                            )
                        }
                    }
                }
            }
        }
    }

    pendingAction?.let { action ->
        val (title, body) = when (action) {
            is PendingSensitiveAction.EmergencySos ->
                "Confirm Emergency SOS" to "Open emergency dialer for ${action.number}?"
            is PendingSensitiveAction.PlaceCall -> {
                val label = action.resolvedName?.let { "$it (${action.target})" } ?: action.target
                "Confirm Phone Call" to "Place a phone call to $label?"
            }
            is PendingSensitiveAction.SendSms -> {
                val label = action.resolvedName?.let { "$it (${action.recipient})" } ?: action.recipient
                "Confirm SMS" to "Send SMS to $label: \"${action.body}\"?"
            }
            is PendingSensitiveAction.SendWhatsApp -> {
                if (action.isCall) {
                    "Confirm WhatsApp Call" to "Open WhatsApp to place a call to ${action.contact}?"
                } else {
                    "Confirm WhatsApp Message" to "Prepare WhatsApp message to ${action.contact}: \"${action.message}\"?"
                }
            }
            is PendingSensitiveAction.ClipboardRead ->
                "Clipboard Access" to "Allow NOVA to read and display your current clipboard text?"
            is PendingSensitiveAction.AccessibilityTap ->
                "Confirm UI Action" to "Allow NOVA Accessibility Automation to tap \"${action.elementLabel}\"?"
        }
        AlertDialog(
            onDismissRequest = { viewModel.dismissSensitiveAction() },
            title = { Text(title) },
            text = { Text(body) },
            confirmButton = {
                Button(
                    onClick = { viewModel.confirmSensitiveAction() },
                    colors = if (action is PendingSensitiveAction.EmergencySos) {
                        ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                    } else {
                        ButtonDefaults.buttonColors()
                    },
                    modifier = Modifier.testTag("confirm_sensitive_action_button")
                ) {
                    Text("Confirm")
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { viewModel.dismissSensitiveAction() },
                    modifier = Modifier.testTag("cancel_sensitive_action_button")
                ) {
                    Text("Cancel")
                }
            }
        )
    }
}
