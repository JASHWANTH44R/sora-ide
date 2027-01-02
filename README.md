# sora.ide

[![Build & Release APK](https://github.com/JASHWANTH44R/sora-ide/actions/workflows/build.yml/badge.svg?branch=main)](https://github.com/JASHWANTH44R/sora-ide/actions/workflows/build.yml)

**Build Android apps on your phone.**

`sora.ide` (`com.sora.ide`) is an on-device Android IDE powered by a **Rust native core (`sora-core`)** linked over JNI to a thin **Kotlin / Jetpack Compose Material 3** Android shell. It bundles PRoot and statically linked `aapt2` so you can install Ubuntu 24.04 and the Android/Gradle toolchain directly on your device.

> **Note:** `sora-editor` (`io.github.rosemoe:editor`) is only the code editor component; the app name is **sora.ide**.

## Download

- **Rolling development APK (`rust-ide`):** [Releases → `latest-dev`](https://github.com/JASHWANTH44R/sora-ide/releases/tag/latest-dev)
- **Tagged release:** [Releases → `v0.4.0`](https://github.com/JASHWANTH44R/sora-ide/releases/tag/v0.4.0)
- Every APK includes verified `libsora_core.so`, `libproot.so`, and statically linked `libaapt2.so` for both `arm64-v8a` and `armeabi-v7a`, along with a `.sha256` checksum file.

## Requirements & Architecture Support

| Property | Value |
| --- | --- |
| Package | `com.sora.ide` |
| Current app version | `0.4.0` (`versionCode = 4`, Phases 1–7 on `rust-ide`) |
| Android SDK | `minSdk 26` / `targetSdk 36` / `compileSdk 36` |
| ABIs | `arm64-v8a` (full toolchain) & `armeabi-v7a` (32-bit compatibility UI) |

> Full on-device JDK, Gradle, Kotlin, Android SDK, NDK, CMake, and language-server toolchains require a 64-bit **`arm64-v8a`** device. On `armeabi-v7a`, the app clearly reports unsupported items.

## Features (Phases 1–7)

### First Run, Linux & Toolchain
- Splash with start-failure retry, 3-page onboarding, sequential permission flow (notifications, all files access, install unknown apps, unrestricted battery).
- Ubuntu 24.04 PRoot rootfs installer with resumable downloads, SHA-256 checksum verification, self-test, and network check.
- Termux terminal with extra keys, multiple shells in a foreground service, and quick command groups (`Get ready`, `AI coding tools`, `Handy`).
- Toolchain & LSP manager (JDK 8–25, Gradle, Kotlin, Android command-line tools, platforms/build-tools 34–36, NDK, CMake, Ninja, `kotlin-language-server`, `jdtls`, `clangd`) with compatibility blocking.

### Projects & Templates
- Home screen with search, Kotlin/Java/Other filters, sort, rename, atomic package rename, zip export, and safe deletion.
- 9 build-ready Android templates (No Activity, Empty Views, Basic Views, Bottom Navigation, Navigation Drawer, Responsive Views, Compose, Native C++, Game Activity) plus 3 disabled future platform placeholders (Flutter, React Native, Next.js).
- Git clone (HTTPS/SSH), folder import, and hardened zip import (zip-slip and oversized-archive checks).
- Dual-root file manager (workspace & phone storage).

### Workspace & Editor
- `sora-editor` with 36 TextMate grammars, find/replace in file, bracket highlighting, indent guides, customizable action/symbol bar, image viewer, and 2 MB / binary refusal.
- Conflict guard for external file modifications or deletions (keep mine, use disk, or recreate — never overwrites silently).
- 3-tab drawer: **Files**, **Search**, and **Git** (with live change-count badge), plus quick actions (`Replace`, `History`, `Resources`, `Deps`, `+ Module`, `Signing`, `Terminal`).

### Build, Signing & Git
- Foreground `BuildService` (`dataSync` + WakeLock + Stop action) running Gradle inside PRoot with bundled static `aapt2`.
- Draggable bottom panel with **Trace** (6 stages + ran/up-to-date/cached counts), **Raw**, **Problems** (tap to jump to line), **IDE log**, and **App log** (`AppLogReceiver` for debug-app logs and crashes).
- Validated Gradle task sheet (blocks shell metacharacters) and 3-style APK/AAB ready dialog (`Compact`, `Detail`, `Hero`) with Install, Save to Downloads, and Share.
- **Signing:** keystore create/import (`keytool`), SHA-1/SHA-256/MD5 fingerprints, v1–v4 scheme rules, backup/delete, APK verification (`apksigner` + Rust fallback), and signed release APK/AAB builds using ephemeral `0600` Gradle init scripts.
- **Secrets:** Android Keystore AES-256-GCM encrypted `SecretStore` for keystore passwords and GitHub PATs (never logged or written to `.git/config` or `keystores.json`).
- **Git:** init, status, unified diff (including untracked files), stage/unstage all, commit, commit & push, discard (snapshots to `.soraide/history/` first), branch create/switch, recent commits, author & remote config.

### Search, History, Preview, Project Tools & LSP
- Project-wide **Find & Replace** powered by a pure-Rust linear-time Pike VM regex engine with capture groups (`$0`–`$9`), ignore case, include/exclude globs, preview, and backup snapshots.
- **Local history** auto-snapshots every save into `.soraide/history/` with timeline view, LCS unified diff, and restore (backing up the current version first).
- **Preview pane:** XML layout visual renderer (phone S/M/L & tablet frames, portrait/landscape, dark mode, font scale, slider & pinch zoom, tap element → jump to line, XML error line banner, Copy design JSON), Compose `@Preview` approximate structure sketch, and sandboxed HTML/Markdown/text `WebView` preview (`JavaScript` and `Online` toggles off by default).
- **Resource tools:** import PNG/JPG/WebP or simple SVG (converted to Android Vector Drawable XML), scan and delete unused resources (backed up to Local history).
- **Dependencies:** parse `build.gradle(.kts)` and `gradle/libs.versions.toml`, check Google Maven / Maven Central for newer stable releases, and update in place.
- **New module wizard:** Android library, Kotlin/JVM library, or Java library with optional `implementation(project(":name"))` wiring to `:app`.
- **Editor extras:** filterable outline sheet, hex color swatches strip/sheet, built-in & custom `$0` snippets, combined build/LSP problem strip with **Next error** jump, and optional **LSP client** (off by default) for `kotlin-language-server`, `jdtls`, and `clangd` over JSON-RPC stdio.

## Roadmap

- **Phase 8:** Two-way `SoraIDE-Projects` storage sync and conflict resolution.
- **Phase 9:** In-project AI agent (providers, modes, tools, safety guards, change review, library, native visuals).
- **Phase 10:** Final polish, low-RAM testing, and security review.

## Project Structure

```text
sora-ide/
├── app/                          # Kotlin / Jetpack Compose Material 3 shell
│   ├── build.gradle.kts
│   └── src/main/java/com/sora/ide/
│       ├── MainActivity.kt       # Navigation & state wiring
│       ├── NativeCore.kt         # JNI bridge & Kotlin models
│       ├── WorkspaceScreen.kt    # Editor, drawer, problem strip & sheets
│       ├── PreviewScreen.kt      # XML, Compose sketch & sandboxed WebView preview
│       ├── Phase7Sheets.kt       # Deps, Search/Replace, History, Resources, Module, Outline, Snippets
│       ├── SigningScreen.kt      # Keystores, v1–v4, verify & signed release builder
│       ├── Build.kt / BuildPanel.kt
│       └── SecretStore.kt        # Android Keystore AES-256-GCM secret storage
├── rust/sora-core/               # Core native engine (Cargo crate, Apache-2.0)
│   └── src/
│       ├── lib.rs / jni_bridge.rs
│       ├── linux.rs / toolchain.rs / download.rs / extract.rs / terminal.rs
│       ├── projects.rs / templates.rs / fs_ops.rs
│       ├── build.rs / signing.rs / git.rs
│       └── search_history.rs / preview_outline.rs / project_tools.rs / lsp.rs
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
# 1. Run Rust unit tests (includes template smoke, git, and keytool tests when available)
cargo test --manifest-path rust/sora-core/Cargo.toml

# 2. Cross-compile libsora_core.so for arm64-v8a and armeabi-v7a
export ANDROID_NDK_HOME="$ANDROID_HOME/ndk/27.3.13750724"
bash tools/build-rust.sh

# 3. Download and verify PRoot + statically linked aapt2 native libraries
bash tools/fetch-proot.sh

# 4. Run JVM unit tests and build the Debug APK
gradle testDebugUnitTest assembleDebug
```

Output APK: `app/build/outputs/apk/debug/app-debug.apk`

## Verification Status

Automated checks verified in the build environment and GitHub Actions:
- Rust unit tests: `47/47` passing + `1/1` `template_smoke`
- JNI symbol parity: `111/111` exact match across `arm64-v8a` and `armeabi-v7a`
- JVM unit tests (`CoreModelsTest`): `11/11` passing
- APK packaging check: verifies `libsora_core.so`, `libproot.so`, and `libaapt2.so` for both ABIs

Still requiring verification on a **real `arm64-v8a` Android device** (and `armeabi-v7a` check):
- PRoot Ubuntu runtime, on-device Gradle/signed-release builds, WakeLock screen-off builds, and `keytool`/`apksigner` inside PRoot
- Android Keystore `SecretStore` encryption, live `git push` with PAT, and live `AppLogReceiver` broadcasts
- `WebView` sandboxing, `OpenDocument` SVG/image picking, live Maven update checks, PRoot LSP process lifecycle, hardware pinch-zoom, rotation, and large-text layout checks

## Developer

- **Name:** AREPALLY JASHWANTH
- **GitHub:** [github.com/AREPALLYJASHWANTH](https://github.com/AREPALLYJASHWANTH)
- **YouTube:** [Infinity Code Lab (@InfinityCodeLabOfficial)](https://www.youtube.com/@InfinityCodeLabOfficial)

## License

`rust/sora-core` is licensed under Apache-2.0. Check third-party dependency licenses (`sora-editor`, Termux terminal libraries, PRoot) before redistributing builds.
