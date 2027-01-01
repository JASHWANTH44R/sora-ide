package com.sora.ide

import android.app.Application
import android.os.Bundle
import androidx.activity.*
import androidx.activity.compose.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import androidx.lifecycle.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

private val Application.store by preferencesDataStore("settings")
val ONBOARDED = booleanPreferencesKey("onboarded")
val MODE = intPreferencesKey("mode")
val BLACK = booleanPreferencesKey("black")
val DYNAMIC = booleanPreferencesKey("dynamic")

class MainViewModel(private val app: Application) : AndroidViewModel(app) {
    val prefs = app.store.data
        .catch { emit(emptyPreferences()) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    fun <T> set(key: Preferences.Key<T>, value: T) {
        viewModelScope.launch { app.store.edit { it[key] = value } }
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val vm: MainViewModel = viewModel()
            val p by vm.prefs.collectAsStateWithLifecycle()
            AppTheme(p) {
                Surface(Modifier.fillMaxSize()) {
                    Box(Modifier.safeDrawingPadding().padding(24.dp)) { App(vm, p) }
                }
            }
        }
    }
}

@Composable
fun App(vm: MainViewModel, p: Preferences?) {
    if (p == null) {
        Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
        return
    }
    var permsDone by rememberSaveable { mutableStateOf(false) }
    var screen by rememberSaveable { mutableStateOf("home") }
    val context = LocalContext.current
    when {
        p[ONBOARDED] != true -> Onboarding { vm.set(ONBOARDED, true) }
        !permsDone && !allGranted(context) -> Permissions { permsDone = true }
        screen == "settings" -> {
            BackHandler { screen = "home" }
            Settings(vm, p) { screen = "home" }
        }
        screen == "linux" -> {
            BackHandler { screen = "home" }
            LinuxScreen({ screen = "home" }, { screen = "terminal" })
        }
        screen == "terminal" -> {
            BackHandler { screen = "linux" }
            TerminalScreen { screen = "linux" }
        }
        else -> Home({ screen = "linux" }, { screen = "settings" })
    }
}
