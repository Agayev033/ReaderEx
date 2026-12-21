# REPOSITORY_AUDIT.md

**Audit Date:** 2026-12-21  
**Target Upstream:** `https://github.com/readest/readest`

> **Transparency Notice (Source Provenance):**  
> Upstream `readest/readest` is **not cloned locally** in this workspace, and `rustc`/`cargo` are not installed here. All findings in Section 2 are derived from **publicly indexed repository information and documentation** retrieved via web search — **not** from direct local file inspection. Every item must be re-verified against a pinned upstream Git commit during Pre-Phase-1 before code migration begins.

---

## 1. Local Workspace Audit (Directly Inspected)
- **Directory:** Standard AI Studio Android project template (`com.example`, Kotlin + Jetpack Compose).
- **Build config:** Gradle `9.3.1`, AGP with Kotlin Compose, KSP, Secrets plugin, Google Services plugin, Room + Retrofit/Moshi + OkHttp + Firebase AI dependencies pre-listed in `app/build.gradle.kts`.
- **Metadata:** `metadata.json` has empty `name` and `description`; `app/src/main/res/values/strings.xml` uses default `"My Application"`.
- **Git status:** Not initialized (`fatal: not a git repository`).
- **Installed CLI tools:** `node`, `npm`, `java`, `gradle` (`9.3.1`), `git`.
- **Missing CLI tools:** `rustc`, `cargo` (not installed).

---

## 2. Upstream Readest (`readest/readest`) Findings (Web-Sourced — Pending Local Pin)

### Repository Structure
- Monorepo managed by **pnpm** (`@readest/monorepo`), Biome, TypeScript, Husky.
- **`apps/readest-app/`** — primary cross-platform app:
  - `src/app/` — Next.js App Router pages (including reader view and API routes).
  - `src/pages/api/` — Next.js Pages Router handlers (sync, storage, dictionaries, auth).
  - `src/components/` — React UI components (Adwaita-inspired design).
  - `src/store/` — Domain-sliced **Zustand** stores (`libraryStore`, `readerStore`, `bookDataStore`, `parallelViewStore`, `settingsStore`, etc.).
  - `src/hooks/`, `src/context/`, `src/i18n/` — Client hooks, contexts, localization.
  - `src-tauri/` — **Tauri v2** native shell for Windows, macOS, Linux, Android, iOS (`tauri.conf.json`, `Cargo.toml`, `src/`).
  - `workers/` — Isolated Cloudflare/operational workers (e.g., `send-email`).
  - `extension/` / `extensions/` — Browser extension & shell helpers (e.g., Windows thumbnail generator).
- **`packages/foliate-js/`** — Maintained git submodule fork of `foliate-js` (MIT License) for EPUB/MOBI/KF8/FB2/CBZ rendering.

### Existing Rust Code & Tauri Plugins (Web-Sourced)
- `apps/readest-app/src-tauri/src/`:
  - `lib.rs` (command registration, scopes, deep-links), `main.rs`
  - `transfer_file.rs` (chunked upload/download — note historical path-handling security audits)
  - `browser_fetch.rs` & `browser_cookies_macos.rs`
  - `dir_scanner.rs` (recursive directory scanning)
  - `discord_rpc.rs` (desktop Rich Presence)
  - `nightly_update.rs` (updater signature checks)
- **Standard Tauri plugins reported:** `fs`, `dialog`, `http`, `opener`, `os`, `process`, `shell`, `cli`, `deep-link`, `haptics`, `log`, `updater`, `websocket`, `oauth`, `persisted-scope`, `device-info`, `sharekit`.
- **Custom in-tree plugins reported:**
  - `tauri-plugin-native-bridge` (Android directory picker, external URLs)
  - `tauri-plugin-native-tts` (native OS TTS wrappers)
  - `tauri-plugin-turso` (Turso/libSQL with optional AES-256-CBC plugin-level encryption; WASM mirror for browser)
  - `tauri-plugin-webview-upgrade`

### Existing Feature Coverage
- **Formats:** EPUB (`foliate-js`), MOBI/AZW3/KF8 (`foliate-js`), FB2/FB2.zip (`foliate-js`), CBZ (`foliate-js`), PDF (`pdfjs-dist`), TXT/Markdown (via app-level converters). *CBR, DOCX, and standalone HTML require verification/adapters — do not claim built-in support yet.*
- **Reading:** Paginated/scroll, parallel side-by-side view, custom CSS/themes, vertical CJK, code syntax highlighting, deep-link text selection.
- **Translation & Dictionaries:** DeepL, Yandex, Google, Azure (user-supplied API keys); offline dictionary imports (Yomitan ZIP, RDICT), Wikipedia lookup.
- **Audio/TTS:** Native TTS wrapper (`tauri-plugin-native-tts`), Edge-TTS streaming client, EPUB 3 Media Overlays, local audiobooks.
- **Sync & Storage:** Readest Cloud (Supabase-based for hosted/self-hosted sync/auth), WebDAV, S3, Google Drive, OneDrive, iCloud, KOReader sync compatibility.
- **Web Deployment:** Next.js deployed via OpenNext / Cloudflare Workers.

---

## 3. Reusable vs. Migration-Required Components

### Reuse Directly (After Local Verification)
- `packages/foliate-js` (MIT) — keep as sandboxed rendering engine for EPUB/MOBI/AZW3/FB2/CBZ.
- Localization assets (`src/i18n/`) — inspect and convert to shared translation catalog.
- Dictionary formats (Yomitan/RDICT logic) and KOReader sync protocol semantics.
- Design/UX patterns (parallel side-by-side reading, theme tokens).
- Ideas from `dir_scanner.rs`, `tauri-plugin-native-tts`, and `tauri-plugin-turso` encryption design (with hardened path safety).

### Migrate to Rust Core
- `src/store/*` (library, reader state, book metadata, settings, parallel view, notebooks) → `library-core`, `reader-core`, `annotation-core`.
- Translation orchestration, caching, history → `translation-core` + `translation-providers`.
- Sync protocols (WebDAV, OPDS, Calibre, KOReader, cloud adapters) → `sync-core`.
- Database schema & queries (Supabase/Turso/SQLite) → `database-core` (`rusqlite` + FTS5 + `sqlite-vec`).
- Edge-TTS / audio queue / word highlighting → `audio-core`.
- File transfer & archive extraction (hardening against past IPC advisories) → `security-core` + `document-engine`.

### Replace / Drop (Default Privacy Profile)
- Mandatory Supabase cloud dependency for core reading (must be optional/local-first).
- Discord RPC (optional desktop-only feature, off by default).
- Any unverified `nightly_update` / `shell` IPC commands that broaden attack surface.

---

## 4. Major Technical Risks
1. **Unverified local Readest commit:** Pin exact SHA and audit `Cargo.lock` / `pnpm-lock.yaml` before coding.
2. **Android WebView variance:** Older Android System WebViews can cause scroll jank, selection bugs, and higher RAM usage.
3. **Background TTS lifecycle:** WebViews suspend in background; audio must run in native foreground services (`Media3`/`MediaSessionService` on Android, `AVAudioSession` on iOS).
4. **LLM memory/thermal limits on mobile:** Running 7B–14B GGUF models on ~12 GB RAM Android devices risks OOM kills alongside WebView memory; requires strict memory estimation and Vulkan fallback.
5. **Security surface of Tauri IPC:** Past Readest advisories involved IPC file path scoping, redirects, and updater signatures — Rust core must enforce strict canonicalized path allowlists.
6. **Multi-target C/C++ cross-compilation:** `llama.cpp` (+ Vulkan `shaderc`), `pdfium`/`mupdf`, and `sqlite-vec` complicate Android NDK, Windows ARM64, Linux ARM64, and iOS builds.
