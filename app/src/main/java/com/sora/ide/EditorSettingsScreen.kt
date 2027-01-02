package com.sora.ide

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatIndentIncrease
import androidx.compose.material.icons.automirrored.rounded.WrapText
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.FormatLineSpacing
import androidx.compose.material.icons.rounded.FormatListNumbered
import androidx.compose.material.icons.rounded.Highlight
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.SpaceBar
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

private data class EditorPalettePreview(
    val id: String,
    val labelRes: Int,
    val bg: Color,
    val gutter: Color,
    val activeLine: Color,
    val text: Color,
    val keyword: Color,
    val string: Color,
    val number: Color,
    val comment: Color,
)

private fun resolveEditorPalette(themeId: String, systemDark: Boolean): EditorPalettePreview =
    when (if (themeId == "follow_app") (if (systemDark) "dark" else "light") else themeId) {
        "light" -> EditorPalettePreview(
            id = "light", labelRes = R.string.ed_theme_light,
            bg = Color(0xFFFFFFFF), gutter = Color(0xFFF1F5F9), activeLine = Color(0xFFEFF6FF),
            text = Color(0xFF0F172A), keyword = Color(0xFF2563EB), string = Color(0xFF15803D),
            number = Color(0xFFC2410C), comment = Color(0xFF64748B),
        )
        "dracula" -> EditorPalettePreview(
            id = "dracula", labelRes = R.string.ed_theme_dracula,
            bg = Color(0xFF282A36), gutter = Color(0xFF21222C), activeLine = Color(0xFF44475A),
            text = Color(0xFFF8F8F2), keyword = Color(0xFFFF79C6), string = Color(0xFFF1FA8C),
            number = Color(0xFFBD93F9), comment = Color(0xFF6272A4),
        )
        "monokai" -> EditorPalettePreview(
            id = "monokai", labelRes = R.string.ed_theme_monokai,
            bg = Color(0xFF272822), gutter = Color(0xFF1E1F1C), activeLine = Color(0xFF3E3D32),
            text = Color(0xFFF8F8F2), keyword = Color(0xFFF92672), string = Color(0xFFE6DB74),
            number = Color(0xFFAE81FF), comment = Color(0xFF75715E),
        )
        else -> EditorPalettePreview(
            id = "dark", labelRes = R.string.ed_theme_dark,
            bg = Color(0xFF0B1020), gutter = Color(0xFF070A14), activeLine = Color(0xFF162038),
            text = Color(0xFFE2E8F0), keyword = Color(0xFF93C5FD), string = Color(0xFF86EFAC),
            number = Color(0xFFFDBA74), comment = Color(0xFF64748B),
        )
    }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditorSettingsScreen(
    settings: EditorSettings,
    onUpdate: ((EditorSettings) -> EditorSettings) -> Unit,
    onReset: () -> Unit,
    onBack: () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val previewPal = resolveEditorPalette(settings.theme, systemDark)
    val previewFont = when (settings.fontFamily) {
        "sans" -> FontFamily.SansSerif
        "serif" -> FontFamily.Serif
        else -> FontFamily.Monospace
    }
    val previewSp = settings.fontSizeSp.coerceIn(11, 20).sp
    val lineSpacingSp = (settings.fontSizeSp.coerceIn(11, 20) * settings.lineHeight).sp
    val indentStr = if (settings.showWhitespace) "·".repeat(settings.tabWidth) else " ".repeat(settings.tabWidth)
    val sep = if (settings.showWhitespace) "·" else " "

    Box(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(SoraTokens.ScreenPadding),
    ) {
        ResponsiveColumn {
            Column(verticalArrangement = Arrangement.spacedBy(SoraTokens.CardGap)) {
                SoraTopBar(
                    title = stringResource(R.string.ed_title),
                    subtitle = stringResource(R.string.settings_editor_desc),
                    onBack = onBack,
                )

                // Live syntax-highlighted mini editor preview
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = previewPal.bg,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth().background(previewPal.gutter).padding(horizontal = 12.dp, vertical = 7.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                stringResource(R.string.ed_preview_title),
                                style = MaterialTheme.typography.labelSmall,
                                color = previewPal.comment,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                "${settings.fontFamily.uppercase()} • ${settings.fontSizeSp}sp • ${String.format(java.util.Locale.US, "%.2f", settings.lineHeight)}×",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = previewPal.keyword,
                            )
                        }
                        val lines = listOf(
                            buildAnnotatedString {
                                withStyle(SpanStyle(color = previewPal.comment)) { append("//${sep}sora.ide") }
                            },
                            buildAnnotatedString {
                                withStyle(SpanStyle(color = previewPal.keyword, fontWeight = FontWeight.Bold)) { append("fun") }
                                withStyle(SpanStyle(color = previewPal.text)) { append("${sep}greet()") }
                                withStyle(
                                    SpanStyle(
                                        color = previewPal.text,
                                        background = if (settings.highlightBrackets) previewPal.keyword.copy(alpha = 0.25f) else Color.Transparent,
                                    ),
                                ) { append("${sep}{") }
                            },
                            buildAnnotatedString {
                                if (settings.indentGuides) {
                                    withStyle(SpanStyle(color = previewPal.comment.copy(alpha = 0.5f))) { append("│") }
                                    withStyle(SpanStyle(color = previewPal.comment.copy(alpha = 0.55f))) { append(indentStr.drop(1)) }
                                } else {
                                    withStyle(SpanStyle(color = previewPal.comment.copy(alpha = 0.55f))) { append(indentStr) }
                                }
                                withStyle(SpanStyle(color = previewPal.keyword)) { append("val") }
                                withStyle(SpanStyle(color = previewPal.text)) { append("${sep}ok${sep}=${sep}") }
                                withStyle(SpanStyle(color = previewPal.string)) { append("\"ready\"") }
                            },
                            buildAnnotatedString {
                                if (settings.indentGuides) {
                                    withStyle(SpanStyle(color = previewPal.comment.copy(alpha = 0.5f))) { append("│") }
                                    withStyle(SpanStyle(color = previewPal.comment.copy(alpha = 0.55f))) { append(indentStr.drop(1)) }
                                } else {
                                    withStyle(SpanStyle(color = previewPal.comment.copy(alpha = 0.55f))) { append(indentStr) }
                                }
                                withStyle(SpanStyle(color = previewPal.keyword)) { append("val") }
                                withStyle(SpanStyle(color = previewPal.text)) { append("${sep}n${sep}=${sep}") }
                                withStyle(SpanStyle(color = previewPal.number)) { append("42") }
                            },
                            buildAnnotatedString {
                                withStyle(
                                    SpanStyle(
                                        color = previewPal.text,
                                        background = if (settings.highlightBrackets) previewPal.keyword.copy(alpha = 0.25f) else Color.Transparent,
                                    ),
                                ) { append("}") }
                            },
                        )
                        Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                            lines.forEachIndexed { i, code ->
                                val isActiveLine = settings.highlightCurrentLine && i == 2
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(if (isActiveLine) previewPal.activeLine else Color.Transparent)
                                        .padding(horizontal = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (settings.pinLineNumbers) {
                                        Text(
                                            "${i + 1}",
                                            color = if (isActiveLine) previewPal.keyword else previewPal.comment,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = previewSp,
                                            lineHeight = lineSpacingSp,
                                            modifier = Modifier.width(22.dp),
                                        )
                                    }
                                    Text(
                                        code,
                                        fontFamily = previewFont,
                                        fontSize = previewSp,
                                        lineHeight = lineSpacingSp,
                                        maxLines = if (settings.wordWrap) 3 else 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                }

                // Theme visual swatches
                SectionHeader(stringResource(R.string.ed_theme))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    listOf(
                        "follow_app" to R.string.ed_theme_follow,
                        "dark" to R.string.ed_theme_dark,
                        "light" to R.string.ed_theme_light,
                        "dracula" to R.string.ed_theme_dracula,
                        "monokai" to R.string.ed_theme_monokai,
                    ).forEach { (id, res) ->
                        val pal = resolveEditorPalette(id, systemDark)
                        val selected = settings.theme == id
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = pal.bg,
                            modifier = Modifier
                                .clip(MaterialTheme.shapes.medium)
                                .border(
                                    width = if (selected) 2.5.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                    shape = MaterialTheme.shapes.medium,
                                )
                                .clickable { onUpdate { it.copy(theme = id) } },
                        ) {
                            Column(Modifier.padding(horizontal = 12.dp, vertical = 9.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Box(Modifier.size(8.dp).clip(CircleShape).background(pal.keyword))
                                    Box(Modifier.size(8.dp).clip(CircleShape).background(pal.string))
                                    Box(Modifier.size(8.dp).clip(CircleShape).background(pal.number))
                                }
                                Text(
                                    stringResource(res),
                                    color = pal.text,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                )
                            }
                        }
                    }
                }

                // Typography + quick presets
                SectionHeader(stringResource(R.string.ed_font))
                ConnectedChoiceGroup(
                    options = listOf(
                        "mono" to stringResource(R.string.ed_font_mono),
                        "sans" to stringResource(R.string.ed_font_sans),
                        "serif" to stringResource(R.string.ed_font_serif),
                    ),
                    selected = settings.fontFamily,
                    onSelect = { f -> onUpdate { it.copy(fontFamily = f) } },
                )

                SegmentedCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(
                                Triple(R.string.ed_preset_compact, 12, 1.2f),
                                Triple(R.string.ed_preset_balanced, 14, 1.35f),
                                Triple(R.string.ed_preset_comfort, 16, 1.5f),
                            ).forEach { (res, sz, lh) ->
                                val active = settings.fontSizeSp == sz && kotlin.math.abs(settings.lineHeight - lh) < 0.03f
                                FilterChip(
                                    selected = active,
                                    onClick = { onUpdate { it.copy(fontSizeSp = sz, lineHeight = lh) } },
                                    label = { Text(stringResource(res)) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Rounded.TextFields, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                Text(stringResource(R.string.ed_font_size, settings.fontSizeSp), style = MaterialTheme.typography.titleSmall)
                            }
                            StatusChip("${settings.fontSizeSp} sp", StatusTone.Info)
                        }
                        Slider(
                            value = settings.fontSizeSp.toFloat(),
                            onValueChange = { v -> onUpdate { it.copy(fontSizeSp = v.roundToInt()) } },
                            valueRange = 10f..28f,
                            steps = 17,
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Rounded.FormatLineSpacing, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                Text(
                                    stringResource(R.string.ed_line_height, String.format(java.util.Locale.US, "%.2f", settings.lineHeight)),
                                    style = MaterialTheme.typography.titleSmall,
                                )
                            }
                            StatusChip("${String.format(java.util.Locale.US, "%.2f", settings.lineHeight)}×", StatusTone.Neutral)
                        }
                        Slider(
                            value = settings.lineHeight,
                            onValueChange = { v -> onUpdate { it.copy(lineHeight = v) } },
                            valueRange = 1.0f..2.0f,
                            steps = 19,
                        )
                    }
                }

                // Display & guides
                SectionHeader(stringResource(R.string.ed_group_display))
                SegmentedCard {
                    SegmentedRow(
                        title = stringResource(R.string.ed_word_wrap),
                        subtitle = stringResource(R.string.ed_word_wrap_desc),
                        icon = Icons.AutoMirrored.Rounded.WrapText,
                        iconTint = Color(0xFF0F766E),
                        trailing = { Switch(settings.wordWrap, { v -> onUpdate { it.copy(wordWrap = v) } }) },
                    )
                    SegmentedRow(
                        title = stringResource(R.string.ed_pin_lines),
                        subtitle = stringResource(R.string.ed_pin_lines_desc),
                        icon = Icons.Rounded.FormatListNumbered,
                        iconTint = Color(0xFF2563EB),
                        trailing = { Switch(settings.pinLineNumbers, { v -> onUpdate { it.copy(pinLineNumbers = v) } }) },
                    )
                    SegmentedRow(
                        title = stringResource(R.string.ed_indent_guides),
                        subtitle = stringResource(R.string.ed_indent_guides_desc),
                        icon = Icons.AutoMirrored.Rounded.FormatIndentIncrease,
                        iconTint = Color(0xFF7C3AED),
                        trailing = { Switch(settings.indentGuides, { v -> onUpdate { it.copy(indentGuides = v) } }) },
                    )
                    SegmentedRow(
                        title = stringResource(R.string.ed_whitespace),
                        subtitle = stringResource(R.string.ed_whitespace_desc),
                        icon = Icons.Rounded.SpaceBar,
                        iconTint = Color(0xFFD97706),
                        trailing = { Switch(settings.showWhitespace, { v -> onUpdate { it.copy(showWhitespace = v) } }) },
                    )
                    SegmentedRow(
                        title = stringResource(R.string.ed_current_line),
                        subtitle = stringResource(R.string.ed_current_line_desc),
                        icon = Icons.Rounded.Highlight,
                        iconTint = Color(0xFF0284C7),
                        trailing = { Switch(settings.highlightCurrentLine, { v -> onUpdate { it.copy(highlightCurrentLine = v) } }) },
                    )
                    SegmentedRow(
                        title = stringResource(R.string.ed_brackets),
                        subtitle = stringResource(R.string.ed_brackets_desc),
                        icon = Icons.Rounded.Code,
                        iconTint = Color(0xFFBE123C),
                        showDivider = false,
                        trailing = { Switch(settings.highlightBrackets, { v -> onUpdate { it.copy(highlightBrackets = v) } }) },
                    )
                }

                // Editing & intelligence
                SectionHeader(stringResource(R.string.ed_group_editing))
                SegmentedCard {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.ed_tab_width), style = MaterialTheme.typography.titleSmall)
                        ConnectedChoiceGroup(
                            options = listOf(2 to "2", 4 to "4", 8 to "8"),
                            selected = settings.tabWidth,
                            onSelect = { tw -> onUpdate { it.copy(tabWidth = tw) } },
                        )
                    }
                    SegmentedRow(
                        title = stringResource(R.string.ed_ligatures),
                        subtitle = stringResource(R.string.ed_ligatures_desc),
                        icon = Icons.Rounded.Palette,
                        iconTint = Color(0xFF7C3AED),
                        trailing = { Switch(settings.ligatures, { v -> onUpdate { it.copy(ligatures = v) } }) },
                    )
                    SegmentedRow(
                        title = stringResource(R.string.ed_pinch_zoom),
                        subtitle = stringResource(R.string.ed_pinch_zoom_desc),
                        icon = Icons.Rounded.ZoomIn,
                        iconTint = Color(0xFF10B981),
                        trailing = { Switch(settings.pinchZoom, { v -> onUpdate { it.copy(pinchZoom = v) } }) },
                    )
                    SegmentedRow(
                        title = stringResource(R.string.p7_lsp_enable),
                        subtitle = stringResource(R.string.p7_lsp_enable_desc),
                        icon = Icons.Rounded.Memory,
                        iconTint = Color(0xFF2563EB),
                        showDivider = false,
                        trailing = { Switch(settings.lspEnabled, { v -> onUpdate { it.copy(lspEnabled = v) } }) },
                    )
                }

                // Action bar customizer + live strip preview
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SectionHeader(stringResource(R.string.ed_action_bar))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        StatusChip(stringResource(R.string.ed_action_count, settings.actionBarItems.size), StatusTone.Info)
                        if (settings.actionBarItems.size < DEFAULT_ACTION_BAR_ITEMS.size) {
                            TextButton(onClick = { onUpdate { it.copy(actionBarItems = DEFAULT_ACTION_BAR_ITEMS) } }) {
                                Text(stringResource(R.string.ed_action_reset))
                            }
                        }
                    }
                }
                SegmentedCard(contentPadding = PaddingValues(14.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainer)
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            settings.actionBarItems.forEach { act ->
                                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                                    Text(
                                        editorActionLabel(act),
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                    )
                                }
                            }
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            DEFAULT_ACTION_BAR_ITEMS.forEach { id ->
                                val enabled = settings.actionBarItems.contains(id)
                                FilterChip(
                                    selected = enabled,
                                    onClick = {
                                        onUpdate { cur ->
                                            val next = if (enabled) {
                                                cur.actionBarItems.filterNot { it == id }.ifEmpty { listOf(id) }
                                            } else {
                                                DEFAULT_ACTION_BAR_ITEMS.filter { it == id || cur.actionBarItems.contains(it) }
                                            }
                                            cur.copy(actionBarItems = next)
                                        }
                                    },
                                    label = { Text(editorActionLabel(id)) },
                                )
                            }
                        }
                    }
                }

                OutlinedButton(onClick = onReset, modifier = Modifier.fillMaxWidth().heightIn(min = SoraTokens.PrimaryCtaHeight)) {
                    Text(stringResource(R.string.ed_reset))
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
fun editorActionLabel(id: String): String = when (id) {
    "undo" -> stringResource(R.string.ws_undo)
    "redo" -> stringResource(R.string.ws_redo)
    "cut" -> stringResource(R.string.ws_act_cut)
    "copy" -> stringResource(R.string.ws_act_copy)
    "paste" -> stringResource(R.string.ws_act_paste)
    "select_line" -> stringResource(R.string.ws_act_select_line)
    "select_all" -> stringResource(R.string.ws_act_select_all)
    "duplicate_line" -> stringResource(R.string.ws_act_dup)
    "indent" -> stringResource(R.string.ws_act_indent)
    "outdent" -> stringResource(R.string.ws_act_outdent)
    "comment" -> stringResource(R.string.ws_act_comment)
    "format" -> stringResource(R.string.ws_act_format)
    else -> id
}
