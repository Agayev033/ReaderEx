# MIGRATION_STRATEGY.md

**Goal:** Incrementally evolve `readest/readest` into a Rust-first, cross-platform AI reading ecosystem without breaking working reading functionality or losing license compliance.

---

## Guiding Rules
1. **Strangler-fig pattern, not big-bang rewrite.** Move one bounded domain at a time behind stable Rust interfaces.
2. **Preserve `foliate-js` reading quality.** Keep EPUB/MOBI/AZW3/FB2/CBZ rendering inside a sandboxed WebView until (or unless) an equal-or-better native renderer is proven.
3. **Never maintain duplicate business logic** across Kotlin, Swift, and TypeScript once the Rust crate for that domain lands.
4. **Every phase must ship green builds and tests** before starting the next.

---

## Step-by-Step Migration Sequence

### Stage 0 — Pre-Migration Pinning (Before Phase 1 Coding)
- Clone/fork `readest/readest` at an explicit pinned commit SHA into a Git-initialized repository.
- Preserve git history, `LICENSE`, copyright headers, and `packages/foliate-js` submodule.
- Run baseline builds of unmodified Readest (verify existing desktop/web/Android baseline).
- Replace web-sourced findings in `REPOSITORY_AUDIT.md` and `DEPENDENCY_AUDIT.md` with exact file-verified facts.

### Stage 1 — Foundation (`Phase 1`)
- Establish root Cargo workspace alongside Readest (`crates/*`), without breaking `src-tauri/`.
- Build `application-core`, `platform-core`, `security-core`, `database-core` (`rusqlite` + FTS5).
- Add UniFFI (Option A) or Tauri IPC bridge (Option B) thin facade.
- Set up Readest DB import path (reading existing Turso/SQLite/annotation JSON exports) so no user data is lost.

### Stage 2 — Library & Reader State (`Phase 2`)
- Migrate `libraryStore`, `readerStore`, `bookDataStore`, sorting/filtering, and directory scanning (`dir_scanner.rs`) into `library-core`, `metadata-engine`, `reader-core`.
- Implement `document-engine` + `epub-engine` (sanitized resource serving, TOC, plain-text extraction for search/TTS/RAG).
- Wire sandboxed `foliate-js` viewer to read chapters/themes/positions from Rust; integrate `pdf-engine`.

### Stage 3 — Knowledge & Annotations (`Phase 3`)
- Migrate highlights, colors, notes, CFI anchors, and notebook export into `annotation-core` + `knowledge-core`.
- Port dictionary import (Yomitan/RDICT) to `dictionary-core`; add `vocabulary-core` with spaced repetition.

### Stage 4 — Translation (`Phase 4`)
- Replace JS translation services with `translation-core` + `translation-providers` (DeepL, Google, Azure, Yandex, local stub/adapter).
- Add persistent translation cache, cancellation tokens, progress streams, and side-by-side parallel book mapping.

### Stage 5 — Local AI & RAG (`Phase 5`)
- Introduce `ai-core`, `model-manager`, `ai-local` (`llama-cpp-2`), and `ai-rag` (`sqlite-vec` + FTS5).
- Keep AI crates feature-gated so core reading builds stay small and fast.

### Stage 6 — Cloud AI, Routing & OpenCode (`Phase 6`)
- Add `ai-cloud` (Claude, Gemini, OpenAI, OpenRouter, Ollama, OpenAI-compatible, OpenCode dual-mode) and `ai-routing`.
- Wire `security-core::ConsentGate` + Privacy Dashboard before enabling outbound cloud book requests.

### Stage 7 — Audio, OCR & Accessibility (`Phase 7`)
- Wrap Readest's `tauri-plugin-native-tts` ideas into `audio-core` + native foreground services (Android Media3/MediaSessionService, Apple AVFoundation, Windows WinRT, Linux speech-dispatcher).
- Add `ocr-core` with page-coordinate anchors.

### Stage 8 — Sync, Backup & Platform Polish (`Phases 8–10`)
- Migrate WebDAV, OPDS, Calibre, KOReader, Drive/Dropbox/OneDrive, and Local Wi-Fi into `sync-core`.
- Add encrypted incremental backup (`backup-core`), advanced OS features (SAF, Keystore, DPAPI, Secret Service, Keychain), security fuzzing, and release pipelines.

---

## Rollback & Safety Strategy
- Keep feature flags (`--features local-ai`, `cloud-ai`, `pdf-pdfium`, `ocr`) to isolate risky native dependencies.
- Maintain automated migration tests verifying forward/backward compatibility of database schema versions.
- Keep upstream Readest reader view intact on a separate branch until Phase 2 parity is verified on real EPUB/CJK/RTL test books.
