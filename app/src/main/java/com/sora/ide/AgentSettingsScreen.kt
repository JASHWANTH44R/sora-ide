package com.sora.ide

import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AgentSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val providers = remember { NativeCore.agentProviders() }

    var settings by remember { mutableStateOf(AgentSettings()) }
    var savedSnapshot by remember { mutableStateOf(AgentSettings()) }
    var apiKeyDraft by remember { mutableStateOf("") }
    var showApiKey by remember { mutableStateOf(false) }
    var hasStoredKey by remember { mutableStateOf(false) }
    var modelSearch by remember { mutableStateOf("") }
    var modelCapFilter by remember { mutableStateOf("all") }
    var discoveredModels by remember { mutableStateOf<List<AgentModelSpec>>(emptyList()) }
    var ctxText by remember { mutableStateOf("200000") }
    var maxTokText by remember { mutableStateOf("8192") }
    var priceInText by remember { mutableStateOf("") }
    var priceOutText by remember { mutableStateOf("") }
    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<ConnectionTestResult?>(null) }

    fun loadForProvider(pId: String) {
        hasStoredKey = SecretStore.hasAiApiKey(context, pId)
        apiKeyDraft = ""
        showApiKey = false
    }

    LaunchedEffect(Unit) {
        val loaded = withContext(Dispatchers.IO) { NativeCore.agentSettingsGet() }
        settings = loaded
        savedSnapshot = loaded
        ctxText = loaded.contextWindow.toString()
        maxTokText = loaded.maxTokens.toString()
        priceInText = loaded.inputPricePerM?.toString().orEmpty()
        priceOutText = loaded.outputPricePerM?.toString().orEmpty()
        loadForProvider(loaded.providerId)
    }

    fun persist(next: AgentSettings) {
        val merged = next.copy(
            contextWindow = ctxText.toIntOrNull() ?: next.contextWindow,
            maxTokens = maxTokText.toIntOrNull() ?: next.maxTokens,
            inputPricePerM = priceInText.toDoubleOrNull(),
            outputPricePerM = priceOutText.toDoubleOrNull(),
        )
        scope.launch {
            val res = withContext(Dispatchers.IO) { NativeCore.agentSettingsSave(merged) }
            res.onSuccess {
                settings = it
                savedSnapshot = it
                if (apiKeyDraft.isNotBlank()) {
                    SecretStore.setAiApiKey(context, it.providerId, apiKeyDraft)
                    loadForProvider(it.providerId)
                }
                Toast.makeText(context, context.getString(R.string.agent_saved_toast), Toast.LENGTH_SHORT).show()
            }.onFailure { err ->
                Toast.makeText(context, err.message ?: context.getString(R.string.status_error), Toast.LENGTH_SHORT).show()
            }
        }
    }

    val activeProvider = providers.find { it.id == settings.providerId }
    val modelList = remember(activeProvider, discoveredModels, modelSearch, modelCapFilter) {
        val base = (discoveredModels + activeProvider?.models.orEmpty()).distinctBy { it.id }
        val q = modelSearch.trim().lowercase()
        base.filter { m ->
            val capOk = when (modelCapFilter) {
                "img" -> m.supportsImages
                "reason" -> m.supportsReasoning
                else -> true
            }
            val qOk = q.isEmpty() || m.id.lowercase().contains(q) || m.label.lowercase().contains(q)
            capOk && qOk
        }
    }
    val hasUnsavedChanges = apiKeyDraft.isNotBlank() ||
        settings != savedSnapshot ||
        (ctxText.toIntOrNull() ?: settings.contextWindow) != savedSnapshot.contextWindow ||
        (maxTokText.toIntOrNull() ?: settings.maxTokens) != savedSnapshot.maxTokens ||
        priceInText.toDoubleOrNull() != savedSnapshot.inputPricePerM ||
        priceOutText.toDoubleOrNull() != savedSnapshot.outputPricePerM

    ResponsiveColumn(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(SoraTokens.ScreenPadding),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(SoraTokens.CardGap)) {
            SoraTopBar(
                title = stringResource(R.string.agent_settings_title),
                subtitle = stringResource(R.string.agent_settings_desc),
                onBack = onBack,
                actions = {
                    CompactPrimaryButton(
                        text = stringResource(R.string.ws_save),
                        onClick = { persist(settings) },
                    )
                },
            )

            val isLocalProvider = settings.baseUrl.contains("localhost", ignoreCase = true) ||
                settings.baseUrl.contains("127.0.0.1")
            val autoApproveAny = settings.runCommandsWithoutAsking || settings.deleteWithoutAsking
            HeroGradientCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    ExpressiveIconBadge(
                        icon = Icons.Rounded.AutoAwesome,
                        tint = MaterialTheme.colorScheme.primary,
                        size = 38.dp,
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            activeProvider?.name ?: settings.providerId.ifBlank { stringResource(R.string.agent_provider) },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            settings.modelId,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (hasUnsavedChanges) {
                        StatusChip(stringResource(R.string.agent_unsaved_badge), StatusTone.Warning)
                    }
                }
                Spacer(Modifier.height(SoraTokens.RowGap))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    StatusChip(settings.protocol.uppercase(), StatusTone.Info)
                    StatusChip(
                        stringResource(
                            when {
                                hasStoredKey -> R.string.agent_api_key_saved
                                isLocalProvider -> R.string.agent_key_local
                                else -> R.string.agent_key_missing
                            },
                        ),
                        when {
                            hasStoredKey -> StatusTone.Success
                            isLocalProvider -> StatusTone.Neutral
                            else -> StatusTone.Warning
                        },
                    )
                    StatusChip(
                        stringResource(if (autoApproveAny) R.string.agent_safety_warn else R.string.agent_safety_safe),
                        if (autoApproveAny) StatusTone.Warning else StatusTone.Success,
                    )
                }
            }

            SectionHeader(stringResource(R.string.agent_provider))
            Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(SoraTokens.CardPadding), verticalArrangement = Arrangement.spacedBy(SoraTokens.CardGap)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        providers.forEach { p ->
                            FilterChip(
                                selected = settings.providerId == p.id,
                                onClick = {
                                    discoveredModels = emptyList()
                                    testResult = null
                                    val firstModel = p.models.firstOrNull()
                                    settings = settings.copy(
                                        providerId = p.id,
                                        protocol = p.protocol,
                                        baseUrl = p.defaultBaseUrl,
                                        modelId = firstModel?.id ?: settings.modelId,
                                        contextWindow = firstModel?.contextWindow ?: settings.contextWindow,
                                    )
                                    ctxText = settings.contextWindow.toString()
                                    loadForProvider(p.id)
                                },
                                label = { Text(p.name, style = MaterialTheme.typography.labelMedium, maxLines = 1) },
                                modifier = Modifier.heightIn(min = SoraTokens.ChipMinHeight),
                            )
                        }
                    }

                    Text(stringResource(R.string.agent_protocol), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    ConnectedChoiceGroup(
                        options = listOf("openai" to "OpenAI-style", "anthropic" to "Anthropic-style"),
                        selected = settings.protocol,
                        onSelect = { settings = settings.copy(protocol = it) },
                    )

                    OutlinedTextField(
                        value = settings.baseUrl,
                        onValueChange = { settings = settings.copy(baseUrl = it) },
                        label = { Text(stringResource(R.string.agent_server_url)) },
                        singleLine = true,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    OutlinedTextField(
                        value = apiKeyDraft,
                        onValueChange = { apiKeyDraft = it },
                        label = { Text(stringResource(R.string.agent_api_key)) },
                        placeholder = {
                            Text(if (hasStoredKey) stringResource(R.string.agent_api_key_saved) else "sk-…")
                        },
                        leadingIcon = { Icon(Icons.Rounded.Key, null, Modifier.size(18.dp)) },
                        trailingIcon = {
                            IconButton(onClick = { showApiKey = !showApiKey }) {
                                Icon(
                                    if (showApiKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = stringResource(R.string.agent_key_toggle_desc),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        },
                        visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                        singleLine = true,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (hasStoredKey) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            StatusChip(stringResource(R.string.agent_api_key_saved), StatusTone.Success)
                            CompactTextButton(
                                text = stringResource(R.string.agent_api_key_clear),
                                onClick = {
                                    SecretStore.clearAiApiKey(context, settings.providerId)
                                    hasStoredKey = false
                                },
                            )
                        }
                    }

                    OutlinedButton(
                        enabled = !testing,
                        onClick = {
                            testing = true
                            testResult = null
                            val activeKey = apiKeyDraft.ifBlank { SecretStore.getAiApiKey(context, settings.providerId) }
                            scope.launch {
                                val res = withContext(Dispatchers.IO) { NativeCore.agentTestConnection(settings, activeKey) }
                                testing = false
                                testResult = res
                                if (res.models.isNotEmpty()) discoveredModels = res.models
                            }
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = SoraTokens.PrimaryCtaHeight),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        if (testing) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(6.dp))
                        } else {
                            Icon(Icons.Rounded.NetworkCheck, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(stringResource(R.string.agent_test_conn))
                    }

                    testResult?.let { tr ->
                        val body = if (tr.ok && tr.models.isNotEmpty()) {
                            "${tr.message}\n${stringResource(R.string.agent_conn_models_found, tr.models.size)}"
                        } else tr.message
                        BannerCard(
                            title = if (tr.ok) stringResource(R.string.agent_conn_ok, tr.latencyMs) else stringResource(R.string.status_error),
                            body = body,
                            tone = if (tr.ok) StatusTone.Success else StatusTone.Error,
                            icon = if (tr.ok) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
                        )
                    }
                }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                SectionHeader(stringResource(R.string.agent_model))
                StatusChip(stringResource(R.string.agent_models_count, modelList.size), StatusTone.Neutral)
            }
            Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(SoraTokens.CardPadding), verticalArrangement = Arrangement.spacedBy(SoraTokens.CardGap)) {
                    OutlinedTextField(
                        value = settings.modelId,
                        onValueChange = { settings = settings.copy(modelId = it) },
                        label = { Text(stringResource(R.string.agent_model)) },
                        singleLine = true,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = modelSearch,
                        onValueChange = { modelSearch = it },
                        label = { Text(stringResource(R.string.agent_model_search)) },
                        leadingIcon = { Icon(Icons.Rounded.Search, null, Modifier.size(18.dp)) },
                        singleLine = true,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            "all" to R.string.agent_model_filter_all,
                            "img" to R.string.agent_model_filter_img,
                            "reason" to R.string.agent_model_filter_reason,
                        ).forEach { (id, res) ->
                            FilterChip(
                                selected = modelCapFilter == id,
                                onClick = { modelCapFilter = id },
                                label = { Text(stringResource(res), style = MaterialTheme.typography.labelMedium, maxLines = 1) },
                                modifier = Modifier.heightIn(min = SoraTokens.ChipMinHeight),
                            )
                        }
                    }
                    modelList.take(15).forEach { m ->
                        val selected = m.id == settings.modelId
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                            onClick = {
                                settings = settings.copy(modelId = m.id, contextWindow = m.contextWindow)
                                ctxText = m.contextWindow.toString()
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(m.label, style = MaterialTheme.typography.bodyMedium, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(m.id, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    StatusChip("${m.contextWindow / 1000}k", StatusTone.Neutral)
                                    if (m.supportsImages) StatusChip("IMG", StatusTone.Info)
                                    if (m.supportsReasoning) StatusChip("R", StatusTone.Warning)
                                }
                            }
                        }
                    }
                }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                SectionHeader(stringResource(R.string.agent_reasoning_level))
                CompactTextButton(
                    text = stringResource(R.string.agent_reset_defaults),
                    icon = Icons.Rounded.RestartAlt,
                    onClick = {
                        settings = settings.copy(
                            reasoningLevel = "auto",
                            contextWindow = 200000,
                            maxTokens = 8192,
                            autoCompactPct = 80,
                        )
                        ctxText = "200000"
                        maxTokText = "8192"
                    },
                )
            }
            Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(SoraTokens.CardPadding), verticalArrangement = Arrangement.spacedBy(SoraTokens.CardGap)) {
                    ConnectedChoiceGroup(
                        options = listOf("auto" to "Auto", "low" to "Low", "medium" to "Med", "high" to "High"),
                        selected = settings.reasoningLevel,
                        onSelect = { settings = settings.copy(reasoningLevel = it) },
                    )
                    Text(stringResource(R.string.agent_ctx_presets), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(32000 to "32k", 64000 to "64k", 128000 to "128k", 200000 to "200k", 1000000 to "1M").forEach { (valInt, lbl) ->
                            FilterChip(
                                selected = ctxText.toIntOrNull() == valInt,
                                onClick = {
                                    ctxText = valInt.toString()
                                    settings = settings.copy(contextWindow = valInt)
                                },
                                label = { Text(lbl, style = MaterialTheme.typography.labelMedium, maxLines = 1) },
                                modifier = Modifier.heightIn(min = SoraTokens.ChipMinHeight),
                            )
                        }
                    }
                    Text(stringResource(R.string.agent_tok_presets), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(2048 to "2k", 4096 to "4k", 8192 to "8k", 16384 to "16k", 32768 to "32k").forEach { (valInt, lbl) ->
                            FilterChip(
                                selected = maxTokText.toIntOrNull() == valInt,
                                onClick = {
                                    maxTokText = valInt.toString()
                                    settings = settings.copy(maxTokens = valInt)
                                },
                                label = { Text(lbl, style = MaterialTheme.typography.labelMedium, maxLines = 1) },
                                modifier = Modifier.heightIn(min = SoraTokens.ChipMinHeight),
                            )
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = ctxText,
                            onValueChange = { ctxText = it.filter(Char::isDigit) },
                            label = { Text(stringResource(R.string.agent_context_window)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = maxTokText,
                            onValueChange = { maxTokText = it.filter(Char::isDigit) },
                            label = { Text(stringResource(R.string.agent_max_tokens)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Text(stringResource(R.string.agent_auto_compact, settings.autoCompactPct), style = MaterialTheme.typography.labelMedium)
                    Slider(
                        value = settings.autoCompactPct.toFloat(),
                        onValueChange = { settings = settings.copy(autoCompactPct = it.toInt()) },
                        valueRange = 50f..95f,
                        steps = 8,
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = priceInText,
                            onValueChange = { priceInText = it },
                            label = { Text(stringResource(R.string.agent_price_in)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = priceOutText,
                            onValueChange = { priceOutText = it },
                            label = { Text(stringResource(R.string.agent_price_out)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                SectionHeader(stringResource(R.string.agent_saved_perms, settings.savedPermissions.size))
                if (settings.savedPermissions.isNotEmpty()) {
                    CompactTextButton(
                        text = stringResource(R.string.agent_revoke_all),
                        onClick = {
                            scope.launch {
                                var cur = settings
                                cur.savedPermissions.forEach { p ->
                                    withContext(Dispatchers.IO) { NativeCore.agentPermissionRevoke(p.id) }
                                        .onSuccess { cur = it }
                                }
                                settings = cur
                                savedSnapshot = cur
                            }
                        },
                    )
                }
            }
            BannerCard(
                title = stringResource(if (autoApproveAny) R.string.agent_safety_warn else R.string.agent_safety_safe),
                body = stringResource(R.string.agent_safety_locked_note),
                tone = if (autoApproveAny) StatusTone.Warning else StatusTone.Success,
                icon = if (autoApproveAny) Icons.Rounded.Warning else Icons.Rounded.Security,
            )
            SegmentedCard {
                SegmentedRow(
                    title = stringResource(R.string.agent_no_ask_cmd),
                    subtitle = "Default: off",
                    icon = Icons.Rounded.Security,
                    iconTint = Color(0xFFD97706),
                    trailing = {
                        Switch(checked = settings.runCommandsWithoutAsking, onCheckedChange = { settings = settings.copy(runCommandsWithoutAsking = it) })
                    },
                )
                SegmentedRow(
                    title = stringResource(R.string.agent_no_ask_del),
                    subtitle = "Default: off",
                    icon = Icons.Rounded.Warning,
                    iconTint = MaterialTheme.colorScheme.error,
                    showDivider = false,
                    trailing = {
                        Switch(checked = settings.deleteWithoutAsking, onCheckedChange = { settings = settings.copy(deleteWithoutAsking = it) })
                    },
                )
            }

            Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(SoraTokens.CardPadding), verticalArrangement = Arrangement.spacedBy(SoraTokens.RowGap)) {
                    if (settings.savedPermissions.isEmpty()) {
                        Text(stringResource(R.string.agent_no_perms), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        settings.savedPermissions.forEachIndexed { idx, perm ->
                            if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(perm.action, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                    Text(perm.pattern, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                TextButton(onClick = {
                                    scope.launch {
                                        val res = withContext(Dispatchers.IO) { NativeCore.agentPermissionRevoke(perm.id) }
                                        res.onSuccess { settings = it; savedSnapshot = it }
                                    }
                                }) {
                                    Icon(Icons.Rounded.Delete, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.error)
                                    Spacer(Modifier.width(4.dp))
                                    Text(stringResource(R.string.agent_revoke), color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }
            Button(
                onClick = { persist(settings) },
                modifier = Modifier.fillMaxWidth().heightIn(min = SoraTokens.PrimaryCtaHeight),
            ) {
                Icon(Icons.Rounded.AutoAwesome, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.ws_save))
            }
            Spacer(Modifier.height(SoraTokens.CardGap))
        }
    }
}
