# INSTALLATION.md

> **Status:** Android app compiles and passes 73/73 Robolectric unit tests. The 13-crate Rust workspace passes `cargo clippy --workspace --all-targets -- -D warnings` and `cargo test --workspace`; all four Android native library workflows pass in GitHub Actions.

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
4. Tagged builds (`v*`) automatically create a GitHub Release and attach the compiled `.apk` files, `.sha256` checksums, and `readerex-core-<platform>.tar.gz` archives for Linux, Windows, macOS, and iOS (Rust core libraries; desktop/iOS UI shells are not yet implemented).

## Local Build Prerequisites
- **Android Build:** JDK 21 (or JDK 17+), Android SDK Platform 37, `./gradlew :app:assembleDebug`, `./gradlew :app:testDebugUnitTest`
- **Rust Core Workspace (Tier 1):** `rustup` (`stable`, `rustfmt`, `clippy`) → `cargo fmt --all -- --check && cargo clippy --workspace --all-targets -- -D warnings && cargo test --workspace` (also wired in `.github/workflows/ci.yml`)
- **Future Native Desktop/iOS Targets:** Android NDK (`arm64-v8a`) + `cmake`, optional Vulkan SDK (`glslc`/`shaderc`) for GPU-accelerated `llama.cpp`, and Xcode for macOS/iOS.
