# ARCHITECTURE.md

**Status:** Proposed (Phase 0 — awaiting approval)

## 1. Core Architectural Principle: Rust-First, Renderer-Pragmatic

All shared business logic, domain state, persistence, AI/translation orchestration, RAG, synchronization, backup, and security live inside a modular **Rust Cargo workspace**. Platform languages (Kotlin, Swift, minimal TypeScript/JS inside sandboxed reader views) are used **strictly** for native OS integrations and high-fidelity UI/document rendering.

> Never sacrifice EPUB/CJK/RTL rendering quality merely to eliminate a proven JS rendering library (`foliate-js`).

---

## 2. Layered System Overview

```text
┌──────────────────────────────────────────────────────────────────────┐
│  Platform Shells & UI Layer (Thin, OS-idiomatic)                     │
│  Android (Kotlin/Compose) | Windows | Linux | macOS | iOS (SwiftUI) │
│  (Or Tauri v2 + React shell during Option B transition)              │
└───────────────────────────────┬──────────────────────────────────────┘
                                │ UniFFI (Kotlin/Swift) / C ABI / Tauri IPC
┌───────────────────────────────▼──────────────────────────────────────┐
│  application-core (Facade, Command/Event Bus, Consent Gate, State)   │
├──────────────────────────────────────────────────────────────────────┤
│  Domain Crates (pure Rust, trait-driven, AI-independent reading)     │
│  ├─ reader-core      ├─ library-core      ├─ annotation-core         │
│  ├─ document-engine  ├─ metadata-engine   ├─ knowledge-core          │
│  ├─ epub-engine      ├─ dictionary-core   ├─ vocabulary-core         │
│  ├─ pdf-engine       ├─ translation-core  ├─ audio-core              │
│  └─ ocr-core         └─ translation-prov. └─ sync-core / backup-core │
├──────────────────────────────────────────────────────────────────────┤
│  AI Subsystem (strictly decoupled from reading engine)               │
│  ├─ ai-core (traits: TextModel, EmbeddingModel, StreamEvent)         │
│  ├─ ai-local (llama.cpp / llama-cpp-2 primary; Candle/ORT pluggable) │
│  ├─ ai-cloud (Claude, Gemini, OpenAI, OpenRouter, Ollama, OpenCode)  │
│  ├─ ai-routing (task-based local/cloud routing + consent checks)     │
│  ├─ ai-rag (chunking, spoiler-aware retrieval, FTS5 + sqlite-vec)    │
│  └─ model-manager (GGUF metadata, download/resume, SHA-256, RAM est) │
├──────────────────────────────────────────────────────────────────────┤
│  Infrastructure & Isolation Crates                                   │
│  ├─ database-core (rusqlite bundled + FTS5 + static sqlite-vec)      │
│  ├─ security-core (path safety, Zip-Slip guard, secret trait, audit) │
│  └─ platform-core (traits: FileAccess/SAF, Keystore, TTS, Notify)    │
└──────────────────────────────────────────────────────────────────────┘
```

### Sandboxed Document View (Critical Boundary)
For EPUB/MOBI/AZW3/FB2/CBZ reflowable books:
- **Rust (`document-engine` / `epub-engine`)** opens, verifies, sanitizes archives, extracts metadata/TOC/plain text for search/TTS/RAG, and serves sanitized chapter resources over a restricted loopback/custom-scheme bridge (no arbitrary filesystem access, scripts stripped or isolated by CSP).
- **Sandboxed WebView hosting `foliate-js` (MIT)** handles CSS multi-column pagination, CJK vertical writing modes, RTL, `<ruby>`, EPUB CFI anchors, and native text-selection handles — preserving Readest's strongest asset while keeping business logic in Rust.
- **PDF rendering (`pdf-engine`)** renders via native engine (`pdfium-render` or `mupdf-sys`, pending ADR-004) with text coordinates extracted in Rust for search, selection, highlights, and OCR alignment.

---

## 3. Proposed Cargo Workspace (Introduce Incrementally)

Do **not** create empty placeholder crates. Introduce crates strictly by phase:

| Crate | Phase | Responsibility |
|---|---|---|
| `application-core` | 1 | Facade API exposed via UniFFI/C-ABI/IPC, config, error taxonomy, tracing |
| `platform-core` | 1 | Platform abstraction traits (SAF/FS, Keystore/DPAPI/Secret Service/Keychain, TTS, Notify) |
| `security-core` | 1 | Archive/path sanitization, CSP policies, credential interface, consent & network-audit log |
| `database-core` | 1 | `rusqlite` (bundled SQLite + FTS5), migrations, optional static `sqlite-vec` |
| `reader-core` | 2 | Reading session state, positions/CFIs, themes, typography settings, layout config |
| `document-engine` | 2 | Unified document trait, archive verification, format sniffing (EPUB/PDF/TXT/FB2/MOBI/AZW3/CBZ/HTML) |
| `epub-engine` | 2 | EPUB 2/3 OPF/NCX/NAV parsing, spine, TOC, text extraction for search/TTS/RAG |
| `pdf-engine` | 2 | PDF rendering & text/coordinate extraction (`pdfium-render` or `mupdf-sys`) |
| `library-core` | 2 | Shelves, collections, tags, series, favorites, dedup, sorting, filtering |
| `metadata-engine` | 2 | Cover extraction, OPF/MOBI/PDF metadata normalization |
| `annotation-core` | 3 | Highlights, colors, underline/strikethrough, linked notes, stable anchors, MD/TXT/JSON export |
| `dictionary-core` | 3 | Offline dictionary index/lookup (Yomitan ZIP, RDICT import planning) |
| `vocabulary-core` | 3 | Saved words, context sentences, SM-2/FSRS spaced repetition, stats |
| `knowledge-core` | 3 | Cross-book linked notes, knowledge graph queries |
| `translation-core` | 4 | Chunking, cache, cancellation, progress events, history, vocab linking |
| `translation-providers` | 4 | DeepL, Google, Azure, Yandex, local-model adapter |
| `ai-core` | 5 | Provider-agnostic LLM/embedding traits, token streaming, prompt templates, personas |
| `model-manager` | 5 | GGUF parser/metadata, resumable downloads, SHA-256 verification, RAM estimator, storage cleanup |
| `ai-local` | 5 | `llama.cpp` (`llama-cpp-2`) backend (CPU NEON/AVX + optional Vulkan); trait-swappable |
| `ai-rag` | 5 | Local chunking, configurable embeddings, hybrid FTS5 + `sqlite-vec` retrieval, spoiler filter |
| `ai-cloud` | 6 | Claude, Gemini, OpenAI, OpenRouter, Ollama, OpenAI-compatible, OpenCode adapters |
| `ai-routing` | 6 | Policy router (task → provider), offline fallback, explicit user consent verification |
| `audio-core` | 7 | TTS queue, sentence/word alignment, sleep timer, bilingual narration, pronunciation dict |
| `ocr-core` | 7 | Offline OCR pipeline interface + page-coordinate mapping |
| `sync-core` | 8 | OPDS, Calibre Content Server, WebDAV, Local Wi-Fi, Drive/Dropbox/OneDrive adapters |
| `backup-core` | 8 | Encrypted incremental snapshots, checksums, restore preview, conflict resolution |

---

## 4. UI Framework Comparison (Phase 0 Evaluation)

Evidence gathered from official docs/ecosystem evaluations (2025–2026):

| Candidate | EPUB / Rich Text / CJK / RTL | Text Selection (Mobile) | Mobile Maturity (Android/iOS) | Desktop (Win/Linux/macOS) | Accessibility | License Compatibility (AGPL-3.0) | Verdict |
|---|---|---|---|---|---|---|---|
| **Native Shells (Compose/SwiftUI) + UniFFI + sandboxed `foliate-js`** | **Excellent** (via `foliate-js` WebView) | **Native OS handles** | **Tier-1** (Compose/SwiftUI) | Requires desktop shell (GTK/WinUI/AppKit or Web/Tauri) | **Best** (TalkBack/VoiceOver native) | Compatible (MPL-2.0 UniFFI + MIT `foliate-js`) | **Recommended (Option A)** for mobile-first quality & OS integrations |
| **Tauri v2 + React/Next.js + `foliate-js`** *(Readest current)* | **Excellent** (existing Readest `foliate-js`) | Good (WebView quirks on older Android) | Good (WebView perf/bg-audio need native plugins) | **Tier-1** (existing Readest) | Good (ARIA + WebView caveats) | Compatible (MIT/Apache-2.0 Tauri) | **Viable Transitional (Option B)** — fastest reuse of Readest |
| **Flutter + `flutter_rust_bridge` + sandboxed `foliate-js` / RichText** | Very Good (RichText for plain, WebView for full CSS EPUB) | **Tier-1** (native mobile handles) | **Tier-1** (Impeller/Skia 120fps) | Good | Good (Semantics tree) | Compatible (BSD Flutter, MIT FRB) | **Viable Alternative (Option C)** — single UI codebase across all 5 OS |
| **Slint** | **Poor** for full HTML/CSS EPUB (needs custom layout engine) | Basic (inputs only; hard across rich blocks) | Good (maturing; touch reader needs custom work) | Very Good | Improving | Compatible via **GPLv3** option *(not Royalty-Free for embedded)* | **Not recommended** for rich EPUB reader |
| **Iced** | **Poor** (`cosmic-text` lacks full HTML/CSS pagination) | Minimal | Experimental | Good | Limited | MIT (compatible) | **Not recommended** |
| **egui** | **Poor** (immediate-mode relayout overhead on long books) | Limited (manual multi-block) | Sub-optimal touch UX | Good for tools/debug | Limited | MIT/Apache-2.0 (compatible) | **Not recommended** |
| **Dioxus** | Good if WebView-backed; hard if pure WGPU | WebView-dependent | Maturing | Good | WebView-dependent | MIT/Apache-2.0 (compatible) | Watch / Secondary option |
| **Makepad / GPUI** | Hard (requires custom reflow or MuPDF binding) | Manual | Makepad: mobile active; GPUI: desktop-first | Very Good (120fps GPU) | Limited | MIT / Apache-2.0 | **Not recommended** for Phase 1–2 EPUB |
| **Compose Multiplatform** | Good via `AndroidView`/`UiKitView` WebView interop | Tier-1 on Android; interop on iOS | Tier-1 Android, mature iOS | Good (JVM/Skiko) | Good | Apache-2.0 | Viable if Kotlin-heavy team |

---

## 5. Key Architectural Guarantees

1. **Reading engine never depends on AI crates** — compiling with AI disabled (`--no-default-features`) must yield a clean, lightweight offline reader.
2. **Spoiler-aware RAG invariant** — every chunk stored in `ai-rag` carries `(spine_index, byte_offset / cfi_order)`. Retrieval enforces `mode ∈ {CurrentPosition, CurrentChapter, EntireBook}` in SQL **before** prompt assembly.
3. **Zero fabricated references** — AI responses cite verified chunk IDs and chapter titles returned from the DB/index.
4. **No silent external network egress** — `security-core::ConsentGate` blocks outbound requests containing book content unless explicit permission is granted for that provider/task/book.
