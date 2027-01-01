# ReaderEX

An offline-first, privacy-respecting, Rust-first AI reading ecosystem for Android, Linux, Windows, macOS, and iOS, licensed under **AGPL-3.0-or-later** (inherited from [readest/readest](https://github.com/readest/readest)).

> **Status:** Android app builds and passes **75/75 Robolectric unit tests**. The 16-crate Rust workspace passes `clippy -D warnings` and `cargo test`. All four Android native library workflows (`libreader_core.so`, `libllama.so` + Vulkan, `libsherpa-onnx-jni.so`, `libdjvulibre.so`) build end-to-end in GitHub Actions. Native desktop (`eframe`/egui) and iOS SwiftUI shells share the Rust core via FFI. See `PROJECT_STATUS.md` for the full verification matrix.

## Downloads

- **Automatic releases:** Every successful build on `main`, every manual `Build Android APK` run, and every `v*` tag automatically publishes its compiled APKs, desktop archives, iOS archives, and `.sha256` checksums directly to the [Releases page](https://github.com/Agayev033/ReaderEx/releases). `v*` tags create stable versioned releases marked "Latest"; other builds create prereleases tagged `build-<sha>`.
- **Signed release APK + SHA-256:** [Latest Release](https://github.com/Agayev033/ReaderEx/releases/latest) — `app-release.apk` (signed with the `upload` key) plus `.sha256`, with all four native `arm64-v8a` libraries bundled. `app-debug.apk` is included as well.
- **Desktop app (Linux / Windows / macOS):** `readerex-desktop-<platform>.tar.gz` + `.sha256` (`linux-x86_64`, `windows-x86_64`, `macos-arm64`), containing the native `reader-desktop` executable built on the shared Rust core (library management, TXT/MD/HTML/FB2 reading, search, themes, typography, reading progress/ETA). Requires GTK 3 on Linux; no runtime dependencies on Windows/macOS.
- **iOS app:** `readerex-ios-simulator-arm64.tar.gz` + `.sha256` (SwiftUI `ReaderEX.app` for the iOS arm64 simulator), plus `readerex-core-ios-arm64.tar.gz` containing `libreaderex_core_ffi.a` and `readerex.h` for Xcode device builds (`apple/ReaderEX/project.yml`).
- **Linux / Windows / macOS / iOS Rust core archives:** `readerex-core-<platform>.tar.gz` + `.sha256` (`linux-x86_64`, `windows-x86_64`, `macos-arm64`, `ios-arm64`), containing the compiled Rust core libraries and platform native library (`libreader_core.so`, `reader_core_jni.dll`, or `libreader_core.dylib`) where applicable.
- **Debug APK (no signing required):** [Build Android APK workflow](https://github.com/Agayev033/ReaderEx/actions/workflows/android-apk.yml) → **Run workflow** → download the `readerex-debug-apk` artifact.
- Installation instructions and local build prerequisites: `INSTALLATION.md`.

## Capabilities

- **Reading:** EPUB 2/3, PDF, TXT, FB2, MOBI, AZW3, CBZ, DjVu, HTML/Markdown; up to 4-pane parallel split reader, CJK/RTL, custom themes, paginated & scroll modes.
- **Knowledge:** Annotations, auto-saving Markdown + stylus ink notebooks, 1080×1350 PNG quote-card sharing, Wiktionary/Wikipedia HTTPS lookups, downloadable Anki decks and `.apkg` import, SRS flashcards.
- **Local & Cloud AI:** `llama.cpp` GGUF catalog with hardware profiler and optional Vulkan GPU offload, local neural HTTP servers, OpenAI-compatible / Claude / Gemini / OpenCode providers with explicit consent gates.
- **Audio & Accessibility:** Device offline TTS, local neural TTS (Kokoro/Piper), OpenAI & Azure Neural TTS, Parakeet/Whisper WAV dictation, Android Auto `MediaBrowserService`.
- **Sync & Catalogs:** OPDS (OpenSearch, facets, Calibre-Web auth), KOReader progress sync, S3/R2 SigV4, WebDAV, Google Drive / OneDrive PKCE OAuth scaffolding.
- **Localization:** 24 languages, with Turkish, Azerbaijani, Russian, and English pinned first.

## CI & Verification

| Workflow | Checks |
|---|---|
| `ci.yml` | `cargo fmt --check` (advisory), `cargo clippy --workspace --all-targets -- -D warnings`, `cargo test --workspace` |
| `android-apk.yml` | Native `arm64-v8a` `.so` builds, Debug APK, signed Release APK, 73 Robolectric tests, GitHub Release on `v*` tags |
| `multiplatform-rust.yml` | Rust workspace tests & release build, `reader-desktop` app archive, and iOS arm64 core + SwiftUI simulator app build |
| `rust-android-ndk.yml`, `llama-cpp-android.yml`, `sherpa-onnx-android.yml`, `djvulibre-android.yml` | Cross-compiled Android native libraries with SHA-256 checksums |

## Release Signing (Maintainers)

Release APKs are signed with an upload keystore whose key alias is `upload` (see `app/build.gradle.kts`). Generate one locally:

```bash
keytool -genkeypair -storetype PKCS12 -keystore my-upload-key.jks -alias upload \
  -keyalg RSA -keysize 2048 -validity 10000
base64 -w 0 my-upload-key.jks > my-upload-key.jks.base64
```

Add three repository secrets under **Settings → Secrets and variables → Actions**:
- `RELEASE_KEYSTORE_BASE64` — contents of `my-upload-key.jks.base64`
- `STORE_PASSWORD` — keystore password
- `KEY_PASSWORD` — key password (for PKCS12 keystores this must match `STORE_PASSWORD`; use `-storetype JKS` if you need distinct passwords)

Never commit the `.jks` file or plaintext passwords. Pushing a `v*` tag (or dispatching `Build Android APK` with `build_type: release`) builds the signed `app-release.apk`; tag builds automatically publish it to the [Releases page](https://github.com/Agayev033/ReaderEx/releases) together with its `.sha256` checksum.

## Documentation Map

- **Governance & Status:** `AGENTS.md`, `GEMINI.md`, `PROJECT_STATUS.md`, `ROADMAP.md`, `TASKS.md`, `DECISIONS.md`, `CHANGELOG.md`
- **Technical Design & Audits:** `ARCHITECTURE.md`, `REPOSITORY_AUDIT.md`, `DEPENDENCY_AUDIT.md`, `LICENSE_AUDIT.md`, `MIGRATION_STRATEGY.md`, `PLATFORM_SUPPORT.md`
- **Guides & Policies:** `INSTALLATION.md`, `USER_GUIDE.md`, `AI_MODELS.md`, `TRANSLATION.md`, `PRIVACY.md`, `SECURITY.md`, `CONTRIBUTING.md`

## License

**AGPL-3.0-or-later**; upstream copyright notices are preserved and third-party components retain their respective licenses (`LICENSE_AUDIT.md`).
