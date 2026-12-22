# CHANGELOG.md

All notable changes to this repository will be documented in this file.
Format follows [Keep a Changelog](https://keepachangelog.com/).

## [Unreleased] — Phase 1 Foundation & Android App (2026-12-21)

### Added
- Approved Phase 0 ADRs (ADR-001 through ADR-006, Option A Rust-first + UniFFI + native Compose shell, `pdfium-render`).
- Added Phase 1 Rust workspace (`/Cargo.toml`, `platform-core`, `security-core`, `database-core`, `application-core`, `.github/workflows/ci.yml`) with `#![forbid(unsafe_code)]`. *(Not compiled in container due to missing `rustc`/`cargo`.)*
- Implemented functional native Android app (`Open Reader`, `com.aistudio.openreader.vqmkzr`):
  - Offline-first Room persistence (9 tables), Android Keystore AES-256-GCM `SecureCredentialStore`, Zip-Slip/XSS `ArchiveSanitizer`.
  - Real SAF import (EPUB 2/3, PDF, TXT, MD, HTML) with SHA-256 duplicate detection and optional bundled public-domain excerpt.
  - Distraction-free sandboxed WebView + native `PdfRenderer` reader with themes (Paper/Sepia/Night/AMOLED), typography controls, TOC, in-book search, highlights/notes, and Android `TextToSpeech` playback bar.
  - Multi-provider `AiNetworkClient` (Claude, Gemini, OpenAI, OpenRouter, Ollama, OpenCode Cloud Inference & local `opencode serve` without `/shell`, DeepL, Google, Azure, Yandex) protected by explicit `ConsentDialog` and `Privacy Dashboard`.
  - Spoiler-aware `LocalRagEngine`, SM-2 Vocabulary review deck, Statistics Canvas chart, MD/TXT/JSON export, and AES-256-GCM encrypted backup.
  - Custom adaptive launcher icon and bundled `Literata`, `Plus Jakarta Sans`, `JetBrains Mono` fonts.
  - Robolectric unit tests (`OpenReaderCoreUnitTest`).
- Added Rust crates `reader-core`, `ai-core`, and `model-manager` (pure-Rust GGUF binary header parser & 12 GB Android RAM estimator) to `/Cargo.toml`. *(Pending external `cargo` verification.)*
- Upgraded Android app to Room DB schema v2 with lossless `MIGRATION_1_2` for `dictionary_entries`.
- Added offline Dictionary tab (TSV/JSON import, live search, save-to-flashcards) and cross-book Notes tab to Knowledge hub (`VocabularyScreen`).
- Added encrypted backup Restore flow (SAF → passphrase → merge vocab/annotations) and real 24-byte Local GGUF Model Inspector (`GgufMetadataParser`) reading device RAM via `ActivityManager`.
- Wired Reader horizontal margins slider, Scroll/Paginated Columns mode toggle, delete annotation, and Translate / Ask AI quote deep links.
- Added `network_security_config.xml` permitting cleartext HTTP strictly for `127.0.0.1` and `localhost` (enabling local Ollama / `opencode serve` on Android 9+) while keeping remote cleartext disabled.
- Added HTTPS-only OPDS 1.2 catalog browser and downloader (`OpdsClient`, `OpdsCatalogSheet`) with curated public-domain feeds, redirect/private-IP guards, single-lookup DNS validation, byte limits, SHA-256 dedup, and Privacy Dashboard audit logging.
- Added two-step encrypted backup Restore Preview dialog (`ExportManager.inspectBackup`) showing matching local book/annotation/vocab counts before merging into Room.
- Added quick Bookmark toggle button to `ReaderScreen` top bar persisting real `bookmark` annotations for the current chapter or PDF page.
- Extracted pure `Sm2Scheduler` and added Rust crates `vocabulary-core`, `backup-core`, and `opds-core` to `/Cargo.toml` (`#![forbid(unsafe_code)]`; pending external `cargo` verification).
- Added `OpenReaderDatabaseAndCatalogTest` (Robolectric): `Sm2Scheduler`, backup preview counts, OPDS URL policy & Atom parser, `DictionaryDao`, and Room `MIGRATION_1_2` verification (11/11 total tests passing).
- Added full-book translation workflow (`chapter_translations` Room v3 + lossless `MIGRATION_2_3`, `BookTranslationChunker`, `BookTranslatorPanel`, **Quick Text / Full Book** tabs in `TranslatorScreen`): resumable/pausable chapter-by-chapter translation, paragraph-aware chunking, explicit Consent Dialog showing chapter count & byte payload, `.MD`/`.TXT` export, and **Original / Translated / Bilingual** reader mode in `ReaderScreen`.
- Added `RecommendedGgufCatalog` inside `SettingsScreen` and `AI_MODELS.md` with verified compact GGUF families (Hy-MT3 1.8B/7B, Llama 3.2 3B, Qwen 3/2.5 4B/8B, TranslateGemma 4B, Aya Expanse 8B), live device RAM fit pills, and **Hyoukan** (`PineappleTwilight/hyoukan` & `ZenVinny/hyoukan` `llama.cpp` + Vulkan) ecosystem links.
- Added Rust crate `translation-core` to `/Cargo.toml` (`#![forbid(unsafe_code)]`; pending external `cargo` verification).
- Added `OpenReaderFullBookAndGgufTest` (Robolectric): chunker grouping/splitting, HTML escaping, Markdown/TXT export order, GGUF RAM fit & HTTPS links, `MIGRATION_2_3`, and `ChapterTranslationDao` cascade delete.
- Added `TranslatedEpubExporter` and binary SAF `.epub` export in `BookTranslatorPanel` / `TranslatorScreen` / `MainActivity` (uncompressed `mimetype` first per EPUB OCF 3.x, `META-INF/container.xml`, `OEBPS/content.opf`, `OEBPS/nav.xhtml`, XML-escaped chapter XHTML).
- Added persistent `ReaderAppearanceStore` and **Reader Theme Editor** in `SettingsScreen` (custom `#RRGGBB` bg/fg/accent colors, live swatch preview, validation, and `.JSON` theme import/export).
- Added optional **Terminology Glossary** hint for full-book AI translation (`AiNetworkClient` + `BookTranslatorPanel`) and `preferredTranslationLang` scoping in `ReaderScreen` so chapters are never mixed across target languages.
- Added Rust crate `epub-core` (12th crate) to `/Cargo.toml` (`#![forbid(unsafe_code)]`; pending external `cargo` verification).
- Added `OpenReaderEpubAndThemeTest` (Robolectric): EPUB 3 `mimetype` ordering + `EpubParser` round-trip/XSS escaping check and `ReaderAppearanceStore` persistence + JSON validation (21/21 total tests passing).
- Added **Library Organization**: `Continue Reading` hero card, dynamic shelf & `Finished` filter chips, sort dropdown (`Recent`, `Title A–Z`, `Progress`, `Shortest`, `Longest`), tag search, and `BookMetadataDialog` (edit title, author, shelf, comma-separated tags, cover accent color swatch, and finished flag) backed by `ReaderRepository.updateBookMetadata`.
- Added `ReadingStatsCalculator` and upgraded `StatsScreen` with reading streak (with yesterday grace day), active days (last 7), estimated WPM pace, weekday-labeled 7-day bar chart, and per-book progress & ETA breakdown.
- Added Rust crate `stats-core` (13th crate) to `/Cargo.toml` (`#![forbid(unsafe_code)]`; pending external `cargo` verification).
- Added `OpenReaderLibraryAndStatsTest` (Robolectric): streak grace handling, WPM/ETA/sorting calculations, and `BookDao` metadata updates (24/24 total tests passing).
- Added `VocabDeckSerializer` with **Anki-compatible `.TSV` and versioned `.JSON` flashcard deck import/export** in `VocabularyScreen` (deduplicated, preserves SM-2 stats in JSON, sanitizes tabs/newlines in TSV).
- Added live search bar to the **Notes** tab in `VocabularyScreen` filtering by quote, note, book title, and style.
- Upgraded `TtsManager` and `ReaderScreen` TTS bar with `skipPrevious()`, `skipNext()`, sentence counter, `setLanguageTag(...)` with missing-voice notices, and **translated-mode narration** (reads the active translated chapter in its target language when in Translated view).
- Added `OpenReaderVocabAndTtsTest` (Robolectric): TSV/JSON round-trip & sanitization, SM-2 preservation, bad-format rejection, and `TtsManager.splitSentences` (27/27 total tests passing).
- Added `.github/workflows/android-apk.yml` (GitHub Actions APK compiler): runs Robolectric tests, installs Android SDK 37, decodes/generates `debug.keystore`, compiles downloadable `readerex-debug-apk` (+ `.sha256`), supports optional signed `release` APK via repository secrets, and attaches APKs to GitHub Releases on `v*` tags. Updated `INSTALLATION.md`.
- Renamed app across `strings.xml`, `metadata.json`, `settings.gradle.kts`, and CI artifacts to **`ReaderEX`** (package ID `com.aistudio.openreader.vqmkzr` preserved for install compatibility).
- Added **FB2 (`.fb2`)** (`Fb2Parser`, DTD disabled & HTML escaped) and **CBZ (`.cbz`)** (`CbzParser` with natural numeric page sorting, Zip-Slip caps, and downsampled decoding + `CbzViewport`) book format support across `DocumentImporter`, `LibraryScreen`, `ReaderScreen`, `ReadingStatsCalculator`, and full-book translator exclusion filters.
- Added **Reader Writing Modes** (`LTR`, `RTL`, `VERTICAL`) persisted and JSON round-tripped in `ReaderAppearanceStore`, applied in `SandboxedHtmlViewport` with `dir="rtl"`, `writing-mode: vertical-rl`, and `<ruby>/<rt>` furigana CSS, plus style sheet chips.
- Added **Yomitan / Yomichan `.zip`** offline dictionary importer (`YomitanDictionaryParser`) enforcing `ArchiveSanitizer` limits and flattening structured glossary nodes, wired into `ReaderRepository`, `ReaderViewModel`, `VocabularyScreen`, and `MainActivity`.
- Added **bilingual dual-language alternating TTS** (`TtsManager.buildBilingualSegments` / `startBilingualReading` + `"Read Bilingual"` button in `ReaderScreen`) and **API 26+ word-range highlighting** (`onRangeStart` + `AnnotatedString` highlight).
- Added `OpenReaderFormatsAndCjkTest` (Robolectric, 6 tests) — total verified Robolectric suite count is now **33/33 passing** across 7 suites.
- Added **Local GGUF Model Installer** (`LocalModelManager`, `LocalGgufInstallerCard`) in `SettingsScreen` / `ReaderViewModel` / `MainActivity`: installs `.gguf` weights into app-private storage from device file picker or resumable public HTTPS URLs (with `OpdsUrlPolicy` SSRF/redirect guards, free-space checks, 24-byte GGUF header validation, optional SHA-256 verification, Privacy Dashboard logging, active model selection, and delete). Note: does not run embedded neural inference yet.
- Added `ReaderExModelInstallerTest` (Robolectric, 5 tests) — total verified Robolectric suite count is now **38/38 passing** across 8 suites.
- Added bundled **on-device ML Kit Offline OCR** (`com.google.mlkit:text-recognition:16.0.1`, `OfflineOcrManager`) for scanned PDF and CBZ comic pages inside `ReaderScreen` (Copy, Save Note, Translate, Ask AI — zero network calls).
- Added **WebDAV Encrypted Backup Sync** (`WebDavSyncClient`, `WebDavSyncCard`) in `SettingsScreen` / `ReaderViewModel` / `MainActivity` (HTTPS remote + loopback HTTP only, passwords stored solely in Android Keystore, Privacy Dashboard logging, pulls directly into the encrypted backup Preview Restore dialog).
- Added 3 GitHub Actions workflows ready to run on GitHub: `.github/workflows/rust-android-ndk.yml` (`cargo-ndk` ARM64), `.github/workflows/llama-cpp-android.yml` (`llama.cpp` + Vulkan `arm64-v8a` `.so`), and `.github/workflows/multiplatform-rust.yml` (Linux/Windows/macOS/iOS Rust core matrix).
- Added `ReaderExOcrAndWebDavTest` (Robolectric, 3 tests) — total verified Robolectric suite count is now **41/41 passing** across 9 suites.

### Fixed
- Eliminated leading whitespace before `<?xml version="1.0" encoding="UTF-8"?>` in `TranslatedEpubExporter`'s generated `content.opf`, `nav.xhtml`, and chapter XHTML files caught by `EpubParser` round-trip testing.
- Fixed Read Aloud in `ReaderScreen` speaking the original source chapter instead of the active translated chapter when viewing a book in Translated mode.

## [0.0.0-phase0] — Phase 0 (2026-12-21)

### Added
- Completed Phase 0 architecture, licensing, dependency, UI framework, AI stack, OpenCode, and platform audit.
- Created all 21 required repository governance, audit, and policy Markdown documents.
