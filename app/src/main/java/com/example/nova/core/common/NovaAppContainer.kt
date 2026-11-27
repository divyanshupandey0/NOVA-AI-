package com.example.nova.core.common

import android.content.Context
import com.example.nova.core.database.NovaDatabase
import com.example.nova.core.database.NovaRepository
import com.example.nova.core.database.UserPreferences
import com.example.nova.core.database.UserPreferencesRepository
import com.example.nova.core.network.WeatherService
import com.example.nova.core.network.WebSearchService
import com.example.nova.core.permissions.PermissionManager
import com.example.nova.core.security.SecureVault
import com.example.nova.engines.audio.AudioSessionController
import com.example.nova.engines.gemini.NovaAiEngine
import com.example.nova.engines.tts.NovaTtsEngine
import com.example.nova.engines.vosk.VoskOfflineEngine
import com.example.nova.engines.vosk.command.OfflineVoiceCommandProcessor
import com.example.nova.services.automation.AccessibilityController
import com.example.nova.services.automation.ActionExecutor
import com.example.nova.services.automation.AppLauncher
import com.example.nova.services.automation.AutomationHistoryManager
import com.example.nova.services.automation.CommandRouter
import com.example.nova.services.automation.DeviceControlManager
import com.example.nova.services.notifications.NotificationController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

/**
 * Lightweight dependency container holding app-scoped singletons without heavy DI overhead.
 */
class NovaAppContainer(context: Context) {
    private val appContext = context.applicationContext
    private val containerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val secureVault: SecureVault by lazy { SecureVault(appContext) }
    val permissionManager: PermissionManager by lazy { PermissionManager(appContext) }
    val preferencesRepository: UserPreferencesRepository by lazy {
        UserPreferencesRepository(appContext)
    }
    val preferencesState: StateFlow<UserPreferences> by lazy {
        preferencesRepository.preferences.stateIn(
            scope = containerScope,
            started = SharingStarted.Eagerly,
            initialValue = UserPreferences()
        )
    }

    val database: NovaDatabase by lazy { NovaDatabase.getInstance(appContext) }
    val novaRepository: NovaRepository by lazy { NovaRepository(database.novaDao()) }

    val weatherService: WeatherService by lazy { WeatherService() }
    val webSearchService: WebSearchService by lazy { WebSearchService() }

    val audioSessionController: AudioSessionController by lazy { AudioSessionController() }
    val ttsEngine: NovaTtsEngine by lazy { NovaTtsEngine(appContext, audioSessionController) }
    val voskEngine: VoskOfflineEngine by lazy { VoskOfflineEngine(appContext, audioSessionController) }

    val deviceControlManager: DeviceControlManager by lazy {
        DeviceControlManager(appContext, permissionManager)
    }

    val appLauncher: AppLauncher by lazy {
        AppLauncher(appContext, permissionManager)
    }

    val accessibilityController: AccessibilityController by lazy {
        AccessibilityController(
            context = appContext,
            permissionManager = permissionManager,
            preferencesProvider = { preferencesState.value }
        )
    }

    val notificationController: NotificationController by lazy {
        NotificationController(
            context = appContext,
            permissionManager = permissionManager,
            preferencesProvider = { preferencesState.value }
        )
    }

    val automationHistoryManager: AutomationHistoryManager by lazy {
        AutomationHistoryManager(novaRepository)
    }

    val actionExecutor: ActionExecutor by lazy {
        ActionExecutor(
            context = appContext,
            repository = novaRepository,
            permissionManager = permissionManager,
            deviceControlManager = deviceControlManager,
            appLauncher = appLauncher,
            accessibilityController = accessibilityController,
            notificationController = notificationController,
            historyManager = automationHistoryManager,
            weatherService = weatherService,
            webSearchService = webSearchService
        )
    }

    val commandRouter: CommandRouter by lazy {
        CommandRouter(actionExecutor = actionExecutor)
    }

    val offlineCommandProcessor: OfflineVoiceCommandProcessor by lazy {
        OfflineVoiceCommandProcessor(
            voskEngine = voskEngine,
            commandRouter = commandRouter
        )
    }

    val aiEngine: NovaAiEngine by lazy {
        NovaAiEngine(
            context = appContext,
            secureVault = secureVault,
            audioSessionController = audioSessionController,
            commandRouter = commandRouter,
            onMemorySaved = { category, content ->
                novaRepository.saveMemory(category, content)
            }
        )
    }

    companion object {
        @Volatile
        private var instance: NovaAppContainer? = null

        fun getInstance(context: Context): NovaAppContainer {
            return instance ?: synchronized(this) {
                instance ?: NovaAppContainer(context.applicationContext).also { instance = it }
            }
        }
    }
}
