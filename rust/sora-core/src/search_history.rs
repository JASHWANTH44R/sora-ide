use crate::fs_ops::{sha256_bytes, MAX_TEXT_FILE_BYTES};
use crate::git::ensure_git_exclude_soraide;
use crate::projects::now_ms;
use serde::{Deserialize, Serialize};
use std::collections::HashSet;
use std::fs;
use std::path::{Path, PathBuf};

// ---------------------------------------------------------------------------
// Local History (snapshots stored in <project>/.soraide/history/)
// ---------------------------------------------------------------------------

const HISTORY_INDEX_FILE: &str = "index.jsonl";
const MAX_HISTORY_ENTRIES: usize = 300;

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct HistoryEntry {
    pub id: String,
    pub rel_path: String,
    pub snap_file: String,
    pub sha256: String,
    pub size_bytes: u64,
    pub timestamp_ms: u64,
    pub reason: String, // "save" | "git_discard" | "before_replace" | "before_restore" | "before_update" | "before_delete"
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct HistoryRestoreResult {
    pub ok: bool,
    pub rel_path: String,
    pub content: String,
    pub sha256: String,
    pub backup_id: Option<String>,
}

fn history_dir(project_path: &Path) -> PathBuf {
    project_path.join(".soraide").join("history")
}

/// Walks upward from a file path to locate the owning sora.ide/Gradle project root.
pub fn find_project_root(file_path: &Path) -> Option<PathBuf> {
    let mut cur = file_path.parent();
    for _ in 0..16 {
        let dir = cur?;
        if dir.join(".soraide").is_dir()
            || dir.join("settings.gradle.kts").is_file()
            || dir.join("settings.gradle").is_file()
        {
            return Some(dir.to_path_buf());
        }
        cur = dir.parent();
    }
    None
}

pub fn record_history_bytes(
    project_path: &Path,
    rel_path: &str,
    bytes: &[u8],
    reason: &str,
) -> Result<Option<HistoryEntry>, String> {
    if bytes.len() as u64 > MAX_TEXT_FILE_BYTES {
        return Ok(None);
    }
    let hash = sha256_bytes(bytes);
    let norm_rel = rel_path.replace('\\', "/");

    let mut existing = read_index(project_path);
    if let Some(last) = existing.iter().rev().find(|e| e.rel_path == norm_rel) {
        if last.sha256 == hash && reason == "save" {
            return Ok(None);
        }
    }

    let hdir = history_dir(project_path);
    fs::create_dir_all(&hdir).map_err(|e| e.to_string())?;
    ensure_git_exclude_soraide(project_path);

    let ts = now_ms();
    let id = format!("{}_{}", ts, &hash[..hash.len().min(8)]);
    let safe_name = norm_rel.replace(['/', '\\', ':', ' '], "__");
    let snap_file = format!("{}_{}", id, safe_name);
    fs::write(hdir.join(&snap_file), bytes).map_err(|e| e.to_string())?;

    let entry = HistoryEntry {
        id,
        rel_path: norm_rel,
        snap_file,
        sha256: hash,
        size_bytes: bytes.len() as u64,
        timestamp_ms: ts,
        reason: reason.to_string(),
    };
    existing.push(entry.clone());

    // Prune oldest beyond MAX_HISTORY_ENTRIES
    if existing.len() > MAX_HISTORY_ENTRIES {
        let drop_count = existing.len() - MAX_HISTORY_ENTRIES;
        for old in existing.drain(0..drop_count) {
            let _ = fs::remove_file(hdir.join(&old.snap_file));
        }
    }
    write_index(project_path, &existing)?;
    Ok(Some(entry))
}

pub fn record_history_snapshot(
    project_path: &str,
    rel_path: &str,
    reason: &str,
) -> Result<Option<HistoryEntry>, String> {
    let root = Path::new(project_path);
    let target = root.join(rel_path);
    if !target.is_file() {
        return Ok(None);
    }
    let meta = fs::metadata(&target).map_err(|e| e.to_string())?;
    if meta.len() > MAX_TEXT_FILE_BYTES {
        return Ok(None);
    }
    let bytes = fs::read(&target).map_err(|e| e.to_string())?;
    record_history_bytes(root, rel_path, &bytes, reason)
}

/// Automatically snapshots an existing file before `fs_ops::write_text_file` overwrites it.
pub fn auto_snapshot_before_save(file_path: &Path) {
    if !file_path.is_file() {
        return;
    }
    if let Some(root) = find_project_root(file_path) {
        if let Ok(rel) = file_path.strip_prefix(&root) {
            let rel_str = rel.to_string_lossy().replace('\\', "/");
            if rel_str.starts_with(".soraide/") || rel_str.starts_with(".git/") {
                return;
            }
            let _ = record_history_snapshot(&root.display().to_string(), &rel_str, "save");
        }
    }
}

fn read_index(root: &Path) -> Vec<HistoryEntry> {
    let idx = history_dir(root).join(HISTORY_INDEX_FILE);
    let Ok(raw) = fs::read_to_string(idx) else { return Vec::new() };
    raw.lines()
        .filter(|l| !l.trim().is_empty())
        .filter_map(|l| serde_json::from_str::<HistoryEntry>(l).ok())
        .collect()
}

fn write_index(root: &Path, entries: &[HistoryEntry]) -> Result<(), String> {
    let hdir = history_dir(root);
    fs::create_dir_all(&hdir).map_err(|e| e.to_string())?;
    let mut out = String::new();
    for e in entries {
        out.push_str(&serde_json::to_string(e).map_err(|err| err.to_string())?);
        out.push('\n');
    }
    fs::write(hdir.join(HISTORY_INDEX_FILE), out).map_err(|e| e.to_string())
}

pub fn history_list(project_path: &str, rel_path_filter: Option<&str>) -> Vec<HistoryEntry> {
    let root = Path::new(project_path);
    let filter = rel_path_filter
        .map(|s| s.trim().replace('\\', "/"))
        .filter(|s| !s.is_empty());
    let mut list = read_index(root);
    if let Some(f) = filter {
        list.retain(|e| e.rel_path == f);
    }
    list.reverse();
    list
}

pub fn history_diff(project_path: &str, snapshot_id: &str) -> Result<String, String> {
    let root = Path::new(project_path);
    let entry = read_index(root)
        .into_iter()
        .find(|e| e.id == snapshot_id)
        .ok_or_else(|| "Snapshot not found.".to_string())?;
    let snap_bytes = fs::read(history_dir(root).join(&entry.snap_file))
        .map_err(|e| format!("Cannot read snapshot: {}", e))?;
    let old_text = String::from_utf8_lossy(&snap_bytes);
    let cur_path = root.join(&entry.rel_path);
    let new_text = if cur_path.is_file() {
        fs::read_to_string(&cur_path).unwrap_or_default()
    } else {
        String::new()
    };
    Ok(unified_line_diff(
        &format!("history/{}", entry.rel_path),
        &format!("current/{}", entry.rel_path),
        &old_text,
        &new_text,
    ))
}

pub fn history_restore(project_path: &str, snapshot_id: &str) -> Result<HistoryRestoreResult, String> {
    let root = Path::new(project_path);
    let entry = read_index(root)
        .into_iter()
        .find(|e| e.id == snapshot_id)
        .ok_or_else(|| "Snapshot not found.".to_string())?;
    let snap_bytes = fs::read(history_dir(root).join(&entry.snap_file))
        .map_err(|e| format!("Cannot read snapshot: {}", e))?;
    let cur_path = root.join(&entry.rel_path);
    let backup = record_history_snapshot(project_path, &entry.rel_path, "before_restore")?;
    if let Some(parent) = cur_path.parent() {
        fs::create_dir_all(parent).map_err(|e| e.to_string())?;
    }
    fs::write(&cur_path, &snap_bytes).map_err(|e| e.to_string())?;
    let content = String::from_utf8_lossy(&snap_bytes).into_owned();
    let hash = sha256_bytes(&snap_bytes);
    Ok(HistoryRestoreResult {
        ok: true,
        rel_path: entry.rel_path,
        content,
        sha256: hash,
        backup_id: backup.map(|b| b.id),
    })
}

/// Compact LCS-based unified diff suitable for mobile diff modals.
pub fn unified_line_diff(old_label: &str, new_label: &str, old_text: &str, new_text: &str) -> String {
    let a: Vec<&str> = old_text.lines().collect();
    let b: Vec<&str> = new_text.lines().collect();
    if a == b {
        return String::new();
    }
    let mut out = format!("--- {}\n+++ {}\n", old_label, new_label);
    // Bound DP table for large files by emitting a simple prefix/suffix trimmed block
    let mut prefix = 0;
    while prefix < a.len() && prefix < b.len() && a[prefix] == b[prefix] {
        prefix += 1;
    }
    let mut suffix = 0;
    while suffix < (a.len() - prefix)
        && suffix < (b.len() - prefix)
        && a[a.len() - 1 - suffix] == b[b.len() - 1 - suffix]
    {
        suffix += 1;
    }
    let a_mid = &a[prefix..a.len() - suffix];
    let b_mid = &b[prefix..b.len() - suffix];
    let ctx_start = prefix.saturating_sub(2);
    let ctx_end_a = (a.len() - suffix + 2).min(a.len());
    out.push_str(&format!(
        "@@ -{},{} +{},{} @@\n",
        ctx_start + 1,
        ctx_end_a - ctx_start,
        ctx_start + 1,
        (b.len() - suffix + 2).min(b.len()) - ctx_start
    ));
    for line in &a[ctx_start..prefix] {
        out.push(' ');
        out.push_str(line);
        out.push('\n');
    }
    if a_mid.len() * b_mid.len() <= 200_000 {
        let m = a_mid.len();
        let n = b_mid.len();
        let mut dp = vec![vec![0u32; n + 1]; m + 1];
        for i in (0..m).rev() {
            for j in (0..n).rev() {
                dp[i][j] = if a_mid[i] == b_mid[j] {
                    dp[i + 1][j + 1] + 1
                } else {
                    dp[i + 1][j].max(dp[i][j + 1])
                };
            }
        }
        let (mut i, mut j) = (0, 0);
        while i < m && j < n {
            if a_mid[i] == b_mid[j] {
                out.push(' ');
                out.push_str(a_mid[i]);
                out.push('\n');
                i += 1;
                j += 1;
            } else if dp[i + 1][j] >= dp[i][j + 1] {
                out.push('-');
                out.push_str(a_mid[i]);
                out.push('\n');
                i += 1;
            } else {
                out.push('+');
                out.push_str(b_mid[j]);
                out.push('\n');
                j += 1;
            }
        }
        while i < m {
            out.push('-');
            out.push_str(a_mid[i]);
            out.push('\n');
            i += 1;
        }
        while j < n {
            out.push('+');
            out.push_str(b_mid[j]);
            out.push('\n');
            j += 1;
        }
    } else {
        for line in a_mid.iter().take(200) {
            out.push('-');
            out.push_str(line);
            out.push('\n');
        }
        for line in b_mid.iter().take(200) {
            out.push('+');
            out.push_str(line);
            out.push('\n');
        }
    }
    let tail_start = a.len() - suffix;
    for line in &a[tail_start..(tail_start + 2).min(a.len())] {
        out.push(' ');
        out.push_str(line);
        out.push('\n');
    }
    out
}

// ---------------------------------------------------------------------------
// Project-wide Find & Replace (linear-time Pike VM regex + globs + preview)
// ---------------------------------------------------------------------------

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct SearchLinePreview {
    pub line: usize,
    pub before: String,
    pub after: String,
    pub match_count: usize,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct SearchFilePreview {
    pub rel_path: String,
    pub match_count: usize,
    pub lines: Vec<SearchLinePreview>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct SearchReplacePreview {
    pub ok: bool,
    pub total_matches: usize,
    pub files_matched: usize,
    pub truncated: bool,
    pub files: Vec<SearchFilePreview>,
    pub error: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct SearchReplaceApplyResult {
    pub ok: bool,
    pub files_modified: usize,
    pub replacements_made: usize,
    pub snapshots_saved: usize,
    pub errors: Vec<String>,
}

#[derive(Debug, Clone)]
enum Inst {
    Char(char),
    Any,
    Class { ranges: Vec<(char, char)>, singles: Vec<char>, negated: bool },
    AnchorStart,
    AnchorEnd,
    WordBoundary,
    Jump(usize),
    Split(usize, usize),
    Save(usize),
    Match,
}

struct Regex {
    prog: Vec<Inst>,
    ignore_case: bool,
    num_groups: usize,
}

impl Regex {
    fn compile(pattern: &str, ignore_case: bool) -> Result<Self, String> {
        let chars: Vec<char> = pattern.chars().collect();
        let mut p = Parser {
            s: &chars,
            pos: 0,
            prog: Vec::new(),
            ignore_case,
            next_slot: 2, // 0, 1 reserved for whole match
        };
        p.prog.push(Inst::Save(0));
        p.parse_alt()?;
        if p.pos != p.s.len() {
            return Err(format!("Unexpected character '{}' in regex.", p.s[p.pos]));
        }
        p.prog.push(Inst::Save(1));
        p.prog.push(Inst::Match);
        Ok(Self {
            prog: p.prog,
            ignore_case,
            num_groups: p.next_slot / 2,
        })
    }

    fn find_at(&self, hay: &[char], start_idx: usize) -> Option<Vec<Option<(usize, usize)>>> {
        let slots_len = self.num_groups * 2;
        let mut cur: Vec<(usize, Vec<Option<usize>>)> = Vec::new();
        let mut next: Vec<(usize, Vec<Option<usize>>)> = Vec::new();
        let mut best: Option<Vec<Option<usize>>> = None;

        for pos in start_idx..=hay.len() {
            if best.is_none() && pos == start_idx {
                self.add_thread(&mut cur, 0, hay, pos, vec![None; slots_len]);
            }
            let prev_c = if pos > 0 { Some(hay[pos - 1]) } else { None };
            let curr_c = hay.get(pos).copied();
            next.clear();
            for (pc, slots) in cur.drain(..) {
                match &self.prog[pc] {
                    Inst::Match => {
                        best = Some(slots);
                        break;
                    }
                    Inst::Char(expected) => {
                        if let Some(c) = curr_c {
                            if self.eq_char(c, *expected) {
                                self.add_thread(&mut next, pc + 1, hay, pos + 1, slots);
                            }
                        }
                    }
                    Inst::Any => {
                        if let Some(c) = curr_c {
                            if c != '\n' {
                                self.add_thread(&mut next, pc + 1, hay, pos + 1, slots);
                            }
                        }
                    }
                    Inst::Class { ranges, singles, negated } => {
                        if let Some(c) = curr_c {
                            if class_matches(c, ranges, singles, *negated, self.ignore_case) {
                                self.add_thread(&mut next, pc + 1, hay, pos + 1, slots);
                            }
                        }
                    }
                    Inst::AnchorStart | Inst::AnchorEnd | Inst::WordBoundary | Inst::Jump(_) | Inst::Split(_, _) | Inst::Save(_) => {
                        let _ = (prev_c, curr_c);
                    }
                }
            }
            if best.is_some() {
                break;
            }
            std::mem::swap(&mut cur, &mut next);
            if cur.is_empty() {
                break;
            }
        }
        best.map(|slots| {
            (0..self.num_groups)
                .map(|g| match (slots[g * 2], slots[g * 2 + 1]) {
                    (Some(a), Some(b)) if b >= a => Some((a, b)),
                    _ => None,
                })
                .collect()
        })
    }

    fn add_thread(
        &self,
        list: &mut Vec<(usize, Vec<Option<usize>>)>,
        pc: usize,
        hay: &[char],
        pos: usize,
        slots: Vec<Option<usize>>,
    ) {
        let mut stack = vec![(pc, slots)];
        let mut seen = HashSet::new();
        while let Some((ip, mut sl)) = stack.pop() {
            if ip >= self.prog.len() || !seen.insert(ip) {
                continue;
            }
            match &self.prog[ip] {
                Inst::Jump(t) => stack.push((*t, sl)),
                Inst::Split(a, b) => {
                    stack.push((*b, sl.clone()));
                    stack.push((*a, sl));
                }
                Inst::Save(idx) => {
                    if *idx < sl.len() {
                        sl[*idx] = Some(pos);
                    }
                    stack.push((ip + 1, sl));
                }
                Inst::AnchorStart => {
                    if pos == 0 || hay.get(pos.wrapping_sub(1)) == Some(&'\n') {
                        stack.push((ip + 1, sl));
                    }
                }
                Inst::AnchorEnd => {
                    if pos == hay.len() || hay.get(pos) == Some(&'\n') {
                        stack.push((ip + 1, sl));
                    }
                }
                Inst::WordBoundary => {
                    let left = pos > 0 && is_word(hay[pos - 1]);
                    let right = pos < hay.len() && is_word(hay[pos]);
                    if left != right {
                        stack.push((ip + 1, sl));
                    }
                }
                _ => {
                    if !list.iter().any(|(existing_pc, _)| *existing_pc == ip) {
                        list.push((ip, sl));
                    }
                }
            }
        }
    }

    fn eq_char(&self, a: char, b: char) -> bool {
        if self.ignore_case {
            a.to_ascii_lowercase() == b.to_ascii_lowercase()
        } else {
            a == b
        }
    }

    fn replace_all(&self, line: &str, replacement: &str) -> (String, usize) {
        let hay: Vec<char> = line.chars().collect();
        let mut out = String::with_capacity(line.len());
        let mut pos = 0;
        let mut count = 0;
        while pos <= hay.len() {
            let mut matched = None;
            for i in pos..=hay.len() {
                if let Some(caps) = self.find_at(&hay, i) {
                    matched = Some((i, caps));
                    break;
                }
            }
            let Some((m_pos, caps)) = matched else {
                for c in &hay[pos..] {
                    out.push(*c);
                }
                break;
            };
            let (m_start, m_end) = caps[0].unwrap_or((m_pos, m_pos));
            for c in &hay[pos..m_start] {
                out.push(*c);
            }
            expand_replacement(&mut out, replacement, &hay, &caps);
            count += 1;
            if m_end == m_start {
                if m_end < hay.len() {
                    out.push(hay[m_end]);
                    pos = m_end + 1;
                } else {
                    break;
                }
            } else {
                pos = m_end;
            }
        }
        (out, count)
    }
}

fn expand_replacement(out: &mut String, rep: &str, hay: &[char], caps: &[Option<(usize, usize)>]) {
    let chars: Vec<char> = rep.chars().collect();
    let mut i = 0;
    while i < chars.len() {
        if chars[i] == '$' && i + 1 < chars.len() && chars[i + 1].is_ascii_digit() {
            let idx = (chars[i + 1] as u8 - b'0') as usize;
            if let Some(Some((a, b))) = caps.get(idx) {
                for c in &hay[*a..*b] {
                    out.push(*c);
                }
            }
            i += 2;
        } else if chars[i] == '\\' && i + 1 < chars.len() {
            match chars[i + 1] {
                'n' => out.push('\n'),
                't' => out.push('\t'),
                'r' => out.push('\r'),
                other => out.push(other),
            }
            i += 2;
        } else {
            out.push(chars[i]);
            i += 1;
        }
    }
}

fn shift_inst(ins: &Inst, delta: usize) -> Inst {
    match ins {
        Inst::Jump(t) => Inst::Jump(t + delta),
        Inst::Split(a, b) => Inst::Split(a + delta, b + delta),
        other => other.clone(),
    }
}

fn is_word(c: char) -> bool {
    c.is_ascii_alphanumeric() || c == '_'
}

fn class_matches(
    c: char,
    ranges: &[(char, char)],
    singles: &[char],
    negated: bool,
    ignore_case: bool,
) -> bool {
    let ch = if ignore_case { c.to_ascii_lowercase() } else { c };
    let mut hit = singles.iter().any(|s| {
        if ignore_case {
            s.to_ascii_lowercase() == ch
        } else {
            *s == ch
        }
    });
    if !hit {
        hit = ranges.iter().any(|(lo, hi)| {
            let l = if ignore_case { lo.to_ascii_lowercase() } else { *lo };
            let h = if ignore_case { hi.to_ascii_lowercase() } else { *hi };
            ch >= l && ch <= h
        });
    }
    if negated { !hit } else { hit }
}

struct Parser<'a> {
    s: &'a [char],
    pos: usize,
    prog: Vec<Inst>,
    ignore_case: bool,
    next_slot: usize,
}

impl<'a> Parser<'a> {
    fn parse_alt(&mut self) -> Result<usize, String> {
        let branch_start = self.prog.len();
        self.parse_concat()?;
        while self.peek() == Some('|') {
            self.pos += 1;
            // Insert Split(branch_start, right_start) before branch_start
            let mut left: Vec<Inst> = self.prog.drain(branch_start..).collect();
            self.prog.push(Inst::Split(0, 0));
            for ins in &mut left {
                *ins = shift_inst(ins, 1);
            }
            self.prog.extend(left);
            let jmp_at = self.prog.len();
            self.prog.push(Inst::Jump(0));
            let right_start = self.prog.len();
            self.parse_concat()?;
            let end = self.prog.len();
            self.prog[branch_start] = Inst::Split(branch_start + 1, right_start);
            self.prog[jmp_at] = Inst::Jump(end);
        }
        Ok(branch_start)
    }

    fn parse_concat(&mut self) -> Result<(), String> {
        while let Some(c) = self.peek() {
            if c == '|' || c == ')' {
                break;
            }
            self.parse_quantified()?;
        }
        Ok(())
    }

    fn parse_quantified(&mut self) -> Result<(), String> {
        let atom_start = self.prog.len();
        self.parse_atom()?;
        let atom_end = self.prog.len();
        if atom_end == atom_start {
            return Ok(());
        }
        match self.peek() {
            Some('*') => {
                self.pos += 1;
                let mut atom: Vec<Inst> = self.prog.drain(atom_start..).collect();
                self.prog.push(Inst::Split(atom_start + 1, atom_start + atom.len() + 2));
                for ins in &mut atom {
                    *ins = shift_inst(ins, 1);
                }
                self.prog.extend(atom);
                self.prog.push(Inst::Jump(atom_start));
            }
            Some('+') => {
                self.pos += 1;
                self.prog.push(Inst::Split(atom_start, self.prog.len() + 1));
            }
            Some('?') => {
                self.pos += 1;
                let mut atom: Vec<Inst> = self.prog.drain(atom_start..).collect();
                self.prog.push(Inst::Split(atom_start + 1, atom_start + atom.len() + 1));
                for ins in &mut atom {
                    *ins = shift_inst(ins, 1);
                }
                self.prog.extend(atom);
            }
            Some('{') => {
                if let Some((min, max_opt)) = self.try_parse_brace() {
                    let atom: Vec<Inst> = self.prog.drain(atom_start..).collect();
                    for _ in 0..min {
                        let base = self.prog.len();
                        let delta = base - atom_start;
                        self.prog.extend(atom.iter().map(|ins| shift_inst(ins, delta)));
                    }
                    if let Some(max) = max_opt {
                        for _ in min..max {
                            let split_idx = self.prog.len();
                            self.prog.push(Inst::Split(split_idx + 1, split_idx + atom.len() + 1));
                            let delta = (split_idx + 1) - atom_start;
                            self.prog.extend(atom.iter().map(|ins| shift_inst(ins, delta)));
                        }
                    } else {
                        let loop_start = self.prog.len();
                        self.prog.push(Inst::Split(loop_start + 1, loop_start + atom.len() + 2));
                        let delta = (loop_start + 1) - atom_start;
                        self.prog.extend(atom.iter().map(|ins| shift_inst(ins, delta)));
                        self.prog.push(Inst::Jump(loop_start));
                    }
                }
            }
            _ => {}
        }
        Ok(())
    }

    fn try_parse_brace(&mut self) -> Option<(usize, Option<usize>)> {
        let save = self.pos;
        self.pos += 1; // '{'
        let min = self.read_number()?;
        let max = match self.peek()? {
            '}' => {
                self.pos += 1;
                Some(min)
            }
            ',' => {
                self.pos += 1;
                if self.peek() == Some('}') {
                    self.pos += 1;
                    None
                } else {
                    let m = self.read_number()?;
                    if self.peek() != Some('}') {
                        self.pos = save;
                        return None;
                    }
                    self.pos += 1;
                    Some(m.max(min))
                }
            }
            _ => {
                self.pos = save;
                return None;
            }
        };
        if min > 32 || max.unwrap_or(0) > 64 {
            self.pos = save;
            return None;
        }
        Some((min, max))
    }

    fn read_number(&mut self) -> Option<usize> {
        let start = self.pos;
        while let Some(c) = self.peek() {
            if c.is_ascii_digit() {
                self.pos += 1;
            } else {
                break;
            }
        }
        if self.pos == start {
            return None;
        }
        self.s[start..self.pos].iter().collect::<String>().parse().ok()
    }

    fn parse_atom(&mut self) -> Result<(), String> {
        let Some(c) = self.peek() else { return Ok(()) };
        match c {
            '.' => {
                self.pos += 1;
                self.prog.push(Inst::Any);
            }
            '^' => {
                self.pos += 1;
                self.prog.push(Inst::AnchorStart);
            }
            '$' => {
                self.pos += 1;
                self.prog.push(Inst::AnchorEnd);
            }
            '(' => {
                self.pos += 1;
                let group_open = self.next_slot;
                let group_close = self.next_slot + 1;
                let is_non_cap = self.peek() == Some('?') && self.s.get(self.pos + 1) == Some(&':');
                if is_non_cap {
                    self.pos += 2;
                } else if self.next_slot < 20 {
                    self.next_slot += 2;
                    self.prog.push(Inst::Save(group_open));
                }
                self.parse_alt()?;
                if self.peek() != Some(')') {
                    return Err("Unclosed '(' in regex.".into());
                }
                self.pos += 1;
                if !is_non_cap && group_open < 20 {
                    self.prog.push(Inst::Save(group_close));
                }
            }
            '[' => {
                self.pos += 1;
                let negated = if self.peek() == Some('^') {
                    self.pos += 1;
                    true
                } else {
                    false
                };
                let mut ranges = Vec::new();
                let mut singles = Vec::new();
                while let Some(ch) = self.peek() {
                    if ch == ']' && (!ranges.is_empty() || !singles.is_empty()) {
                        self.pos += 1;
                        self.prog.push(Inst::Class { ranges, singles, negated });
                        return Ok(());
                    }
                    let first = self.read_class_char()?;
                    if self.peek() == Some('-') && self.s.get(self.pos + 1) != Some(&']') {
                        self.pos += 1;
                        let second = self.read_class_char()?;
                        ranges.push((first, second));
                    } else {
                        singles.push(first);
                    }
                }
                return Err("Unclosed '[' in regex.".into());
            }
            '\\' => {
                self.pos += 1;
                let Some(esc) = self.peek() else {
                    return Err("Trailing backslash in regex.".into());
                };
                self.pos += 1;
                match esc {
                    'd' => self.prog.push(Inst::Class { ranges: vec![('0', '9')], singles: vec![], negated: false }),
                    'D' => self.prog.push(Inst::Class { ranges: vec![('0', '9')], singles: vec![], negated: true }),
                    'w' => self.prog.push(Inst::Class { ranges: vec![('a', 'z'), ('A', 'Z'), ('0', '9')], singles: vec!['_'], negated: false }),
                    'W' => self.prog.push(Inst::Class { ranges: vec![('a', 'z'), ('A', 'Z'), ('0', '9')], singles: vec!['_'], negated: true }),
                    's' => self.prog.push(Inst::Class { ranges: vec![], singles: vec![' ', '\t', '\r', '\n'], negated: false }),
                    'S' => self.prog.push(Inst::Class { ranges: vec![], singles: vec![' ', '\t', '\r', '\n'], negated: true }),
                    'b' => self.prog.push(Inst::WordBoundary),
                    'n' => self.prog.push(Inst::Char('\n')),
                    't' => self.prog.push(Inst::Char('\t')),
                    'r' => self.prog.push(Inst::Char('\r')),
                    other => self.prog.push(Inst::Char(if self.ignore_case { other.to_ascii_lowercase() } else { other })),
                }
            }
            ')' | '|' => {}
            other => {
                self.pos += 1;
                self.prog.push(Inst::Char(if self.ignore_case { other.to_ascii_lowercase() } else { other }));
            }
        }
        Ok(())
    }

    fn read_class_char(&mut self) -> Result<char, String> {
        let ch = self.peek().ok_or_else(|| "Unexpected end of regex class.".to_string())?;
        self.pos += 1;
        if ch == '\\' {
            let esc = self.peek().ok_or_else(|| "Trailing backslash in class.".to_string())?;
            self.pos += 1;
            Ok(match esc {
                'n' => '\n',
                't' => '\t',
                'r' => '\r',
                other => other,
            })
        } else {
            Ok(ch)
        }
    }

    fn peek(&self) -> Option<char> {
        self.s.get(self.pos).copied()
    }
}

fn replace_literal(line: &str, query: &str, replacement: &str, ignore_case: bool) -> (String, usize) {
    if query.is_empty() {
        return (line.to_string(), 0);
    }
    if !ignore_case {
        let count = line.matches(query).count();
        return if count == 0 {
            (line.to_string(), 0)
        } else {
            (line.replace(query, replacement), count)
        };
    }
    let hay_lower: Vec<char> = line.to_lowercase().chars().collect();
    let hay_orig: Vec<char> = line.chars().collect();
    let needle: Vec<char> = query.to_lowercase().chars().collect();
    if hay_lower.len() != hay_orig.len() || needle.is_empty() || needle.len() > hay_lower.len() {
        // Fallback safe byte-slice scan
        let mut out = String::new();
        let mut rest = line;
        let q_low = query.to_lowercase();
        let mut count = 0;
        while let Some(idx) = rest.to_lowercase().find(&q_low) {
            if rest.is_char_boundary(idx) && rest.is_char_boundary(idx + query.len()) {
                out.push_str(&rest[..idx]);
                out.push_str(replacement);
                rest = &rest[idx + query.len()..];
                count += 1;
            } else {
                break;
            }
        }
        out.push_str(rest);
        return (out, count);
    }
    let mut out = String::with_capacity(line.len());
    let mut i = 0;
    let mut count = 0;
    while i < hay_orig.len() {
        if i + needle.len() <= hay_lower.len() && hay_lower[i..i + needle.len()] == needle[..] {
            out.push_str(replacement);
            i += needle.len();
            count += 1;
        } else {
            out.push(hay_orig[i]);
            i += 1;
        }
    }
    (out, count)
}

pub fn glob_matches_any(rel_path: &str, patterns_csv: &str) -> bool {
    let trimmed = patterns_csv.trim();
    if trimmed.is_empty() {
        return false;
    }
    let norm = rel_path.replace('\\', "/");
    let fname = Path::new(&norm).file_name().and_then(|s| s.to_str()).unwrap_or(&norm);
    for pat in trimmed.split(',').map(|s| s.trim()).filter(|s| !s.is_empty()) {
        if glob_match_single(pat, &norm) || (!pat.contains('/') && glob_match_single(pat, fname)) {
            return true;
        }
    }
    false
}

fn glob_match_single(pat: &str, text: &str) -> bool {
    let p: Vec<char> = pat.chars().collect();
    let t: Vec<char> = text.chars().collect();
    let (mut pi, mut ti) = (0usize, 0usize);
    let mut star_pi: Option<usize> = None;
    let mut star_ti = 0usize;
    while ti < t.len() {
        if pi < p.len() && (p[pi] == '?' || p[pi].eq_ignore_ascii_case(&t[ti])) {
            pi += 1;
            ti += 1;
        } else if pi < p.len() && p[pi] == '*' {
            // Collapse ** or *
            while pi < p.len() && p[pi] == '*' {
                pi += 1;
            }
            star_pi = Some(pi);
            star_ti = ti;
        } else if let Some(sp) = star_pi {
            star_ti += 1;
            ti = star_ti;
            pi = sp;
        } else {
            return false;
        }
    }
    while pi < p.len() && p[pi] == '*' {
        pi += 1;
    }
    pi == p.len()
}

pub fn collect_project_text_files(root: &Path, include_glob: &str, exclude_glob: &str) -> Vec<(String, PathBuf)> {
    let mut out = Vec::new();
    let mut stack = vec![root.to_path_buf()];
    while let Some(dir) = stack.pop() {
        let Ok(rd) = fs::read_dir(&dir) else { continue };
        for entry in rd.flatten() {
            let path = entry.path();
            let name = entry.file_name().to_string_lossy().to_string();
            let Ok(meta) = fs::symlink_metadata(&path) else { continue };
            if meta.file_type().is_symlink() {
                continue;
            }
            if meta.is_dir() {
                if matches!(name.as_str(), ".git" | ".soraide" | ".gradle" | "build" | ".idea" | "node_modules") {
                    continue;
                }
                stack.push(path);
                continue;
            }
            if meta.len() > MAX_TEXT_FILE_BYTES {
                continue;
            }
            let Ok(rel) = path.strip_prefix(root) else { continue };
            let rel_str = rel.to_string_lossy().replace('\\', "/");
            if !include_glob.trim().is_empty() && !glob_matches_any(&rel_str, include_glob) {
                continue;
            }
            if !exclude_glob.trim().is_empty() && glob_matches_any(&rel_str, exclude_glob) {
                continue;
            }
            out.push((rel_str, path));
        }
    }
    out.sort_by(|a, b| a.0.cmp(&b.0));
    out
}

pub fn project_search_replace_preview(
    project_path: &str,
    query: &str,
    replacement: &str,
    use_regex: bool,
    ignore_case: bool,
    include_glob: &str,
    exclude_glob: &str,
    max_hits: usize,
) -> SearchReplacePreview {
    if query.is_empty() {
        return SearchReplacePreview {
            ok: true,
            total_matches: 0,
            files_matched: 0,
            truncated: false,
            files: vec![],
            error: None,
        };
    }
    let compiled = if use_regex {
        match Regex::compile(query, ignore_case) {
            Ok(r) => Some(r),
            Err(e) => {
                return SearchReplacePreview {
                    ok: false,
                    total_matches: 0,
                    files_matched: 0,
                    truncated: false,
                    files: vec![],
                    error: Some(e),
                };
            }
        }
    } else {
        None
    };

    let root = Path::new(project_path);
    let files = collect_project_text_files(root, include_glob, exclude_glob);
    let mut results = Vec::new();
    let mut total_matches = 0usize;
    let mut truncated = false;
    let cap = max_hits.max(1);

    for (rel, path) in files {
        let Ok(bytes) = fs::read(&path) else { continue };
        if bytes.iter().take(4096).any(|b| *b == 0) {
            continue;
        }
        let Ok(text) = String::from_utf8(bytes) else { continue };
        let mut line_hits = Vec::new();
        let mut file_count = 0usize;
        for (idx, line) in text.lines().enumerate() {
            let (after, cnt) = if let Some(ref rx) = compiled {
                rx.replace_all(line, replacement)
            } else {
                replace_literal(line, query, replacement, ignore_case)
            };
            if cnt > 0 {
                file_count += cnt;
                total_matches += cnt;
                if line_hits.len() < 12 {
                    line_hits.push(SearchLinePreview {
                        line: idx + 1,
                        before: line.trim().chars().take(160).collect(),
                        after: after.trim().chars().take(160).collect(),
                        match_count: cnt,
                    });
                }
            }
        }
        if file_count > 0 {
            results.push(SearchFilePreview {
                rel_path: rel,
                match_count: file_count,
                lines: line_hits,
            });
            if results.len() >= cap {
                truncated = true;
                break;
            }
        }
    }

    SearchReplacePreview {
        ok: true,
        total_matches,
        files_matched: results.len(),
        truncated,
        files: results,
        error: None,
    }
}

pub fn project_search_replace_apply(
    project_path: &str,
    query: &str,
    replacement: &str,
    use_regex: bool,
    ignore_case: bool,
    include_glob: &str,
    exclude_glob: &str,
    selected_files: &[String],
) -> SearchReplaceApplyResult {
    if query.is_empty() {
        return SearchReplaceApplyResult {
            ok: false,
            files_modified: 0,
            replacements_made: 0,
            snapshots_saved: 0,
            errors: vec!["Query cannot be empty.".into()],
        };
    }
    let compiled = if use_regex {
        match Regex::compile(query, ignore_case) {
            Ok(r) => Some(r),
            Err(e) => {
                return SearchReplaceApplyResult {
                    ok: false,
                    files_modified: 0,
                    replacements_made: 0,
                    snapshots_saved: 0,
                    errors: vec![e],
                };
            }
        }
    } else {
        None
    };

    let root = Path::new(project_path);
    let filter_set: Option<HashSet<&str>> = if selected_files.is_empty() {
        None
    } else {
        Some(selected_files.iter().map(|s| s.as_str()).collect())
    };
    let files = collect_project_text_files(root, include_glob, exclude_glob);
    let mut files_modified = 0;
    let mut replacements_made = 0;
    let mut snapshots_saved = 0;
    let mut errors = Vec::new();

    for (rel, path) in files {
        if let Some(ref set) = filter_set {
            if !set.contains(rel.as_str()) {
                continue;
            }
        }
        let Ok(bytes) = fs::read(&path) else { continue };
        if bytes.iter().take(4096).any(|b| *b == 0) {
            continue;
        }
        let Ok(text) = String::from_utf8(bytes) else { continue };
        let trailing_nl = text.ends_with('\n');
        let mut out_lines = Vec::new();
        let mut count_in_file = 0;
        for line in text.lines() {
            let (after, cnt) = if let Some(ref rx) = compiled {
                rx.replace_all(line, replacement)
            } else {
                replace_literal(line, query, replacement, ignore_case)
            };
            count_in_file += cnt;
            out_lines.push(after);
        }
        if count_in_file == 0 {
            continue;
        }
        if let Ok(Some(_)) = record_history_snapshot(project_path, &rel, "before_replace") {
            snapshots_saved += 1;
        }
        let mut updated = out_lines.join("\n");
        if trailing_nl {
            updated.push('\n');
        }
        let tmp = path.with_extension("sora_tmp");
        if let Err(e) = fs::write(&tmp, updated.as_bytes()).and_then(|_| fs::rename(&tmp, &path)) {
            let _ = fs::remove_file(&tmp);
            errors.push(format!("{}: {}", rel, e));
        } else {
            files_modified += 1;
            replacements_made += count_in_file;
        }
    }

    SearchReplaceApplyResult {
        ok: errors.is_empty(),
        files_modified,
        replacements_made,
        snapshots_saved,
        errors,
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn regex_search_replace_and_globs_work() {
        let rx = Regex::compile(r"val (\w+) = (\d+)", false).unwrap();
        let (out, cnt) = rx.replace_all("val count = 42; val age = 7", "var $1: Int = $2");
        assert_eq!(cnt, 2);
        assert_eq!(out, "var count: Int = 42; var age: Int = 7");

        let rx_ci = Regex::compile(r"\bhello\b", true).unwrap();
        let (out2, cnt2) = rx_ci.replace_all("Hello helloX HELLO!", "hi");
        assert_eq!(cnt2, 2);
        assert_eq!(out2, "hi helloX hi!");

        assert!(glob_matches_any("app/src/main/Main.kt", "*.kt,*.java"));
        assert!(!glob_matches_any("app/src/main/res/layout.xml", "*.kt,*.java"));
        assert!(glob_matches_any("app/src/test/FooTest.kt", "**/test/**"));
    }

    #[test]
    fn search_replace_preview_apply_and_local_history_restore() {
        let base = std::env::temp_dir().join(format!("sora_p7_sr_{}", std::process::id()));
        let _ = fs::remove_dir_all(&base);
        fs::create_dir_all(base.join("app/src")).unwrap();
        fs::write(base.join("settings.gradle.kts"), "rootProject.name = \"Demo\"\n").unwrap();
        let target = base.join("app/src/Main.kt");
        fs::write(&target, "val msg = \"old_1\"\nval other = \"old_2\"\n").unwrap();

        let p = base.display().to_string();
        let prev = project_search_replace_preview(&p, r"old_(\d+)", "new_$1", true, false, "*.kt", "", 20);
        assert!(prev.ok);
        assert_eq!(prev.files_matched, 1);
        assert_eq!(prev.total_matches, 2);
        assert!(prev.files[0].lines[0].after.contains("new_1"));

        let applied = project_search_replace_apply(&p, r"old_(\d+)", "new_$1", true, false, "*.kt", "", &[]);
        assert!(applied.ok);
        assert_eq!(applied.files_modified, 1);
        assert_eq!(applied.replacements_made, 2);
        assert_eq!(applied.snapshots_saved, 1);
        assert!(fs::read_to_string(&target).unwrap().contains("new_1"));

        let hist = history_list(&p, Some("app/src/Main.kt"));
        assert_eq!(hist.len(), 1);
        let diff = history_diff(&p, &hist[0].id).unwrap();
        assert!(diff.contains("-val msg = \"old_1\""));
        assert!(diff.contains("+val msg = \"new_1\""));

        let restored = history_restore(&p, &hist[0].id).unwrap();
        assert!(restored.ok);
        assert!(fs::read_to_string(&target).unwrap().contains("old_1"));
        assert!(restored.backup_id.is_some());

        let _ = fs::remove_dir_all(&base);
    }
}
