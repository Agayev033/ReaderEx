# PROJECT_STATUS.md

**Last Updated:** 2027-01-01
**App Name:** `ReaderEX` (`com.aistudio.openreader.vqmkzr` — package ID kept unchanged for install compatibility)  
**Approved Architecture:** Option A (Rust-first core + UniFFI + native Android Kotlin/Compose shell, `pdfium-render` + Android `PdfRenderer`, `rusqlite`+FTS5+`sqlite-vec`, `llama.cpp`, OpenCode dual-mode); ADR-009 desktop (`eframe`/egui) + iOS (SwiftUI + C ABI staticlib) shells sharing the Rust core

---

## Verification Status Matrix

| Component | Status | Notes |
|---|---|---|
| Phase 0 Documentation (21 Markdown files) | Completed & Approved | Updated with approved ADRs on 2026-12-21. |
| Phase 1–5 Rust Workspace (`/Cargo.toml`, `/crates/*`, CI) | Compiled & Tested | 16 crates (including `reader-desktop` and `reader-core-ffi`) + `uniffi` glue + JNI C/C++ bridge (`native/readerex_llama/`). `cargo fmt --check`, `cargo clippy --workspace --all-targets -- -D warnings`, `cargo test --workspace`, and `cargo build --workspace --release` pass locally. |
| Android Core Database (Room v4) | Compiled & Tested (DAOs + Migrations) | 12 entities (including `notebooks`) with lossless `MIGRATION_1_2`, `MIGRATION_2_3`, `MIGRATION_3_4`, `ReaderRepository`, `Sm2Scheduler`. |
| Document Formats & OPDS (`MobiParser`, `DjvuParser`, `OpdsClient`) | Compiled & Unit-tested (EPUB, FB2, CBZ, MOBI, AZW3, DjVu, OPDS) | Supports `.epub`, `.pdf`, `.fb2`, `.cbz`, `.mobi`, `.azw3`, `.djvu`, `.txt`, `.md`, `.html`; OPDS OpenSearch + facets + Calibre-Web Basic Auth + 5-directory preset catalog. |
| Parallel Split Reader, Notebooks, Ink, Quote PNG & Web Lookup | Compiled & Unit-tested | Up to 4-pane `ParallelReaderScreen`, auto-saving Markdown + stylus ink notebooks, 1080×1350 PNG quote card share, Wiktionary & Wikipedia HTTPS lookups. |
| Multi-Cloud Sync (`KoReaderSyncClient`, `S3SyncClient`, `CloudOAuthSyncClient`, `WebDavSyncClient`) | Compiled & Unit-tested (MD5, SigV4, WebDAV) | KOReader progress sync, S3/R2 SigV4 encrypted backup sync, Google Drive / OneDrive PKCE OAuth2 scaffolding (needs user OAuth Client IDs). |
| Local & Cloud TTS / Parakeet ASR & Android Auto | Compiled & Unit-tested | Device Offline TTS, Local Neural HTTP (`Kokoro`/`Piper`), OpenAI & Azure Neural TTS, Parakeet/Whisper ASR WAV dictation + downloadable voice packs (`LocalVoiceCatalog`), Android Auto MediaBrowserService (`ReaderMediaBrowserService`). |
| Local GGUF Catalog & Hardware Spec Profiler | Compiled & Unit-tested | 15 verified Hugging Face `.gguf` downloads across 4 GB / 6–8 GB / 12+ GB tiers, live RAM/CPU/ABI/Vulkan profiling, `#1 Pick` recommendation, 1-click activate (`native_llama_local` or `llama_server_local`). |
| App Languages & Localization (24 Languages) | Compiled & Tested | Essential pinned first (`tr` Turkish, `az` Azerbaijani, `ru` Russian, `en` English) + 20 global languages, Android `locales_config.xml`, localized resource strings & Translator lists. |
| Downloadable Anki Decks & `.apkg` Importer | Compiled & Unit-tested | 28 curated open-source HTTPS decks across all 24 default languages (`SMenigat`, `coltekin/turkish-idioms`, `jamsinclair/open-anki-jlpt-decks`, `ivankra/hsk30`) + `.apkg` SQLite `collection.anki21`/`collection.anki2`, JSON, CSV, TSV parsers & custom URL downloader. |
| Robolectric Test Suites (13 suites) | Tested (75/75 passed) | Verified in CI via `./gradlew :app:testDebugUnitTest --console=plain` (0 failures, 0 skipped); includes PalmDOC LZ77/UTF-16LE and backup salt/IV regression tests. |
| On-Device Verification (Emulator/ADB) | Not yet verified | No emulator/ADB in agent container. |

---

## CI / Workflow Repair (2026-12-31, branch `fix/workflows`)
- **Fixed:** `android-apk.yml` startup failure caused by `continue-on-error` on reusable workflow call jobs (invalid per GitHub Actions syntax); optional native builds are now tolerated via `build-apk`'s `if: !cancelled()`.
- **Fixed:** Rust CI (`ci.yml`, `rust-android-ndk.yml`) clippy/test failure from `#[no_mangle]` under `unsafe_code = "forbid"` on Rust 1.101: JNI exports now use `#[unsafe(no_mangle)]` with the `unsafe_code` exception scoped to `crates/reader-core-jni/Cargo.toml`; unused `thiserror` removed from `crates/reader-core`.
- **Fixed (native toolchain workflows):** `djvulibre-android.yml` now exports `CC_FOR_BUILD=gcc`, `build_alias`/`host_alias`, and clears `ac_cv_*` so autoconf cross-compiles reliably on hosted runners. `llama-cpp-android.yml` clones the Vulkan-Hpp header set matching the NDK's `VK_HEADER_VERSION`, routes `vkGetPhysicalDeviceFeatures2` through the dynamic dispatcher (Android `libvulkan.so` only exports Vulkan 1.0), and disables CLI/tool targets so only shared libraries are built. All four native workflows (`rust-android-ndk.yml`, `sherpa-onnx-android.yml`, `djvulibre-android.yml`, `llama-cpp-android.yml`) pass end-to-end.
- **Fixed (missing Kotlin app sources):** Implemented the 9 uncommitted classes/symbols referenced by app sources and tests — `SpeechEndpointConfig`/`TtsEngineMode`, `LocalSpeechAndTtsClients`, `NativeLlamaBridge`, `WebLookupClient`/`WebLookupEntry`, `QuoteCardGenerator` (+ `FileProvider` manifest entry; preserved existing `res/xml/file_paths.xml` paths), `MobiParser`, and `DjvuParser`. All follow existing `OpdsUrlPolicy`/`ArchiveSanitizer` SSRF, Zip Slip, and size-limit invariants.
- **Verified:** `actionlint` clean on all 7 workflows; local `cargo clippy --workspace --all-targets -- -D warnings` and `cargo test --workspace` pass; GitHub Actions `ci.yml`, all four native library workflows, and `android-apk.yml` (`build_type=debug`, `run_tests=true` → Debug APK + 73 Robolectric tests) pass on `fix/workflows`.
- **Multiplatform verification:** `multiplatform-rust.yml` passes on Linux, Windows, and macOS + iOS arm64 (`aarch64-apple-ios` check). The macOS job initially hit a transient GitHub-hosted runner-capacity error; its retry passed cleanly in 1m16s.
- **Release signing & README:** `README.md` refreshed with current status/features/CI/release instructions; generated an `upload`-alias Android keystore (PKCS12) and configured `RELEASE_KEYSTORE_BASE64`, `STORE_PASSWORD`, and `KEY_PASSWORD` repository secrets so tagged (`v*`) builds publish a signed `app-release.apk` + `.sha256` to the GitHub Releases page. `*.jks` added to `.gitignore`.
- **Verified release pipeline:** Every successful `main` push, `workflow_dispatch` run, and `v*` tag in `android-apk.yml` builds all four native libraries, 75/75 Robolectric tests, a signed `app-release.apk`, and calls `multiplatform-rust.yml` to package Linux/Windows/macOS desktop and iOS archives; `publish-release` automatically creates/updates a GitHub Release (`v*` = stable "Latest", other builds = `build-<sha>` prerelease) with all `.apk`, `.tar.gz`, and `.sha256` files.

## Cross-Platform Shells & Bug Fixes (2027-01-01)
- **Fixed Windows release packaging:** `multiplatform-rust.yml` now copies `target/release/reader_core.dll` (the cdylib name from `crates/reader-core-jni/Cargo.toml` is `reader_core`) with a fallback to `reader_core_jni.dll`, resolving the `cp: cannot stat 'target/release/reader_core_jni.dll'` failure that blocked release attachment.
- **Fixed Android native artifact selection:** `android-apk.yml` now downloads only the four `arm64-v8a` native artifacts when populating `jniLibs`, so host desktop `libreader_core.so` (x86_64/arm64 macOS) cannot leak into the Android APK.
- **Fixed `MobiParser` PalmDOC LZ77 decoding:** corrected the 14-bit distance/length pair layout (`11-bit distance`, `3-bit length + 3`), implemented overlapping sliding-window copies instead of repeating one byte, honored MOBI `encoding` (UTF-16LE / UTF-8 / CP1252) for compressed records, and added a Robolectric regression test (`mobiParser_decodesPalmdocLz77OverlappingCopiesAndUtf16Le`).
- **Hardened Rust core:** `security-core::redact_secret` no longer panics on multi-byte UTF-8 secrets; `vocabulary-core::compute_next_sm2` clamps non-finite/extreme ease factors and uses saturating arithmetic.
- **Desktop shell (`crates/reader-desktop`):** eframe/egui app on Linux/Windows/macOS using `reader-core`, `stats-core`, and `security-core`; packaged as `readerex-desktop-<platform>.tar.gz` + `.sha256`.
- **iOS shell (`apple/ReaderEX`, `crates/reader-core-ffi`):** C ABI `staticlib` + SwiftUI app (`project.yml`, `Info.plist`, bridging header, `ReaderBridge.swift`, `ContentView.swift`) with scroll progress & ETA from the Rust core; packaged as `readerex-core-ios-arm64.tar.gz` and `readerex-ios-simulator-arm64.tar.gz`.

## Remaining External Setup & Known Limitations
1. Place compiled `.so` libraries into `app/src/main/jniLibs/arm64-v8a/` so embedded in-app `llama.cpp` runs without an external local server.
2. Provide user credentials/OAuth Client IDs in Settings / `.env` when using Google Drive, OneDrive, S3/R2, KOReader, or cloud AI/TTS providers.
3. Image-only scanned DjVu pages without embedded `TXTa` text chunks still require external conversion or `libdjvulibre` native rendering.
4. Desktop/iOS shells cover library/TXT/MD/HTML/FB2 reading, search, themes, typography, and progress/ETA; rich formats (EPUB/PDF/CBZ/MOBI/DjVu), local GGUF, TTS, and cloud sync remain Android-only. iOS device signing requires a user Apple Developer team; the CI builds the unsigned arm64 simulator `.app`.
5. Verify Android APK and desktop/iOS binaries on real devices/hosts.
