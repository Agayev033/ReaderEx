# LICENSE_AUDIT.md

**Status:** Phase 0 Initial Audit (requires local scan of `LICENSE`, `NOTICE`, `Cargo.lock`, and `pnpm-lock.yaml` in Pre-Phase-1 via `cargo-deny` / license checker).

---

## 1. Upstream Readest License
- **Repository:** `https://github.com/readest/readest`
- **Primary License:** **GNU Affero General Public License v3.0 or later (`AGPL-3.0-or-later`)** *(web sources confirm AGPL-3.0; exact SPDX header & copyright holders must be verified directly in the cloned `LICENSE` file and source headers).*
- **Key Obligations:**
  1. Preserve all inherited copyright notices and license headers from Readest and its contributors.
  2. Distribute modified source code under **AGPL-3.0-or-later** (do not relicense to MIT/Apache/proprietary).
  3. **Network copyleft (Section 13):** Any modified version accessed remotely over a network (e.g., hosted web reader or sync server) must provide users a mechanism to obtain the corresponding source code.
  4. State significant changes clearly and maintain `CHANGELOG.md` / notice files.
  5. Do **not** include incompatible proprietary SDKs or closed-source blobs without legal review.

---

## 2. Key Component License Compatibility Matrix

| Component | License | Compatible with `AGPL-3.0-or-later`? | Notes |
|---|---|---|---|
| `readest/readest` | AGPL-3.0-or-later | Base License | Preserve all copyright notices. |
| `foliate-js` (John Factotum / Readest fork) | MIT | Yes | Preserve MIT copyright & license text. |
| `pdfjs-dist` (Mozilla) | Apache-2.0 | Yes (with GPLv3/AGPLv3) | Compatible under Apache 2.0 ↔ GPL/AGPL v3. |
| Tauri v2 | MIT / Apache-2.0 | Yes | Permissive. |
| `rusqlite` / SQLite / FTS5 / `sqlite-vec` | MIT / Public Domain | Yes | Permissive. |
| `llama.cpp` / `llama-cpp-2` | MIT | Yes | Permissive. |
| `candle` | MIT / Apache-2.0 | Yes | Permissive. |
| `ort` (ONNX Runtime) | MIT | Yes | Permissive. |
| `pdfium` / `pdfium-render` | BSD-style / MIT / Apache-2.0 | Yes | Permissive; verify bundled font notices. |
| `mupdf` / `mupdf-sys` | AGPL-3.0 | Yes | Must stay AGPL-3.0 compatible; do not offer closed-source builds. |
| `uniffi` | MPL-2.0 | Yes | Compatible with GPLv3/AGPLv3 per MPL-2.0 §3.3 (secondary license). |
| `flutter_rust_bridge` | MIT | Yes | Permissive. |
| **Slint** | Triple: GPLv3 / Royalty-Free / Commercial | Yes (via **GPLv3** option) | Use GPLv3 option; note Royalty-Free forbids embedded systems. |
| **Iced / egui / Dioxus / GPUI** | MIT / Apache-2.0 | Yes | Permissive. |

---

## 3. Restricted / Watchlist Items
- **Model weights (GGUF, embeddings, OCR):** Model licenses vary wildly (Apache-2.0, Llama Community, Gemma Terms, CC-BY-NC, etc.). **Do not bundle non-free or restricted model weights** inside the app binary; allow user-initiated downloads with explicit model license display inside `model-manager`.
- **Dictionaries (Yomitan/RDICT/StarDict):** Often CC-BY-SA, GPL, or proprietary — never bundle unlicensed dictionaries.
- **Commercial TTS/Translation SDKs:** User-provided API keys only; do not embed proprietary SDK binaries incompatible with AGPL-3.0.
- **Microsoft Edge-TTS endpoint:** Verify terms-of-service & reliability risk before shipping by default; keep strictly optional.
- **RAR/CBR extraction (`unrar`):** Traditional `unrar` is **not** GPL/AGPL-compatible! If CBR support is added later, use a free/open-source compatible decoder (e.g., `libarchive` / permissive implementation) or explicitly document non-support.
- **Android Google Play Services / Firebase:** Note that the current AI Studio template references Firebase/Google Play libraries. Any AGPL-3.0 distribution combining closed-source SDKs must undergo careful system-library exception / license compatibility review before release.
