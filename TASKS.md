# TASKS.md

**Current Phase:** Phase 1–5 Foundations (Rust workspace authored; Android app compiled & core unit tests passing)

## Phase 0 Tasks — Audit & Architecture
- [x] Inspect local workspace files and available CLI toolchains (`git`, `node`, `npm`, `java`, `gradle`, check `rustc`/`cargo`).
- [x] Research upstream `readest/readest` repository structure, stack, Rust backend, and Tauri plugins via public web sources.
- [x] Audit `readest/readest` license (`AGPL-3.0-or-later`) and `foliate-js` license (`MIT`).
- [x] Evaluate UI framework candidates (Slint, Iced, egui, Flutter + `flutter_rust_bridge`, Tauri 2, Dioxus, Makepad, GPUI, Compose Multiplatform / Native + UniFFI).
- [x] Evaluate Local AI stack (`llama.cpp` / `llama-cpp-2`, Candle, ONNX Runtime / `ort`, Android ARM64/Vulkan constraints).
- [x] Evaluate SQLite/FTS5/Vector search (`rusqlite` vs `sqlx` + `sqlite-vec`).
- [x] Evaluate PDF rendering engines (`pdfium-render` vs `mupdf-sys`).
- [x] Investigate OpenCode server API (`opencode serve` Basic Auth + Console Inference Bearer API).
- [x] Design proposed modular Cargo workspace and phased migration strategy.
- [x] Create all 21 required repository documentation files.
- [x] **GATE:** Human review & approval of Phase 0 architecture (`DECISIONS.md` ADR-001–ADR-006 — Option A approved 2026-12-21).

## Environment Prerequisites (For Full Cross-Platform / Rust Compilation)
- [ ] Initialize Git repository (or fork/clone `https://github.com/readest/readest` preserving git history, copyright headers, and `LICENSE`).
- [ ] Provision Rust toolchain (`rustup`, `rustc`, `cargo`, `clippy`, `rustfmt`) and Android NDK (`arm64-v8a` target) + `cmake`.
- [ ] Run local line-by-line audit of `readest/readest` `Cargo.toml`, `package.json`, `LICENSE`, `tauri.conf.json`, `src-tauri/src/*`, and `packages/foliate-js` to replace web-sourced Phase 0 findings with verified commit-pinned facts.
- [x] Set app brand name to `ReaderEX` (package ID `com.aistudio.openreader.vqmkzr` kept unchanged for update compatibility; maintainer identity still TBD).

## Phase 1–6 Delivered Foundations (2026-12-21)
- [x] Create root Cargo workspace (`/Cargo.toml`) + CI workflow (`.github/workflows/ci.yml`). *(Pending external `cargo` verification.)*
- [x] Implement 13 Rust crates: `platform-core`, `security-core`, `database-core`, `application-core`, `reader-core`, `ai-core`, `model-manager`, `vocabulary-core`, `backup-core`, `opds-core`, `translation-core`, `epub-core`, and `stats-core`. *(Pending external `cargo` verification.)*
- [x] Implement Android Room DB **v3** (11 entities with lossless `MIGRATION_1_2` & `MIGRATION_2_3` for `dictionary_entries` and `chapter_translations`), Keystore `SecureCredentialStore`, `ArchiveSanitizer`, `EpubParser`, `DocumentImporter`, `PdfPageRenderer`, `Sm2Scheduler`, `BookTranslationChunker`, `TranslatedEpubExporter`, `ReaderAppearanceStore`, `ReadingStatsCalculator`, and `VocabDeckSerializer`.
- [x] Implement Android adaptive UI (Library with Continue Reading hero, dynamic shelves/tags/sorting, `BookMetadataDialog` & OPDS 1.2 catalog browser; Reader with margins/paginated columns/quick bookmark toggle/**Original / Translated / Bilingual** view scoped by target language + custom `#RRGGBB` colors + **translated-mode TTS with prev/next sentence skip**; Translator **Quick Text / Full Book** tabs with glossary hint & `.EPUB` export; AI Studio prefills; Knowledge hub with Flashcards + **Anki `.TSV`/`.JSON` deck I/O**, Dictionary, and **searchable Notes**; Statistics with streaks, WPM, labeled 7-day chart & per-book ETA; Settings with **Reader Theme Editor** & JSON import/export + Privacy Dashboard).
- [x] Implement `AiNetworkClient` + `ConsentDialog` (including full-book chapter count & byte payload gate) + `LocalRagEngine` + `TtsManager` (language switching, skip prev/next) + `ExportManager` (AES-256-GCM backup create/preview/restore) + `GgufMetadataParser` + `RecommendedGgufCatalog` (with **Hyoukan** `llama.cpp` + Vulkan refs) + hardened HTTPS-only `OpdsClient`.
- [x] Add `network_security_config.xml` permitting loopback HTTP (`127.0.0.1`/`localhost`) exclusively for local inference servers while keeping remote cleartext disabled.
- [x] Verify Robolectric core, DAO, migration (1→2→3), SM-2, backup preview & iteration bounds, OPDS, EPUB `+` path, FB2, CBZ, Yomitan ZIP dictionary & natural sort, XSS/script/scheme sanitizer, writingMode/ruler/bionic/E-Ink persistence & JSON, chunker/export, EPUB 3 round-trip export, theme store, stats streak/WPM/ETA, book metadata updates, vocab TSV/JSON I/O, TTS CJK & >3200-char chunking + bilingual segments + sleep timer reset, GGUF catalog & SHA-256 pre-check, OCR normalization, bionic stem bolding, and WebDAV IPv6/query URL tests (54/54 passing) and clean Android compilation.
- [x] Add Android **FB2** (`Fb2Parser`) & **CBZ** (`CbzParser` + `CbzViewport`) support + `ACTION_VIEW` filters, **Reader Writing Modes** (`LTR`/`RTL`/`VERTICAL`) with `<ruby>/<rt>` furigana CSS, **Yomitan / Yomichan `.zip`** offline dictionary importer (`YomitanDictionaryParser`), and **bilingual dual-language alternating TTS** + API 26+ word-range highlighting.
- [x] Add latest Readest reading upgrades: **E-Ink** high-contrast theme preset, draggable **Reading Ruler** overlay, **Bionic Reading Stems** toggle (`BionicTextTransformer`), **In-Reader Offline Dictionary Lookup** + `+ Card`, safe `#anchor` footnote navigation, **Quote Share**, and bottom bar **% + remaining minutes ETA**.
- [x] Add **Local GGUF Model Installer** (`LocalModelManager` + `LocalGgufInstallerCard`) for app-private `.gguf` install from device storage or resumable HTTPS URL download with safety checks, free-space check, GGUF header validation, SHA-256 pre-check & verification, active selection, and deletion.
- [x] Add bundled **on-device ML Kit Offline OCR** (`OfflineOcrManager` + Reader OCR bottom sheet for PDF & CBZ pages: Copy, Save Note, Translate, Ask AI).
- [x] Add **WebDAV Encrypted Backup Sync** (`WebDavSyncClient` + `WebDavSyncCard`: HTTPS/loopback-only incl. IPv6 `[::1]`, Keystore password, test/upload/pull-preview merge, Privacy Dashboard logging).
- [x] Add GitHub Actions workflows for external-toolchain builds: `rust-android-ndk.yml` (`cargo-ndk` `arm64-v8a`), `llama-cpp-android.yml` (`llama.cpp` + Vulkan `.so`), and `multiplatform-rust.yml` (Linux/Windows/macOS/iOS Rust core matrix).

## CI / Workflow Repair (2026-12-31)
- [x] Fix `.github/workflows/android-apk.yml` startup_failure (remove invalid `continue-on-error` from reusable workflow call jobs).
- [x] Fix Rust CI clippy failure on Rust 1.101 (`#[unsafe(no_mangle)]` + JNI-only `unsafe_code` lint exception; remove unused `thiserror`).
- [x] Export `ANDROID_NDK_ROOT` alongside `ANDROID_NDK_HOME` in native build workflows.
- [x] Fix `djvulibre-android.yml` autoconf build/host detection and `llama-cpp-android.yml` (Vulkan-Hpp headers, Vulkan 1.1 dynamic dispatch, CLI targets disabled); all four native library workflows pass end-to-end.
- [x] Verify with `actionlint`, local `cargo clippy`/`cargo test`, and GitHub Actions runs on `fix/workflows`.
- [x] Resolve 244 Kotlin compile errors on `main` by implementing the 9 missing app sources (`SpeechEndpointConfig`, `LocalSpeechAndTtsClients`, `NativeLlamaBridge`, `WebLookupClient`, `QuoteCardGenerator`, `MobiParser`, `DjvuParser`) + FileProvider resources; Debug APK and 73/73 Robolectric unit tests pass in `android-apk.yml`.

## Remaining External Setup & Items Requiring External Toolchains
- [x] Push to GitHub and run `android-apk.yml`, `rust-android-ndk.yml`, `llama-cpp-android.yml`, and `multiplatform-rust.yml` (all platforms verified; an earlier macOS arm64 runner-capacity error was transient infrastructure).
- [x] Configure release signing secrets and publish signed `app-release.apk` + checksums on tagged releases; attach Linux/Windows/macOS/iOS Rust core archives to the same GitHub Release.
- [ ] Place compiled `libreaderex_llama.so` / `libllama.so` + `cargo-ndk` `.so` libraries into `app/src/main/jniLibs/arm64-v8a/` (or build with NDK) for zero-server in-app inference.
- [x] Add MOBI / AZW3 / DjVu parsers and 4-pane `ParallelReaderScreen` split-screen reader.
- [x] Add KOReader progress sync, S3/R2 SigV4 sync, Google Drive/OneDrive PKCE OAuth2 clients, OPDS 1.2 OpenSearch/facets, and Wiktionary/Wikipedia lookups.
- [x] Add Local/Cloud Neural TTS (`Kokoro`/`Piper`/OpenAI/Azure), Parakeet/Whisper ASR dictation, Android Auto `ReaderMediaBrowserService`, PNG Quote Card sharing, and auto-saving Notebooks/stylus ink.
- [x] Add 15 direct-download Hugging Face GGUF models with Android hardware spec profiler + `#1 Recommended` tier picker + 1-tap AI provider activation.
- [x] Add 24 default languages (`tr`, `az`, `ru`, `en` essential + top global languages) and 28 directly downloadable internet Anki decks with `.apkg` SQLite import support.
- [x] Implement Desktop (`crates/reader-desktop`, eframe/egui) and iOS (`apple/ReaderEX` SwiftUI + `crates/reader-core-ffi` C ABI) UI shells sharing the Rust core; package them in `multiplatform-rust.yml` and attach to tagged releases (ADR-009).
- [x] Replace placeholder desktop & iOS shells with full functional library/reader/parser/settings/TTS implementations; target iOS 15.0+ (15.8.8 compatible); publish macOS `.app` bundle and ad-hoc signed arm64 `.ipa` directly to Releases.
- [x] Fix PalmDOC LZ77 distance/length decoding, overlapping copies, and MOBI character encoding in `MobiParser.kt`; fix multi-byte secret redaction and SM-2 overflow hardening in Rust core.
- [x] Ship Android-parity tools and Warm Editorial Sanctuary design on desktop and iOS: Translator, AI Studio, SM-2 vocabulary/TSV, reading stats/streaks, OPDS, Wiktionary, KOReader/WebDAV sync, encrypted backup, bionic reading, typography/direction, explicit consent & privacy audit.
- [x] Fix iOS Swift Compression/inflate compile errors so `readerex-ios-arm64-unsigned.ipa` builds directly in CI.
- [x] Verify automatic release publishing to GitHub Releases (signed APKs, desktop archives, macOS `.app`, iOS simulator + `.ipa`, checksums); verify binaries on real devices/hosts.
