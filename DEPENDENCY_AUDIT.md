# DEPENDENCY_AUDIT.md

**Status:** Phase 0 Evaluation (exact crate/npm versions **must** be pinned during Phase 1 via `Cargo.lock` and `pnpm-lock.yaml`).

---

## 1. Existing Upstream Dependencies (Web-Sourced — Pending Local Audit)
- **Frontend:** Next.js (noted as Next.js 16 in web sources), React, TypeScript, Zustand, Biome, `pdfjs-dist`, `foliate-js` (submodule).
- **Native Shell:** Tauri v2 + plugins (`fs`, `dialog`, `http`, `opener`, `os`, `process`, `shell`, `cli`, `deep-link`, `haptics`, `log`, `updater`, `websocket`, `oauth`, `persisted-scope`, `device-info`, `sharekit`).
- **Custom Readest Plugins:** `tauri-plugin-native-bridge`, `tauri-plugin-native-tts`, `tauri-plugin-turso` (Turso/libSQL + AES-256-CBC), `tauri-plugin-webview-upgrade`.
- **Cloud/Backend (optional in target):** Supabase (hosted/self-hosted sync & auth), Cloudflare Workers / OpenNext (web target).

> **Risk:** `shell`, `fs`, `persisted-scope`, `http`, and custom `transfer_file.rs` require strict capability scoping and path canonicalization review once cloned.

---

## 2. Proposed Rust Core Dependencies & Risk Assessment

| Category | Candidate | License | Maturity / Maintenance | Cross-Platform Risk | Verdict |
|---|---|---|---|---|---|
| Async runtime | `tokio` | MIT | Tier-1 | Low | Adopt |
| Serialization | `serde` / `serde_json` | MIT/Apache-2.0 | Tier-1 | Low | Adopt |
| Errors & Logs | `thiserror`, `tracing` | MIT/Apache-2.0 | Tier-1 | Low | Adopt |
| Database | `rusqlite` (`bundled` + FTS5) | MIT | Tier-1 | Low (compiles SQLite C cleanly) | Adopt |
| Vector Search | `sqlite-vec` | MIT | Active | Medium (static C registration on mobile) | Adopt behind feature flag |
| Async DB Alt | `sqlx` | MIT/Apache-2.0 | Tier-1 | Medium (compile-time DB macro + extension hooks harder) | Defer |
| EPUB parsing | `rbook` / custom ZIP+OPF | MIT/Apache-2.0 (verify) | Active | Low; audit against malformed EPUBs | Evaluate in Phase 2 |
| EPUB rendering | `foliate-js` (WebView) | MIT | Active (Readest fork) | Medium (WebView version variance) | Preserve & sandbox |
| PDF rendering | `pdfium-render` | Apache-2.0/MIT (wrapper); BSD (PDFium) | Active | Medium (15–25 MB binary per ABI) | Candidate A (ADR-004) |
| PDF rendering | `mupdf-sys` | AGPL-3.0 | Active | High (C build complexity + unsafe FFI) | Candidate B (ADR-004) |
| Local LLM | `llama-cpp-2` (`llama.cpp`) | MIT | Active | High (Android NDK/CMake/Vulkan shaders) | Adopt as primary local backend |
| Local ML Alt | `candle` | MIT/Apache-2.0 | Active (HF) | Medium (fewer quantized GGUF kernels vs llama.cpp) | Optional plugin |
| General ML/OCR | `ort` (ONNX Runtime) | MIT | Active | Medium-High (binary size + mobile EP config) | Optional for embeddings/OCR |
| FFI (Mobile) | `uniffi` | MPL-2.0 | Tier-1 (Mozilla) | Low-Medium | Adopt if Option A (ADR-002) |
| FFI (Flutter) | `flutter_rust_bridge` | MIT | Active | Medium (version lock-in across packages) | Adopt only if Option C |
| HTTP Client | `reqwest` (rustls) | MIT/Apache-2.0 | Tier-1 | Low (prefer `rustls` over OpenSSL for mobile builds) | Adopt |
| Crypto / Backup | `aes-gcm` or `chacha20poly1305`, `argon2`, `sha2` | MIT/Apache-2.0 | Tier-1 (RustCrypto) | Low | Adopt (no custom crypto) |

---

## 3. Supply-Chain & Security Audit Controls (Planned Phase 1+)
- Run `cargo audit` and `cargo deny` (licenses, advisories, banned crates) in CI.
- Pin exact versions with committed `Cargo.lock`.
- Restrict TLS to `rustls` where feasible to avoid bundling inconsistent OpenSSL binaries across platforms.
- Audit all `build.rs` scripts and C/C++ vendored libraries (`llama.cpp`, SQLite, PDFium/MuPDF).
