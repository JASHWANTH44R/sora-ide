package com.sora.ide

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject

/**
 * Native Compose Design & Diagram viewer (Screen #27) with pinch-to-zoom and pan.
 * Renders show_diagram navigation graphs, show_design token/screen boards,
 * show_ui component showcases, and show_artifact text views natively.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AgentVisualViewerScreen(
    visual: AgentVisual,
    onBack: () -> Unit,
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val json = remember(visual.payloadJson) { runCatching { JSONObject(visual.payloadJson) }.getOrElse { JSONObject() } }

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SoraTopBar(
            title = visual.title.ifBlank { stringResource(R.string.agent_visual_title) },
            subtitle = visual.kind.uppercase(),
            onBack = onBack,
            actions = {
                IconButton(onClick = { scale = 1f; offset = Offset.Zero }) {
                    Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.agent_visual_reset_zoom))
                }
            },
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(MaterialTheme.shapes.extraLarge)
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        scale = (scale * zoom).coerceIn(0.6f, 3.5f)
                        offset += pan
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offset.x,
                        translationY = offset.y,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                when (visual.kind) {
                    "diagram" -> NativeDiagramCanvas(json)
                    "design" -> NativeDesignBoard(json)
                    "ui" -> NativeUiShowcase(json)
                    else -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(SoraTokens.ScreenPadding)) {
                        ConsoleLogBox(text = json.optString("content", visual.payloadJson), emptyText = "")
                    }
                }
            }
        }
    }
}

@Composable
private fun NativeDiagramCanvas(json: JSONObject) {
    val nodesArr = json.optJSONArray("nodes") ?: JSONArray()
    val edgesArr = json.optJSONArray("edges") ?: JSONArray()
    val primary = MaterialTheme.colorScheme.primary
    val surface = MaterialTheme.colorScheme.surfaceContainerHighest

    val nodes = remember(nodesArr) {
        List(nodesArr.length()) { i ->
            val o = nodesArr.optJSONObject(i) ?: JSONObject()
            Triple(o.optString("id", "n$i"), o.optString("label", "Node ${i + 1}"), i)
        }
    }
    Column(Modifier.fillMaxSize().padding(SoraTokens.ScreenPadding), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Canvas(Modifier.fillMaxWidth().weight(1f)) {
            val cols = if (nodes.size <= 2) nodes.size.coerceAtLeast(1) else 2
            val rows = (nodes.size + cols - 1) / cols
            val cellW = size.width / cols
            val cellH = size.height / rows.coerceAtLeast(1)
            val centers = HashMap<String, Offset>()
            nodes.forEachIndexed { idx, (id, _, _) ->
                val c = idx % cols
                val r = idx / cols
                centers[id] = Offset(c * cellW + cellW / 2f, r * cellH + cellH / 2f)
            }
            for (i in 0 until edgesArr.length()) {
                val e = edgesArr.optJSONObject(i) ?: continue
                val from = centers[e.optString("from")] ?: continue
                val to = centers[e.optString("to")] ?: continue
                drawLine(primary.copy(alpha = 0.7f), from, to, strokeWidth = 5f)
            }
            val bw = (cellW * 0.72f).coerceAtMost(320f)
            val bh = (cellH * 0.44f).coerceAtMost(130f)
            nodes.forEach { (id, _, _) ->
                val center = centers[id] ?: return@forEach
                val topLeft = Offset(center.x - bw / 2f, center.y - bh / 2f)
                drawRoundRect(surface, topLeft, Size(bw, bh), CornerRadius(24f, 24f))
                drawRoundRect(primary, topLeft, Size(bw, bh), CornerRadius(24f, 24f), style = Stroke(4f))
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            nodes.forEachIndexed { idx, (id, label, _) ->
                StatusChip("${idx + 1}. $label ($id)", StatusTone.Info)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NativeDesignBoard(json: JSONObject) {
    val paletteArr = json.optJSONArray("palette") ?: JSONArray()
    val screensArr = json.optJSONArray("screens") ?: JSONArray()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(SoraTokens.ScreenPadding), verticalArrangement = Arrangement.spacedBy(SoraTokens.CardGap)) {
        if (paletteArr.length() > 0) {
            Text("Color Tokens", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                for (i in 0 until paletteArr.length()) {
                    val p = paletteArr.optJSONObject(i) ?: continue
                    val hex = p.optString("hex", "#2563EB")
                    val col = runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrDefault(MaterialTheme.colorScheme.primary)
                    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                        Column(Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).background(col))
                            Spacer(Modifier.height(4.dp))
                            Text(p.optString("name", hex), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                            Text(hex, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
                        }
                    }
                }
            }
        }
        if (screensArr.length() > 0) {
            Text("Screens", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                for (i in 0 until screensArr.length()) {
                    val s = screensArr.optJSONObject(i) ?: continue
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier.width(180.dp),
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(s.optString("name", "Screen ${i + 1}"), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                            Text(s.optString("description", ""), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NativeUiShowcase(json: JSONObject) {
    val compsArr = json.optJSONArray("components") ?: JSONArray()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(SoraTokens.ScreenPadding), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for (i in 0 until compsArr.length()) {
            val c = compsArr.optJSONObject(i) ?: continue
            Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(c.optString("name", "Component ${i + 1}"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(c.optString("notes", ""), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    StatusChip(c.optString("kind", "M3"), StatusTone.Info)
                }
            }
        }
    }
}
