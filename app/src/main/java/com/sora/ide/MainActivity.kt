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
    val editorSettings: StateFlow<EditorSettings> = repo.editorSettings
        .stateIn(viewModelScope, SharingStarted.Eagerly, EditorSettings())

    private val _initState = MutableStateFlow<InitResult?>(null)
    val initState: StateFlow<InitResult?> = _initState.asStateFlow()

    init { retryInit() }

    fun retryInit() {
        _initState.value = null
        viewModelScope.launch(Dispatchers.IO) {
            val res = app.initializeNativeCore()
            _initState.value = res
            if (res.ok) {
                Linux.refresh()
                Toolchain.refresh()
            }
        }
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) { viewModelScope.launch { repo.update(transform) } }
    fun updateEditorSettings(transform: (EditorSettings) -> EditorSettings) { viewModelScope.launch { repo.updateEditor(transform) } }
    fun resetAppearance() { viewModelScope.launch { repo.resetAppearance() } }
    fun resetEditor() { viewModelScope.launch { repo.resetEditor() } }
}

private enum class Route {
    Home, Templates, NewProject, Clone, ImportProject, FileManager, ImportFolderPicker, Workspace,
    Setup, Linux, Terminal, Signing, Preview, Dependencies, StorageSync, AgentChat, AgentSettings, AgentLibrary, AgentReview, AgentVisualViewer, Settings, Appearance, EditorSettings, Toolchain, Diagnostics, About, PermissionsReview,
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val vm: MainViewModel = viewModel()
            val settings by vm.settings.collectAsStateWithLifecycle()
            val editorSettings by vm.editorSettings.collectAsStateWithLifecycle()
            val initResult by vm.initState.collectAsStateWithLifecycle()
            val activeSettings = settings ?: AppSettings()

            AppTheme(activeSettings) {
                Surface(Modifier.fillMaxSize()) {
                    Box(Modifier.safeDrawingPadding()) {
                        SoraApp(vm = vm, settings = settings, editorSettings = editorSettings, initResult = initResult)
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
    editorSettings: EditorSettings,
    initResult: InitResult?,
) {
    if (initResult == null || settings == null) { SplashScreen(error = null, onRetry = vm::retryInit); return }
    if (!initResult.ok) { SplashScreen(error = initResult.error, onRetry = vm::retryInit); return }

    val context = LocalContext.current
    var permsAcknowledged by rememberSaveable { mutableStateOf(false) }
    var replayOnboarding by rememberSaveable { mutableStateOf(false) }
    var selectedTemplateId by rememberSaveable { mutableStateOf("empty_views") }
    var activeProjectId by rememberSaveable { mutableStateOf<String?>(null) }
    var signingProjectId by rememberSaveable { mutableStateOf<String?>(null) }
    var previewFilePath by rememberSaveable { mutableStateOf<String?>(null) }
    var previewContent by rememberSaveable { mutableStateOf("") }
    var agentInitialPrompt by rememberSaveable { mutableStateOf<String?>(null) }
    var activeVisual by androidx.compose.runtime.remember { mutableStateOf<AgentVisual?>(null) }
    var externalJumpLine by rememberSaveable { mutableStateOf<Int?>(null) }
    var fmInitialPath by rememberSaveable { mutableStateOf<String?>(null) }

    val backStack = rememberSaveable(
        saver = listSaver(
            save = { list -> list.map { it.name } },
            restore = { saved -> saved.mapNotNull { n -> Route.entries.find { it.name == n } }.ifEmpty { listOf(Route.Home) }.toMutableStateList() },
        ),
    ) { mutableStateListOf(Route.Home) }

    fun push(route: Route) { if (backStack.lastOrNull() != route) backStack.add(route) }
    fun pop() { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) }
    fun openProject(proj: ProjectRecord) {
        NativeCore.projectMarkOpened(proj.id)
        activeProjectId = proj.id
        backStack.removeAll { it == Route.Templates || it == Route.NewProject || it == Route.Clone || it == Route.ImportProject || it == Route.ImportFolderPicker }
        push(Route.Workspace)
    }

    when {
        !settings.onboarded || replayOnboarding -> OnboardingScreen {
            replayOnboarding = false
            vm.updateSettings { it.copy(onboarded = true) }
        }
        !permsAcknowledged && !allPermissionsGranted(context) -> PermissionsScreen { permsAcknowledged = true }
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
                        onNewProject = { push(Route.Templates) },
                        onOpenFileManager = { fmInitialPath = null; push(Route.FileManager) },
                        onCloneRepo = { push(Route.Clone) },
                        onImportProject = { push(Route.ImportProject) },
                        onOpenProject = ::openProject,
                        onOpenSetup = { push(Route.Setup) },
                        onOpenLinux = { push(Route.Linux) },
                        onOpenTerminal = { push(Route.Terminal) },
                        onOpenSettings = { push(Route.Settings) },
                        onOpenDiagnostics = { push(Route.Diagnostics) },
                        onOpenStorageSync = { push(Route.StorageSync) },
                        onOpenAiSettings = { push(Route.AgentSettings) },
                        onOpenSigning = { signingProjectId = null; push(Route.Signing) },
                    )
                    Route.Templates -> TemplatePickerScreen(
                        onPick = { tpl -> selectedTemplateId = tpl.id; push(Route.NewProject) },
                        onBack = ::pop,
                    )
                    Route.NewProject -> {
                        val tpl = NativeCore.templatesCatalog().find { it.id == selectedTemplateId }
                            ?: TemplateSpec("empty_views", "Empty Views", "", false, 24, false, "android")
                        NewProjectScreen(template = tpl, onCreated = ::openProject, onBack = ::pop)
                    }
                    Route.Clone -> CloneScreen(settings = settings, onCloned = ::openProject, onBack = ::pop)
                    Route.ImportProject -> ImportProjectScreen(
                        onImported = ::openProject,
                        onPickFolder = { fmInitialPath = null; push(Route.ImportFolderPicker) },
                        onBack = ::pop,
                    )
                    Route.FileManager -> FileManagerScreen(
                        initialPath = fmInitialPath,
                        onBack = ::pop,
                        onOpenAsProject = ::openProject,
                    )
                    Route.ImportFolderPicker -> FileManagerScreen(
                        initialPath = fmInitialPath,
                        pickFolderMode = true,
                        onBack = ::pop,
                        onOpenAsProject = ::openProject,
                        onFolderPicked = { path -> NativeCore.projectImportFolder(path).onSuccess(::openProject) },
                    )
                    Route.Workspace -> {
                        val proj = activeProjectId?.let { id -> NativeCore.projectsList().find { it.id == id } }
                        if (proj == null) {
                            pop()
                        } else {
                            WorkspaceScreen(
                                project = proj,
                                appSettings = settings,
                                editorSettings = editorSettings,
                                onUpdateSettings = vm::updateSettings,
                                onUpdateEditorSettings = vm::updateEditorSettings,
                                onBack = ::pop,
                                onOpenEditorSettings = { push(Route.EditorSettings) },
                                onOpenFileManager = { path -> fmInitialPath = path; push(Route.FileManager) },
                                onOpenTerminal = { push(Route.Terminal) },
                                onOpenSigning = { signingProjectId = proj.id; push(Route.Signing) },
                                onOpenPreview = { fPath, text ->
                                    previewFilePath = fPath
                                    previewContent = text
                                    push(Route.Preview)
                                },
                                onOpenDependencies = { push(Route.Dependencies) },
                                onOpenAgent = { prompt ->
                                    agentInitialPrompt = prompt
                                    push(Route.AgentChat)
                                },
                                externalJumpLine = externalJumpLine,
                                onConsumeExternalJump = { externalJumpLine = null },
                            )
                        }
                    }
                    Route.Preview -> PreviewScreen(
                        filePath = previewFilePath,
                        content = previewContent,
                        onJumpToLine = { ln -> externalJumpLine = ln },
                        onBack = ::pop,
                    )
                    Route.Dependencies -> {
                        val proj = activeProjectId?.let { id -> NativeCore.projectsList().find { it.id == id } }
                        if (proj == null) pop() else DependenciesScreen(project = proj, onBack = ::pop)
                    }
                    Route.AgentChat -> {
                        val proj = activeProjectId?.let { id -> NativeCore.projectsList().find { it.id == id } }
                        if (proj == null) pop() else AgentChatScreen(
                            project = proj,
                            appSettings = settings,
                            initialPrompt = agentInitialPrompt,
                            onConsumeInitialPrompt = { agentInitialPrompt = null },
                            onOpenSettings = { push(Route.AgentSettings) },
                            onOpenLibrary = { push(Route.AgentLibrary) },
                            onOpenReview = { push(Route.AgentReview) },
                            onOpenVisual = { vis -> activeVisual = vis; push(Route.AgentVisualViewer) },
                            onBack = ::pop,
                        )
                    }
                    Route.AgentSettings -> AgentSettingsScreen(onBack = ::pop)
                    Route.AgentLibrary -> {
                        val projPath = activeProjectId?.let { id -> NativeCore.projectsList().find { it.id == id }?.path }.orEmpty()
                        AgentLibraryScreen(projectPath = projPath, onBack = ::pop)
                    }
                    Route.AgentReview -> {
                        val proj = activeProjectId?.let { id -> NativeCore.projectsList().find { it.id == id } }
                        if (proj == null) pop() else AgentReviewScreen(projectPath = proj.path, onBack = ::pop)
                    }
                    Route.AgentVisualViewer -> {
                        val vis = activeVisual
                        if (vis == null) pop() else AgentVisualViewerScreen(visual = vis, onBack = ::pop)
                    }
                    Route.Setup -> SetupScreen(settings = settings, capabilities = initResult.capabilities, onBack = ::pop, onOpenLinux = { push(Route.Linux) })
                    Route.Linux -> LinuxScreen(settings = settings, capabilities = initResult.capabilities, onUpdateSettings = vm::updateSettings, onBack = ::pop, onOpenTerminal = { push(Route.Terminal) })
                    Route.Terminal -> TerminalScreen(settings = settings, onBack = ::pop, onOpenLinux = { push(Route.Linux) })
                    Route.Signing -> SigningScreen(settings = settings, initialProjectId = signingProjectId, onBack = ::pop)
                    Route.StorageSync -> StorageSyncScreen(
                        onBack = ::pop,
                        onOpenFolder = { path -> fmInitialPath = path; push(Route.FileManager) },
                    )
                    Route.Settings -> SettingsScreen(
                        coreVersion = initResult.coreVersion,
                        onBack = ::pop,
                        onOpenAppearance = { push(Route.Appearance) },
                        onOpenEditor = { push(Route.EditorSettings) },
                        onOpenLinux = { push(Route.Linux) },
                        onOpenToolchain = { push(Route.Toolchain) },
                        onOpenSigning = { signingProjectId = null; push(Route.Signing) },
                        onOpenStorageSync = { push(Route.StorageSync) },
                        onOpenAiSettings = { push(Route.AgentSettings) },
                        onOpenAiLibrary = { push(Route.AgentLibrary) },
                        onOpenDiagnostics = { push(Route.Diagnostics) },
                        onOpenPermissions = { push(Route.PermissionsReview) },
                        onOpenAbout = { push(Route.About) },
                        onReplayOnboarding = { replayOnboarding = true },
                    )
                    Route.Appearance -> AppearanceScreen(settings = settings, onUpdate = vm::updateSettings, onReset = vm::resetAppearance, onBack = ::pop)
                    Route.EditorSettings -> EditorSettingsScreen(settings = editorSettings, onUpdate = vm::updateEditorSettings, onReset = vm::resetEditor, onBack = ::pop)
                    Route.Toolchain -> ToolchainSettingsScreen(settings = settings, onOpenSetup = { push(Route.Setup) }, onBack = ::pop)
                    Route.Diagnostics -> DiagnosticsScreen(onBack = ::pop)
                    Route.About -> AboutScreen(initInfo = initResult, onBack = ::pop)
                    Route.PermissionsReview -> PermissionsScreen(onBack = ::pop, onContinue = ::pop)
                }
            }
        }
    }
}
