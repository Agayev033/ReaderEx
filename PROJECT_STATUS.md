# PROJECT_STATUS.md

**Last Updated:** 2026-12-31  
**App Name:** `ReaderEX` (`com.aistudio.openreader.vqmkzr` — package ID kept unchanged for install compatibility)  
**Approved Architecture:** Option A (Rust-first core + UniFFI + native Android Kotlin/Compose shell, `pdfium-render` + Android `PdfRenderer`, `rusqlite`+FTS5+`sqlite-vec`, `llama.cpp`, OpenCode dual-mode)

---

## Verification Status Matrix

| Component | Status | Notes |
|---|---|---|
| Phase 0 Documentation (21 Markdown files) | Completed & Approved | Updated with approved ADRs on 2026-12-21. |
| Phase 1–5 Rust Workspace (`/Cargo.toml`, `/crates/*`, CI) | Implemented *(Not compiled locally)* | 13 crates + `uniffi` glue + JNI C/C++ bridge (`native/readerex_llama/`). `rustc`/`cargo`/NDK not installed in container; built via GitHub Actions. |
| Android Core Database (Room v4) | Compiled & Tested (DAOs + Migrations) | 12 entities (including `notebooks`) with lossless `MIGRATION_1_2`, `MIGRATION_2_3`, `MIGRATION_3_4`, `ReaderRepository`, `Sm2Scheduler`. |
| Document Formats & OPDS (`MobiParser`, `DjvuParser`, `OpdsClient`) | Compiled & Unit-tested (EPUB, FB2, CBZ, MOBI, AZW3, DjVu, OPDS) | Supports `.epub`, `.pdf`, `.fb2`, `.cbz`, `.mobi`, `.azw3`, `.djvu`, `.txt`, `.md`, `.html`; OPDS OpenSearch + facets + Calibre-Web Basic Auth + 5-directory preset catalog. |
| Parallel Split Reader, Notebooks, Ink, Quote PNG & Web Lookup | Compiled & Unit-tested | Up to 4-pane `ParallelReaderScreen`, auto-saving Markdown + stylus ink notebooks, 1080×1350 PNG quote card share, Wiktionary & Wikipedia HTTPS lookups. |
| Multi-Cloud Sync (`KoReaderSyncClient`, `S3SyncClient`, `CloudOAuthSyncClient`, `WebDavSyncClient`) | Compiled & Unit-tested (MD5, SigV4, WebDAV) | KOReader progress sync, S3/R2 SigV4 encrypted backup sync, Google Drive / OneDrive PKCE OAuth2 scaffolding (needs user OAuth Client IDs). |
| Local & Cloud TTS / Parakeet ASR & Android Auto | Compiled & Unit-tested | Device Offline TTS, Local Neural HTTP (`Kokoro`/`Piper`), OpenAI & Azure Neural TTS, Parakeet/Whisper ASR WAV dictation + downloadable voice packs (`LocalVoiceCatalog`), Android Auto MediaBrowserService (`ReaderMediaBrowserService`). |
| Local GGUF Catalog & Hardware Spec Profiler | Compiled & Unit-tested | 15 verified Hugging Face `.gguf` downloads across 4 GB / 6–8 GB / 12+ GB tiers, live RAM/CPU/ABI/Vulkan profiling, `#1 Pick` recommendation, 1-click activate (`native_llama_local` or `llama_server_local`). |
| App Languages & Localization (24 Languages) | Compiled & Tested | Essential pinned first (`tr` Turkish, `az` Azerbaijani, `ru` Russian, `en` English) + 20 global languages, Android `locales_config.xml`, localized resource strings & Translator lists. |
| Downloadable Anki Decks & `.apkg` Importer | Compiled & Unit-tested | 28 curated open-source HTTPS decks across all 24 default languages (`SMenigat`, `coltekin/turkish-idioms`, `jamsinclair/open-anki-jlpt-decks`, `ivankra/hsk30`) + `.apkg` SQLite `collection.anki21`/`collection.anki2`, JSON, CSV, TSV parsers & custom URL downloader. |
| Robolectric Test Suites (13 suites) | Tested (73/73 passed) | Verified locally and in CI via `./gradlew :app:testDebugUnitTest --console=plain` (0 failures, 0 skipped). |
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
- **Verified release pipeline:** Tagged (`v*`) `android-apk.yml` builds all four native libraries, 73/73 Robolectric tests, a signed `app-release.apk`, and calls `multiplatform-rust.yml` to package Linux/Windows/macOS/iOS Rust core archives; `publish-release` attaches all `.apk`, `.tar.gz`, and `.sha256` files to the GitHub Release.

## Remaining External Setup & Known Limitations
1. Run GitHub Actions (`rust-android-ndk.yml`, `llama-cpp-android.yml`) and place compiled `.so` libraries into `app/src/main/jniLibs/arm64-v8a/` so embedded in-app `llama.cpp` runs without an external local server.
2. Provide user credentials/OAuth Client IDs in Settings / `.env` when using Google Drive, OneDrive, S3/R2, KOReader, or cloud AI/TTS providers.
3. Image-only scanned DjVu pages without embedded `TXTa` text chunks still require external conversion or `libdjvulibre` native rendering.
4. Build Desktop/iOS UI shells externally and verify Android APK features on a physical device or streaming emulator.
