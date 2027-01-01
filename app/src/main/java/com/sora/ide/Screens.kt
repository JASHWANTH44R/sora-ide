package com.sora.ide

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.*
import android.provider.Settings as AndroidSettings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.compose.LifecycleResumeEffect

@Composable
private fun Page(content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
    verticalArrangement = Arrangement.spacedBy(16.dp), content = content
)

@Composable
fun Onboarding(finish: () -> Unit) = Page {
    var i by rememberSaveable { mutableIntStateOf(0) }
    val titles = listOf(R.string.tagline, R.string.p2, R.string.p3)
    Spacer(Modifier.height(64.dp))
    Text(stringResource(titles[i]), style = MaterialTheme.typography.displaySmall)
    Button({ if (i < 2) i++ else finish() }, Modifier.fillMaxWidth()) {
        Text(stringResource(if (i < 2) R.string.next else R.string.start))
    }
    TextButton(finish) { Text(stringResource(R.string.skip)) }
}

private fun granted(c: Context, i: Int): Boolean = when (i) {
    0 -> Build.VERSION.SDK_INT < 33 || c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    1 -> if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
         else c.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
    2 -> c.packageManager.canRequestPackageInstalls()
    else -> c.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(c.packageName)
}

fun allGranted(c: Context) = (0..3).all { granted(c, it) }

@Composable
fun Permissions(finish: () -> Unit) = Page {
    val c = LocalContext.current
    var state by remember { mutableStateOf(List(4) { granted(c, it) }) }
    fun refresh() { state = List(4) { granted(c, it) } }
    LifecycleResumeEffect(Unit) { refresh(); onPauseOrDispose {} }
    val ask = rememberLauncherForActivityResult(RequestMultiplePermissions()) { refresh() }
    val error = stringResource(R.string.unavailable)
    fun open(action: String) {
        runCatching { c.startActivity(Intent(action, Uri.parse("package:${c.packageName}"))) }
            .onFailure { Toast.makeText(c, error, Toast.LENGTH_LONG).show() }
    }
    fun request(i: Int) {
        when {
            i == 0 && Build.VERSION.SDK_INT >= 33 -> ask.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
            i == 1 && Build.VERSION.SDK_INT >= 30 -> open(AndroidSettings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)
            i == 1 -> ask.launch(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE))
            i == 2 -> open(AndroidSettings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)
            i == 3 -> open(AndroidSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
        }
    }
    Text(stringResource(R.string.perms), style = MaterialTheme.typography.headlineMedium)
    listOf(R.string.notif, R.string.files, R.string.install, R.string.battery).forEachIndexed { i, name ->
        Card(Modifier.fillMaxWidth()) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(name), Modifier.weight(1f))
                Button({ request(i) }, enabled = !state[i] && state.take(i).all { it }) {
                    Text(stringResource(if (state[i]) R.string.done else R.string.allow))
                }
            }
        }
    }
    Button(finish, Modifier.fillMaxWidth(), enabled = state.all { it }) { Text(stringResource(R.string.cont)) }
}

@Composable
fun Home(openLinux: () -> Unit, openSettings: () -> Unit) = Page {
    Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineLarge)
    Text(stringResource(R.string.tagline))
    Text(stringResource(R.string.empty), style = MaterialTheme.typography.titleMedium)
    Text(stringResource(R.string.empty2))
    Button(openLinux) { Text(stringResource(R.string.linux)) }
    OutlinedButton(openSettings) { Text(stringResource(R.string.settings)) }
}

@Composable
fun Settings(vm: MainViewModel, p: Preferences, back: () -> Unit) = Page {
    TextButton(back) { Text(stringResource(R.string.back)) }
    Text(stringResource(R.string.settings), style = MaterialTheme.typography.headlineMedium)
    listOf(R.string.system, R.string.light, R.string.dark).forEachIndexed { i, name ->
        FilterChip((p[MODE] ?: 0) == i, { vm.set(MODE, i) }, { Text(stringResource(name)) })
    }
    listOf(BLACK to R.string.black, DYNAMIC to R.string.dynamic).forEach { (key, name) ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(name), Modifier.weight(1f))
            Switch(p[key] == true, { vm.set(key, it) })
        }
    }
}
