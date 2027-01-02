use crate::search_history::record_history_snapshot;
use serde::{Deserialize, Serialize};
use std::collections::{BTreeMap, HashSet};
use std::fs;
use std::path::Path;
use std::time::Duration;

// ---------------------------------------------------------------------------
// Resource Tools: SVG -> Vector Drawable, Import Drawable, Find/Delete Unused
// ---------------------------------------------------------------------------

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct UnusedResource {
    pub res_type: String, // "drawable" | "layout" | "mipmap" | "menu" | "xml" | "string" | "color" | "dimen"
    pub name: String,
    pub rel_path: String,
    pub is_value_entry: bool,
    pub line: usize,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ResourceImportResult {
    pub ok: bool,
    pub rel_path: String,
    pub converted_svg: bool,
    pub preview_xml: Option<String>,
    pub error: Option<String>,
}

pub fn validate_res_name(raw: &str) -> Result<String, String> {
    let base = raw.trim().to_ascii_lowercase().replace(['-', ' ', '.'], "_");
    if base.is_empty() || base.len() > 64 {
        return Err("Resource name must be 1–64 characters.".into());
    }
    let first = base.chars().next().unwrap();
    if !first.is_ascii_lowercase() {
        return Err("Resource name must start with a lowercase letter a-z.".into());
    }
    if !base.chars().all(|c| c.is_ascii_lowercase() || c.is_ascii_digit() || c == '_') {
        return Err("Resource name may only contain a-z, 0-9, and _.".into());
    }
    Ok(base)
}

/// Converts simple SVGs (`<path>`, `<rect>`, `<circle>`, `<ellipse>`, `<line>`, `<polygon>`, `<polyline>`)
/// into valid Android `<vector>` drawable XML.
pub fn svg_to_vector_drawable(svg: &str) -> Result<String, String> {
    if !svg.contains("<svg") {
        return Err("Input does not appear to be an SVG document.".into());
    }
    let svg_tag = extract_tag_attrs(svg, "svg").unwrap_or_default();
    let (mut vw, mut vh) = (24.0f32, 24.0f32);
    if let Some(vb) = svg_tag.get("viewBox").or_else(|| svg_tag.get("viewbox")) {
        let nums: Vec<f32> = vb
            .split(|c: char| c.is_ascii_whitespace() || c == ',')
            .filter(|s| !s.is_empty())
            .filter_map(|s| s.parse().ok())
            .collect();
        if nums.len() == 4 && nums[2] > 0.0 && nums[3] > 0.0 {
            vw = nums[2];
            vh = nums[3];
        }
    } else {
        if let Some(w) = svg_tag.get("width").and_then(|s| num_prefix(s)) {
            if w > 0.0 { vw = w; }
        }
        if let Some(h) = svg_tag.get("height").and_then(|s| num_prefix(s)) {
            if h > 0.0 { vh = h; }
        }
    }
    let w_dp = svg_tag.get("width").and_then(|s| num_prefix(s)).unwrap_or(vw).max(1.0);
    let h_dp = svg_tag.get("height").and_then(|s| num_prefix(s)).unwrap_or(vh).max(1.0);

    let mut paths = Vec::new();
    let mut default_fill = String::from("#000000");
    let mut default_stroke: Option<String> = None;
    let mut default_sw: Option<String> = None;
    if let Some(g_attrs) = extract_tag_attrs(svg, "g") {
        if let Some(f) = g_attrs.get("fill") { default_fill = f.clone(); }
        if let Some(s) = g_attrs.get("stroke") { default_stroke = Some(s.clone()); }
        if let Some(sw) = g_attrs.get("stroke-width") { default_sw = Some(sw.clone()); }
    }

    let mut pos = 0usize;
    while let Some(rel) = svg[pos..].find('<') {
        let start = pos + rel;
        if svg[start..].starts_with("<!--") {
            pos = svg[start..].find("-->").map(|e| start + e + 3).unwrap_or(svg.len());
            continue;
        }
        if svg[start..].starts_with("</") || svg[start..].starts_with("<?") {
            pos = svg[start..].find('>').map(|e| start + e + 1).unwrap_or(svg.len());
            continue;
        }
        let Some(end_rel) = svg[start..].find('>') else { break };
        let chunk = &svg[start + 1..start + end_rel];
        pos = start + end_rel + 1;
        let tag_end = chunk
            .find(|c: char| c.is_ascii_whitespace() || c == '/')
            .unwrap_or(chunk.len());
        let tag = chunk[..tag_end].to_ascii_lowercase();
        let attrs = parse_attrs(&chunk[tag_end..]);

        let d_opt: Option<String> = match tag.as_str() {
            "path" => attrs.get("d").cloned(),
            "rect" => {
                let x = attrs.get("x").and_then(|s| num_prefix(s)).unwrap_or(0.0);
                let y = attrs.get("y").and_then(|s| num_prefix(s)).unwrap_or(0.0);
                let w = attrs.get("width").and_then(|s| num_prefix(s)).unwrap_or(0.0);
                let h = attrs.get("height").and_then(|s| num_prefix(s)).unwrap_or(0.0);
                if w > 0.0 && h > 0.0 {
                    Some(format!("M{},{} h{} v{} h-{} Z", x, y, w, h, w))
                } else {
                    None
                }
            }
            "circle" => {
                let cx = attrs.get("cx").and_then(|s| num_prefix(s)).unwrap_or(0.0);
                let cy = attrs.get("cy").and_then(|s| num_prefix(s)).unwrap_or(0.0);
                let r = attrs.get("r").and_then(|s| num_prefix(s)).unwrap_or(0.0);
                if r > 0.0 {
                    Some(format!("M{},{} a{},{} 0 1,0 {},0 a{},{} 0 1,0 -{},0 Z", cx - r, cy, r, r, 2.0 * r, r, r, 2.0 * r))
                } else {
                    None
                }
            }
            "ellipse" => {
                let cx = attrs.get("cx").and_then(|s| num_prefix(s)).unwrap_or(0.0);
                let cy = attrs.get("cy").and_then(|s| num_prefix(s)).unwrap_or(0.0);
                let rx = attrs.get("rx").and_then(|s| num_prefix(s)).unwrap_or(0.0);
                let ry = attrs.get("ry").and_then(|s| num_prefix(s)).unwrap_or(0.0);
                if rx > 0.0 && ry > 0.0 {
                    Some(format!("M{},{} a{},{} 0 1,0 {},0 a{},{} 0 1,0 -{},0 Z", cx - rx, cy, rx, ry, 2.0 * rx, rx, ry, 2.0 * rx))
                } else {
                    None
                }
            }
            "line" => {
                let x1 = attrs.get("x1").and_then(|s| num_prefix(s)).unwrap_or(0.0);
                let y1 = attrs.get("y1").and_then(|s| num_prefix(s)).unwrap_or(0.0);
                let x2 = attrs.get("x2").and_then(|s| num_prefix(s)).unwrap_or(0.0);
                let y2 = attrs.get("y2").and_then(|s| num_prefix(s)).unwrap_or(0.0);
                Some(format!("M{},{} L{},{}", x1, y1, x2, y2))
            }
            "polygon" | "polyline" => {
                attrs.get("points").and_then(|pts| {
                    let nums: Vec<f32> = pts
                        .split(|c: char| c.is_ascii_whitespace() || c == ',')
                        .filter(|s| !s.is_empty())
                        .filter_map(|s| s.parse().ok())
                        .collect();
                    if nums.len() >= 4 {
                        let mut d = format!("M{},{}", nums[0], nums[1]);
                        for pair in nums[2..].chunks(2) {
                            if pair.len() == 2 {
                                d.push_str(&format!(" L{},{}", pair[0], pair[1]));
                            }
                        }
                        if tag == "polygon" { d.push_str(" Z"); }
                        Some(d)
                    } else {
                        None
                    }
                })
            }
            _ => None,
        };

        if let Some(d) = d_opt {
            let fill = attrs.get("fill").unwrap_or(&default_fill);
            let stroke = attrs.get("stroke").or(default_stroke.as_ref());
            let sw = attrs.get("stroke-width").or(default_sw.as_ref());
            let mut p_xml = format!("    <path\n        android:pathData=\"{}\"", xml_esc(&d));
            if fill != "none" {
                p_xml.push_str(&format!("\n        android:fillColor=\"{}\"", xml_esc(&normalize_svg_color(fill))));
            }
            if let Some(st) = stroke.filter(|s| s.as_str() != "none") {
                p_xml.push_str(&format!("\n        android:strokeColor=\"{}\"", xml_esc(&normalize_svg_color(st))));
                p_xml.push_str(&format!(
                    "\n        android:strokeWidth=\"{}\"",
                    sw.and_then(|s| num_prefix(s)).unwrap_or(1.5)
                ));
            }
            if let Some(op) = attrs.get("fill-opacity").or_else(|| attrs.get("opacity")) {
                p_xml.push_str(&format!("\n        android:fillAlpha=\"{}\"", xml_esc(op)));
            }
            p_xml.push_str(" />");
            paths.push(p_xml);
        }
    }

    if paths.is_empty() {
        return Err("No supported SVG shapes found (path, rect, circle, ellipse, line, polygon, polyline).".into());
    }

    Ok(format!(
        "<vector xmlns:android=\"http://schemas.android.com/apk/res/android\"\n    android:width=\"{}dp\"\n    android:height=\"{}dp\"\n    android:viewportWidth=\"{}\"\n    android:viewportHeight=\"{}\">\n{}\n</vector>\n",
        w_dp,
        h_dp,
        vw,
        vh,
        paths.join("\n")
    ))
}

fn normalize_svg_color(c: &str) -> String {
    let t = c.trim();
    if t.starts_with('#') {
        if t.len() == 4 {
            let cs: Vec<char> = t[1..].chars().collect();
            return format!("#{}{}{}{}{}{}", cs[0], cs[0], cs[1], cs[1], cs[2], cs[2]).to_ascii_uppercase();
        }
        return t.to_ascii_uppercase();
    }
    match t.to_ascii_lowercase().as_str() {
        "black" | "currentcolor" => "#000000".into(),
        "white" => "#FFFFFF".into(),
        "red" => "#EF4444".into(),
        "green" => "#16A34A".into(),
        "blue" => "#2563EB".into(),
        _ => "#000000".into(),
    }
}

fn extract_tag_attrs(xml: &str, tag_name: &str) -> Option<BTreeMap<String, String>> {
    let needle = format!("<{}", tag_name);
    let idx = xml.find(&needle)?;
    let rest = &xml[idx + needle.len()..];
    let end = rest.find('>')?;
    Some(parse_attrs(&rest[..end]))
}

fn parse_attrs(raw: &str) -> BTreeMap<String, String> {
    let mut map = BTreeMap::new();
    let bytes = raw.as_bytes();
    let mut i = 0;
    while i < bytes.len() {
        while i < bytes.len() && (bytes[i].is_ascii_whitespace() || bytes[i] == b'/') {
            i += 1;
        }
        let k0 = i;
        while i < bytes.len() && bytes[i] != b'=' && !bytes[i].is_ascii_whitespace() {
            i += 1;
        }
        let key = raw[k0..i].to_string();
        while i < bytes.len() && bytes[i].is_ascii_whitespace() { i += 1; }
        if i >= bytes.len() || bytes[i] != b'=' { continue; }
        i += 1;
        while i < bytes.len() && bytes[i].is_ascii_whitespace() { i += 1; }
        let Some(&q) = bytes.get(i) else { break };
        if q != b'"' && q != b'\'' { continue; }
        i += 1;
        let v0 = i;
        while i < bytes.len() && bytes[i] != q { i += 1; }
        if i < bytes.len() {
            map.insert(key, raw[v0..i].to_string());
            i += 1;
        }
    }
    map
}

fn num_prefix(s: &str) -> Option<f32> {
    let t: String = s.trim().chars().take_while(|c| c.is_ascii_digit() || *c == '.' || *c == '-').collect();
    t.parse().ok()
}

fn xml_esc(s: &str) -> String {
    s.replace('&', "&amp;").replace('<', "&lt;").replace('>', "&gt;").replace('"', "&quot;")
}

pub fn res_import_drawable(project_path: &str, src_path: &str, raw_name: &str) -> ResourceImportResult {
    let name = match validate_res_name(raw_name) {
        Ok(n) => n,
        Err(e) => return ResourceImportResult { ok: false, rel_path: String::new(), converted_svg: false, preview_xml: None, error: Some(e) },
    };
    let src = Path::new(src_path);
    if !src.is_file() {
        return ResourceImportResult { ok: false, rel_path: String::new(), converted_svg: false, preview_xml: None, error: Some("Source file not found.".into()) };
    }
    let ext = src.extension().and_then(|s| s.to_str()).unwrap_or("").to_ascii_lowercase();
    let drawable_dir = Path::new(project_path).join("app/src/main/res/drawable");
    if let Err(e) = fs::create_dir_all(&drawable_dir) {
        return ResourceImportResult { ok: false, rel_path: String::new(), converted_svg: false, preview_xml: None, error: Some(e.to_string()) };
    }
    match ext.as_str() {
        "svg" => {
            let raw = match fs::read_to_string(src) {
                Ok(s) => s,
                Err(e) => return ResourceImportResult { ok: false, rel_path: String::new(), converted_svg: false, preview_xml: None, error: Some(e.to_string()) },
            };
            match svg_to_vector_drawable(&raw) {
                Ok(xml) => {
                    let rel = format!("app/src/main/res/drawable/{}.xml", name);
                    if let Err(e) = fs::write(Path::new(project_path).join(&rel), &xml) {
                        return ResourceImportResult { ok: false, rel_path: String::new(), converted_svg: false, preview_xml: None, error: Some(e.to_string()) };
                    }
                    ResourceImportResult { ok: true, rel_path: rel, converted_svg: true, preview_xml: Some(xml), error: None }
                }
                Err(e) => ResourceImportResult { ok: false, rel_path: String::new(), converted_svg: false, preview_xml: None, error: Some(e) },
            }
        }
        "png" | "jpg" | "jpeg" | "webp" => {
            let out_ext = if ext == "jpeg" { "jpg" } else { ext.as_str() };
            let rel = format!("app/src/main/res/drawable/{}.{}", name, out_ext);
            if let Err(e) = fs::copy(src, Path::new(project_path).join(&rel)) {
                return ResourceImportResult { ok: false, rel_path: String::new(), converted_svg: false, preview_xml: None, error: Some(e.to_string()) };
            }
            ResourceImportResult { ok: true, rel_path: rel, converted_svg: false, preview_xml: None, error: None }
        }
        _ => ResourceImportResult {
            ok: false,
            rel_path: String::new(),
            converted_svg: false,
            preview_xml: None,
            error: Some("Only PNG, JPG, WebP, and simple SVG files are supported.".into()),
        },
    }
}

pub fn res_find_unused(project_path: &str) -> Vec<UnusedResource> {
    let root = Path::new(project_path);
    let res_dir = root.join("app/src/main/res");
    if !res_dir.is_dir() {
        return Vec::new();
    }

    let mut all_source = String::new();
    let mut stack = vec![root.join("app/src/main")];
    while let Some(dir) = stack.pop() {
        let Ok(rd) = fs::read_dir(&dir) else { continue };
        for entry in rd.flatten() {
            let p = entry.path();
            if p.is_dir() {
                stack.push(p);
                continue;
            }
            let ext = p.extension().and_then(|s| s.to_str()).unwrap_or("").to_ascii_lowercase();
            if matches!(ext.as_str(), "kt" | "java" | "xml" | "cpp" | "h") {
                if let Ok(txt) = fs::read_to_string(&p) {
                    all_source.push_str(&txt);
                    all_source.push('\n');
                }
            }
        }
    }

    let mut unused = Vec::new();
    let Ok(rd) = fs::read_dir(&res_dir) else { return unused };
    for dir_entry in rd.flatten() {
        let dp = dir_entry.path();
        if !dp.is_dir() { continue; }
        let dir_name = dir_entry.file_name().to_string_lossy().to_string();
        let res_type = dir_name.split('-').next().unwrap_or("").to_string();
        if matches!(res_type.as_str(), "drawable" | "layout" | "mipmap" | "menu" | "xml") {
            let Ok(files) = fs::read_dir(&dp) else { continue };
            for f in files.flatten() {
                let fp = f.path();
                if !fp.is_file() { continue; }
                let stem = fp.file_stem().and_then(|s| s.to_str()).unwrap_or("").to_string();
                let base_name = stem.split('.').next().unwrap_or(&stem);
                if base_name.starts_with("ic_launcher") { continue; }
                let r_ref = format!("R.{}.{}", res_type, base_name);
                let xml_ref = format!("@{}/{}", res_type, base_name);
                let binding_ref = if res_type == "layout" {
                    format!("{}Binding", snake_to_pascal(base_name))
                } else {
                    String::new()
                };
                // Count occurrences in all_source (value files don't self-reference filenames)
                let used = all_source.contains(&r_ref)
                    || all_source.contains(&xml_ref)
                    || (!binding_ref.is_empty() && all_source.contains(&binding_ref));
                if !used {
                    if let Ok(rel) = fp.strip_prefix(root) {
                        unused.push(UnusedResource {
                            res_type: res_type.clone(),
                            name: base_name.into(),
                            rel_path: rel.to_string_lossy().replace('\\', "/"),
                            is_value_entry: false,
                            line: 0,
                        });
                    }
                }
            }
        } else if res_type == "values" {
            for fname in ["strings.xml", "colors.xml", "dimens.xml"] {
                let vp = dp.join(fname);
                if !vp.is_file() { continue; }
                let Ok(txt) = fs::read_to_string(&vp) else { continue };
                let rel = vp.strip_prefix(root).map(|r| r.to_string_lossy().replace('\\', "/")).unwrap_or_default();
                for (idx, line) in txt.lines().enumerate() {
                    let t = line.trim();
                    let vtype = if t.starts_with("<string ") {
                        "string"
                    } else if t.starts_with("<color ") {
                        "color"
                    } else if t.starts_with("<dimen ") {
                        "dimen"
                    } else {
                        continue;
                    };
                    if let Some(attrs) = extract_tag_attrs(t, vtype) {
                        if let Some(name) = attrs.get("name") {
                            if name == "app_name" { continue; }
                            let r_ref = format!("R.{}.{}", vtype, name);
                            let xml_ref = format!("@{}/{}", vtype, name);
                            if !all_source.contains(&r_ref) && !all_source.contains(&xml_ref) {
                                unused.push(UnusedResource {
                                    res_type: vtype.into(),
                                    name: name.clone(),
                                    rel_path: rel.clone(),
                                    is_value_entry: true,
                                    line: idx + 1,
                                });
                            }
                        }
                    }
                }
            }
        }
    }
    unused.sort_by(|a, b| a.res_type.cmp(&b.res_type).then(a.name.cmp(&b.name)));
    unused
}

fn snake_to_pascal(s: &str) -> String {
    s.split('_')
        .filter(|p| !p.is_empty())
        .map(|p| {
            let mut cs = p.chars();
            match cs.next() {
                None => String::new(),
                Some(f) => f.to_ascii_uppercase().to_string() + cs.as_str(),
            }
        })
        .collect()
}

pub fn res_delete_unused(project_path: &str, items: &[UnusedResource]) -> Result<usize, String> {
    let root = Path::new(project_path);
    let mut deleted = 0usize;
    let mut value_deletes: BTreeMap<String, HashSet<String>> = BTreeMap::new();

    for it in items {
        if it.is_value_entry {
            value_deletes.entry(it.rel_path.clone()).or_default().insert(it.name.clone());
        } else {
            let full = root.join(&it.rel_path);
            if full.is_file() {
                let _ = record_history_snapshot(project_path, &it.rel_path, "before_delete");
                if fs::remove_file(&full).is_ok() {
                    deleted += 1;
                }
            }
        }
    }

    for (rel, names) in value_deletes {
        let full = root.join(&rel);
        if !full.is_file() { continue; }
        let _ = record_history_snapshot(project_path, &rel, "before_delete");
        let txt = fs::read_to_string(&full).map_err(|e| e.to_string())?;
        let kept: Vec<&str> = txt
            .lines()
            .filter(|line| {
                let hit = names.iter().any(|n| line.contains(&format!("name=\"{}\"", n)));
                if hit { deleted += 1; }
                !hit
            })
            .collect();
        fs::write(&full, format!("{}\n", kept.join("\n"))).map_err(|e| e.to_string())?;
    }
    Ok(deleted)
}

// ---------------------------------------------------------------------------
// Dependencies Reader & Maven Stable Version Checker / Updater
// ---------------------------------------------------------------------------

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ProjectDependency {
    pub id: String,
    pub file_rel: String,
    pub line: usize,
    pub group: String,
    pub artifact: String,
    pub version: String,
    pub latest_stable: Option<String>,
    pub update_available: bool,
    pub source: String, // "google" | "central" | "local"
    pub error: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct DependencyUpdateReq {
    pub file_rel: String,
    pub group: String,
    pub artifact: String,
    pub old_version: String,
    pub new_version: String,
}

pub fn deps_list(project_path: &str) -> Vec<ProjectDependency> {
    let root = Path::new(project_path);
    let mut out = Vec::new();
    let mut seen = HashSet::new();

    for rel in ["app/build.gradle.kts", "app/build.gradle", "build.gradle.kts", "build.gradle"] {
        let full = root.join(rel);
        if !full.is_file() { continue; }
        let Ok(txt) = fs::read_to_string(&full) else { continue };
        for (idx, line) in txt.lines().enumerate() {
            if let Some((group, artifact, ver)) = parse_gradle_coord(line) {
                let key = format!("{}:{}:{}", group, artifact, rel);
                if seen.insert(key.clone()) {
                    out.push(ProjectDependency {
                        id: key,
                        file_rel: rel.into(),
                        line: idx + 1,
                        group,
                        artifact,
                        version: ver,
                        latest_stable: None,
                        update_available: false,
                        source: "local".into(),
                        error: None,
                    });
                }
            }
        }
    }

    // Also parse Gradle version catalog gradle/libs.versions.toml
    let toml_path = root.join("gradle/libs.versions.toml");
    if toml_path.is_file() {
        if let Ok(txt) = fs::read_to_string(&toml_path) {
            let mut versions: BTreeMap<String, String> = BTreeMap::new();
            let mut section = String::new();
            for (idx, raw) in txt.lines().enumerate() {
                let t = raw.trim();
                if t.starts_with('[') && t.ends_with(']') {
                    section = t.trim_matches(&['[', ']'][..]).to_string();
                    continue;
                }
                if section == "versions" {
                    if let Some((k, v)) = t.split_once('=') {
                        versions.insert(k.trim().into(), v.trim().trim_matches('"').into());
                    }
                } else if section == "libraries" && t.contains("module") {
                    if let (Some(mod_val), Some(vref)) = (extract_toml_field(t, "module"), extract_toml_field(t, "version.ref")) {
                        if let (Some((g, a)), Some(ver)) = (mod_val.split_once(':'), versions.get(&vref)) {
                            let id = format!("{}:{}:libs.versions.toml", g, a);
                            if seen.insert(id.clone()) {
                                out.push(ProjectDependency {
                                    id,
                                    file_rel: "gradle/libs.versions.toml".into(),
                                    line: idx + 1,
                                    group: g.into(),
                                    artifact: a.into(),
                                    version: ver.clone(),
                                    latest_stable: None,
                                    update_available: false,
                                    source: "local".into(),
                                    error: None,
                                });
                            }
                        }
                    }
                }
            }
        }
    }

    out
}

fn parse_gradle_coord(line: &str) -> Option<(String, String, String)> {
    let t = line.trim();
    if t.starts_with("//") { return None; }
    // Matches "group:artifact:version" or 'group:artifact:version'
    let quote = if t.contains('"') { '"' } else if t.contains('\'') { '\'' } else { return None };
    let mut parts = t.split(quote);
    while let Some(_) = parts.next() {
        let Some(candidate) = parts.next() else { break };
        let segs: Vec<&str> = candidate.split(':').collect();
        if segs.len() == 3 && segs.iter().all(|s| !s.is_empty() && !s.contains('$') && !s.contains(' ')) {
            if segs[2].chars().next().map(|c| c.is_ascii_digit()).unwrap_or(false) {
                return Some((segs[0].into(), segs[1].into(), segs[2].into()));
            }
        }
    }
    None
}

fn extract_toml_field(line: &str, key: &str) -> Option<String> {
    let pos = line.find(key)?;
    let rest = line[pos + key.len()..].trim_start().strip_prefix('=')?.trim_start();
    let val = rest.strip_prefix('"')?.split('"').next()?;
    Some(val.to_string())
}

pub fn deps_check_updates(project_path: &str) -> Vec<ProjectDependency> {
    let mut deps = deps_list(project_path);
    let agent = ureq::AgentBuilder::new().timeout(Duration::from_secs(6)).build();
    for dep in &mut deps {
        let path_seg = format!("{}/{}", dep.group.replace('.', "/"), dep.artifact);
        let urls = [
            ("google", format!("https://dl.google.com/dl/android/maven2/{}/maven-metadata.xml", path_seg)),
            ("central", format!("https://maven-central.storage-download.googleapis.com/maven2/{}/maven-metadata.xml", path_seg)),
        ];
        let mut last_err: Option<String> = None;
        let mut resolved = false;
        for (src, url) in urls {
            match agent.get(&url).call() {
                Ok(resp) => {
                    if let Ok(body) = resp.into_string() {
                        if let Some(latest) = pick_latest_stable_version(&body) {
                            dep.update_available = compare_versions(&latest, &dep.version) > 0;
                            dep.latest_stable = Some(latest);
                            dep.source = src.into();
                            resolved = true;
                            break;
                        }
                    }
                }
                Err(e) => last_err = Some(e.to_string()),
            }
        }
        if !resolved && last_err.is_some() {
            dep.error = last_err;
        }
    }
    deps
}

pub fn pick_latest_stable_version(metadata_xml: &str) -> Option<String> {
    let mut best: Option<String> = None;
    let mut rest = metadata_xml;
    while let Some(pos) = rest.find("<version>") {
        let after = &rest[pos + 9..];
        let Some(end) = after.find("</version>") else { break };
        let ver = after[..end].trim();
        rest = &after[end + 10..];
        if !is_stable_version(ver) {
            continue;
        }
        if best.as_ref().map(|b| compare_versions(ver, b) > 0).unwrap_or(true) {
            best = Some(ver.to_string());
        }
    }
    best
}

fn is_stable_version(v: &str) -> bool {
    let low = v.to_ascii_lowercase();
    if ["alpha", "beta", "rc", "snapshot", "dev", "eap", "cr", "-m"].iter().any(|bad| low.contains(bad)) {
        return false;
    }
    v.chars().next().map(|c| c.is_ascii_digit()).unwrap_or(false)
}

pub fn compare_versions(a: &str, b: &str) -> i32 {
    let pa: Vec<u64> = a.split(['.', '-', '_']).filter_map(|p| p.parse().ok()).collect();
    let pb: Vec<u64> = b.split(['.', '-', '_']).filter_map(|p| p.parse().ok()).collect();
    let len = pa.len().max(pb.len());
    for i in 0..len {
        let va = pa.get(i).copied().unwrap_or(0);
        let vb = pb.get(i).copied().unwrap_or(0);
        if va != vb {
            return if va > vb { 1 } else { -1 };
        }
    }
    0
}

pub fn deps_apply_updates(project_path: &str, updates: &[DependencyUpdateReq]) -> Result<usize, String> {
    let root = Path::new(project_path);
    let mut applied = 0usize;
    let mut by_file: BTreeMap<String, Vec<&DependencyUpdateReq>> = BTreeMap::new();
    for u in updates {
        by_file.entry(u.file_rel.clone()).or_default().push(u);
    }
    for (rel, list) in by_file {
        let full = root.join(&rel);
        if !full.is_file() { continue; }
        let _ = record_history_snapshot(project_path, &rel, "before_update");
        let mut content = fs::read_to_string(&full).map_err(|e| e.to_string())?;
        let mut changed = false;
        for u in list {
            let old_coord = format!("{}:{}:{}", u.group, u.artifact, u.old_version);
            let new_coord = format!("{}:{}:{}", u.group, u.artifact, u.new_version);
            if content.contains(&old_coord) {
                content = content.replace(&old_coord, &new_coord);
                applied += 1;
                changed = true;
            } else if rel.ends_with("libs.versions.toml") {
                let needle = format!("\"{}\"", u.old_version);
                let repl = format!("\"{}\"", u.new_version);
                if content.contains(&needle) {
                    content = content.replacen(&needle, &repl, 1);
                    applied += 1;
                    changed = true;
                }
            }
        }
        if changed {
            fs::write(&full, content).map_err(|e| e.to_string())?;
        }
    }
    Ok(applied)
}

// ---------------------------------------------------------------------------
// New Module Wizard ("Add module" with optional "Add to app")
// ---------------------------------------------------------------------------

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct NewModuleRequest {
    pub project_path: String,
    pub module_name: String,
    pub package_name: String,
    pub kind: String,       // "android_lib" | "kotlin_lib" | "java_lib"
    pub language: String,   // "kotlin" | "java"
    pub build_script: String, // "kts" | "groovy"
    pub min_sdk: u32,
    pub target_sdk: u32,
    pub add_to_app: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct NewModuleResult {
    pub ok: bool,
    pub module_dir: String,
    pub files_created: usize,
    pub added_to_app: bool,
    pub error: Option<String>,
}

pub fn validate_module_name(name: &str) -> Result<String, String> {
    let t = name.trim().trim_start_matches(':');
    if t.is_empty() || t.len() > 40 {
        return Err("Module name must be 1–40 characters.".into());
    }
    if t.eq_ignore_ascii_case("app") {
        return Err("Module name 'app' is already reserved.".into());
    }
    let first = t.chars().next().unwrap();
    if !first.is_ascii_alphabetic() {
        return Err("Module name must start with a letter.".into());
    }
    if !t.chars().all(|c| c.is_ascii_alphanumeric() || matches!(c, '_' | '-')) {
        return Err("Module name may only use letters, digits, -, and _.".into());
    }
    Ok(t.to_string())
}

pub fn create_module(req: &NewModuleRequest) -> NewModuleResult {
    let err = |m: String| NewModuleResult { ok: false, module_dir: String::new(), files_created: 0, added_to_app: false, error: Some(m) };
    let name = match validate_module_name(&req.module_name) {
        Ok(n) => n,
        Err(e) => return err(e),
    };
    let pkg = req.package_name.trim();
    if pkg.is_empty() || !pkg.contains('.') || !pkg.chars().all(|c| c.is_ascii_alphanumeric() || c == '.' || c == '_') {
        return err("Enter a valid package name (e.g. com.example.core).".into());
    }
    let root = Path::new(&req.project_path);
    let mod_dir = root.join(&name);
    if mod_dir.exists() {
        return err(format!("Folder '{}' already exists.", name));
    }

    let is_kts = req.build_script == "kts";
    let is_kt = req.language == "kotlin" && req.kind != "java_lib";
    let pkg_dir = pkg.replace('.', "/");
    let class_name = snake_to_pascal(&name.replace('-', "_")) + "Helper";
    let mut created = 0usize;

    let build_file_name = if is_kts { "build.gradle.kts" } else { "build.gradle" };
    let build_content = match req.kind.as_str() {
        "android_lib" => {
            if is_kts {
                format!(
                    "plugins {{\n    id(\"com.android.library\")\n{}}}\nandroid {{\n    namespace = \"{}\"\n    compileSdk = {}\n    defaultConfig {{ minSdk = {} }}\n    compileOptions {{\n        sourceCompatibility = JavaVersion.VERSION_17\n        targetCompatibility = JavaVersion.VERSION_17\n    }}\n{}}}\n",
                    if is_kt { "    id(\"org.jetbrains.kotlin.android\")\n" } else { "" },
                    pkg,
                    req.target_sdk.clamp(28, 36),
                    req.min_sdk.clamp(24, req.target_sdk.clamp(28, 36)),
                    if is_kt { "    kotlinOptions { jvmTarget = \"17\" }\n" } else { "" },
                )
            } else {
                format!(
                    "plugins {{\n    id 'com.android.library'\n{}}}\nandroid {{\n    namespace '{}'\n    compileSdk {}\n    defaultConfig {{ minSdk {} }}\n    compileOptions {{\n        sourceCompatibility JavaVersion.VERSION_17\n        targetCompatibility JavaVersion.VERSION_17\n    }}\n{}}}\n",
                    if is_kt { "    id 'org.jetbrains.kotlin.android'\n" } else { "" },
                    pkg,
                    req.target_sdk.clamp(28, 36),
                    req.min_sdk.clamp(24, req.target_sdk.clamp(28, 36)),
                    if is_kt { "    kotlinOptions { jvmTarget = '17' }\n" } else { "" },
                )
            }
        }
        "kotlin_lib" => {
            if is_kts {
                "plugins {\n    id(\"org.jetbrains.kotlin.jvm\")\n}\nkotlin {\n    jvmToolchain(17)\n}\n".to_string()
            } else {
                "plugins {\n    id 'org.jetbrains.kotlin.jvm'\n}\nkotlin {\n    jvmToolchain(17)\n}\n".to_string()
            }
        }
        _ => {
            if is_kts {
                "plugins {\n    `java-library`\n}\njava {\n    sourceCompatibility = JavaVersion.VERSION_17\n    targetCompatibility = JavaVersion.VERSION_17\n}\n".to_string()
            } else {
                "plugins {\n    id 'java-library'\n}\njava {\n    sourceCompatibility = JavaVersion.VERSION_17\n    targetCompatibility = JavaVersion.VERSION_17\n}\n".to_string()
            }
        }
    };

    if let Err(e) = fs::create_dir_all(mod_dir.join("src/main/java").join(&pkg_dir)) {
        return err(e.to_string());
    }
    if fs::write(mod_dir.join(build_file_name), build_content).is_err() {
        return err("Failed to write module build script.".into());
    }
    created += 1;

    if req.kind == "android_lib" {
        let _ = fs::write(mod_dir.join("src/main/AndroidManifest.xml"), "<manifest />\n");
        created += 1;
    }

    let src_file = if is_kt { format!("{}.kt", class_name) } else { format!("{}.java", class_name) };
    let src_body = if is_kt {
        format!("package {}\n\nobject {} {{\n    fun greeting(): String = \"Hello from :{}\"\n}}\n", pkg, class_name, name)
    } else {
        format!("package {};\n\npublic final class {} {{\n    private {}() {{}}\n    public static String greeting() {{ return \"Hello from :{}\"; }}\n}}\n", pkg, class_name, class_name, name)
    };
    let _ = fs::write(mod_dir.join("src/main/java").join(&pkg_dir).join(src_file), src_body);
    created += 1;

    // Update settings.gradle(.kts)
    let settings_rel = if root.join("settings.gradle.kts").is_file() {
        "settings.gradle.kts"
    } else {
        "settings.gradle"
    };
    let settings_path = root.join(settings_rel);
    if settings_path.is_file() {
        let _ = record_history_snapshot(&req.project_path, settings_rel, "before_update");
        if let Ok(mut st) = fs::read_to_string(&settings_path) {
            let inc_line = if settings_rel.ends_with(".kts") {
                format!("include(\":{}\")", name)
            } else {
                format!("include ':{}'", name)
            };
            if !st.contains(&inc_line) {
                if !st.ends_with('\n') { st.push('\n'); }
                st.push_str(&inc_line);
                st.push('\n');
                let _ = fs::write(&settings_path, st);
            }
        }
    }

    // Optionally add implementation(project(":<name>")) to :app
    let mut added_to_app = false;
    if req.add_to_app {
        let app_rel = if root.join("app/build.gradle.kts").is_file() {
            "app/build.gradle.kts"
        } else {
            "app/build.gradle"
        };
        let app_path = root.join(app_rel);
        if app_path.is_file() {
            let _ = record_history_snapshot(&req.project_path, app_rel, "before_update");
            if let Ok(app_txt) = fs::read_to_string(&app_path) {
                let dep_line = if app_rel.ends_with(".kts") {
                    format!("    implementation(project(\":{}\"))", name)
                } else {
                    format!("    implementation project(':{}')", name)
                };
                if !app_txt.contains(&dep_line) {
                    let updated = if let Some(pos) = app_txt.find("dependencies {") {
                        let brace = pos + "dependencies {".len();
                        format!("{}\n{}{}", &app_txt[..brace], dep_line, &app_txt[brace..])
                    } else {
                        format!("{}\ndependencies {{\n{}\n}}\n", app_txt, dep_line)
                    };
                    if fs::write(&app_path, updated).is_ok() {
                        added_to_app = true;
                    }
                }
            }
        }
    }

    NewModuleResult {
        ok: true,
        module_dir: mod_dir.display().to_string(),
        files_created: created,
        added_to_app,
        error: None,
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn converts_svg_to_vector_drawable() {
        let svg = r##"<svg viewBox="0 0 24 24" width="24" height="24">
            <path d="M2,12 L22,12" stroke="#2563eb" stroke-width="2" fill="none"/>
            <circle cx="12" cy="12" r="4" fill="#10b981"/>
        </svg>"##;
        let vec_xml = svg_to_vector_drawable(svg).unwrap();
        assert!(vec_xml.contains("<vector"));
        assert!(vec_xml.contains("android:strokeColor=\"#2563EB\""));
        assert!(vec_xml.contains("android:fillColor=\"#10B981\""));
    }

    #[test]
    fn picks_latest_stable_maven_version() {
        let meta = r#"<metadata><versioning><versions>
            <version>1.12.0</version>
            <version>1.13.1</version>
            <version>1.15.0-alpha02</version>
            <version>1.14.0-rc01</version>
            <version>1.13.10</version>
        </versions></versioning></metadata>"#;
        assert_eq!(pick_latest_stable_version(meta).as_deref(), Some("1.13.10"));
    }

    #[test]
    fn creates_module_and_finds_unused_resources() {
        let base = std::env::temp_dir().join(format!("sora_p7_tools_{}", std::process::id()));
        let _ = fs::remove_dir_all(&base);
        fs::create_dir_all(base.join("app/src/main/res/values")).unwrap();
        fs::create_dir_all(base.join("app/src/main/res/drawable")).unwrap();
        fs::write(base.join("settings.gradle.kts"), "include(\":app\")\n").unwrap();
        fs::write(base.join("app/build.gradle.kts"), "dependencies {\n    implementation(\"androidx.core:core-ktx:1.13.1\")\n}\n").unwrap();
        fs::write(base.join("app/src/main/res/values/strings.xml"), "<resources>\n    <string name=\"app_name\">Demo</string>\n    <string name=\"used_str\">Hi</string>\n    <string name=\"orphan_str\">Unused</string>\n</resources>\n").unwrap();
        fs::write(base.join("app/src/main/res/drawable/unused_icon.xml"), "<vector />").unwrap();
        fs::write(base.join("app/src/main/Main.kt"), "val x = R.string.used_str").unwrap();

        let p = base.display().to_string();
        let deps = deps_list(&p);
        assert_eq!(deps.len(), 1);
        assert_eq!(deps[0].artifact, "core-ktx");

        let unused = res_find_unused(&p);
        assert!(unused.iter().any(|u| u.name == "orphan_str" && u.is_value_entry));
        assert!(unused.iter().any(|u| u.name == "unused_icon" && !u.is_value_entry));
        assert!(!unused.iter().any(|u| u.name == "used_str" || u.name == "app_name"));

        let del = res_delete_unused(&p, &unused).unwrap();
        assert_eq!(del, 2);

        let mod_res = create_module(&NewModuleRequest {
            project_path: p.clone(),
            module_name: "core-ui".into(),
            package_name: "com.example.coreui".into(),
            kind: "android_lib".into(),
            language: "kotlin".into(),
            build_script: "kts".into(),
            min_sdk: 24,
            target_sdk: 36,
            add_to_app: true,
        });
        assert!(mod_res.ok && mod_res.added_to_app);
        assert!(fs::read_to_string(base.join("settings.gradle.kts")).unwrap().contains(":core-ui"));
        assert!(fs::read_to_string(base.join("app/build.gradle.kts")).unwrap().contains("implementation(project(\":core-ui\"))"));

        let _ = fs::remove_dir_all(&base);
    }
}
