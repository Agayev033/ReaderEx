# PROJECT_STATUS.md

**Last Updated:** 2026-12-21  
**Provisional Launcher Label:** `Open Reader` (`com.aistudio.openreader.vqmkzr`) — final branding still TBD  
**Approved Architecture:** Option A (Rust-first core + UniFFI + native Android Kotlin/Compose shell, `pdfium-render` + Android `PdfRenderer`, `rusqlite`+FTS5+`sqlite-vec`, `llama.cpp`, OpenCode dual-mode)

---

## Verification Status Matrix

| Component | Status | Notes |
|---|---|---|
| Phase 0 Documentation (21 Markdown files) | Completed & Approved | Updated with approved ADRs on 2026-12-21. |
| Phase 1–5 Rust Workspace (`/Cargo.toml`, `/crates/*`, CI) | Implemented *(Not compiled)* | 13 crates (`platform-core`, `security-core`, `database-core`, `application-core`, `reader-core`, `ai-core`, `model-manager`, `vocabulary-core`, `backup-core`, `opds-core`, `translation-core`, `epub-core`, `stats-core`) with `#![forbid(unsafe_code)]`. `rustc`/`cargo` not installed in container. |
| Android Core Database (Room v3) | Compiled & Tested (DAOs + Migrations) | 11 entities (added `chapter_translations`) with lossless `MIGRATION_1_2` & `MIGRATION_2_3` + reactive DAOs + `ReaderRepository` + `Sm2Scheduler`. |
| Android Security (`SecureCredentialStore`, `ArchiveSanitizer`, Network Policy, OPDS Policy) | Compiled & Unit-tested (Sanitizer, OPDS) | Android Keystore AES-256-GCM secrets; Zip-Slip/Zip-Bomb/XSS/script stripping verified; `network_security_config.xml` blocks remote cleartext while permitting loopback (`127.0.0.1`/`localhost`); OPDS HTTPS-only & public-address DNS validation. |
| Document Import, OPDS Catalog & Parsing (`EpubParser`, `DocumentImporter`, `PdfPageRenderer`, `OpdsClient`) | Compiled & Unit-tested (OPDS Parser) | SAF import, SHA-256 dedup, EPUB 2/3 OPF/spine parser, native `PdfRenderer`, TXT/MD/HTML support, optional bundled public-domain *Meditations* excerpt, read-only HTTPS OPDS 1.2 catalog browser/downloader (logged to Privacy Dashboard). |
| Reader UI (`ReaderScreen`, `TtsManager`) | Compiled & Unit-tested (TTS splitter) | Distraction-free sandboxed `WebView` (JS/file/content access disabled, CSP enforced) + PDF viewport, Light/Sepia/Dark/AMOLED + **persistent custom `#RRGGBB` theme colors**, font size/spacing/family, horizontal margin slider, Scroll vs. Paginated Columns toggle, quick Bookmark toggle, **Original / Translated / Bilingual** reader mode scoped to a single target language (`preferredTranslationLang`), TOC, delete annotation, in-book search, Translate / Ask AI quote deep links, real Android `TextToSpeech` bar with **translated-mode voice switching**, prev/next sentence skip, sentence counter, speed/timer & missing-voice notice. |
| Translation (`TranslatorScreen`, `BookTranslatorPanel`, `BookTranslationChunker`, `TranslatedEpubExporter`, `AiNetworkClient`) | Compiled & Unit-tested (Chunker + EPUB 3 Export + DAO) | **Quick Text** & **Full Book** tabs: resumable/pausable chapter-by-chapter book translation stored in Room, paragraph-aware chunking, optional **Terminology Glossary** hint for AI providers, explicit Consent Dialog showing remaining chapters & total bytes, Read/Export **`.EPUB` (EPUB 3)**, `.MD`, `.TXT`, priority langs (`az/tr/en/ru/de/zh/ja/es/fr`), DeepL/Google/Azure/Yandex/AI adapters. |
| AI Studio & OpenCode (`AiStudioScreen`, `LocalRagEngine`) | Compiled & Unit-tested (RAG) | Prefill support from Reader quotes, spoiler-aware RAG (`Position`/`Chapter`/`Full Book`) with verified chapter citations, Ollama, OpenCode Local (`opencode serve`, Basic Auth — no `/shell`), OpenCode Cloud Inference, Claude, Gemini, OpenAI, OpenRouter. |
| Knowledge Hub (`VocabularyScreen`, `VocabDeckSerializer`) | Compiled & Unit-tested (SM-2, TSV/JSON Deck, DictionaryDao) | 3 tabs: SM-2 Flashcards deck + CRUD (`Sm2Scheduler`) + **Anki `.TSV` / `.JSON` import & export**, offline Dictionary (TSV/JSON import, live search, save-to-flashcards), and searchable cross-book Notes browser. |
| Library & Organization (`LibraryScreen`, `BookMetadataDialog`) | Compiled & Unit-tested (DAO updates) | **Continue Reading** hero card, dynamic shelf & Finished filter chips, sort menu (Recent/Title/Progress/Shortest/Longest), tag search, and metadata editor (title, author, shelf, tags, cover accent color, finished toggle). |
| Statistics (`StatsScreen`, `ReadingStatsCalculator`) | Compiled & Unit-tested (Streak/WPM/ETA) | Real Room-backed metrics: reading streak with yesterday grace day, active days (last 7), estimated WPM pace, labeled 7-day bar chart, and per-book progress & ETA breakdown. |
| Settings, Theme Editor, Encrypted Backup, GGUF Inspector/Catalog & Privacy Dashboard | Compiled & Unit-tested (Crypto, Preview, Theme Store, GGUF) | Persistent **Reader Theme Editor** (custom `#RRGGBB` bg/fg/accent colors + live swatch preview + `.JSON` import/export via `ReaderAppearanceStore`), Keystore provider config + connection test, MD/TXT/JSON annotation export, AES-256-GCM PBKDF2 encrypted backup **create, preview counts, & restore merge**, 24-byte Local GGUF Model Inspector, **Recommended GGUF Models** (Hy-MT3, TranslateGemma, Qwen, Aya Expanse, Llama) with device RAM fit badges + **Hyoukan** ecosystem links, live network audit log. |
| Adaptive Icon & Bundled Fonts | Compiled | Custom open-book adaptive icon + mipmap PNGs; bundled `Literata`, `Plus Jakarta Sans`, `JetBrains Mono`. |
| Robolectric Tests (6 suites) | Tested (27/27 passed) | `OpenReaderCoreUnitTest`, `OpenReaderDatabaseAndCatalogTest`, `OpenReaderFullBookAndGgufTest`, `OpenReaderEpubAndThemeTest`, `OpenReaderLibraryAndStatsTest`, `OpenReaderVocabAndTtsTest` covering sanitizer, RAG, crypto, GGUF header & catalog, SM-2, OPDS, full-book chunker/export, EPUB 3 round-trip export (`EpubParser`), theme persistence/JSON validation, stats streak/WPM/ETA, book metadata updates, vocab TSV/JSON round-trip, TTS sentence splitting, DAOs, and migrations 1→2→3. |
| On-Device Verification (Emulator/ADB) | Not yet verified | No emulator/ADB in agent container. |
| Windows / Linux / macOS / iOS builds | Not started | Requires external multi-platform CI runners + Rust toolchain. |

---

## Next Recommended Actions (Outside This Container)
1. Initialize Git repository (or merge into cloned `readest/readest` fork preserving `LICENSE` / AGPL-3.0-or-later notices).
2. Run `cargo fmt --check`, `cargo clippy --workspace`, `cargo test --workspace` on a machine with Rust (`stable`).
3. Verify Android app interactively on a real device/streaming emulator (full-book translation with Ollama/`opencode serve`/cloud provider, bilingual reader toggle, OPDS download, GGUF header inspector, backup preview/restore, TTS playback).
4. Proceed with Rust native `llama.cpp` + Vulkan backend (following Hyoukan's pattern), `epub-engine`, `pdf-engine` (`pdfium-render`), and UniFFI bindings.
