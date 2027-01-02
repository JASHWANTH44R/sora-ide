package com.sora.ide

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditorSettingsScreen(
    settings: EditorSettings,
    onUpdate: ((EditorSettings) -> EditorSettings) -> Unit,
    onReset: () -> Unit,
    onBack: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
    ) {
        ResponsiveColumn {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                SoraTopBar(
                    title = stringResource(R.string.ed_title),
                    subtitle = stringResource(R.string.settings_editor_desc),
                    onBack = onBack,
                )

                SectionHeader(stringResource(R.string.ed_theme))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(
                        "follow_app" to R.string.ed_theme_follow,
                        "dark" to R.string.ed_theme_dark,
                        "light" to R.string.ed_theme_light,
                        "dracula" to R.string.ed_theme_dracula,
                        "monokai" to R.string.ed_theme_monokai,
                    ).forEach { (id, res) ->
                        FilterChip(
                            selected = settings.theme == id,
                            onClick = { onUpdate { it.copy(theme = id) } },
                            label = { Text(stringResource(res)) },
                        )
                    }
                }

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
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.ed_font_size, settings.fontSizeSp), style = MaterialTheme.typography.titleSmall)
                            StatusChip("${settings.fontSizeSp} sp", StatusTone.Info)
                        }
                        Slider(
                            value = settings.fontSizeSp.toFloat(),
                            onValueChange = { v -> onUpdate { it.copy(fontSizeSp = v.roundToInt()) } },
                            valueRange = 10f..28f,
                            steps = 17,
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                stringResource(R.string.ed_line_height, String.format("%.2f", settings.lineHeight)),
                                style = MaterialTheme.typography.titleSmall,
                            )
                            StatusChip("${String.format("%.2f", settings.lineHeight)}×", StatusTone.Neutral)
                        }
                        Slider(
                            value = settings.lineHeight,
                            onValueChange = { v -> onUpdate { it.copy(lineHeight = v) } },
                            valueRange = 1.0f..2.0f,
                            steps = 19,
                        )
                    }
                }

                SectionHeader(stringResource(R.string.ed_tab_width))
                ConnectedChoiceGroup(
                    options = listOf(2 to "2", 4 to "4", 8 to "8"),
                    selected = settings.tabWidth,
                    onSelect = { tw -> onUpdate { it.copy(tabWidth = tw) } },
                )

                SegmentedCard {
                    val toggles = listOf(
                        Triple(R.string.ed_ligatures, settings.ligatures) { v: Boolean -> onUpdate { it.copy(ligatures = v) } },
                        Triple(R.string.ed_word_wrap, settings.wordWrap) { v: Boolean -> onUpdate { it.copy(wordWrap = v) } },
                        Triple(R.string.ed_pin_lines, settings.pinLineNumbers) { v: Boolean -> onUpdate { it.copy(pinLineNumbers = v) } },
                        Triple(R.string.ed_pinch_zoom, settings.pinchZoom) { v: Boolean -> onUpdate { it.copy(pinchZoom = v) } },
                        Triple(R.string.ed_indent_guides, settings.indentGuides) { v: Boolean -> onUpdate { it.copy(indentGuides = v) } },
                        Triple(R.string.ed_whitespace, settings.showWhitespace) { v: Boolean -> onUpdate { it.copy(showWhitespace = v) } },
                        Triple(R.string.ed_current_line, settings.highlightCurrentLine) { v: Boolean -> onUpdate { it.copy(highlightCurrentLine = v) } },
                        Triple(R.string.ed_brackets, settings.highlightBrackets) { v: Boolean -> onUpdate { it.copy(highlightBrackets = v) } },
                    )
                    toggles.forEachIndexed { i, (labelRes, checked, onChange) ->
                        SegmentedRow(
                            title = stringResource(labelRes),
                            showDivider = true,
                            trailing = { Switch(checked = checked, onCheckedChange = onChange) },
                        )
                    }
                    SegmentedRow(
                        title = stringResource(R.string.p7_lsp_enable),
                        subtitle = stringResource(R.string.p7_lsp_enable_desc),
                        showDivider = false,
                        trailing = { Switch(checked = settings.lspEnabled, onCheckedChange = { v -> onUpdate { it.copy(lspEnabled = v) } }) },
                    )
                }

                SectionHeader(stringResource(R.string.ed_action_bar))
                SegmentedCard(contentPadding = PaddingValues(14.dp)) {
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

                OutlinedButton(onClick = onReset, modifier = Modifier.fillMaxWidth().height(48.dp)) {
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
