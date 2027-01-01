package com.sora.ide

import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as SoraApplication
    private val repo = app.settingsRepository

    val settings: StateFlow<AppSettings?> = repo.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _initState = MutableStateFlow<InitResult?>(null)
    val initState: StateFlow<InitResult?> = _initState.asStateFlow()

    init {
        retryInit()
    }

    fun retryInit() {
        _initState.value = null
        viewModelScope.launch(Dispatchers.IO) {
            val res = app.initializeNativeCore()
            _initState.value = res
            if (res.ok) {
                Linux.refresh()
            }
        }
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch { repo.update(transform) }
    }

    fun resetAppearance() {
        viewModelScope.launch { repo.resetAppearance() }
    }
}

private enum class Route {
    Home,
    Setup,
    Linux,
    Terminal,
    Settings,
    Appearance,
    Toolchain,
    Diagnostics,
    About,
    PermissionsReview,
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val vm: MainViewModel = viewModel()
            val settings by vm.settings.collectAsStateWithLifecycle()
            val initResult by vm.initState.collectAsStateWithLifecycle()
            val activeSettings = settings ?: AppSettings()

            AppTheme(activeSettings) {
                Surface(Modifier.fillMaxSize()) {
                    Box(Modifier.safeDrawingPadding()) {
                        SoraApp(
                            vm = vm,
                            settings = settings,
                            initResult = initResult,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SoraApp(
    vm: MainViewModel,
    settings: AppSettings?,
    initResult: InitResult?,
) {
    if (initResult == null || settings == null) {
        SplashScreen(error = null, onRetry = vm::retryInit)
        return
    }
    if (!initResult.ok) {
        SplashScreen(error = initResult.error, onRetry = vm::retryInit)
        return
    }

    val context = LocalContext.current
    var permsAcknowledged by rememberSaveable { mutableStateOf(false) }
    var replayOnboarding by rememberSaveable { mutableStateOf(false) }
    val backStack = rememberSaveable(
        saver = listSaver(
            save = { list -> list.map { it.name } },
            restore = { saved ->
                saved.mapNotNull { name -> Route.entries.find { it.name == name } }
                    .ifEmpty { listOf(Route.Home) }
                    .toMutableStateList()
            },
        ),
    ) {
        mutableStateListOf(Route.Home)
    }

    fun push(route: Route) {
        if (backStack.lastOrNull() != route) {
            backStack.add(route)
        }
    }

    fun pop() {
        if (backStack.size > 1) {
            backStack.removeAt(backStack.lastIndex)
        }
    }

    when {
        !settings.onboarded || replayOnboarding -> OnboardingScreen {
            replayOnboarding = false
            vm.updateSettings { it.copy(onboarded = true) }
        }
        !permsAcknowledged && !allPermissionsGranted(context) -> PermissionsScreen {
            permsAcknowledged = true
        }
        else -> {
            val current = backStack.lastOrNull() ?: Route.Home
            BackHandler(enabled = backStack.size > 1) { pop() }
            AnimatedContent(
                targetState = current,
                transitionSpec = {
                    when (settings.animations) {
                        "off" -> ContentTransform(fadeIn(soraSpring("off")), fadeOut(soraSpring("off")))
                        "reduced" -> fadeIn(soraSpring("reduced")) togetherWith fadeOut(soraSpring("reduced"))
                        else -> (fadeIn(soraSpring("full")) + slideInHorizontally(soraSpring("full")) { it / 14 }) togetherWith
                            (fadeOut(soraSpring("full")) + slideOutHorizontally(soraSpring("full")) { -it / 14 })
                    }
                },
                label = "routeTransition",
            ) { route ->
                when (route) {
                    Route.Home -> HomeScreen(
                        initInfo = initResult,
                        onOpenSetup = { push(Route.Setup) },
                        onOpenLinux = { push(Route.Linux) },
                        onOpenTerminal = { push(Route.Terminal) },
                        onOpenSettings = { push(Route.Settings) },
                        onOpenDiagnostics = { push(Route.Diagnostics) },
                    )
                    Route.Setup -> SetupScreen(
                        settings = settings,
                        capabilities = initResult.capabilities,
                        onBack = ::pop,
                        onOpenLinux = { push(Route.Linux) },
                    )
                    Route.Linux -> LinuxScreen(
                        settings = settings,
                        capabilities = initResult.capabilities,
                        onUpdateSettings = vm::updateSettings,
                        onBack = ::pop,
                        onOpenTerminal = { push(Route.Terminal) },
                    )
                    Route.Terminal -> TerminalScreen(
                        settings = settings,
                        onBack = ::pop,
                        onOpenLinux = { push(Route.Linux) },
                    )
                    Route.Settings -> SettingsScreen(
                        onBack = ::pop,
                        onOpenAppearance = { push(Route.Appearance) },
                        onOpenLinux = { push(Route.Linux) },
                        onOpenToolchain = { push(Route.Toolchain) },
                        onOpenDiagnostics = { push(Route.Diagnostics) },
                        onOpenPermissions = { push(Route.PermissionsReview) },
                        onOpenAbout = { push(Route.About) },
                        onReplayOnboarding = { replayOnboarding = true },
                    )
                    Route.Appearance -> AppearanceScreen(
                        settings = settings,
                        onUpdate = vm::updateSettings,
                        onReset = vm::resetAppearance,
                        onBack = ::pop,
                    )
                    Route.Toolchain -> ToolchainSettingsScreen(
                        settings = settings,
                        onOpenSetup = { push(Route.Setup) },
                        onBack = ::pop,
                    )
                    Route.Diagnostics -> DiagnosticsScreen(onBack = ::pop)
                    Route.About -> AboutScreen(initInfo = initResult, onBack = ::pop)
                    Route.PermissionsReview -> PermissionsScreen(onBack = ::pop, onContinue = ::pop)
                }
            }
        }
    }
}
