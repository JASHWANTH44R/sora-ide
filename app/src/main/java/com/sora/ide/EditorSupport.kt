package com.sora.ide

import android.content.Context
import android.graphics.Typeface
import io.github.rosemoe.sora.lang.EmptyLanguage
import io.github.rosemoe.sora.lang.Language
import io.github.rosemoe.sora.langs.textmate.TextMateColorScheme
import io.github.rosemoe.sora.langs.textmate.TextMateLanguage
import io.github.rosemoe.sora.langs.textmate.registry.FileProviderRegistry
import io.github.rosemoe.sora.langs.textmate.registry.GrammarRegistry
import io.github.rosemoe.sora.langs.textmate.registry.ThemeRegistry
import io.github.rosemoe.sora.langs.textmate.registry.model.DefaultGrammarDefinition
import io.github.rosemoe.sora.langs.textmate.registry.model.GrammarDefinition
import io.github.rosemoe.sora.langs.textmate.registry.model.ThemeModel
import io.github.rosemoe.sora.langs.textmate.registry.provider.AssetsFileResolver
import io.github.rosemoe.sora.widget.CodeEditor
import org.eclipse.tm4e.core.registry.IGrammarSource
import org.eclipse.tm4e.core.registry.IThemeSource
import org.json.JSONObject

object EditorSupport {
    private var initialized = false
    private val scopeByLangId = LinkedHashMap<String, String>()

    @Synchronized
    fun ensureInit(context: Context) {
        if (initialized) return
        val app = context.applicationContext
        runCatching {
            FileProviderRegistry.getInstance().addFileProvider(AssetsFileResolver(app.assets))
            val themeRegistry = ThemeRegistry.getInstance()
            for (name in listOf("sora-dark", "sora-light", "sora-dracula", "sora-monokai")) {
                val path = "textmate/$name.json"
                app.assets.open(path).use { stream ->
                    val model = ThemeModel(IThemeSource.fromInputStream(stream, "$name.json", null), name)
                    themeRegistry.loadTheme(model)
                }
            }
            themeRegistry.setTheme("sora-dark")

            val regJson = app.assets.open("textmate/languages.json").bufferedReader().use { it.readText() }
            val arr = JSONObject(regJson).getJSONArray("languages")
            val defs = ArrayList<GrammarDefinition>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val id = o.getString("id")
                val scope = o.getString("scopeName")
                val path = o.getString("path")
                scopeByLangId[id] = scope
                val source = IGrammarSource.fromInputStream(app.assets.open(path), path, null)
                defs.add(DefaultGrammarDefinition.withGrammarSource(source, id, scope))
            }
            GrammarRegistry.getInstance().loadGrammars(defs)
            initialized = true
        }.onFailure { err ->
            NativeCore.recordDiagnostic("warn", "editor", "TextMate init fallback: ${err.message}")
        }
    }

    fun languageFor(context: Context, langId: String): Language {
        ensureInit(context)
        val scope = scopeByLangId[langId] ?: return EmptyLanguage()
        return runCatching { TextMateLanguage.create(scope, true) }.getOrElse { EmptyLanguage() }
    }

    fun applyTheme(context: Context, editor: CodeEditor, themeKey: String, isDarkApp: Boolean) {
        ensureInit(context)
        val resolved = when (themeKey) {
            "dark" -> "sora-dark"
            "light" -> "sora-light"
            "dracula" -> "sora-dracula"
            "monokai" -> "sora-monokai"
            else -> if (isDarkApp) "sora-dark" else "sora-light"
        }
        runCatching {
            val themeRegistry = ThemeRegistry.getInstance()
            themeRegistry.setTheme(resolved)
            editor.colorScheme = TextMateColorScheme.create(themeRegistry)
        }
    }

    fun applySettings(context: Context, editor: CodeEditor, cfg: EditorSettings, isDarkApp: Boolean) {
        editor.setTextSize(cfg.fontSizeSp.toFloat())
        editor.setLineSpacing(0f, cfg.lineHeight)
        editor.typefaceText = when (cfg.fontFamily) {
            "sans" -> Typeface.SANS_SERIF
            "serif" -> Typeface.SERIF
            else -> Typeface.MONOSPACE
        }
        editor.isWordwrap = cfg.wordWrap
        editor.setPinLineNumber(cfg.pinLineNumbers)
        editor.setScalable(cfg.pinchZoom)
        editor.isBlockLineEnabled = cfg.indentGuides
        editor.isHighlightCurrentLine = cfg.highlightCurrentLine
        editor.isHighlightBracketPair = cfg.highlightBrackets
        editor.tabWidth = cfg.tabWidth
        editor.isLigatureEnabled = cfg.ligatures
        editor.nonPrintablePaintingFlags = if (cfg.showWhitespace) {
            CodeEditor.FLAG_DRAW_WHITESPACE_LEADING or
                CodeEditor.FLAG_DRAW_WHITESPACE_INNER or
                CodeEditor.FLAG_DRAW_WHITESPACE_TRAILING or
                CodeEditor.FLAG_DRAW_WHITESPACE_FOR_EMPTY_LINE
        } else {
            0
        }
        applyTheme(context, editor, cfg.theme, isDarkApp)
    }
}
