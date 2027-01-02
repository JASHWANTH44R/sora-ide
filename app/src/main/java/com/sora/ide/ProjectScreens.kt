package com.sora.ide

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.ViewQuilt
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Gamepad
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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

private fun templateCategoryTag(id: String): Int = when {
    id == "compose" -> R.string.templates_tag_compose
    id == "native_cpp" || id == "game_activity" -> R.string.templates_tag_native
    id == "no_activity" -> R.string.templates_tag_module
    else -> R.string.templates_tag_views
}

private fun matchesTemplateFilter(tpl: TemplateSpec, filter: String): Boolean = when (filter) {
    "views" -> tpl.id in setOf("empty_views", "basic_views", "bottom_nav", "nav_drawer", "responsive_views")
    "compose" -> tpl.id == "compose"
    "native" -> tpl.id == "native_cpp" || tpl.id == "game_activity"
    "kt_only" -> tpl.kotlinOnly
    else -> true
}

@Composable
private fun TemplateWireframePreview(
    templateId: String,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val isDarkStage = templateId == "native_cpp" || templateId == "game_activity"
    val frameBg = if (isDarkStage) Color(0xFF0A0F1C) else cs.surface
    val frameBorder = if (isDarkStage) accent.copy(alpha = 0.55f) else accent.copy(alpha = 0.35f)
    val lineColor = if (isDarkStage) Color(0xFF334155) else cs.outlineVariant.copy(alpha = 0.7f)

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(
                Brush.linearGradient(
                    listOf(accent.copy(alpha = 0.16f), accent.copy(alpha = 0.05f)),
                ),
            )
            .padding(10.dp),
        contentAlignment = Alignment.Center,
    ) {
        when (templateId) {
            "responsive_views" -> {
                // Side-by-side phone + wide tablet two-pane preview
                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // Phone
                    Box(
                        Modifier
                            .size(width = 22.dp, height = 42.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(frameBg)
                            .border(1.dp, frameBorder, RoundedCornerShape(5.dp))
                            .padding(3.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Box(Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(2.dp)).background(accent))
                            Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(2.dp)).background(lineColor))
                            Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(2.dp)).background(lineColor.copy(alpha = 0.6f)))
                        }
                    }
                    // Tablet master-detail
                    Box(
                        Modifier
                            .size(width = 38.dp, height = 42.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(frameBg)
                            .border(1.dp, frameBorder, RoundedCornerShape(5.dp))
                            .padding(3.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Box(Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(2.dp)).background(accent))
                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.weight(1f)) {
                                Column(Modifier.width(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(1.dp)).background(accent.copy(alpha = 0.45f)))
                                    Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(1.dp)).background(lineColor))
                                    Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(1.dp)).background(lineColor))
                                }
                                Box(Modifier.weight(1f).fillMaxSize().clip(RoundedCornerShape(2.dp)).background(accent.copy(alpha = 0.14f)))
                            }
                        }
                    }
                }
            }
            "no_activity" -> {
                // Bare Gradle/module card
                Box(
                    Modifier
                        .size(width = 52.dp, height = 64.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(frameBg)
                        .border(1.dp, frameBorder, RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(Icons.Rounded.Android, contentDescription = null, tint = accent, modifier = Modifier.size(22.dp))
                        Box(Modifier.width(28.dp).height(4.dp).clip(CircleShape).background(lineColor))
                        Box(Modifier.width(20.dp).height(4.dp).clip(CircleShape).background(accent.copy(alpha = 0.5f)))
                    }
                }
            }
            else -> {
                // Mini phone shell
                Box(
                    Modifier
                        .size(width = 50.dp, height = 74.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(frameBg)
                        .border(1.2.dp, frameBorder, RoundedCornerShape(9.dp))
                        .padding(4.dp),
                ) {
                    when (templateId) {
                        "empty_views" -> {
                            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween, horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(Modifier.width(12.dp).height(2.5.dp).clip(CircleShape).background(lineColor))
                                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Box(Modifier.width(26.dp).height(5.dp).clip(CircleShape).background(accent))
                                    Box(Modifier.width(18.dp).height(3.dp).clip(CircleShape).background(lineColor))
                                }
                                Spacer(Modifier.height(4.dp))
                            }
                        }
                        "basic_views" -> {
                            Box(Modifier.fillMaxSize()) {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Box(Modifier.fillMaxWidth().height(9.dp).clip(RoundedCornerShape(2.dp)).background(accent))
                                    Box(Modifier.fillMaxWidth().height(18.dp).clip(RoundedCornerShape(3.dp)).background(accent.copy(alpha = 0.14f)))
                                    Box(Modifier.width(26.dp).height(4.dp).clip(CircleShape).background(lineColor))
                                    Box(Modifier.width(20.dp).height(8.dp).clip(CircleShape).background(accent.copy(alpha = 0.55f)))
                                }
                                Box(
                                    Modifier
                                        .align(Alignment.BottomEnd)
                                        .size(13.dp)
                                        .clip(CircleShape)
                                        .background(accent),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = null, tint = Color.White, modifier = Modifier.size(9.dp))
                                }
                            }
                        }
                        "bottom_nav" -> {
                            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Box(Modifier.width(24.dp).height(5.dp).clip(CircleShape).background(accent.copy(alpha = 0.8f)))
                                    Box(Modifier.fillMaxWidth().height(26.dp).clip(RoundedCornerShape(4.dp)).background(accent.copy(alpha = 0.15f)))
                                    Box(Modifier.width(30.dp).height(3.dp).clip(CircleShape).background(lineColor))
                                }
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .height(10.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(accent.copy(alpha = 0.14f))
                                        .padding(horizontal = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(Modifier.size(5.dp).clip(CircleShape).background(accent))
                                    Box(Modifier.size(4.dp).clip(CircleShape).background(lineColor))
                                    Box(Modifier.size(4.dp).clip(CircleShape).background(lineColor))
                                }
                            }
                        }
                        "nav_drawer" -> {
                            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                Column(
                                    Modifier
                                        .width(16.dp)
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(accent.copy(alpha = 0.22f))
                                        .padding(2.dp),
                                    verticalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Box(Modifier.size(7.dp).clip(CircleShape).background(accent))
                                    Box(Modifier.fillMaxWidth().height(3.dp).clip(CircleShape).background(accent.copy(alpha = 0.7f)))
                                    Box(Modifier.fillMaxWidth().height(3.dp).clip(CircleShape).background(lineColor))
                                    Box(Modifier.fillMaxWidth().height(3.dp).clip(CircleShape).background(lineColor))
                                }
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Icon(Icons.Rounded.Menu, contentDescription = null, tint = accent, modifier = Modifier.size(9.dp))
                                    Box(Modifier.fillMaxWidth().height(18.dp).clip(RoundedCornerShape(2.dp)).background(lineColor.copy(alpha = 0.6f)))
                                    Box(Modifier.fillMaxWidth().height(18.dp).clip(RoundedCornerShape(2.dp)).background(lineColor.copy(alpha = 0.35f)))
                                }
                            }
                        }
                        "compose" -> {
                            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .height(26.dp)
                                        .clip(RoundedCornerShape(5.dp))
                                        .background(Brush.linearGradient(listOf(accent, Color(0xFF0EA5E9)))),
                                )
                                Box(Modifier.width(28.dp).height(4.dp).clip(CircleShape).background(accent.copy(alpha = 0.6f)))
                                Box(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(4.dp)).background(accent.copy(alpha = 0.16f)))
                                Box(Modifier.fillMaxWidth().height(12.dp).clip(CircleShape).background(accent))
                            }
                        }
                        "native_cpp" -> {
                            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
                                Text("C++", color = accent, fontSize = 8.sp, fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.Monospace)
                                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Box(Modifier.fillMaxWidth().height(3.dp).clip(CircleShape).background(Color(0xFF60A5FA)))
                                    Box(Modifier.width(28.dp).height(3.dp).clip(CircleShape).background(Color(0xFF34D399)))
                                    Box(Modifier.width(34.dp).height(3.dp).clip(CircleShape).background(accent))
                                    Box(Modifier.width(22.dp).height(3.dp).clip(CircleShape).background(Color(0xFF64748B)))
                                }
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .height(10.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(accent.copy(alpha = 0.25f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text("JNI", color = Color.White, fontSize = 6.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                                }
                            }
                        }
                        "game_activity" -> {
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(Brush.verticalGradient(listOf(Color(0xFF1E1B4B), accent.copy(alpha = 0.55f)))),
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Icon(Icons.Rounded.Gamepad, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                                    Text("GLES", color = Color.White.copy(alpha = 0.85f), fontSize = 6.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TemplateCard(
    tpl: TemplateSpec,
    compactStacked: Boolean,
    onClick: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val (_, tint) = templateVisual(tpl.id)
    val catTag = stringResource(templateCategoryTag(tpl.id))
    val isRecommended = tpl.id == "empty_views" || tpl.id == "compose"

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = cs.surfaceContainerLow,
        border = BorderStroke(1.dp, if (isRecommended) tint.copy(alpha = 0.42f) else cs.outlineVariant.copy(alpha = 0.55f)),
        onClick = onClick,
    ) {
        if (compactStacked) {
            Column(Modifier.padding(SoraTokens.CardPadding), verticalArrangement = Arrangement.spacedBy(SoraTokens.RowGap)) {
                TemplateWireframePreview(
                    templateId = tpl.id,
                    accent = tint,
                    modifier = Modifier.fillMaxWidth().height(86.dp),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        tpl.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier.size(16.dp),
                    )
                }
                Text(
                    tpl.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    StatusChip(catTag, StatusTone.Info)
                    if (isRecommended) StatusChip(stringResource(R.string.templates_recommended), StatusTone.Success)
                    StatusChip(
                        stringResource(if (tpl.kotlinOnly) R.string.kotlin_only else R.string.templates_kt_java),
                        if (tpl.kotlinOnly) StatusTone.Info else StatusTone.Neutral,
                    )
                    if (tpl.minSdkFloor >= 30) {
                        StatusChip(stringResource(R.string.min_sdk_badge, tpl.minSdkFloor), StatusTone.Warning)
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier.padding(SoraTokens.CardPadding),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TemplateWireframePreview(
                    templateId = tpl.id,
                    accent = tint,
                    modifier = Modifier.size(width = 72.dp, height = 86.dp),
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            tpl.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(tint.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowForward,
                                contentDescription = null,
                                tint = tint,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                    Text(
                        tpl.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        StatusChip(catTag, StatusTone.Info)
                        if (isRecommended) StatusChip(stringResource(R.string.templates_recommended), StatusTone.Success)
                        StatusChip(
                            stringResource(if (tpl.kotlinOnly) R.string.kotlin_only else R.string.templates_kt_java),
                            if (tpl.kotlinOnly) StatusTone.Info else StatusTone.Neutral,
                        )
                        if (tpl.minSdkFloor >= 30) {
                            StatusChip(stringResource(R.string.min_sdk_badge, tpl.minSdkFloor), StatusTone.Warning)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TemplatePickerScreen(
    onPick: (TemplateSpec) -> Unit,
    onBack: () -> Unit,
) {
    val catalog = remember { NativeCore.templatesCatalog() }
    val androidTemplates = remember(catalog) { catalog.filter { !it.comingSoon } }
    val otherTemplates = remember(catalog) { catalog.filter { it.comingSoon } }
    var search by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("all") }

    val filtered = remember(androidTemplates, search, filter) {
        val q = search.trim().lowercase()
        androidTemplates.filter { tpl ->
            matchesTemplateFilter(tpl, filter) &&
                (q.isEmpty() || tpl.name.lowercase().contains(q) || tpl.description.lowercase().contains(q) || tpl.id.contains(q))
        }
    }
    val hasActiveFilter = search.isNotBlank() || filter != "all"

    Box(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(SoraTokens.ScreenPadding),
    ) {
        ResponsiveColumn {
            Column(verticalArrangement = Arrangement.spacedBy(SoraTokens.CardGap)) {
                SoraTopBar(
                    title = stringResource(R.string.templates_title),
                    subtitle = stringResource(R.string.templates_subtitle),
                    onBack = onBack,
                )

                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = { Text(stringResource(R.string.templates_search_hint)) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    trailingIcon = {
                        if (search.isNotEmpty()) {
                            IconButton(onClick = { search = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.clear), modifier = Modifier.size(18.dp))
                            }
                        }
                    },
                    singleLine = true,
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf(
                        "all" to R.string.templates_filter_all,
                        "views" to R.string.templates_filter_views,
                        "compose" to R.string.templates_filter_compose,
                        "native" to R.string.templates_filter_native,
                        "kt_only" to R.string.templates_filter_kt_only,
                    ).forEach { (id, labelRes) ->
                        val count = remember(androidTemplates, id) {
                            androidTemplates.count { matchesTemplateFilter(it, id) }
                        }
                        FilterChip(
                            selected = filter == id,
                            onClick = { filter = id },
                            label = { Text("${stringResource(labelRes)} ($count)", style = MaterialTheme.typography.labelMedium, maxLines = 1) },
                            modifier = Modifier.heightIn(min = SoraTokens.ChipMinHeight),
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SectionHeader(stringResource(R.string.templates_android))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        StatusChip(stringResource(R.string.templates_count_fmt, filtered.size, androidTemplates.size), StatusTone.Neutral)
                        if (hasActiveFilter) {
                            CompactTextButton(
                                text = stringResource(R.string.templates_clear_filters),
                                onClick = { search = ""; filter = "all" },
                            )
                        }
                    }
                }

                if (filtered.isEmpty()) {
                    EmptyStateCard(
                        icon = Icons.Rounded.Search,
                        title = stringResource(R.string.templates_empty_title),
                        body = stringResource(R.string.templates_empty_body),
                        actionLabel = stringResource(R.string.templates_clear_filters),
                        onAction = { search = ""; filter = "all" },
                    )
                } else {
                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                        val useTwoCols = maxWidth >= 560.dp
                        if (useTwoCols) {
                            Column(verticalArrangement = Arrangement.spacedBy(SoraTokens.CardGap)) {
                                filtered.chunked(2).forEach { rowItems ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(SoraTokens.CardGap),
                                    ) {
                                        rowItems.forEach { tpl ->
                                            Box(Modifier.weight(1f)) {
                                                TemplateCard(tpl = tpl, compactStacked = true, onClick = { onPick(tpl) })
                                            }
                                        }
                                        if (rowItems.size == 1) {
                                            Spacer(Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(SoraTokens.CardGap)) {
                                filtered.forEach { tpl ->
                                    TemplateCard(tpl = tpl, compactStacked = false, onClick = { onPick(tpl) })
                                }
                            }
                        }
                    }
                }

                if (otherTemplates.isNotEmpty()) {
                    SectionHeader(stringResource(R.string.templates_other))
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        otherTemplates.forEach { tpl ->
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        tpl.name,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    StatusChip(stringResource(R.string.coming_soon), StatusTone.Neutral)
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(SoraTokens.CardGap))
            }
        }
    }
}

private val JAVA_KEYWORDS = setOf(
    "abstract", "assert", "boolean", "break", "byte", "case", "catch", "char", "class", "const",
    "continue", "default", "do", "double", "else", "enum", "extends", "final", "finally", "float",
    "for", "goto", "if", "implements", "import", "instanceof", "int", "interface", "long", "native",
    "new", "package", "private", "protected", "public", "return", "short", "static", "strictfp",
    "super", "switch", "synchronized", "this", "throw", "throws", "transient", "try", "void",
    "volatile", "while", "true", "false", "null",
)

private fun derivePackageSegment(name: String): String {
    val clean = name.lowercase().replace(Regex("[^a-z0-9]"), "")
    return clean.ifBlank { "myapp" }.let { if (it.first().isDigit()) "app$it" else it }
}

private fun deriveFolderSlug(name: String): String =
    name.trim().lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifBlank { "my-app" }

private fun isValidAppName(name: String): Boolean {
    val t = name.trim()
    return t.isNotEmpty() && t.length <= 40 && Regex("^[A-Za-z0-9 _-]+$").matches(t)
}

private fun isValidPackageName(pkg: String): Boolean {
    val segs = pkg.split('.')
    if (segs.size < 2) return false
    return segs.all { s -> Regex("^[a-zA-Z][a-zA-Z0-9_]*$").matches(s) && s.lowercase() !in JAVA_KEYWORDS }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NewProjectScreen(
    template: TemplateSpec,
    onCreated: (ProjectRecord) -> Unit,
    onBack: () -> Unit,
) {
    var appName by remember { mutableStateOf("My App") }
    var packageName by remember { mutableStateOf("com.example.myapp") }
    var autoSyncPkg by remember { mutableStateOf(true) }
    var language by remember { mutableStateOf("kotlin") }
    var minSdk by remember { mutableIntStateOf(template.minSdkFloor.coerceAtLeast(26)) }
    var targetSdk by remember { mutableIntStateOf(36) }
    var buildScript by remember { mutableStateOf("kts") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val effectiveLang = if (template.kotlinOnly) "kotlin" else language
    val langLabel = stringResource(if (effectiveLang == "kotlin") R.string.home_filter_kotlin else R.string.home_filter_java)
    val scriptLabel = stringResource(if (buildScript == "kts") R.string.script_kts else R.string.script_groovy)
    val (tplIcon, tplTint) = templateVisual(template.id)
    val appNameValid = isValidAppName(appName)
    val pkgValid = isValidPackageName(packageName)
    val folderSlug = deriveFolderSlug(appName)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(SoraTokens.ScreenPadding),
    ) {
        ResponsiveColumn {
            Column(verticalArrangement = Arrangement.spacedBy(SoraTokens.CardGap)) {
                SoraTopBar(title = stringResource(R.string.new_project_title), subtitle = template.name, onBack = onBack)

                // Live Output Preview Card
                HeroGradientCard {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(MaterialTheme.shapes.medium)
                                .background(Brush.linearGradient(listOf(tplTint, MaterialTheme.colorScheme.primary))),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(tplIcon, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(
                                stringResource(R.string.new_project_preview).uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                appName.ifBlank { "My App" },
                                style = MaterialTheme.typography.titleLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                packageName.ifBlank { "com.example.myapp" },
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Spacer(Modifier.height(SoraTokens.RowGap))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        StatusChip(stringResource(R.string.new_project_pkg_summary, langLabel, minSdk, targetSdk, scriptLabel), StatusTone.Info)
                        StatusChip(stringResource(R.string.new_project_folder_preview, folderSlug), StatusTone.Neutral)
                    }
                }

                SegmentedCard(contentPadding = PaddingValues(SoraTokens.CardPadding)) {
                    Column(verticalArrangement = Arrangement.spacedBy(SoraTokens.CardGap)) {
                        OutlinedTextField(
                            value = appName,
                            onValueChange = { next ->
                                appName = next.take(40)
                                if (autoSyncPkg) {
                                    packageName = "com.example.${derivePackageSegment(appName)}"
                                }
                                errorMsg = null
                            },
                            label = { Text(stringResource(R.string.field_app_name)) },
                            supportingText = {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(
                                        if (appNameValid) "" else stringResource(R.string.new_project_app_name_err),
                                        color = if (appNameValid) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(stringResource(R.string.new_project_app_name_count, appName.length))
                                }
                            },
                            trailingIcon = {
                                if (appNameValid) Icon(Icons.Rounded.CheckCircle, null, tint = Color(0xFF15803D), modifier = Modifier.size(18.dp))
                            },
                            isError = appName.isNotEmpty() && !appNameValid,
                            singleLine = true,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = packageName,
                            onValueChange = {
                                autoSyncPkg = false
                                packageName = it.trim()
                                errorMsg = null
                            },
                            label = { Text(stringResource(R.string.field_package_name)) },
                            supportingText = if (packageName.isNotEmpty() && !pkgValid) {
                                { Text(stringResource(R.string.new_project_pkg_err), color = MaterialTheme.colorScheme.error) }
                            } else null,
                            trailingIcon = {
                                if (pkgValid) Icon(Icons.Rounded.CheckCircle, null, tint = Color(0xFF15803D), modifier = Modifier.size(18.dp))
                            },
                            isError = packageName.isNotEmpty() && !pkgValid,
                            singleLine = true,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(stringResource(R.string.new_project_auto_pkg), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Switch(
                                checked = autoSyncPkg,
                                onCheckedChange = { enabled ->
                                    autoSyncPkg = enabled
                                    if (enabled) packageName = "com.example.${derivePackageSegment(appName)}"
                                },
                            )
                        }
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

                SegmentedCard(contentPadding = PaddingValues(SoraTokens.CardPadding)) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.field_min_sdk, minSdk), style = MaterialTheme.typography.titleSmall)
                            StatusChip("API $minSdk", StatusTone.Info)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            listOf(24, 26, 29, 31, 34).filter { it >= template.minSdkFloor }.forEach { api ->
                                FilterChip(
                                    selected = minSdk == api,
                                    onClick = {
                                        minSdk = api
                                        if (targetSdk < api) targetSdk = api
                                    },
                                    label = { Text("API $api", style = MaterialTheme.typography.labelMedium, maxLines = 1) },
                                    modifier = Modifier.heightIn(min = SoraTokens.ChipMinHeight),
                                )
                            }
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
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            listOf(34, 35, 36).filter { it >= minSdk }.forEach { api ->
                                FilterChip(
                                    selected = targetSdk == api,
                                    onClick = { targetSdk = api },
                                    label = { Text("API $api", style = MaterialTheme.typography.labelMedium, maxLines = 1) },
                                    modifier = Modifier.heightIn(min = SoraTokens.ChipMinHeight),
                                )
                            }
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
                    enabled = appNameValid && pkgValid,
                    modifier = Modifier.fillMaxWidth().heightIn(min = SoraTokens.PrimaryCtaHeight),
                    shape = MaterialTheme.shapes.large,
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.create_project), fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(SoraTokens.CardGap))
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
    val context = LocalContext.current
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
            .padding(SoraTokens.ScreenPadding),
    ) {
        ResponsiveColumn {
            Column(verticalArrangement = Arrangement.spacedBy(SoraTokens.CardGap)) {
                SoraTopBar(
                    title = stringResource(R.string.clone_title),
                    subtitle = stringResource(R.string.clone_subtitle),
                    onBack = onBack,
                )

                SegmentedCard(contentPadding = PaddingValues(SoraTokens.CardPadding)) {
                    Column(verticalArrangement = Arrangement.spacedBy(SoraTokens.CardGap)) {
                        OutlinedTextField(
                            value = url,
                            onValueChange = { url = it },
                            label = { Text(stringResource(R.string.clone_url_label)) },
                            placeholder = { Text(stringResource(R.string.clone_url_hint)) },
                            trailingIcon = {
                                if (url.isNotEmpty()) {
                                    IconButton(onClick = { url = "" }) {
                                        Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.clear), modifier = Modifier.size(18.dp))
                                    }
                                } else {
                                    IconButton(onClick = {
                                        val clip = context.getSystemService(android.content.ClipboardManager::class.java)
                                            ?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim().orEmpty()
                                        if (clip.isNotBlank()) url = clip
                                    }) {
                                        Icon(Icons.Rounded.ContentPaste, contentDescription = stringResource(R.string.clone_paste_btn), modifier = Modifier.size(18.dp))
                                    }
                                }
                            },
                            singleLine = true,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth(),
                        )

                        if (snap.busy) {
                            LinearProgressIndicator(Modifier.fillMaxWidth().height(SoraTokens.ProgressThin).clip(CircleShape))
                            OutlinedButton(
                                onClick = { NativeCore.projectCloneStop() },
                                modifier = Modifier.fillMaxWidth().heightIn(min = SoraTokens.PrimaryCtaHeight),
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
                                modifier = Modifier.fillMaxWidth().heightIn(min = SoraTokens.PrimaryCtaHeight),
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
            .padding(SoraTokens.ScreenPadding),
    ) {
        ResponsiveColumn {
            Column(verticalArrangement = Arrangement.spacedBy(SoraTokens.CardGap)) {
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
                    Column(Modifier.padding(SoraTokens.ScreenPadding), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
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
                        Modifier.padding(SoraTokens.ScreenPadding),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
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
