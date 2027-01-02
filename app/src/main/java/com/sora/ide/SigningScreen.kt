package com.sora.ide

import android.net.Uri
import android.os.Environment
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SigningScreen(
    settings: AppSettings,
    initialProjectId: String? = null,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val buildState by BuildController.state.collectAsStateWithLifecycle()
    val pendingArtifact by BuildController.pendingArtifact.collectAsStateWithLifecycle()
    val projects = remember { NativeCore.projectsList() }

    var keystores by remember { mutableStateOf<List<KeystoreEntry>>(emptyList()) }
    var selectedKsId by remember { mutableStateOf<String?>(null) }
    var selectedProjId by remember { mutableStateOf(initialProjectId ?: projects.firstOrNull()?.id) }
    var releaseKind by remember { mutableStateOf("apk") } // "apk" | "aab"
    var showCreate by remember { mutableStateOf(false) }
    var showImport by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<KeystoreEntry?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var working by remember { mutableStateOf(false) }
    var verifyResult by remember { mutableStateOf<ApkVerificationResult?>(null) }

    fun reload() {
        val list = NativeCore.signingList()
        keystores = list
        if (selectedKsId == null || list.none { it.id == selectedKsId }) {
            selectedKsId = list.firstOrNull()?.id
        }
    }

    LaunchedEffect(Unit) { reload() }

    val verifyPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        working = true
        errorMsg = null
        scope.launch(Dispatchers.IO) {
            val dest = File(context.cacheDir, "verify-${System.currentTimeMillis()}.apk")
            val res = runCatching {
                context.contentResolver.openInputStream(uri)?.use { inp ->
                    dest.outputStream().use { out -> inp.copyTo(out) }
                } ?: error("Cannot read APK.")
                NativeCore.signingVerifyApk(dest.absolutePath, settings.fastProot).getOrThrow()
            }
            dest.delete()
            withContext(Dispatchers.Main) {
                working = false
                res.onSuccess { verifyResult = it }.onFailure { errorMsg = it.message }
            }
        }
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text(stringResource(R.string.signing_delete_title, target.alias)) },
            text = { Text(stringResource(R.string.signing_delete_body)) },
            confirmButton = {
                Button(onClick = {
                    deleteTarget = null
                    NativeCore.signingDelete(target.id)
                        .onSuccess {
                            SecretStore.deleteKeystorePasswords(context, target.id)
                            reload()
                        }
                        .onFailure { errorMsg = it.message }
                }) { Text(stringResource(R.string.home_menu_delete)) }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    if (showCreate) {
        CreateKeySheet(
            fastProot = settings.fastProot,
            onCreated = { entry, pw ->
                SecretStore.setKeystorePasswords(context, entry.id, pw, pw)
                showCreate = false
                selectedKsId = entry.id
                reload()
            },
            onDismiss = { showCreate = false },
        )
    }

    if (showImport) {
        ImportKeystoreSheet(
            fastProot = settings.fastProot,
            onImported = { entry, pw ->
                SecretStore.setKeystorePasswords(context, entry.id, pw, pw)
                showImport = false
                selectedKsId = entry.id
                reload()
            },
            onDismiss = { showImport = false },
        )
    }

    pendingArtifact?.let { art ->
        ApkReadyDialog(artifact = art, style = settings.apkDialogStyle, onDismiss = { BuildController.dismissArtifact() })
    }

    val cs = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(SoraTokens.ScreenPadding),
    ) {
        ResponsiveColumn {
            Column(verticalArrangement = Arrangement.spacedBy(SoraTokens.CardGap)) {
                SoraTopBar(
                    title = stringResource(R.string.signing_title),
                    subtitle = stringResource(R.string.signing_subtitle),
                    onBack = onBack,
                )

                HeroGradientCard {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(MaterialTheme.shapes.medium)
                                .background(cs.primary.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.Security, contentDescription = null, tint = cs.primary, modifier = Modifier.size(26.dp))
                        }
                        Column(Modifier.weight(1f)) {
                            Text(
                                stringResource(R.string.signing_count_summary, keystores.size),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                stringResource(R.string.signing_schemes_rule),
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant,
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { showCreate = true }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.signing_create_key))
                        }
                        OutlinedButton(onClick = { showImport = true }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.signing_import_key), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }

                errorMsg?.let { BannerCard(stringResource(R.string.status_error), it, StatusTone.Error, Icons.Rounded.ErrorOutline) }

                if (keystores.isEmpty()) {
                    EmptyStateCard(
                        icon = Icons.Rounded.Key,
                        title = stringResource(R.string.signing_empty_title),
                        body = stringResource(R.string.signing_empty_body),
                        actionLabel = stringResource(R.string.signing_create_key),
                        onAction = { showCreate = true },
                    )
                } else {
                    keystores.forEach { ks ->
                        val isSel = ks.id == selectedKsId
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.large,
                            color = cs.surfaceContainerLow,
                            border = BorderStroke(
                                width = if (isSel) 1.6.dp else 1.dp,
                                color = if (isSel) cs.primary else cs.outlineVariant.copy(alpha = 0.55f),
                            ),
                            onClick = { selectedKsId = ks.id },
                        ) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(ks.alias, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                        Text(
                                            "${ks.algorithm} ${if (ks.keySize > 0) ks.keySize else ""} • ${ks.ownerDn.ifBlank { ks.filePath }}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = cs.onSurfaceVariant,
                                            maxLines = 2,
                                        )
                                    }
                                    if (isSel) StatusChip(stringResource(R.string.terminal_active_label), StatusTone.Success)
                                }

                                if (ks.validUntil.isNotBlank()) {
                                    StatusChip(ks.validUntil, StatusTone.Neutral)
                                }

                                // Fingerprints
                                listOf(
                                    R.string.signing_fp_sha256 to ks.sha256Fp,
                                    R.string.signing_fp_sha1 to ks.sha1Fp,
                                    R.string.signing_fp_md5 to ks.md5Fp,
                                ).filter { it.second.isNotBlank() }.forEach { (labelRes, fp) ->
                                    Surface(shape = MaterialTheme.shapes.small, color = cs.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
                                        Row(
                                            Modifier.padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Column(Modifier.weight(1f)) {
                                                Text(stringResource(labelRes), style = MaterialTheme.typography.labelSmall, color = cs.primary, fontWeight = FontWeight.Bold)
                                                Text(fp, style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                            IconButton(onClick = { ShareUtils.copyText(context, "fingerprint", fp) }, modifier = Modifier.size(32.dp)) {
                                                Icon(Icons.Rounded.ContentCopy, contentDescription = stringResource(R.string.copy), modifier = Modifier.size(16.dp))
                                            }
                                        }
                                    }
                                }

                                // Signature schemes v1..v4
                                Text(stringResource(R.string.signing_schemes), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    val update = { v1: Boolean, v2: Boolean, v3: Boolean, v4: Boolean ->
                                        NativeCore.signingUpdateSchemes(ks.id, v1, v2, v3, v4)
                                            .onSuccess { errorMsg = null; reload() }
                                            .onFailure { errorMsg = it.message }
                                    }
                                    FilterChip(ks.v1Enabled, { update(!ks.v1Enabled, ks.v2Enabled, ks.v3Enabled, ks.v4Enabled) }, { Text("v1") })
                                    FilterChip(ks.v2Enabled, { update(ks.v1Enabled, !ks.v2Enabled, ks.v3Enabled, ks.v4Enabled) }, { Text("v2") })
                                    FilterChip(ks.v3Enabled, { update(ks.v1Enabled, ks.v2Enabled, !ks.v3Enabled, ks.v4Enabled) }, { Text("v3") })
                                    FilterChip(ks.v4Enabled, { update(ks.v1Enabled, ks.v2Enabled, ks.v3Enabled, !ks.v4Enabled) }, { Text("v4") })
                                }

                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                                    OutlinedButton(onClick = {
                                        @Suppress("DEPRECATION")
                                        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "sora.ide")
                                        val dest = File(dir, "${ks.alias}-backup.jks").absolutePath
                                        NativeCore.signingBackup(ks.id, dest)
                                            .onSuccess { Toast.makeText(context, context.getString(R.string.signing_backup_saved, it), Toast.LENGTH_LONG).show() }
                                            .onFailure { errorMsg = it.message }
                                    }) {
                                        Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(stringResource(R.string.signing_backup))
                                    }
                                    OutlinedButton(onClick = { deleteTarget = ks }) {
                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp), tint = cs.error)
                                        Spacer(Modifier.width(6.dp))
                                        Text(stringResource(R.string.home_menu_delete), color = cs.error)
                                    }
                                }
                            }
                        }
                    }
                }

                // Signed release APK / AAB builder
                SectionHeader(stringResource(R.string.signing_release_section))
                SegmentedCard(contentPadding = PaddingValues(16.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (projects.isEmpty()) {
                            Text(stringResource(R.string.signing_no_project), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                        } else {
                            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                projects.forEach { p ->
                                    FilterChip(selectedProjId == p.id, { selectedProjId = p.id }, { Text(p.name) })
                                }
                            }
                            ConnectedChoiceGroup(
                                options = listOf(
                                    "apk" to stringResource(R.string.signing_release_apk),
                                    "aab" to stringResource(R.string.signing_release_aab),
                                ),
                                selected = releaseKind,
                                onSelect = { releaseKind = it },
                            )
                            Button(
                                enabled = !buildState.busy && selectedKsId != null && selectedProjId != null,
                                onClick = {
                                    val proj = projects.find { it.id == selectedProjId } ?: return@Button
                                    val ksId = selectedKsId ?: return@Button
                                    val (sp, kp) = SecretStore.getKeystorePasswords(context, ksId)
                                    if (sp.isEmpty()) {
                                        errorMsg = context.getString(R.string.signing_pw_missing)
                                        return@Button
                                    }
                                    val task = if (releaseKind == "aab") "bundleRelease" else "assembleRelease"
                                    BuildController.startSignedRelease(context, proj, task, ksId, sp, kp.ifEmpty { sp }, settings)
                                },
                                modifier = Modifier.fillMaxWidth().heightIn(min = SoraTokens.PrimaryCtaHeight),
                            ) {
                                if (buildState.busy) {
                                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = cs.onPrimary)
                                } else {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.signing_release_build))
                            }
                            if (buildState.statusMessage.isNotBlank() && (buildState.busy || buildState.done)) {
                                Text(buildState.statusMessage, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                            }
                        }
                    }
                }

                // Verify APK section
                SectionHeader(stringResource(R.string.signing_verify_section))
                SegmentedCard(contentPadding = PaddingValues(16.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                enabled = !working,
                                onClick = { verifyPicker.launch(arrayOf("application/vnd.android.package-archive", "application/octet-stream")) },
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Rounded.VerifiedUser, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.signing_verify_pick), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            buildState.artifact?.takeIf { it.kind == "apk" }?.let { art ->
                                OutlinedButton(
                                    enabled = !working,
                                    onClick = {
                                        working = true
                                        errorMsg = null
                                        scope.launch(Dispatchers.IO) {
                                            val res = NativeCore.signingVerifyApk(art.path, settings.fastProot)
                                            withContext(Dispatchers.Main) {
                                                working = false
                                                res.onSuccess { verifyResult = it }.onFailure { errorMsg = it.message }
                                            }
                                        }
                                    },
                                ) { Text(stringResource(R.string.signing_verify_last)) }
                            }
                        }
                        verifyResult?.let { vr ->
                            BannerCard(
                                title = stringResource(if (vr.ok) R.string.status_pass else R.string.status_fail),
                                body = vr.signerSha256.ifBlank { vr.output },
                                tone = if (vr.ok) StatusTone.Success else StatusTone.Error,
                                icon = if (vr.ok) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                            )
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                StatusChip("v1: ${if (vr.v1Ok) "OK" else "—"}", if (vr.v1Ok) StatusTone.Success else StatusTone.Neutral)
                                StatusChip("v2: ${if (vr.v2Ok) "OK" else "—"}", if (vr.v2Ok) StatusTone.Success else StatusTone.Neutral)
                                StatusChip("v3: ${if (vr.v3Ok) "OK" else "—"}", if (vr.v3Ok) StatusTone.Success else StatusTone.Neutral)
                                StatusChip("v4: ${if (vr.v4Ok) "OK" else "—"}", if (vr.v4Ok) StatusTone.Success else StatusTone.Neutral)
                            }
                            ConsoleLogBox(text = vr.output, emptyText = "")
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CreateKeySheet(
    fastProot: Boolean,
    onCreated: (KeystoreEntry, String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var alias by remember { mutableStateOf("release") }
    var pass by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var cn by remember { mutableStateOf("") }
    var ou by remember { mutableStateOf("") }
    var org by remember { mutableStateOf("") }
    var city by remember { mutableStateOf("") }
    var state by remember { mutableStateOf("") }
    var cc by remember { mutableStateOf("IN") }
    var algo by remember { mutableStateOf("RSA") }
    var keySize by remember { mutableIntStateOf(2048) }
    var validity by remember { mutableIntStateOf(25) }
    var busy by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = SoraTokens.ScreenPadding, vertical = SoraTokens.CardGap),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(stringResource(R.string.signing_create_key), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            OutlinedTextField(alias, { alias = it }, label = { Text(stringResource(R.string.signing_alias)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(pass, { pass = it }, label = { Text(stringResource(R.string.signing_password)) }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
            OutlinedTextField(confirm, { confirm = it }, label = { Text(stringResource(R.string.signing_password_confirm)) }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
            OutlinedTextField(cn, { cn = it }, label = { Text(stringResource(R.string.signing_owner_cn)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(ou, { ou = it }, label = { Text(stringResource(R.string.signing_ou)) }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(org, { org = it }, label = { Text(stringResource(R.string.signing_org)) }, singleLine = true, modifier = Modifier.weight(1f))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(city, { city = it }, label = { Text(stringResource(R.string.signing_city)) }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(state, { state = it }, label = { Text(stringResource(R.string.signing_state)) }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(cc, { cc = it.uppercase().take(2) }, label = { Text(stringResource(R.string.signing_country)) }, singleLine = true, modifier = Modifier.width(88.dp))
            }
            Text(stringResource(R.string.signing_algorithm), style = MaterialTheme.typography.labelLarge)
            ConnectedChoiceGroup(
                options = listOf("RSA" to "RSA", "EC" to "EC"),
                selected = algo,
                onSelect = { algo = it; keySize = if (it == "EC") 256 else 2048 },
            )
            Text(stringResource(R.string.signing_key_size), style = MaterialTheme.typography.labelLarge)
            val sizes = if (algo == "EC") listOf(256, 384) else listOf(2048, 3072, 4096)
            ConnectedChoiceGroup(options = sizes.map { it to "$it" }, selected = keySize, onSelect = { keySize = it })
            Text(stringResource(R.string.signing_validity, validity), style = MaterialTheme.typography.titleSmall)
            Slider(value = validity.toFloat(), onValueChange = { validity = it.roundToInt().coerceIn(1, 100) }, valueRange = 1f..100f)
            errorMsg?.let { BannerCard(stringResource(R.string.status_error), it, StatusTone.Error) }
            Button(
                enabled = !busy,
                onClick = {
                    if (pass != confirm) {
                        errorMsg = context.getString(R.string.signing_pw_mismatch)
                        return@Button
                    }
                    busy = true
                    errorMsg = null
                    scope.launch(Dispatchers.IO) {
                        val res = NativeCore.signingCreate(alias, pass, cn, ou, org, city, state, cc, algo, keySize, validity, fastProot)
                        withContext(Dispatchers.Main) {
                            busy = false
                            res.onSuccess { onCreated(it, pass) }.onFailure { errorMsg = it.message }
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = SoraTokens.PrimaryCtaHeight),
            ) {
                if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                else Text(stringResource(R.string.signing_create_key))
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ImportKeystoreSheet(
    fastProot: Boolean,
    onImported: (KeystoreEntry, String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var alias by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var pickedUri by remember { mutableStateOf<Uri?>(null) }
    var busy by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> pickedUri = uri }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = SoraTokens.ScreenPadding, vertical = SoraTokens.CardGap),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.signing_import_key), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            OutlinedButton(onClick = { picker.launch(arrayOf("*/*")) }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(pickedUri?.lastPathSegment ?: stringResource(R.string.signing_import_key))
            }
            OutlinedTextField(alias, { alias = it }, label = { Text(stringResource(R.string.signing_alias)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(pass, { pass = it }, label = { Text(stringResource(R.string.signing_password)) }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
            errorMsg?.let { BannerCard(stringResource(R.string.status_error), it, StatusTone.Error) }
            Button(
                enabled = !busy && pickedUri != null && alias.isNotBlank() && pass.isNotEmpty(),
                onClick = {
                    val uri = pickedUri ?: return@Button
                    busy = true
                    errorMsg = null
                    scope.launch(Dispatchers.IO) {
                        val ext = uri.lastPathSegment?.substringAfterLast('.', "jks")?.takeIf { it.length <= 8 } ?: "jks"
                        val tmp = File(context.cacheDir, "import-ks-${System.currentTimeMillis()}.$ext")
                        val res = runCatching {
                            context.contentResolver.openInputStream(uri)?.use { inp -> tmp.outputStream().use { out -> inp.copyTo(out) } }
                                ?: error("Cannot read keystore.")
                            NativeCore.signingImport(tmp.absolutePath, alias, pass, fastProot).getOrThrow()
                        }
                        tmp.delete()
                        withContext(Dispatchers.Main) {
                            busy = false
                            res.onSuccess { onImported(it, pass) }.onFailure { errorMsg = it.message }
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = SoraTokens.PrimaryCtaHeight),
            ) {
                if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                else Text(stringResource(R.string.signing_import_key))
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
