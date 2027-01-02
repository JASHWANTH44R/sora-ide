package com.sora.ide

import android.annotation.SuppressLint
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import java.io.ByteArrayInputStream
import java.io.File
import kotlin.math.roundToInt

private enum class DevicePreset(val labelRes: Int, val wDp: Int, val hDp: Int) {
    PhoneS(R.string.p7_preview_device_phone_s, 320, 568),
    PhoneM(R.string.p7_preview_device_phone_m, 360, 740),
    PhoneL(R.string.p7_preview_device_phone_l, 412, 892),
    Tablet(R.string.p7_preview_device_tablet, 600, 900),
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun PreviewScreen(
    filePath: String?,
    content: String,
    onJumpToLine: (line1: Int) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val preview = remember(filePath, content) {
        if (filePath.isNullOrBlank()) null else NativeCore.buildPreview(filePath, content)
    }

    var preset by remember { mutableStateOf(DevicePreset.PhoneM) }
    var landscape by remember { mutableStateOf(false) }
    var darkCanvas by remember { mutableStateOf(false) }
    var fontScale by remember { mutableFloatStateOf(1.0f) }
    var zoom by remember { mutableFloatStateOf(0.9f) }
    var jsEnabled by remember { mutableStateOf(false) }
    var onlineEnabled by remember { mutableStateOf(false) }
    var selectedNodeInfo by remember { mutableStateOf<PreviewNode?>(null) }

    val frameW = if (landscape) preset.hDp else preset.wDp
    val frameH = if (landscape) preset.wDp else preset.hDp
    val cs = MaterialTheme.colorScheme

    Column(Modifier.fillMaxSize()) {
        Box(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
            SoraTopBar(
                title = filePath?.let { File(it).name } ?: stringResource(R.string.p7_preview_title),
                subtitle = preview?.mode?.uppercase() ?: stringResource(R.string.p7_preview_title),
                onBack = onBack,
                actions = {
                    if (!preview?.designJson.isNullOrBlank()) {
                        TextButton(onClick = {
                            ShareUtils.copyText(context, "design_json", preview!!.designJson)
                            android.widget.Toast.makeText(context, R.string.p7_preview_json_copied, android.widget.Toast.LENGTH_SHORT).show()
                        }) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.p7_preview_copy_json), maxLines = 1)
                        }
                    }
                },
            )
        }

        if (preview == null) {
            Box(Modifier.fillMaxSize().padding(24.dp), Alignment.Center) {
                BannerCard(stringResource(R.string.p7_preview_title), stringResource(R.string.p7_preview_empty), StatusTone.Info)
            }
            return@Column
        }

        // Approximate Compose warning badge
        if (preview.isApproximate) {
            Surface(
                color = Color(0x22F59E0B),
                border = BorderStroke(1.dp, Color(0xFFF59E0B)),
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = Color(0xFFD97706), modifier = Modifier.size(18.dp))
                    Text(stringResource(R.string.p7_preview_approx_badge), style = MaterialTheme.typography.labelMedium, color = Color(0xFFB45309))
                }
            }
        }

        // XML / parse error banner with Jump action
        if (!preview.ok && preview.error != null) {
            Surface(
                color = cs.errorContainer,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(preview.error, style = MaterialTheme.typography.bodySmall, color = cs.onErrorContainer, modifier = Modifier.weight(1f))
                    preview.errorLine?.let { ln ->
                        TextButton(onClick = { onJumpToLine(ln); onBack() }) {
                            Text(stringResource(R.string.p7_preview_jump_line, ln))
                        }
                    }
                }
            }
        }

        // Controls bar
        Surface(color = cs.surfaceContainerLow, border = BorderStroke(0.5.dp, cs.outlineVariant.copy(alpha = 0.4f))) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (preview.mode == "xml" || preview.mode == "compose") {
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        DevicePreset.entries.forEach { d ->
                            FilterChip(selected = preset == d, onClick = { preset = d }, label = { Text(stringResource(d.labelRes)) })
                        }
                        FilterChip(
                            selected = landscape,
                            onClick = { landscape = !landscape },
                            leadingIcon = { Icon(Icons.Rounded.ScreenRotation, null, Modifier.size(16.dp)) },
                            label = { Text(stringResource(R.string.p7_preview_landscape)) },
                        )
                        FilterChip(
                            selected = darkCanvas,
                            onClick = { darkCanvas = !darkCanvas },
                            leadingIcon = { Icon(Icons.Rounded.DarkMode, null, Modifier.size(16.dp)) },
                            label = { Text(stringResource(R.string.p7_preview_dark)) },
                        )
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(stringResource(R.string.p7_preview_font_scale, String.format(java.util.Locale.US, "%.1f", fontScale)), style = MaterialTheme.typography.labelSmall)
                        Slider(value = fontScale, onValueChange = { fontScale = it }, valueRange = 0.8f..1.5f, modifier = Modifier.weight(1f))
                        Text(stringResource(R.string.p7_preview_zoom, (zoom * 100).roundToInt()), style = MaterialTheme.typography.labelSmall)
                        Slider(value = zoom, onValueChange = { zoom = it }, valueRange = 0.45f..1.5f, modifier = Modifier.weight(1f))
                    }
                } else if (preview.mode == "html" || preview.mode == "markdown") {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(SoraTokens.CardGap)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Switch(checked = jsEnabled, onCheckedChange = { jsEnabled = it })
                            Text(stringResource(R.string.p7_preview_js), style = MaterialTheme.typography.labelMedium)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Switch(checked = onlineEnabled, onCheckedChange = { onlineEnabled = it })
                            Text(stringResource(R.string.p7_preview_online), style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }

        // Main preview canvas
        when (preview.mode) {
            "xml", "compose" -> {
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(cs.surfaceContainerHighest.copy(alpha = 0.65f))
                        .pointerInput(Unit) {
                            detectTransformGestures { _, _, zChange, _ ->
                                zoom = (zoom * zChange).coerceIn(0.45f, 1.5f)
                            }
                        }
                        .verticalScroll(rememberScrollState())
                        .horizontalScroll(rememberScrollState()),
                    contentAlignment = Alignment.Center,
                ) {
                    val bgCanvas = if (darkCanvas) Color(0xFF0F172A) else Color(0xFFFFFFFF)
                    val fgCanvas = if (darkCanvas) Color(0xFFE2E8F0) else Color(0xFF0F172A)
                    Box(
                        Modifier
                            .padding(24.dp)
                            .graphicsLayer(scaleX = zoom, scaleY = zoom)
                            .width(frameW.dp)
                            .height(frameH.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .background(bgCanvas)
                            .border(2.dp, cs.outline.copy(alpha = 0.5f), RoundedCornerShape(24.dp))
                            .padding(12.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        preview.root?.let { root ->
                            RenderPreviewNode(
                                node = root,
                                dark = darkCanvas,
                                fg = fgCanvas,
                                fontScale = fontScale,
                                selectedLine = selectedNodeInfo?.line,
                                onTapNode = { tapped ->
                                    selectedNodeInfo = tapped
                                },
                            )
                        }
                    }
                }
                selectedNodeInfo?.let { node ->
                    Surface(color = cs.surfaceContainerHigh, border = BorderStroke(0.5.dp, cs.outlineVariant)) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "${node.shortTag}${node.id?.let { " (#$it)" } ?: ""}",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text("Line ${node.line} • ${node.width} × ${node.height}", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                            }
                            TextButton(onClick = { onJumpToLine(node.line); onBack() }) {
                                Text(stringResource(R.string.p7_preview_jump_line, node.line))
                            }
                        }
                    }
                } ?: Text(
                    stringResource(R.string.p7_preview_tap_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = cs.onSurfaceVariant,
                    modifier = Modifier.padding(10.dp),
                )
            }
            "html", "markdown" -> {
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            settings.domStorageEnabled = false
                            settings.setSupportMultipleWindows(false)
                            webViewClient = object : WebViewClient() {
                                override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                                    val scheme = request?.url?.scheme?.lowercase() ?: ""
                                    if (!onlineEnabled && (scheme == "http" || scheme == "https")) {
                                        return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                                    }
                                    return super.shouldInterceptRequest(view, request)
                                }
                            }
                        }
                    },
                    update = { wv ->
                        wv.settings.javaScriptEnabled = jsEnabled
                        wv.settings.blockNetworkLoads = !onlineEnabled
                        wv.loadDataWithBaseURL(null, preview.renderedHtml, "text/html", "utf-8", null)
                    },
                    onRelease = { wv ->
                        wv.stopLoading()
                        wv.loadUrl("about:blank")
                        wv.clearHistory()
                        wv.destroy()
                    },
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
            }
            else -> {
                Box(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)) {
                    Text(content, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun RenderPreviewNode(
    node: PreviewNode,
    dark: Boolean,
    fg: Color,
    fontScale: Float,
    selectedLine: Int?,
    onTapNode: (PreviewNode) -> Unit,
) {
    val isSelected = selectedLine == node.line
    val bgParsed = parseAndroidHex(node.background)
    val fgParsed = parseAndroidHex(node.textColor) ?: fg
    val pad = node.paddingDp.coerceIn(0f, 32f).dp
    val selBorder = if (isSelected) Modifier.border(1.5.dp, Color(0xFF2563EB), RoundedCornerShape(6.dp)) else Modifier
    val baseMod = Modifier
        .then(if (node.width == "match_parent") Modifier.fillMaxWidth() else Modifier)
        .then(if (bgParsed != null) Modifier.background(bgParsed, RoundedCornerShape(6.dp)) else Modifier)
        .then(selBorder)
        .clickable { onTapNode(node) }
        .padding(pad)

    when (node.kind) {
        "toolbar" -> Surface(
            color = bgParsed ?: Color(0xFF2563EB),
            shape = RoundedCornerShape(8.dp),
            modifier = baseMod.fillMaxWidth(),
        ) {
            Text(
                node.text ?: node.shortTag,
                color = Color.White,
                fontSize = (16f * fontScale).sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(12.dp),
            )
        }
        "card" -> Surface(
            color = bgParsed ?: if (dark) Color(0xFF1E293B) else Color(0xFFF8FAFC),
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, if (dark) Color(0xFF334155) else Color(0xFFE2E8F0)),
            modifier = baseMod.fillMaxWidth().padding(vertical = 4.dp),
        ) {
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (node.children.isEmpty()) Text(node.shortTag, color = fg.copy(alpha = 0.7f), fontSize = (12f * fontScale).sp)
                node.children.forEach { RenderPreviewNode(it, dark, fg, fontScale, selectedLine, onTapNode) }
            }
        }
        "container_h" -> Row(baseMod, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            node.children.forEach { RenderPreviewNode(it, dark, fg, fontScale, selectedLine, onTapNode) }
        }
        "container_v", "box", "scroll", "list" -> Column(baseMod, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (node.children.isEmpty() && node.kind == "list") {
                repeat(3) {
                    Surface(color = if (dark) Color(0xFF1E293B) else Color(0xFFF1F5F9), shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth().height(34.dp)) {}
                }
            } else {
                node.children.forEach { RenderPreviewNode(it, dark, fg, fontScale, selectedLine, onTapNode) }
            }
        }
        "text" -> Text(
            text = node.text ?: node.id ?: node.shortTag,
            color = fgParsed,
            fontSize = ((node.textSizeSp ?: 14f) * fontScale).sp,
            modifier = baseMod,
        )
        "button" -> Surface(
            color = bgParsed ?: Color(0xFF2563EB),
            shape = CircleShape,
            modifier = baseMod,
        ) {
            Text(node.text ?: "Button", color = Color.White, fontSize = (13f * fontScale).sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        }
        "input" -> Surface(
            color = Color.Transparent,
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, if (dark) Color(0xFF64748B) else Color(0xFF94A3B8)),
            modifier = baseMod.fillMaxWidth(),
        ) {
            Text(node.hint ?: node.text ?: "Input", color = fg.copy(alpha = 0.55f), fontSize = (13f * fontScale).sp, modifier = Modifier.padding(10.dp))
        }
        "image" -> Box(
            baseMod.size(48.dp).background(if (dark) Color(0xFF334155) else Color(0xFFE2E8F0), RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.Image, contentDescription = null, tint = fg.copy(alpha = 0.6f)) }
        "switch" -> Row(baseMod, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            node.text?.let { Text(it, color = fgParsed, fontSize = (13f * fontScale).sp) }
            Switch(checked = true, onCheckedChange = null)
        }
        "checkbox" -> Row(baseMod, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Checkbox(checked = false, onCheckedChange = null)
            Text(node.text ?: node.shortTag, color = fgParsed, fontSize = (13f * fontScale).sp)
        }
        "fab" -> Surface(color = Color(0xFF2563EB), shape = RoundedCornerShape(16.dp), modifier = baseMod.size(48.dp)) {
            Box(contentAlignment = Alignment.Center) { Text("+", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold) }
        }
        "divider" -> HorizontalDivider(baseMod.fillMaxWidth(), color = fg.copy(alpha = 0.25f))
        "spacer" -> Spacer(Modifier.height(10.dp).width(10.dp))
        else -> Surface(
            color = if (dark) Color(0x22FFFFFF) else Color(0x11000000),
            shape = RoundedCornerShape(6.dp),
            modifier = baseMod,
        ) {
            Column(Modifier.padding(6.dp)) {
                Text(node.text ?: node.shortTag, color = fgParsed, fontSize = (11f * fontScale).sp)
                node.children.forEach { RenderPreviewNode(it, dark, fg, fontScale, selectedLine, onTapNode) }
            }
        }
    }
}

private fun parseAndroidHex(raw: String?): Color? {
    val s = raw?.trim()?.takeIf { it.startsWith("#") }?.drop(1) ?: return null
    val expanded = when (s.length) {
        3 -> "FF${s[0]}${s[0]}${s[1]}${s[1]}${s[2]}${s[2]}"
        6 -> "FF$s"
        8 -> s
        else -> return null
    }
    return runCatching { Color(expanded.toLong(16).toInt()) }.getOrNull()
}
