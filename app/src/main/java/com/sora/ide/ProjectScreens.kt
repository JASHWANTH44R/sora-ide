package com.sora.ide

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

@Composable
fun TemplatePickerScreen(
    onPick: (TemplateSpec) -> Unit,
    onBack: () -> Unit,
) {
    val catalog = remember { NativeCore.templatesCatalog() }
    val androidTemplates = catalog.filter { !it.comingSoon }
    val otherTemplates = catalog.filter { it.comingSoon }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SoraTopBar(title = stringResource(R.string.templates_title), onBack = onBack)

        SectionHeader(stringResource(R.string.templates_android))
        SegmentedCard {
            androidTemplates.forEachIndexed { idx, tpl ->
                SegmentedRow(
                    title = tpl.name,
                    subtitle = tpl.description,
                    icon = Icons.Rounded.Code,
                    showDivider = idx < androidTemplates.lastIndex,
                    onClick = { onPick(tpl) },
                    trailing = {
                        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (tpl.kotlinOnly) StatusChip(stringResource(R.string.kotlin_only), StatusTone.Info)
                            if (tpl.minSdkFloor >= 30) StatusChip(stringResource(R.string.min_sdk_badge, tpl.minSdkFloor), StatusTone.Warning)
                        }
                    },
                )
            }
        }

        SectionHeader(stringResource(R.string.templates_other))
        SegmentedCard {
            otherTemplates.forEachIndexed { idx, tpl ->
                SegmentedRow(
                    title = tpl.name,
                    subtitle = tpl.description,
                    showDivider = idx < otherTemplates.lastIndex,
                    trailing = { StatusChip(stringResource(R.string.coming_soon), StatusTone.Neutral) },
                )
            }
        }
    }
}

@Composable
fun NewProjectScreen(
    template: TemplateSpec,
    onCreated: (ProjectRecord) -> Unit,
    onBack: () -> Unit,
) {
    var appName by remember { mutableStateOf("My App") }
    var packageName by remember { mutableStateOf("com.example.myapp") }
    var language by remember { mutableStateOf("kotlin") }
    var minSdk by remember { mutableIntStateOf(template.minSdkFloor.coerceAtLeast(26)) }
    var targetSdk by remember { mutableIntStateOf(36) }
    var buildScript by remember { mutableStateOf("kts") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SoraTopBar(title = stringResource(R.string.new_project_title), subtitle = template.name, onBack = onBack)

        OutlinedTextField(
            value = appName,
            onValueChange = { appName = it; errorMsg = null },
            label = { Text(stringResource(R.string.field_app_name)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = packageName,
            onValueChange = { packageName = it; errorMsg = null },
            label = { Text(stringResource(R.string.field_package_name)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        SectionHeader(stringResource(R.string.field_language))
        if (template.kotlinOnly) {
            StatusChip(stringResource(R.string.kotlin_only), StatusTone.Info)
        } else {
            ConnectedChoiceGroup(
                options = listOf("kotlin" to stringResource(R.string.home_filter_kotlin), "java" to stringResource(R.string.home_filter_java)),
                selected = language,
                onSelect = { language = it },
            )
        }

        SegmentedCard(contentPadding = PaddingValues(16.dp)) {
            Text(stringResource(R.string.field_min_sdk, minSdk), style = MaterialTheme.typography.titleSmall)
            Slider(
                value = minSdk.toFloat(),
                onValueChange = {
                    val v = it.roundToInt().coerceAtLeast(template.minSdkFloor)
                    minSdk = v
                    if (targetSdk < v) targetSdk = v
                },
                valueRange = template.minSdkFloor.toFloat()..36f,
            )
            Text(stringResource(R.string.field_target_sdk, targetSdk), style = MaterialTheme.typography.titleSmall)
            Slider(
                value = targetSdk.toFloat(),
                onValueChange = { targetSdk = it.roundToInt().coerceAtLeast(minSdk) },
                valueRange = minSdk.toFloat()..36f,
            )
        }

        SectionHeader(stringResource(R.string.field_build_script))
        ConnectedChoiceGroup(
            options = listOf("kts" to stringResource(R.string.script_kts), "groovy" to stringResource(R.string.script_groovy)),
            selected = buildScript,
            onSelect = { buildScript = it },
        )

        errorMsg?.let { BannerCard(title = stringResource(R.string.status_error), body = it, tone = StatusTone.Error) }

        Button(
            onClick = {
                NativeCore.projectCreate(appName, packageName, template.id, if (template.kotlinOnly) "kotlin" else language, minSdk, targetSdk, buildScript)
                    .onSuccess(onCreated)
                    .onFailure { errorMsg = it.message }
            },
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) { Text(stringResource(R.string.create_project)) }
    }
}

@Composable
fun CloneScreen(
    settings: AppSettings,
    onCloned: (ProjectRecord) -> Unit,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var url by remember { mutableStateOf("") }
    var snap by remember { mutableStateOf(NativeCore.projectCloneSnapshot()) }

    LaunchedEffect(snap.busy) {
        while (snap.busy && isActive) {
            delay(250)
            snap = NativeCore.projectCloneSnapshot()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SoraTopBar(title = stringResource(R.string.clone_title), onBack = onBack)

        OutlinedTextField(
            value = url,
            onValueChange = { url = it },
            label = { Text(stringResource(R.string.clone_url_label)) },
            placeholder = { Text(stringResource(R.string.clone_url_hint)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        if (snap.busy) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            OutlinedButton(onClick = { NativeCore.projectCloneStop() }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.stop))
            }
        } else {
            Button(
                onClick = {
                    snap = CloneStateSnapshot(busy = true, url = url)
                    scope.launch(Dispatchers.IO) {
                        val res = NativeCore.projectClone(url, settings.fastProot)
                        withContext(Dispatchers.Main) { snap = res }
                    }
                },
                enabled = url.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Rounded.Download, contentDescription = null)
                Spacer(Modifier.height(0.dp))
                Text(stringResource(R.string.clone_action))
            }
        }

        snap.error?.let { BannerCard(title = stringResource(R.string.status_error), body = it, tone = StatusTone.Error) }
        snap.project?.let { proj ->
            Button(onClick = { onCloned(proj) }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.clone_open_project))
            }
        }

        if (snap.output.isNotBlank()) {
            SectionHeader(stringResource(R.string.clone_output))
            SegmentedCard(contentPadding = PaddingValues(14.dp)) {
                Text(snap.output.trimEnd(), style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
            }
        }
    }
}

@Composable
fun ImportProjectScreen(
    onImported: (ProjectRecord) -> Unit,
    onPickFolder: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var working by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val zipPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        working = true
        errorMsg = null
        scope.launch(Dispatchers.IO) {
            val dest = File(context.cacheDir, "import-${System.currentTimeMillis()}.zip")
            val res = runCatching {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    dest.outputStream().use { out -> input.copyTo(out) }
                } ?: error("Cannot read selected archive.")
                NativeCore.projectImportZip(dest.absolutePath).getOrThrow()
            }
            dest.delete()
            withContext(Dispatchers.Main) {
                working = false
                res.onSuccess(onImported).onFailure { errorMsg = it.message }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SoraTopBar(title = stringResource(R.string.import_title), onBack = onBack)

        if (working) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(stringResource(R.string.import_working), style = MaterialTheme.typography.bodySmall)
        }
        errorMsg?.let { BannerCard(title = stringResource(R.string.status_error), body = it, tone = StatusTone.Error) }

        SegmentedCard {
            SegmentedRow(
                title = stringResource(R.string.import_zip),
                subtitle = stringResource(R.string.import_zip_desc),
                icon = Icons.Rounded.UploadFile,
                onClick = { if (!working) zipPicker.launch(arrayOf("application/zip", "application/octet-stream")) },
            )
            SegmentedRow(
                title = stringResource(R.string.import_folder),
                subtitle = stringResource(R.string.import_folder_desc),
                icon = Icons.Rounded.FolderOpen,
                showDivider = false,
                onClick = { if (!working) onPickFolder() },
            )
        }
    }
}
