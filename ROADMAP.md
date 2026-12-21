# ROADMAP.md

Development follows strict sequential phase gates. Each phase must be buildable and testable before proceeding to the next. No phase is marked complete based on UI mockups or unverified code.

| Phase | Scope | Key Deliverables | Status |
|---|---|---|---|
| **Phase 0** | Repository, Licensing & Architecture Audit | Audit Readest, license, deps, UI frameworks, AI stacks, OpenCode; design Cargo workspace & migration strategy; create 21 repo docs. | **Complete (Awaiting Approval)** |
| **Phase 1** | Rust Workspace & Cross-Platform Foundation | Clone/verify Readest locally; initialize Cargo workspace; implement `platform-core`, `security-core`, `database-core` (`rusqlite` + FTS5 + migrations), `application-core`, tracing/errors, FFI/IPC harness, CI workflow. | Pending Approval |
| **Phase 2** | Library & Reading Engine | `library-core`, `metadata-engine`, `document-engine`, `epub-engine`, `pdf-engine` (with sandboxed `foliate-js` bridge); folder discovery, covers, series, tags, search, reading positions, paginated/scroll/vertical/two-page modes, themes. | Not Started |
| **Phase 3** | Annotations, Dictionaries & Knowledge Management | `annotation-core`, `dictionary-core`, `vocabulary-core`, `knowledge-core`; highlights, colors, underline/strikethrough, linked notes, stable passage anchors (CFI), Yomitan/RDICT/offline dictionaries, spaced repetition, MD/TXT/JSON export. | Not Started |
| **Phase 4** | Translation Subsystem | `translation-core`, `translation-providers`; word/sentence/paragraph/chapter, side-by-side & inline, caching, cancellation, progress, history, vocab linking; DeepL, Google, Azure, Yandex, local models; priority langs (az, tr, en, ru, de, zh, ja, es, fr). | Not Started |
| **Phase 5** | Local AI & GGUF Inference | `ai-core`, `ai-local`, `model-manager`, `ai-rag`; `llama.cpp` (`llama-cpp-2`) primary backend + pluggable trait (Candle/ONNX evaluation); GGUF import/download/verify/delete, RAM estimates (12 GB Android target), CPU + optional Vulkan, spoiler-aware RAG (`sqlite-vec` + FTS5). | Not Started |
| **Phase 6** | Cloud AI, Routing & OpenCode | `ai-cloud`, `ai-routing`; Claude, Gemini, OpenAI, OpenRouter, Ollama, OpenAI-compatible, OpenCode (both Console Inference API and local `opencode serve`); streaming, cancellation, explicit privacy consent gates, Privacy Dashboard. | Not Started |
| **Phase 7** | Audio/TTS, PDF/OCR & Accessibility | `audio-core`, `ocr-core`; OS TTS bridges (Android TextToSpeech + MediaSession foreground service, Windows WinRT, Linux speech-dispatcher, Apple AVFoundation), word/sentence highlighting, sleep timer, bilingual narration, offline OCR with page coords, TalkBack/VoiceOver/AT-SPI. | Not Started |
| **Phase 8** | Sync & Encrypted Backup | `sync-core`, `backup-core`; Calibre Content Server, OPDS, WebDAV, Local Wi-Fi, Google Drive, Dropbox, OneDrive, Syncthing; incremental encrypted backup, checksums, restore preview, conflict resolution. Zero auto-uploads. | Not Started |
| **Phase 9** | Advanced Platform Features | Android (SAF, Keystore, WorkManager, widgets, share intents, Quick Settings), Windows (DPAPI/CredMan, associations, HiDPI), Linux (Wayland/X11, portals, Secret Service), macOS/iOS (Keychain, Files, Apple Silicon). | Not Started |
| **Phase 10** | Security, Performance & Releases | Full unsafe/FFI audit, fuzzing archive/EPUB parsers, low-memory & large-GGUF benchmarks, reproducible CI builds, GitHub release artifacts, issue/PR templates, license compliance scan. | Not Started |

## Platform Priority Order
1. **Tier 1 (Initial focus):** Android (ARM64), Windows (x86_64, ARM64), Linux (x86_64, ARM64).
2. **Tier 2 (Architecture-ready, follow-up verification):** macOS (Apple Silicon, Intel), iOS (ARM64).
