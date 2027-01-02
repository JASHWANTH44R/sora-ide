use serde::{Deserialize, Serialize};
use std::collections::BTreeMap;

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct PreviewNode {
    pub tag: String,
    pub short_tag: String,
    pub kind: String, // "container_v" | "container_h" | "box" | "card" | "scroll" | "toolbar" | "text" | "button" | "input" | "image" | "switch" | "checkbox" | "list" | "fab" | "divider" | "spacer" | "other"
    pub line: usize,
    pub id: Option<String>,
    pub text: Option<String>,
    pub hint: Option<String>,
    pub width: String,
    pub height: String,
    pub background: Option<String>,
    pub text_color: Option<String>,
    pub text_size_sp: Option<f32>,
    pub padding_dp: f32,
    pub gravity: Option<String>,
    pub children: Vec<PreviewNode>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct PreviewResult {
    pub ok: bool,
    pub mode: String, // "xml" | "compose" | "html" | "markdown" | "text"
    pub is_approximate: bool,
    pub root: Option<PreviewNode>,
    pub error_line: Option<usize>,
    pub error: Option<String>,
    pub design_json: String,
    pub rendered_html: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct OutlineItem {
    pub kind: String, // "class" | "interface" | "object" | "enum" | "function" | "composable" | "field" | "view" | "resource" | "key"
    pub name: String,
    pub detail: String,
    pub line: usize,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ColorSwatch {
    pub raw: String,
    pub hex: String,
    pub argb: u32,
    pub line: usize,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct CodeSnippet {
    pub prefix: String,
    pub label: String,
    pub body: String, // uses $0 for final cursor position
    pub language: String,
}

// ---------------------------------------------------------------------------
// Preview Engine (XML layout, Compose @Preview sketch, Markdown, HTML, Text)
// ---------------------------------------------------------------------------

pub fn build_preview(path: &str, content: &str) -> PreviewResult {
    let lower = path.to_ascii_lowercase();
    if lower.ends_with(".xml") {
        parse_xml_layout_preview(content)
    } else if lower.ends_with(".kt") && (content.contains("@Preview") || content.contains("@Composable")) {
        parse_compose_preview(content)
    } else if lower.ends_with(".html") || lower.ends_with(".htm") {
        PreviewResult {
            ok: true,
            mode: "html".into(),
            is_approximate: false,
            root: None,
            error_line: None,
            error: None,
            design_json: String::new(),
            rendered_html: content.to_string(),
        }
    } else if lower.ends_with(".md") || lower.ends_with(".markdown") {
        PreviewResult {
            ok: true,
            mode: "markdown".into(),
            is_approximate: false,
            root: None,
            error_line: None,
            error: None,
            design_json: String::new(),
            rendered_html: markdown_to_html(content),
        }
    } else {
        PreviewResult {
            ok: true,
            mode: "text".into(),
            is_approximate: false,
            root: None,
            error_line: None,
            error: None,
            design_json: String::new(),
            rendered_html: String::new(),
        }
    }
}

pub fn parse_xml_layout_preview(xml: &str) -> PreviewResult {
    let bytes = xml.as_bytes();
    let mut i = 0usize;
    let mut line = 1usize;
    let mut stack: Vec<PreviewNode> = Vec::new();
    let mut root: Option<PreviewNode> = None;

    while i < bytes.len() {
        let ch = bytes[i];
        if ch == b'\n' {
            line += 1;
            i += 1;
            continue;
        }
        if ch != b'<' {
            i += 1;
            continue;
        }
        // Comments <!-- ... -->
        if xml[i..].starts_with("<!--") {
            if let Some(end) = xml[i + 4..].find("-->") {
                line += xml[i..i + 4 + end + 3].bytes().filter(|b| *b == b'\n').count();
                i += 4 + end + 3;
                continue;
            }
            return xml_err(line, "Unclosed XML comment.");
        }
        // XML declaration / doctype / CDATA
        if xml[i..].starts_with("<?") {
            if let Some(end) = xml[i + 2..].find("?>") {
                line += xml[i..i + 2 + end + 2].bytes().filter(|b| *b == b'\n').count();
                i += 2 + end + 2;
                continue;
            }
            return xml_err(line, "Unclosed XML processing instruction.");
        }
        if xml[i..].starts_with("<!") {
            if let Some(end) = xml[i + 2..].find('>') {
                line += xml[i..i + 2 + end + 1].bytes().filter(|b| *b == b'\n').count();
                i += 2 + end + 1;
                continue;
            }
            return xml_err(line, "Unclosed XML declaration.");
        }

        // Closing tag </...>
        if xml[i..].starts_with("</") {
            let tag_line = line;
            let Some(end_rel) = xml[i + 2..].find('>') else {
                return xml_err(tag_line, "Unclosed closing tag.");
            };
            let tag_name = xml[i + 2..i + 2 + end_rel].trim().to_string();
            line += xml[i..i + 2 + end_rel + 1].bytes().filter(|b| *b == b'\n').count();
            i += 2 + end_rel + 1;

            let Some(node) = stack.pop() else {
                return xml_err(tag_line, &format!("Unexpected closing tag </{}>.", tag_name));
            };
            if node.tag != tag_name {
                return xml_err(
                    tag_line,
                    &format!("Mismatched tag: expected </{}>, found </{}>.", node.tag, tag_name),
                );
            }
            if let Some(parent) = stack.last_mut() {
                parent.children.push(node);
            } else {
                root = Some(node);
            }
            continue;
        }

        // Opening or self-closing tag
        let tag_line = line;
        i += 1;
        let name_start = i;
        while i < bytes.len()
            && !bytes[i].is_ascii_whitespace()
            && bytes[i] != b'>'
            && bytes[i] != b'/'
        {
            i += 1;
        }
        let tag_name = xml[name_start..i].to_string();
        if tag_name.is_empty() {
            return xml_err(tag_line, "Empty XML tag name.");
        }

        // Parse attributes
        let mut attrs: BTreeMap<String, String> = BTreeMap::new();
        let mut self_closing = false;
        loop {
            while i < bytes.len() && bytes[i].is_ascii_whitespace() {
                if bytes[i] == b'\n' {
                    line += 1;
                }
                i += 1;
            }
            if i >= bytes.len() {
                return xml_err(tag_line, &format!("Unclosed tag <{}>.", tag_name));
            }
            if bytes[i] == b'>' {
                i += 1;
                break;
            }
            if xml[i..].starts_with("/>") {
                self_closing = true;
                i += 2;
                break;
            }
            let k_start = i;
            while i < bytes.len() && bytes[i] != b'=' && !bytes[i].is_ascii_whitespace() && bytes[i] != b'>' {
                i += 1;
            }
            let key = xml[k_start..i].to_string();
            while i < bytes.len() && bytes[i].is_ascii_whitespace() {
                if bytes[i] == b'\n' {
                    line += 1;
                }
                i += 1;
            }
            if i >= bytes.len() || bytes[i] != b'=' {
                return xml_err(line, &format!("Expected '=' after attribute '{}'.", key));
            }
            i += 1;
            while i < bytes.len() && bytes[i].is_ascii_whitespace() {
                if bytes[i] == b'\n' {
                    line += 1;
                }
                i += 1;
            }
            let Some(&quote) = bytes.get(i) else {
                return xml_err(line, &format!("Missing value for attribute '{}'.", key));
            };
            if quote != b'"' && quote != b'\'' {
                return xml_err(line, &format!("Attribute '{}' value must be quoted.", key));
            }
            i += 1;
            let v_start = i;
            while i < bytes.len() && bytes[i] != quote {
                if bytes[i] == b'\n' {
                    line += 1;
                }
                i += 1;
            }
            if i >= bytes.len() {
                return xml_err(line, &format!("Unclosed quote in attribute '{}'.", key));
            }
            let val = xml_unescape(&xml[v_start..i]);
            i += 1;
            attrs.insert(key, val);
        }

        let node = build_xml_node(tag_name, tag_line, &attrs);
        if self_closing {
            if let Some(parent) = stack.last_mut() {
                parent.children.push(node);
            } else {
                root = Some(node);
            }
        } else {
            stack.push(node);
        }
    }

    if let Some(unclosed) = stack.last() {
        return xml_err(unclosed.line, &format!("Unclosed tag <{}>.", unclosed.tag));
    }
    let Some(root_node) = root else {
        return xml_err(1, "No root XML element found.");
    };
    let design_json = serde_json::to_string_pretty(&root_node).unwrap_or_default();
    PreviewResult {
        ok: true,
        mode: "xml".into(),
        is_approximate: false,
        root: Some(root_node),
        error_line: None,
        error: None,
        design_json,
        rendered_html: String::new(),
    }
}

fn xml_err(line: usize, msg: &str) -> PreviewResult {
    PreviewResult {
        ok: false,
        mode: "xml".into(),
        is_approximate: false,
        root: None,
        error_line: Some(line),
        error: Some(format!("Line {}: {}", line, msg)),
        design_json: String::new(),
        rendered_html: String::new(),
    }
}

fn xml_unescape(s: &str) -> String {
    s.replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&apos;", "'")
        .replace("&amp;", "&")
}

fn build_xml_node(tag: String, line: usize, attrs: &BTreeMap<String, String>) -> PreviewNode {
    let short_tag = tag.rsplit('.').next().unwrap_or(&tag).to_string();
    let orient = attrs.get("android:orientation").map(|s| s.as_str()).unwrap_or("vertical");
    let kind = match short_tag.as_str() {
        "LinearLayout" | "LinearLayoutCompat" => {
            if orient == "horizontal" { "container_h" } else { "container_v" }
        }
        "ScrollView" | "NestedScrollView" | "HorizontalScrollView" => "scroll",
        "CardView" | "MaterialCardView" => "card",
        "Toolbar" | "MaterialToolbar" | "AppBarLayout" => "toolbar",
        "ConstraintLayout" | "FrameLayout" | "RelativeLayout" | "CoordinatorLayout" | "DrawerLayout" => "box",
        "TextView" | "MaterialTextView" => "text",
        "Button" | "MaterialButton" | "ImageButton" => "button",
        "EditText" | "TextInputEditText" | "TextInputLayout" => "input",
        "ImageView" | "ShapeableImageView" => "image",
        "Switch" | "SwitchCompat" | "MaterialSwitch" => "switch",
        "CheckBox" | "MaterialCheckBox" | "RadioButton" => "checkbox",
        "RecyclerView" | "ListView" => "list",
        "FloatingActionButton" | "ExtendedFloatingActionButton" => "fab",
        "View" => "divider",
        "Space" => "spacer",
        _ => "other",
    }
    .to_string();

    let id = attrs
        .get("android:id")
        .map(|s| s.trim_start_matches("@+id/").trim_start_matches("@id/").to_string());
    let text = attrs
        .get("android:text")
        .or_else(|| attrs.get("tools:text"))
        .or_else(|| attrs.get("app:title"))
        .or_else(|| attrs.get("android:title"))
        .cloned();
    let hint = attrs.get("android:hint").cloned();
    let padding_dp = attrs
        .get("android:padding")
        .and_then(|s| parse_dimen_num(s))
        .unwrap_or(0.0);
    let text_size_sp = attrs.get("android:textSize").and_then(|s| parse_dimen_num(s));
    PreviewNode {
        tag,
        short_tag,
        kind,
        line,
        id,
        text,
        hint,
        width: attrs.get("android:layout_width").cloned().unwrap_or_else(|| "wrap_content".into()),
        height: attrs.get("android:layout_height").cloned().unwrap_or_else(|| "wrap_content".into()),
        background: attrs.get("android:background").or_else(|| attrs.get("app:cardBackgroundColor")).cloned(),
        text_color: attrs.get("android:textColor").cloned(),
        text_size_sp,
        padding_dp,
        gravity: attrs.get("android:gravity").cloned(),
        children: Vec::new(),
    }
}

fn parse_dimen_num(s: &str) -> Option<f32> {
    let digits: String = s
        .chars()
        .take_while(|c| c.is_ascii_digit() || *c == '.' || *c == '-')
        .collect();
    digits.parse().ok()
}

/// Approximate Compose `@Preview` structure sketch parsed from Kotlin source.
pub fn parse_compose_preview(source: &str) -> PreviewResult {
    let known: &[(&str, &str)] = &[
        ("Scaffold", "box"),
        ("TopAppBar", "toolbar"),
        ("CenterAlignedTopAppBar", "toolbar"),
        ("Column", "container_v"),
        ("LazyColumn", "list"),
        ("Row", "container_h"),
        ("LazyRow", "container_h"),
        ("Box", "box"),
        ("Surface", "card"),
        ("Card", "card"),
        ("ElevatedCard", "card"),
        ("Text", "text"),
        ("Button", "button"),
        ("OutlinedButton", "button"),
        ("TextButton", "button"),
        ("FloatingActionButton", "fab"),
        ("IconButton", "button"),
        ("OutlinedTextField", "input"),
        ("TextField", "input"),
        ("Icon", "image"),
        ("Image", "image"),
        ("Switch", "switch"),
        ("Checkbox", "checkbox"),
        ("Spacer", "spacer"),
        ("HorizontalDivider", "divider"),
        ("Divider", "divider"),
    ];

    let mut stack: Vec<(usize, PreviewNode)> = Vec::new();
    let mut root_children: Vec<PreviewNode> = Vec::new();
    let mut brace_depth = 0usize;
    let mut in_preview = false;
    let mut preview_name = String::from("ComposePreview");
    let mut preview_line = 1usize;

    for (idx, line) in source.lines().enumerate() {
        let ln = idx + 1;
        let t = line.trim();
        if t.starts_with("@Preview") {
            in_preview = true;
            preview_line = ln;
            continue;
        }
        if in_preview && t.starts_with("fun ") {
            preview_name = t
                .trim_start_matches("fun ")
                .split('(')
                .next()
                .unwrap_or("Preview")
                .trim()
                .to_string();
        }
        // Check for widget calls on this line
        for (name, kind) in known {
            let needle = format!("{}(", name);
            let matched = t.starts_with(&needle)
                || t.starts_with(&format!("{} {{", name))
                || t.contains(&format!(" {}(", name));
            if matched {
                let text = extract_first_quoted(t);
                let node = PreviewNode {
                    tag: (*name).to_string(),
                    short_tag: (*name).to_string(),
                    kind: (*kind).to_string(),
                    line: ln,
                    id: None,
                    text,
                    hint: None,
                    width: if *kind == "container_v" || *kind == "toolbar" { "match_parent".into() } else { "wrap_content".into() },
                    height: "wrap_content".into(),
                    background: None,
                    text_color: None,
                    text_size_sp: None,
                    padding_dp: 8.0,
                    gravity: None,
                    children: Vec::new(),
                };
                if t.contains('{') {
                    stack.push((brace_depth + 1, node));
                } else if let Some((_, parent)) = stack.last_mut() {
                    parent.children.push(node);
                } else {
                    root_children.push(node);
                }
                break;
            }
        }
        let opens = t.chars().filter(|c| *c == '{').count();
        let closes = t.chars().filter(|c| *c == '}').count();
        brace_depth = brace_depth + opens;
        for _ in 0..closes {
            while let Some((depth, _)) = stack.last() {
                if *depth >= brace_depth {
                    let (_, node) = stack.pop().unwrap();
                    if let Some((_, parent)) = stack.last_mut() {
                        parent.children.push(node);
                    } else {
                        root_children.push(node);
                    }
                } else {
                    break;
                }
            }
            brace_depth = brace_depth.saturating_sub(1);
        }
    }
    while let Some((_, node)) = stack.pop() {
        if let Some((_, parent)) = stack.last_mut() {
            parent.children.push(node);
        } else {
            root_children.push(node);
        }
    }

    let root = PreviewNode {
        tag: preview_name.clone(),
        short_tag: preview_name,
        kind: "container_v".into(),
        line: preview_line,
        id: None,
        text: None,
        hint: None,
        width: "match_parent".into(),
        height: "match_parent".into(),
        background: None,
        text_color: None,
        text_size_sp: None,
        padding_dp: 12.0,
        gravity: None,
        children: root_children,
    };
    let design_json = serde_json::to_string_pretty(&root).unwrap_or_default();
    PreviewResult {
        ok: true,
        mode: "compose".into(),
        is_approximate: true,
        root: Some(root),
        error_line: None,
        error: None,
        design_json,
        rendered_html: String::new(),
    }
}

fn extract_first_quoted(s: &str) -> Option<String> {
    let start = s.find('"')?;
    let rest = &s[start + 1..];
    let end = rest.find('"')?;
    Some(rest[..end].to_string())
}

pub fn markdown_to_html(md: &str) -> String {
    let mut html = String::from(
        "<!doctype html><html><head><meta name='viewport' content='width=device-width,initial-scale=1'>\
         <style>body{font-family:system-ui,sans-serif;padding:16px;line-height:1.55;color:#111827;background:#ffffff}\
         pre{background:#0f172a;color:#e2e8f0;padding:12px;border-radius:8px;overflow-x:auto}\
         code{background:#e5e7eb;padding:1px 5px;border-radius:4px;font-family:monospace}pre code{background:none;padding:0}\
         blockquote{border-left:3px solid #2563eb;margin:8px 0;padding:4px 12px;color:#475569}\
         h1,h2,h3{margin-top:1.1em}ul{padding-left:20px}</style></head><body>",
    );
    let mut in_code = false;
    let mut in_list = false;
    for raw in md.lines() {
        if raw.trim_start().starts_with("```") {
            if in_list {
                html.push_str("</ul>");
                in_list = false;
            }
            if in_code {
                html.push_str("</code></pre>");
                in_code = false;
            } else {
                html.push_str("<pre><code>");
                in_code = true;
            }
            continue;
        }
        if in_code {
            html.push_str(&html_escape(raw));
            html.push('\n');
            continue;
        }
        let t = raw.trim();
        if t.is_empty() {
            if in_list {
                html.push_str("</ul>");
                in_list = false;
            }
            continue;
        }
        if let Some(rest) = t.strip_prefix("### ") {
            html.push_str(&format!("<h3>{}</h3>", inline_md(rest)));
        } else if let Some(rest) = t.strip_prefix("## ") {
            html.push_str(&format!("<h2>{}</h2>", inline_md(rest)));
        } else if let Some(rest) = t.strip_prefix("# ") {
            html.push_str(&format!("<h1>{}</h1>", inline_md(rest)));
        } else if let Some(rest) = t.strip_prefix("> ") {
            html.push_str(&format!("<blockquote>{}</blockquote>", inline_md(rest)));
        } else if let Some(rest) = t.strip_prefix("- ").or_else(|| t.strip_prefix("* ")) {
            if !in_list {
                html.push_str("<ul>");
                in_list = true;
            }
            html.push_str(&format!("<li>{}</li>", inline_md(rest)));
        } else {
            if in_list {
                html.push_str("</ul>");
                in_list = false;
            }
            html.push_str(&format!("<p>{}</p>", inline_md(t)));
        }
    }
    if in_list {
        html.push_str("</ul>");
    }
    if in_code {
        html.push_str("</code></pre>");
    }
    html.push_str("</body></html>");
    html
}

fn html_escape(s: &str) -> String {
    s.replace('&', "&amp;").replace('<', "&lt;").replace('>', "&gt;")
}

fn inline_md(s: &str) -> String {
    let mut out = String::new();
    let chars: Vec<char> = s.chars().collect();
    let mut i = 0;
    while i < chars.len() {
        if chars[i] == '`' {
            if let Some(end) = chars[i + 1..].iter().position(|c| *c == '`') {
                let code: String = chars[i + 1..i + 1 + end].iter().collect();
                out.push_str(&format!("<code>{}</code>", html_escape(&code)));
                i += end + 2;
                continue;
            }
        }
        if chars[i] == '*' && chars.get(i + 1) == Some(&'*') {
            if let Some(end) = (i + 2..chars.len().saturating_sub(1)).find(|&k| chars[k] == '*' && chars[k + 1] == '*') {
                let bold: String = chars[i + 2..end].iter().collect();
                out.push_str(&format!("<strong>{}</strong>", html_escape(&bold)));
                i = end + 2;
                continue;
            }
        }
        match chars[i] {
            '&' => out.push_str("&amp;"),
            '<' => out.push_str("&lt;"),
            '>' => out.push_str("&gt;"),
            c => out.push(c),
        }
        i += 1;
    }
    out
}

// ---------------------------------------------------------------------------
// Structure / Outline, Color Swatches & Built-in Snippets
// ---------------------------------------------------------------------------

pub fn extract_outline(content: &str, language_id: &str) -> Vec<OutlineItem> {
    let mut items = Vec::new();
    let mut prev_composable = false;
    for (idx, raw) in content.lines().enumerate() {
        let ln = idx + 1;
        let t = raw.trim();
        if t.is_empty() || t.starts_with("//") || t.starts_with("/*") {
            continue;
        }
        match language_id {
            "kotlin" => {
                if t.starts_with("@Composable") {
                    prev_composable = true;
                    continue;
                }
                if let Some(name) = after_keyword(t, "fun ") {
                    items.push(OutlineItem {
                        kind: if prev_composable { "composable" } else { "function" }.into(),
                        name: take_sig_name(name),
                        detail: t.chars().take(60).collect(),
                        line: ln,
                    });
                    prev_composable = false;
                } else {
                    for (kw, kind) in [("class ", "class"), ("interface ", "interface"), ("object ", "object"), ("enum class ", "enum")] {
                        if let Some(rest) = after_keyword(t, kw) {
                            items.push(OutlineItem { kind: kind.into(), name: take_ident(rest), detail: kw.trim().into(), line: ln });
                            prev_composable = false;
                            break;
                        }
                    }
                }
            }
            "java" => {
                for (kw, kind) in [("class ", "class"), ("interface ", "interface"), ("enum ", "enum"), ("record ", "class")] {
                    if let Some(rest) = after_keyword(t, kw) {
                        items.push(OutlineItem { kind: kind.into(), name: take_ident(rest), detail: kw.trim().into(), line: ln });
                        break;
                    }
                }
                if t.contains('(') && !t.starts_with("if") && !t.starts_with("for") && !t.starts_with("while") && !t.starts_with("switch") && (t.ends_with('{') || t.ends_with(") {")) {
                    let before_paren = t.split('(').next().unwrap_or("").trim();
                    if let Some(name) = before_paren.split_whitespace().last() {
                        if name.chars().next().map(|c| c.is_ascii_alphabetic()).unwrap_or(false) && name != "new" {
                            items.push(OutlineItem { kind: "function".into(), name: name.into(), detail: t.chars().take(60).collect(), line: ln });
                        }
                    }
                }
            }
            "xml" => {
                if let Some(id_pos) = t.find("android:id=\"@+id/").or_else(|| t.find("android:id=\"@id/")) {
                    let rest = &t[id_pos..];
                    let id = rest.split('/').nth(1).unwrap_or("").split('"').next().unwrap_or("");
                    if !id.is_empty() {
                        items.push(OutlineItem { kind: "view".into(), name: id.into(), detail: t.chars().take(48).collect(), line: ln });
                    }
                } else if t.starts_with("<string name=") || t.starts_with("<color name=") || t.starts_with("<dimen name=") {
                    let kind = t[1..].split_whitespace().next().unwrap_or("res");
                    if let Some(name) = extract_first_quoted(t) {
                        items.push(OutlineItem { kind: "resource".into(), name, detail: kind.into(), line: ln });
                    }
                }
            }
            "json" | "toml" | "yaml" => {
                if t.starts_with('[') && t.ends_with(']') {
                    items.push(OutlineItem { kind: "key".into(), name: t.trim_matches(&['[', ']'][..]).into(), detail: "section".into(), line: ln });
                } else if let Some(colon) = t.find(':').or_else(|| t.find('=')) {
                    let k = t[..colon].trim().trim_matches('"');
                    if !k.is_empty() && k.len() < 40 && !k.contains(' ') {
                        items.push(OutlineItem { kind: "key".into(), name: k.into(), detail: language_id.into(), line: ln });
                    }
                }
            }
            "rust" => {
                for (kw, kind) in [("fn ", "function"), ("struct ", "class"), ("enum ", "enum"), ("trait ", "interface"), ("impl ", "object")] {
                    if let Some(rest) = after_keyword(t, kw) {
                        items.push(OutlineItem { kind: kind.into(), name: take_ident(rest), detail: kw.trim().into(), line: ln });
                        break;
                    }
                }
            }
            _ => {
                for kw in ["def ", "function ", "class ", "func ", "fn "] {
                    if let Some(rest) = after_keyword(t, kw) {
                        items.push(OutlineItem {
                            kind: if kw == "class " { "class" } else { "function" }.into(),
                            name: take_ident(rest),
                            detail: kw.trim().into(),
                            line: ln,
                        });
                        break;
                    }
                }
            }
        }
        if items.len() >= 200 {
            break;
        }
    }
    items
}

fn after_keyword<'a>(line: &'a str, kw: &str) -> Option<&'a str> {
    if let Some(rest) = line.strip_prefix(kw) {
        return Some(rest);
    }
    let idx = line.find(&format!(" {}", kw))?;
    Some(&line[idx + 1 + kw.len()..])
}

fn take_ident(s: &str) -> String {
    s.chars()
        .take_while(|c| c.is_ascii_alphanumeric() || *c == '_' || *c == '<' || *c == '>')
        .take_while(|c| *c != '<')
        .collect()
}

fn take_sig_name(s: &str) -> String {
    s.split('(').next().unwrap_or(s).trim().to_string()
}

pub fn extract_colors(content: &str) -> Vec<ColorSwatch> {
    let mut out = Vec::new();
    for (idx, line) in content.lines().enumerate() {
        let ln = idx + 1;
        let bytes = line.as_bytes();
        let mut i = 0;
        while i < bytes.len() {
            if bytes[i] == b'#' {
                let start = i + 1;
                let mut end = start;
                while end < bytes.len() && bytes[end].is_ascii_hexdigit() {
                    end += 1;
                }
                let len = end - start;
                if matches!(len, 3 | 4 | 6 | 8) {
                    let raw = &line[i..end];
                    if let Some((hex, argb)) = parse_hex_color(&line[start..end]) {
                        out.push(ColorSwatch { raw: raw.into(), hex, argb, line: ln });
                    }
                }
                i = end;
                continue;
            }
            if bytes[i] == b'0' && (bytes.get(i + 1) == Some(&b'x') || bytes.get(i + 1) == Some(&b'X')) {
                let start = i + 2;
                let mut end = start;
                while end < bytes.len() && bytes[end].is_ascii_hexdigit() {
                    end += 1;
                }
                if end - start == 8 {
                    let h = &line[start..end];
                    if let Ok(val) = u32::from_str_radix(h, 16) {
                        out.push(ColorSwatch {
                            raw: line[i..end].into(),
                            hex: format!("#{}", h.to_ascii_uppercase()),
                            argb: val,
                            line: ln,
                        });
                    }
                }
                i = end;
                continue;
            }
            i += 1;
        }
        if out.len() >= 60 {
            break;
        }
    }
    out
}

fn parse_hex_color(h: &str) -> Option<(String, u32)> {
    let expanded = match h.len() {
        3 => {
            let cs: Vec<char> = h.chars().collect();
            format!("FF{}{}{}{}{}{}", cs[0], cs[0], cs[1], cs[1], cs[2], cs[2])
        }
        4 => {
            let cs: Vec<char> = h.chars().collect();
            format!("{}{}{}{}{}{}{}{}", cs[0], cs[0], cs[1], cs[1], cs[2], cs[2], cs[3], cs[3])
        }
        6 => format!("FF{}", h),
        8 => h.to_string(),
        _ => return None,
    };
    let argb = u32::from_str_radix(&expanded, 16).ok()?;
    Some((format!("#{}", expanded.to_ascii_uppercase()), argb))
}

pub fn builtin_snippets(language_id: &str) -> Vec<CodeSnippet> {
    let s = |p: &str, l: &str, b: &str, lang: &str| CodeSnippet {
        prefix: p.into(),
        label: l.into(),
        body: b.into(),
        language: lang.into(),
    };
    match language_id {
        "kotlin" => vec![
            s("comp", "Composable function", "@Composable\nfun MyView() {\n    $0\n}", "kotlin"),
            s("prev", "Compose @Preview", "@Preview(showBackground = true)\n@Composable\nfun PreviewView() {\n    $0\n}", "kotlin"),
            s("act", "AppCompatActivity", "class MainActivity : AppCompatActivity() {\n    override fun onCreate(savedInstanceState: Bundle?) {\n        super.onCreate(savedInstanceState)\n        $0\n    }\n}", "kotlin"),
            s("vm", "ViewModel class", "class MyViewModel : ViewModel() {\n    $0\n}", "kotlin"),
            s("sf", "MutableStateFlow", "private val _state = MutableStateFlow($0)\nval state: StateFlow<_> = _state", "kotlin"),
        ],
        "java" => vec![
            s("cls", "Public class", "public class MyClass {\n    $0\n}", "java"),
            s("main", "main method", "public static void main(String[] args) {\n    $0\n}", "java"),
            s("oc", "onCreate override", "@Override\nprotected void onCreate(Bundle savedInstanceState) {\n    super.onCreate(savedInstanceState);\n    $0\n}", "java"),
        ],
        "xml" => vec![
            s("ll", "LinearLayout", "<LinearLayout\n    android:layout_width=\"match_parent\"\n    android:layout_height=\"wrap_content\"\n    android:orientation=\"vertical\"\n    android:padding=\"16dp\">\n    $0\n</LinearLayout>", "xml"),
            s("tv", "TextView", "<TextView\n    android:layout_width=\"wrap_content\"\n    android:layout_height=\"wrap_content\"\n    android:text=\"$0\" />", "xml"),
            s("btn", "MaterialButton", "<com.google.android.material.button.MaterialButton\n    android:layout_width=\"wrap_content\"\n    android:layout_height=\"wrap_content\"\n    android:text=\"$0\" />", "xml"),
            s("card", "MaterialCardView", "<com.google.android.material.card.MaterialCardView\n    android:layout_width=\"match_parent\"\n    android:layout_height=\"wrap_content\"\n    app:cardCornerRadius=\"16dp\">\n    $0\n</com.google.android.material.card.MaterialCardView>", "xml"),
        ],
        _ => vec![
            s("note", "Block comment", "/* $0 */", "all"),
        ],
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_xml_layout_and_reports_syntax_error_line() {
        let ok_xml = r#"<?xml version="1.0" encoding="utf-8"?>
<LinearLayout xmlns:android="http://schemas.android.com/apk/res/android"
    android:layout_width="match_parent"
    android:layout_height="match_parent"
    android:orientation="vertical">
    <TextView
        android:id="@+id/title"
        android:layout_width="wrap_content"
        android:layout_height="wrap_content"
        android:text="Hello" />
</LinearLayout>"#;
        let res = parse_xml_layout_preview(ok_xml);
        assert!(res.ok);
        assert_eq!(res.mode, "xml");
        let root = res.root.unwrap();
        assert_eq!(root.kind, "container_v");
        assert_eq!(root.children.len(), 1);
        assert_eq!(root.children[0].id.as_deref(), Some("title"));
        assert_eq!(root.children[0].line, 6);
        assert!(res.design_json.contains("\"Hello\""));

        let bad_xml = "<LinearLayout>\n  <TextView>\n</LinearLayout>";
        let err = parse_xml_layout_preview(bad_xml);
        assert!(!err.ok);
        assert_eq!(err.error_line, Some(3));
    }

    #[test]
    fn parses_compose_preview_outline_colors_and_markdown() {
        let kt = r#"
@Preview(showBackground = true)
@Composable
fun HomePreview() {
    val accent = Color(0xFF2563EB)
    Column {
        Text("Welcome")
        Button(onClick = {}) {
            Text("Start")
        }
    }
}"#;
        let pv = build_preview("Home.kt", kt);
        assert!(pv.ok && pv.is_approximate && pv.mode == "compose");
        assert!(pv.design_json.contains("Welcome"));

        let outline = extract_outline(kt, "kotlin");
        assert!(outline.iter().any(|i| i.kind == "composable" && i.name == "HomePreview"));

        let colors = extract_colors("colorPrimary=#2563eb; val c = Color(0xFF10B981)");
        assert_eq!(colors.len(), 2);
        assert_eq!(colors[0].hex, "#FF2563EB");
        assert_eq!(colors[1].hex, "#FF10B981");

        let html = markdown_to_html("# Title\n- item **bold** `code`");
        assert!(html.contains("<h1>Title</h1>"));
        assert!(html.contains("<strong>bold</strong>"));
        assert!(html.contains("<code>code</code>"));
    }
}
