package com.sora.ide

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ViewQuilt
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Gamepad
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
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

private fun templateVisual(id: String): Pair<ImageVector, Color> = when {
    id.contains("compose") -> Icons.Rounded.Layers to Color(0xFF7C3AED)
    id.contains("game") -> Icons.Rounded.Gamepad to Color(0xFFBE123C)
    id.contains("native") -> Icons.Rounded.Memory to Color(0xFFEA580C)
    id.contains("bottom") || id.contains("drawer") -> Icons.AutoMirrored.Rounded.ViewQuilt to Color(0xFF0F766E)
    id.contains("responsive") -> Icons.Rounded.PhoneAndroid to Color(0xFFD97706)
    id.contains("no_activity") -> Icons.Rounded.Android to Color(0xFF64748B)
    else -> Icons.Rounded.Code to Color(0xFF2563EB)
}

@Composable
fun TemplatePickerScreen(
    onPick: (TemplateSpec) -> Unit,
    onBack: () -> Unit,
) {
    val catalog = remember { NativeCore.templatesCatalog() }
    val androidTemplates = catalog.filter { !it.comingSoon }
    val otherTemplates = catalog.filter { it.comingSoon }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
    ) {
        ResponsiveColumn {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                SoraTopBar(
                    title = stringResource(R.string.templates_title),
                    subtitle = stringResource(R.string.badge_9_templates),
                    onBack = onBack,
                )

                SectionHeader(stringResource(R.string.templates_android))
                SegmentedCard {
                    androidTemplates.forEachIndexed { idx, tpl ->
                        val (icon, tint) = templateVisual(tpl.id)
                        SegmentedRow(
                            title = tpl.name,
                            subtitle = tpl.description,
                            icon = icon,
                            iconTint = tint,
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
                            icon = Icons.Rounded.Code,
                            iconTint = MaterialTheme.colorScheme.outline,
                            showDivider = idx < otherTemplates.lastIndex,
                            trailing = { StatusChip(stringResource(R.string.coming_soon), StatusTone.Neutral) },
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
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

    val effectiveLang = if (template.kotlinOnly) "kotlin" else language
    val langLabel = stringResource(if (effectiveLang == "kotlin") R.string.home_filter_kotlin else R.string.home_filter_java)
    val scriptLabel = stringResource(if (buildScript == "kts") R.string.script_kts else R.string.script_groovy)
    val (tplIcon, tplTint) = templateVisual(template.id)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
    ) {
        ResponsiveColumn {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                SoraTopBar(title = stringResource(R.string.new_project_title), subtitle = template.name, onBack = onBack)

                // Live Output Preview Card
                HeroGradientCard {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(MaterialTheme.shapes.medium)
                                .background(Brush.linearGradient(listOf(tplTint, MaterialTheme.colorScheme.primary))),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(tplIcon, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                stringResource(R.string.new_project_preview).uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                appName.ifBlank { "My App" },
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                packageName.ifBlank { "com.example.myapp" },
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        stringResource(R.string.new_project_pkg_summary, langLabel, minSdk, targetSdk, scriptLabel),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                SegmentedCard(contentPadding = PaddingValues(16.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedTextField(
                            value = appName,
                            onValueChange = { appName = it; errorMsg = null },
                            label = { Text(stringResource(R.string.field_app_name)) },
                            singleLine = true,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = packageName,
                            onValueChange = { packageName = it; errorMsg = null },
                            label = { Text(stringResource(R.string.field_package_name)) },
                            singleLine = true,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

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
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.field_min_sdk, minSdk), style = MaterialTheme.typography.titleSmall)
                            StatusChip("API $minSdk", StatusTone.Info)
                        }
                        Slider(
                            value = minSdk.toFloat(),
                            onValueChange = {
                                val v = it.roundToInt().coerceAtLeast(template.minSdkFloor)
                                minSdk = v
                                if (targetSdk < v) targetSdk = v
                            },
                            valueRange = template.minSdkFloor.toFloat()..36f,
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.field_target_sdk, targetSdk), style = MaterialTheme.typography.titleSmall)
                            StatusChip("API $targetSdk", StatusTone.Success)
                        }
                        Slider(
                            value = targetSdk.toFloat(),
                            onValueChange = { targetSdk = it.roundToInt().coerceAtLeast(minSdk) },
                            valueRange = minSdk.toFloat()..36f,
                        )
                    }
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
                        NativeCore.projectCreate(appName, packageName, template.id, effectiveLang, minSdk, targetSdk, buildScript)
                            .onSuccess(onCreated)
                            .onFailure { errorMsg = it.message }
                    },
                    modifier = Modifier.fillMaxWidth().height(54.dp),
                    shape = MaterialTheme.shapes.large,
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.create_project), fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(8.dp))
            }
        }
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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
    ) {
        ResponsiveColumn {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                SoraTopBar(
                    title = stringResource(R.string.clone_title),
                    subtitle = stringResource(R.string.clone_subtitle),
                    onBack = onBack,
                )

                SegmentedCard(contentPadding = PaddingValues(16.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        OutlinedTextField(
                            value = url,
                            onValueChange = { url = it },
                            label = { Text(stringResource(R.string.clone_url_label)) },
                            placeholder = { Text(stringResource(R.string.clone_url_hint)) },
                            singleLine = true,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth(),
                        )

                        if (snap.busy) {
                            LinearProgressIndicator(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape))
                            OutlinedButton(
                                onClick = { NativeCore.projectCloneStop() },
                                modifier = Modifier.fillMaxWidth().height(48.dp),
                            ) {
                                Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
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
                                modifier = Modifier.fillMaxWidth().height(50.dp),
                            ) {
                                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.clone_action))
                            }
                        }
                    }
                }

                snap.error?.let { BannerCard(title = stringResource(R.string.status_error), body = it, tone = StatusTone.Error) }
                snap.project?.let { proj ->
                    BannerCard(
                        title = proj.name,
                        body = proj.packageName,
                        tone = StatusTone.Success,
                        action = {
                            Button(onClick = { onCloned(proj) }, modifier = Modifier.fillMaxWidth()) {
                                Text(stringResource(R.string.clone_open_project))
                            }
                        },
                    )
                }

                if (snap.output.isNotBlank()) {
                    SectionHeader(stringResource(R.string.clone_output))
                    ConsoleLogBox(text = snap.output, emptyText = "")
                }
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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
    ) {
        ResponsiveColumn {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                SoraTopBar(
                    title = stringResource(R.string.import_title),
                    subtitle = stringResource(R.string.import_subtitle),
                    onBack = onBack,
                )

                if (working) {
                    SegmentedCard(contentPadding = PaddingValues(16.dp)) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            LinearProgressIndicator(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape))
                            Text(stringResource(R.string.import_working), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                errorMsg?.let { BannerCard(title = stringResource(R.string.status_error), body = it, tone = StatusTone.Error) }

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                    onClick = { if (!working) zipPicker.launch(arrayOf("application/zip", "application/octet-stream")) },
                ) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(MaterialTheme.shapes.medium)
                                    .background(Color(0xFF7C3AED).copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Rounded.UploadFile, contentDescription = null, tint = Color(0xFF7C3AED))
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(stringResource(R.string.import_zip), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                Text(stringResource(R.string.import_zip_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Rounded.Shield, contentDescription = null, tint = Color(0xFF15803D), modifier = Modifier.size(16.dp))
                            StatusChip(stringResource(R.string.import_safety_badge), StatusTone.Success)
                        }
                    }
                }

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                    onClick = { if (!working) onPickFolder() },
                ) {
                    Row(
                        Modifier.padding(18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(MaterialTheme.shapes.medium)
                                .background(Color(0xFF0F766E).copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.FolderOpen, contentDescription = null, tint = Color(0xFF0F766E))
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(stringResource(R.string.import_folder), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(stringResource(R.string.import_folder_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}
