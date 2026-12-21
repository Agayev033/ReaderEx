# Open-Source Rust-First AI Reading Ecosystem *(Name TBD)*

An offline-first, privacy-respecting, cross-platform AI reading ecosystem evolving from [readest/readest](https://github.com/readest/readest) under **AGPL-3.0-or-later**.

> **Status: Phase 0 Complete (Architecture & Audit Only)**  
> No reading engine, AI inference, translation, sync, or Rust workspace crates have been implemented yet. See `PROJECT_STATUS.md` for verified repository state.

## Planned Capabilities
- **Reading Engine:** EPUB 2/3, PDF, TXT, FB2, MOBI, AZW3, CBZ, HTML/XHTML (CBR/DOCX require adapters); paginated & scroll modes, CJK/RTL, custom themes.
- **Translation:** Priority languages (`az`, `tr`, `en`, `ru`, `de`, `zh`, `ja`, `es`, `fr`), side-by-side & inline, caching, DeepL/Google/Azure/Yandex/local.
- **Local AI & GGUF:** `llama.cpp` backend, model manager, spoiler-aware local RAG (`sqlite-vec` + FTS5).
- **Cloud AI & OpenCode:** Claude, Gemini, OpenAI, OpenRouter, Ollama, OpenAI-compatible, OpenCode (Inference API & local `opencode serve`), with explicit consent gates.
- **Knowledge & Audio:** Annotations, offline dictionaries, flashcards/SRS, native OS TTS with background playback, offline OCR.
- **Sync & Backup:** OPDS, Calibre, WebDAV, Local Wi-Fi, cloud drives, encrypted incremental backups.

## Documentation Map
- **Governance:** `AGENTS.md`, `GEMINI.md`, `PROJECT_STATUS.md`, `ROADMAP.md`, `TASKS.md`, `DECISIONS.md`, `CHANGELOG.md`
- **Technical Audits:** `ARCHITECTURE.md`, `REPOSITORY_AUDIT.md`, `DEPENDENCY_AUDIT.md`, `LICENSE_AUDIT.md`, `MIGRATION_STRATEGY.md`, `PLATFORM_SUPPORT.md`
- **Guides & Policies:** `INSTALLATION.md`, `USER_GUIDE.md`, `AI_MODELS.md`, `TRANSLATION.md`, `PRIVACY.md`, `SECURITY.md`, `CONTRIBUTING.md`

## License
Inherits **AGPL-3.0-or-later** from `readest/readest` (all upstream copyright notices preserved). Third-party components retain their respective licenses; see `LICENSE_AUDIT.md`.
