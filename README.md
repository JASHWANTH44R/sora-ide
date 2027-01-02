# sora.ide

[![Build & Release APK](https://github.com/JASHWANTH44R/sora-ide/actions/workflows/build.yml/badge.svg?branch=main)](https://github.com/JASHWANTH44R/sora-ide/actions/workflows/build.yml)

**Build Android apps on your phone.**

`sora.ide` (`com.sora.ide`) is an on-device Android IDE powered by a **Rust native core (`sora-core`)** linked over JNI to a thin **Kotlin / Jetpack Compose Material 3** Android shell. It bundles PRoot and statically linked `aapt2` so you can install Ubuntu 24.04 and the Android/Gradle toolchain directly on your device.

> **Note:** `sora-editor` (`io.github.rosemoe:editor`) is only the code editor component; the app name is **sora.ide**.

## Download

- **Rolling development APK (`rust-ide` / `main`):** [Releases → `latest-dev`](https://github.com/JASHWANTH44R/sora-ide/releases/tag/latest-dev)
- **Tagged release:** [Releases → `v0.4.0`](https://github.com/JASHWANTH44R/sora-ide/releases/tag/v0.4.0)
- Every APK includes verified `libsora_core.so`, `libproot.so`, and statically linked `libaapt2.so` for both `arm64-v8a` and `armeabi-v7a`, along with a `.sha256` checksum file.

## Requirements & Architecture Support

| Property | Value |
| --- | --- |
| Package | `com.sora.ide` |
| App version | `0.4.0` (`versionCode = 4`, Phases 1–10 implemented on `rust-ide`) |
| Android SDK | `minSdk 26` / `targetSdk 36` / `compileSdk 36` |
| ABIs | `arm64-v8a` (full toolchain) & `armeabi-v7a` (32-bit compatibility UI) |
| Screens | 28 full screens (splash, onboarding, permissions, setup, home, workspace, preview, terminal, settings, storage sync, signing, AI chat/settings/library/review/visual viewer, about, etc.) |

> Full on-device JDK, Gradle, Kotlin, Android SDK, NDK, CMake, and language-server toolchains require a 64-bit **`arm64-v8a`** device. On `armeabi-v7a`, the app clearly reports unsupported items.

## Features (Phases 1–10)

### First Run, Linux & Toolchain (Phases 1–3)
- Splash with start-failure retry, 3-page onboarding, sequential permission flow (notifications, all files access, install unknown apps, unrestricted battery).
- Ubuntu 24.04 PRoot rootfs installer with resumable downloads, SHA-256 checksum verification, self-test, latency check, and live terminal style preview.
- Termux terminal with extra keys, multiple shells in a foreground service (`TerminalService`), and quick command groups (`Get ready`, `AI coding tools`, `Handy`).
- Toolchain & LSP manager (JDK 8–25, Gradle, Kotlin, Android command-line tools, platforms/build-tools 34–36, NDK, CMake, Ninja, `kotlin-language-server`, `jdtls`, `clangd`) with category filters, free-storage check, and compatibility blocking.

### Projects, Templates & Workspace (Phase 4)
- Home screen with search, Kotlin/Java/Other filters, sort, rename, atomic package rename, zip export, relative timestamps, and safe deletion.
- 9 build-ready Android templates (No Activity, Empty Views, Basic Views, Bottom Navigation, Navigation Drawer, Responsive Views, Compose, Native C++, Game Activity) plus 3 disabled future platform cards (Flutter, React Native, Next.js).
- Git clone (HTTPS/SSH), folder import, and hardened zip import (zip-slip and oversized-archive checks).
- Dual-root file manager (workspace & phone storage) and `sora-editor` with 36 TextMate grammars, find/replace in file, bracket highlighting, indent guides, customizable action bar, live editor-settings preview, image viewer, 2 MB / binary refusal, and external-modification conflict guard.

### Build, Signing & Git (Phases 5–6)
- Foreground `BuildService` (`dataSync` + WakeLock + Stop action) running Gradle inside PRoot with bundled static `aapt2`.
- Draggable bottom panel with **Trace** (6 stages + ran/up-to-date/cached counts), **Raw**, **Problems** (tap to jump to line), **IDE log**, and **App log** (`AppLogReceiver` hardened with length caps, level allowlist, and secret redaction).
- Validated Gradle task sheet (blocks shell metacharacters) and 3-style APK/AAB ready dialog (`Compact`, `Detail`, `Hero`) with Install, Save to Downloads, and Share.
- **Signing:** keystore create/import (`keytool`), SHA-1/SHA-256/MD5 fingerprints, v1–v4 scheme rules, backup/delete, APK verification (`apksigner` + Rust fallback), and signed release APK/AAB builds using ephemeral `0600` Gradle init scripts.
- **Secrets:** Android Keystore AES-256-GCM encrypted `SecretStore` for keystore passwords, GitHub PATs, and per-provider AI API keys (never logged or written to plaintext configs).
- **Git:** init, status, unified diff (including untracked files), stage/unstage all, commit, commit & push, discard (snapshots to `.soraide/history/` first), branch create/switch, recent commits, author & remote config.

### Search, History, Preview, Project Tools & LSP (Phase 7)
- Project-wide **Find & Replace** powered by a pure-Rust linear-time Pike VM regex engine with capture groups (`$0`–`$9`), ignore case, include/exclude globs, preview, and backup snapshots.
- **Local history** auto-snapshots every save into `.soraide/history/` with timeline view, LCS unified diff, and restore (backing up the current version first).
- **Preview pane:** XML layout visual renderer (phone S/M/L & tablet frames, portrait/landscape, dark mode, font scale, slider & pinch zoom, tap element → jump to line, XML error line banner, Copy design JSON), Compose `@Preview` approximate structure sketch, and sandboxed HTML/Markdown/text `WebView` (`JavaScript` & `Online` off by default, released/destroyed on dispose).
- **Resource tools:** import PNG/JPG/WebP or simple SVG (converted to Android Vector Drawable XML), scan and delete unused resources (backed up to Local history).
- **Dependencies & Modules:** parse `build.gradle(.kts)` and `gradle/libs.versions.toml`, check Google Maven / Maven Central for newer stable releases, update in place, and create Android/Kotlin/Java library modules with `:app` wiring.
- **Editor extras:** filterable outline sheet, hex color swatches strip/sheet, built-in & custom `$0` snippets, combined build/LSP problem strip with **Next error** jump, and optional **LSP client** (off by default) for `kotlin-language-server`, `jdtls`, and `clangd`.

### Two-Way Storage Folder Sync (Phase 8)
- Three-way sync between internal app projects and `SoraIDE-Projects` on phone storage (`Settings → Storage folder`), tracking SHA-256, size, kind, and modified time in `<files_dir>/sync/state.json`.
- Copies & registers new projects found on phone storage, skips external-only projects (canonical-path guard), skips symlinks and build/metadata exclusions (`.soraide`, `.git`, `.gradle`, `build`, `.cxx`, `local.properties`, `*.iml`, `.idea/caches`).
- Handles all 4 conflict kinds losslessly (`both_modified`, `both_added`, `delete_vs_change`, `file_vs_folder`) with unified diff preview and **Keep app**, **Keep phone**, or **Keep both**, archiving losing versions to `.soraide/history/`.
- Mass-deletion guard pauses deletions (`≥ 10` files or `≥ 50%` of a project with `≥ 4` baseline files) until confirmed or restored.

### In-Project AI Agent (Phase 9)
- Foreground `AgentService` + live SSE streaming runtime supporting **Anthropic**, **OpenAI**, **Google Gemini**, **OpenRouter**, **DeepSeek**, **Groq**, **Mistral**, **Ollama**, **LM Studio**, and custom OpenAI/Anthropic endpoints with encrypted API keys and searchable model browser + connection test.
- **Plan** (read/inspect/fetch only) & **Build** modes, **28 tools** (`list_dir`, `read_file`, `read_zip`, `write_file`, `edit_file`, `move_path`, `delete_path`, `run_command`, `build`, `build_log`, `git_status`, `git_diff`, `web_fetch`, `todo_write`, `ask_user`, `present_plan`, `use_skill`, `install_skill`, `memory`, `compact_conversation`, `show_diagram`, `show_design`, `show_ui`, `show_artifact`, `ui_outline`, `ui_inspect`, `ui_measure`, `ui_lint`).
- Strict canonical/symlink project-boundary path guard, permission prompts (`Allow` / `Always` / `Deny`) before commands, deletes, moves, skill installs, and memory writes, `<<<UNTRUSTED_DATA>>>` framing, active API key redaction, and safe defaults (`run_commands_without_asking = false`, `delete_without_asking = false`).
- Chat history (search, pin, rename, delete), edit/resend/delete/copy messages, reasoning view, collapsible tool steps, todo checklist, `/` commands, `@` files, attachments (code/text, Office, OpenDocument, PDF, zip, up to 4 images), auto-compaction at 80%, token/cost meter.
- **Change review** (full-diff & step-by-step views, per-hunk / per-file / all Keep or Undo with Local history backup), **Agent library** (global instructions, editable memory, starter/global/project skills + zip preview with warnings), and native **Design / Diagram viewer** with pinch zoom and pan.

### Polish, Low-RAM & Security Hardening (Phase 10)
- `SoraApplication.onTrimMemory` / `onLowMemory` prunes stale temp attachment/skill-zip caches and shuts down idle LSP processes under memory pressure.
- Hardened exported `AppLogReceiver` (extra length caps, level allowlist, secret redaction), `PreviewScreen` `WebView` teardown (`onRelease` destroys renderer) + `setSupportMultipleWindows(false)`.
- `web_fetch` SSRF/metadata guard blocks cloud metadata hosts (`169.254.169.254`, `metadata.google.internal`, `metadata.azure.com`, `100.100.100.200`), `edit_file` enforces the 2 MB limit before reading, and the agent change ledger caps at 100 entries.
- Full codebase audit confirmed `0` `TODO`/`FIXME`/`HACK` items, `0` `println!` / `Log.*` secret leaks, and `0` compiler warnings across Rust and Kotlin.

## Project Structure

```text
sora-ide/
├── app/                          # Kotlin / Jetpack Compose Material 3 shell
│   ├── build.gradle.kts
│   └── src/main/java/com/sora/ide/
│       ├── MainActivity.kt       # Navigation & state wiring (28 screens)
│       ├── NativeCore.kt         # JNI bridge (151 exports) & Kotlin wrappers
│       ├── WorkspaceScreen.kt    # Editor, drawer, problem strip & AI entry
│       ├── PreviewScreen.kt      # XML, Compose sketch & sandboxed WebView preview
│       ├── StorageSyncScreen.kt  # Two-way SoraIDE-Projects sync & conflicts
│       ├── AgentChatScreen.kt / AgentSettingsScreen.kt / AgentLibraryScreen.kt
│       ├── AgentReviewScreen.kt / AgentVisualViewerScreen.kt / AgentService.kt / AgentModels.kt
│       ├── Phase7Sheets.kt       # Deps, Search/Replace, History, Resources, Module, Outline, Snippets
│       ├── SigningScreen.kt      # Keystores, v1–v4, verify & signed release builder
│       ├── Build.kt / BuildPanel.kt / SoraApplication.kt
│       └── SecretStore.kt        # Android Keystore AES-256-GCM secret storage
├── rust/sora-core/               # Core native engine (Cargo crate, Apache-2.0)
│   └── src/
│       ├── lib.rs / jni_bridge.rs
│       ├── linux.rs / toolchain.rs / download.rs / extract.rs / terminal.rs
│       ├── projects.rs / templates.rs / fs_ops.rs
│       ├── build.rs / signing.rs / git.rs
│       ├── search_history.rs / preview_outline.rs / project_tools.rs / lsp.rs
│       ├── storage_sync.rs
│       └── agent_safety.rs / agent_store.rs / agent_tools.rs / agent_runtime.rs
├── tools/
│   ├── build-rust.sh             # cargo-ndk release build for arm64-v8a & armeabi-v7a
│   └── fetch-proot.sh            # Downloads & SHA-256 verifies PRoot + static aapt2 libs
└── .github/workflows/build.yml   # CI: test, cross-compile, verify .so, build & release APK
```

## Building from Source

### Prerequisites
- JDK 17
- Android SDK (`platforms;android-36`, `build-tools;36.0.0`, `ndk;27.3.13750724`)
- Gradle `8.13`
- Rust stable toolchain with targets `aarch64-linux-android` and `armv7-linux-androideabi`
- `cargo-ndk` (`v4.1.2` in CI)

### Commands

```bash
# 1. Run Rust unit tests (includes template smoke, git, keytool, sync & mock-SSE tests)
cargo test --manifest-path rust/sora-core/Cargo.toml

# 2. Cross-compile libsora_core.so for arm64-v8a and armeabi-v7a
export ANDROID_NDK_HOME="$ANDROID_HOME/ndk/27.3.13750724"
bash tools/build-rust.sh

# 3. Download and verify PRoot + statically linked aapt2 native libraries
bash tools/fetch-proot.sh

# 4. Run JVM unit tests and build the Release APK (R8 minified & resource-shrunk)
gradle testDebugUnitTest assembleRelease
```

Output APK: `app/build/outputs/apk/release/app-release.apk` (when signing env vars are set) or `app-release-unsigned.apk` (local unsigned check).

### Public Release Signing (GitHub Secrets)

CI only publishes **signed release APKs** (no debug APKs, no unsigned APKs). Configure these 4 repository secrets under **Settings → Secrets and variables → Actions**:

| Secret | Description |
| --- | --- |
| `ANDROID_KEYSTORE_BASE64` | Base64-encoded release `.jks` keystore (`base64 -w0 release.jks`) |
| `ANDROID_KEYSTORE_PASSWORD` | Keystore password |
| `ANDROID_KEY_ALIAS` | Signing key alias |
| `ANDROID_KEY_PASSWORD` | Signing key password |

## Verification Status

Automated checks verified in the build environment:
- Rust unit & integration tests: `60/60` passing + `1/1` `template_smoke` (`cargo clippy`: `0` errors, `24` style warnings in lib / `26` in lib+tests)
- JNI symbol parity: `151/151` exact match across `arm64-v8a` and `armeabi-v7a`
- `strings.xml`: `919` entries, `0` duplicates; `0` `TODO`/`FIXME`/`HACK`, `0` `println!` / `Log.d|i|w|e`
- JVM unit tests (`CoreModelsTest`): `13/13` passing
- Gradle `testDebugUnitTest assembleRelease lintDebug`: passing (`0` lint errors/fatal, `105` warnings; R8 release APK `12.68 MB` with all 18 `.so` libs packaged across both ABIs)
- APK packaging check in CI: verifies `apksigner verify --print-certs` plus `libsora_core.so`, `libproot.so`, and `libaapt2.so` for both ABIs

Still requiring verification on a **real `arm64-v8a` Android device** (and `armeabi-v7a` compatibility check) per master prompt Section 13:
- Fresh install to finished setup, including killing the app mid-download and resuming
- Building, installing, and launching all 9 templates on-device
- Kotlin compile error appearing in Problems and jumping to the exact line
- Background Gradle build continuing with the screen off (`BuildService` WakeLock)
- Signed release APK passing `apksigner` verification on-device
- Git clone, edit, commit, and push using a real PAT
- Conflicting edits in app storage vs `/storage/emulated/0/SoraIDE-Projects` under `MANAGE_EXTERNAL_STORAGE`
- Live AI agent SSE calls, `SecretStore` encryption, `AgentService` notification, attachment/skill-zip picking, PRoot `run_command`, Deny blocking, and Undo all restoring files
- Light/dark/true-black modes, large text, rotation, process death, and low-RAM behavior

## Developer

- **Name:** AREPALLY JASHWANTH
- **GitHub:** [github.com/AREPALLYJASHWANTH](https://github.com/AREPALLYJASHWANTH)
- **YouTube:** [Infinity Code Lab (@InfinityCodeLabOfficial)](https://www.youtube.com/@InfinityCodeLabOfficial)

## License

`rust/sora-core` is licensed under Apache-2.0. Check third-party dependency licenses (`sora-editor`, Termux terminal libraries, PRoot) before redistributing builds.
