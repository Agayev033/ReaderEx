# DECISIONS.md — Architecture Decision Records (ADRs)

All Phase 0 Architecture Decision Records were **Approved** on 2026-12-21 ("do everything recommended"). Provisional neutral launcher label `Open Reader` is used in the Android prototype until final branding is chosen.

---

## ADR-001: Rust-First Shared Core with Pragmatic `foliate-js` Preservation
- **Status:** Approved (2026-12-21)
- **Context:** Readest already uses a forked MIT-licensed `foliate-js` engine for EPUB 2/3, MOBI, KF8/AZW3, FB2, and CBZ with CJK vertical layout, RTL, custom CSS, and CFI anchors. Rebuilding full HTML/CSS pagination in pure Rust would delay shipping by many months and risk degrading reading quality.
- **Decision:** Move **all** business logic, state, DB, AI, translation, RAG, sync, backup, and security to a Rust Cargo workspace. Preserve `foliate-js` inside a **sandboxed WebView** strictly as a replaceable rendering adapter behind a Rust-owned interface (`document-engine`).
- **Consequences:** Preserves reading fidelity; isolates JS surface to sanitized chapter rendering; allows future native renderer swaps without rewriting core crates.

## ADR-002: Cross-Platform UI Shell Strategy
- **Status:** Approved — **Option A** (2026-12-21)
- **Selected Option:** **Option A (Recommended):** Pure Rust Core + **UniFFI** (Android Kotlin/Compose, iOS/macOS Swift/SwiftUI) + Desktop shell (Tauri v2 or native Linux/Windows) + sandboxed WebView reader (`foliate-js` / sanitized XHTML). Best OS integration (Android SAF, Keystore, MediaSession TTS, TalkBack; iOS AVFoundation, VoiceOver) and zero JSON IPC bottleneck for large data/AI streams.
- **Rejected:** `Slint`, `Iced`, `egui` as primary UI — lack production-ready HTML/CSS EPUB pagination and mobile rich-text selection ergonomics.
- **Current Container Implementation Note:** Because `rustc`/`cargo` are unavailable in this cloud Android build container, Phase 1 Rust crates are authored in `/crates/*` (uncompiled here), while the native Android Kotlin/Compose shell implements matching repository/security/domain contracts cleanly so it compiles and runs immediately.

## ADR-003: Local Database Engine — `rusqlite` (Bundled + FTS5 + Static `sqlite-vec`)
- **Status:** Approved (2026-12-21)
- **Context:** Offline-first library, annotations, translation cache, vocabulary, and local RAG need relational storage, full-text search (FTS5), and vector search (`sqlite-vec`) on Android, iOS, Windows, Linux, and macOS.
- **Decision:** Prefer **`rusqlite`** (MIT, `bundled` feature with FTS5) wrapped in a dedicated async worker/actor over `sqlx`.
- **Rationale:** `rusqlite` enables straightforward **static registration** of `sqlite-vec` (MIT) via `sqlite3_auto_extension` across Android/iOS sandbox restrictions, avoids `sqlx` compile-time DB metadata overhead for cross-compilation, and exposes full SQLite pragma control.
- **Note on Readest's `tauri-plugin-turso`:** Readest uses Turso/libSQL with optional AES-256-CBC encryption. During Phase 1 local clone inspection, verify whether `libsql`/Turso schema compatibility is needed for Readest data migration/import.

## ADR-004: PDF Rendering Engine — `pdfium-render` (+ Native Android `PdfRenderer`)
- **Status:** Approved — **`pdfium-render`** (2026-12-21)
- **Decision:** Use **`pdfium-render` (Chromium PDFium, BSD-style)** as the cross-platform Rust PDF engine (`pdf-engine` crate) with prebuilt binaries. On Android before native Rust NDK integration lands, use the built-in zero-bloat `android.graphics.pdf.PdfRenderer` API.

## ADR-005: Local AI Inference Abstraction — `llama.cpp` Primary
- **Status:** Approved (2026-12-21)
- **Decision:** Define a backend-agnostic `ai-core::LocalInferenceBackend` trait. Implement **`llama.cpp` (via `llama-cpp-2`, MIT)** first for GGUF loading, `mmap`, Q4_K_M/Q5/Q8 quantization, CPU (ARM NEON / AVX), and optional Vulkan GPU offload on supported Android devices. Keep **Candle** (MIT/Apache-2.0) and **ONNX Runtime (`ort`, MIT)** pluggable for embeddings, OCR, and lightweight sequence tasks.
- **Hardware Constraint:** Target ~12 GB RAM Android devices with conservative context/VRAM budgets and graceful CPU fallback when Vulkan drivers fail or lack compute shaders.

## ADR-006: OpenCode Dual-Mode Integration
- **Status:** Approved (2026-12-21)
- **Context:** Public OpenCode docs reveal **two distinct interfaces** — not a single generic OpenAI endpoint:
  1. **OpenCode Cloud Inference API:** `https://opencode.ai/inference/openai/v1/chat/completions` (and `/responses`, WebSocket, BYOK proxy paths) with `Authorization: Bearer <token>`, OpenAI-compatible SSE streaming.
  2. **OpenCode Local Headless Server (`opencode serve` / `opencode web`):** HTTP Basic Auth (`opencode` / `OPENCODE_SERVER_PASSWORD`), session-oriented REST endpoints (e.g., `POST /session/{id}/message`, OpenAPI spec).
- **Decision:** Implement OpenCode as a dedicated adapter mode in `ai-cloud` rather than forcing session-server endpoints through an OpenAI-only client. Never expose `POST /session/{id}/shell` or arbitrary file/command execution to the reader UI.

## ADR-007: Scoped `unsafe_code` Exception for JNI Symbol Exports
- **Status:** Accepted (2026-12-31)
- **Context:** Rust 1.101's `unsafe_code` lint rejects `#[no_mangle]` (and `#[unsafe(no_mangle)]`), breaking `ci.yml` and `rust-android-ndk.yml` on the new `reader-core-jni` crate while the workspace enforces `unsafe_code = "forbid"`.
- **Decision:** Use edition-2024 `#[unsafe(no_mangle)]` on JNI functions and scope `unsafe_code = "allow"` to `crates/reader-core-jni/Cargo.toml` only; all other workspace crates keep `unsafe_code = "forbid"`, and the JNI crate contains no `unsafe` blocks.
- **Consequence:** The FFI boundary is explicitly isolated for review; pure-Rust crates remain strictly forbid-safe.

## ADR-008: Network and Parser Boundaries for Restored Kotlin App Sources
- **Status:** Accepted (2026-12-31)
- **Context:** Restoring the 9 missing Kotlin classes referenced by `MainActivity`, UI screens, and tests required defining network and file-parsing contracts already implied by `OpdsUrlPolicy`, `ArchiveSanitizer`, and `network_security_config.xml`.
- **Decision:** Keep all remote traffic either public HTTPS with DNS resolved-address checks (`WebLookupClient` for Wiktionary/Wikipedia, `LocalSpeechAndTtsClients` for OpenAI/Azure) or explicit loopback HTTP (`127.0.0.1`/`localhost`) for user-configured local neural TTS/ASR servers. Apply `ArchiveSanitizer` to MOBI/DjVu derived HTML and enforce strict byte/count caps in `MobiParser`, `DjvuParser`, and `QuoteCardGenerator`; share rendered PNG quote cards only through a scoped `FileProvider` (`cache-path` limited to `quote_cards/`).
- **Consequence:** User-initiated lookups and local inference remain functional without weakening cleartext or SSRF protections; malformed or oversized books fail cleanly instead of exhausting memory.

## ADR-009: Cross-Platform Desktop & iOS Shells Sharing the Rust Core
- **Status:** Accepted (2027-01-01)
- **Context:** The user asked to make ReaderEX runnable on Linux, macOS, iOS, and Windows using [readest/readest](https://github.com/readest/readest) as a reference. Readest uses Tauri 2 + Next.js + a Rust backend; porting that full web stack would replace the approved Option A Android architecture and require large frontend/native-plugin migration (`AGENTS.md`: never silently replace an existing implementation).
- **Decision:** Follow Readest's *core-sharing principle* without replacing the Android shell:
  1. `crates/reader-desktop` — native `eframe`/egui + `rfd` shell for Linux, Windows, and macOS, linked directly against `reader-core`, `stats-core`, and `security-core`.
  2. `crates/reader-core-ffi` — C ABI `staticlib` (`libreaderex_core_ffi.a`) exporting total, panic-free core functions (progress, spoiler index, reading ETA, SM-2 interval, core version) with a scoped `unsafe_code` exception mirroring ADR-007.
  3. `apple/ReaderEX` — XcodeGen-generated SwiftUI iOS app (`Info.plist`, bridging header `readerex.h`, `ReaderBridge.swift`) backed by `libreaderex_core_ffi.a`.
  4. `.github/workflows/multiplatform-rust.yml` builds and packages desktop archives for all three desktop targets plus the iOS arm64 core and SwiftUI simulator `.app`.
- **Rationale:** Zero web runtime/Node dependency, small native binaries, offline-first by construction, and incremental delivery of the shared Rust core across all four requested desktop/mobile platforms while keeping Android intact.
- **Consequence:** Desktop/iOS shells initially cover library import, TXT/MD/HTML/FB2 reading, search, themes, typography, and progress/ETA; rich formats (EPUB/PDF/CBZ/MOBI/DjVu), local GGUF inference, TTS, and cloud sync remain Android-only until ported into shared crates.
