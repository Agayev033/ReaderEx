# INSTALLATION.md

> **Status:** Android app compiles and passes 75/75 Robolectric unit tests. The 16-crate Rust workspace passes `cargo clippy --workspace --all-targets -- -D warnings` and `cargo test --workspace`; all four Android native library workflows pass in GitHub Actions.

## Build & Download APK Directly From GitHub Actions

This repository includes `.github/workflows/android-apk.yml` so you can compile and download an installable Android APK directly from GitHub without installing Android Studio locally.

### Option 1: Instant Debug APK (No Secrets Required)
1. Push this repository to GitHub.
2. Open your repository's **Actions** tab.
3. Select **Build Android APK** → click **Run workflow** (leave `build_type` as `debug`).
4. When the run finishes, scroll to **Artifacts** and download **`readerex-debug-apk`** (contains `app-debug.apk` and `app-debug.apk.sha256`).
5. Unzip and install `app-debug.apk` on your Android device.

> **Note:** On a fresh GitHub run, the workflow automatically decodes `debug.keystore.base64` into `debug.keystore` (if present) or generates a temporary CI debug keystore so `./gradlew :app:assembleDebug` works out of the box.

### Option 2: Signed Release APK (Optional)
To build a signed release APK (`app-release.apk`) via GitHub Actions:
1. Create an upload keystore locally with `keytool` (using alias `upload` to match `app/build.gradle.kts`).
2. Add three Repository Secrets under **Settings → Secrets and variables → Actions**:
   - `RELEASE_KEYSTORE_BASE64` — base64-encoded contents of your `.jks` file (`base64 -w 0 my-upload-key.jks`)
   - `STORE_PASSWORD` — keystore password
   - `KEY_PASSWORD` — key password (must match `STORE_PASSWORD` for PKCS12 keystores, which `keytool` creates by default; use `-storetype JKS` for distinct passwords)
3. Either run **Build Android APK** manually with `build_type = release`, or push a version tag (e.g., `git tag v0.1.0 && git push origin v0.1.0`).
4. **Every successful Actions build publishes directly to the [Releases page](https://github.com/Agayev033/ReaderEx/releases)** — no manual release upload needed. Tagged builds (`v*`) create a stable release marked "Latest"; `main` pushes and manual runs create a prerelease tagged `build-<sha>`. Attached files include compiled `.apk` files, `.sha256` checksums, `readerex-desktop-<platform>.tar.gz` (Linux/Windows/macOS), `readerex-macos-arm64-app.tar.gz` (`ReaderEX.app`), `readerex-core-<platform>.tar.gz` (Linux/Windows/macOS/iOS), `readerex-ios-simulator-arm64.tar.gz`, and `readerex-ios-arm64-unsigned.ipa`.

## Desktop (Linux / Windows / macOS)

Download `readerex-desktop-<platform>.tar.gz` + `.sha256` from the Releases page, verify with `sha256sum -c readerex-desktop-<platform>.tar.gz.sha256`, extract, and run `reader-desktop` (or `reader-desktop.exe` on Windows). On macOS you can instead download `readerex-macos-arm64-app.tar.gz` and double-click `ReaderEX.app`. On Linux, install `libgtk-3-0` (e.g. `sudo apt install libgtk-3-0`) if not already present. Local build:

```bash
cargo build -p reader-desktop --release
./target/release/reader-desktop
```

The desktop reader uses the shared Rust core (`crates/reader-core`, `crates/stats-core`, `crates/security-core`) and supports EPUB, PDF, CBZ, MOBI/AZW3, FB2, DjVu, DOCX, ODT, RTF, TXT, Markdown, and HTML; persistent library with SHA-256 dedup, TOC, full-text search, highlights/notes (Markdown + JSON export), bookmarks, bionic reading, reading ruler, 5 themes, typography & pagination controls, offline system TTS (espeak-ng on Linux, `say` on macOS, SAPI on Windows), progress/ETA, and JSON library backup. Imported books are stored under `dirs::data_dir()/ReaderEX/`.

## iOS (iOS 15.0+, including iOS 15.8.8)

- **Direct IPA (device):** download `readerex-ios-arm64-unsigned.ipa` + `.sha256` from the Releases page. It is ad-hoc signed with `arm64` slices and `IPHONEOS_DEPLOYMENT_TARGET=15.0`; sideload/re-sign it with your Apple ID using AltStore, Sideloadly, TrollStore, or Xcode (Devices & Simulators → Install App).
- **Simulator:** download `readerex-ios-simulator-arm64.tar.gz`, extract `ReaderEX.app`, and install it with `xcrun simctl install booted ReaderEX.app` (arm64 iOS simulator).
- **Device / Xcode build:** generate the Xcode project from `apple/ReaderEX/project.yml` with `xcodegen generate`, build the static core library with `cargo build -p reader-core-ffi --release --target aarch64-apple-ios`, and build `apple/ReaderEX/ReaderEX.xcodeproj` in Xcode. The SwiftUI shell imports `apple/ReaderEX/include/readerex.h` via the bridging header and links `libreaderex_core_ffi.a`.
- **Features:** persistent on-device library (`Documents/ReaderEX/library.json`), EPUB/PDF/FB2/MOBI/DOCX/ODT/RTF/TXT/MD/HTML/CBZ parsing, TOC, in-book search, notes, bookmarks, 4 reading themes, font/line-spacing/margin controls, AVSpeech read-aloud, WPM estimate, and progress from the Rust core.

## Local Build Prerequisites
- **Android Build:** JDK 21 (or JDK 17+), Android SDK Platform 37, `./gradlew :app:assembleDebug`, `./gradlew :app:testDebugUnitTest`
- **Rust Core Workspace (Tier 1):** `rustup` (`stable`, `rustfmt`, `clippy`) → `cargo fmt --all -- --check && cargo clippy --workspace --all-targets -- -D warnings && cargo test --workspace` (also wired in `.github/workflows/ci.yml`)
- **Desktop:** GTK 3 development headers on Linux (`libgtk-3-dev`); `rustup` stable on all platforms.
- **iOS:** macOS with Xcode, `xcodegen`, and Rust targets `aarch64-apple-ios` / `aarch64-apple-ios-sim`.
- **Android Native Toolchain:** Android NDK (`arm64-v8a`) + `cmake`, optional Vulkan SDK (`glslc`/`shaderc`) for GPU-accelerated `llama.cpp`.
