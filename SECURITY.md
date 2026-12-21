# SECURITY.md

## Threat Model (Derived from Phase 0 Audit)
Historical security advisories in Tauri/ebook ecosystems (including Readest's past IPC path-handling and updater-signature advisories) highlight four primary attack surfaces:

1. **Untrusted e-book archives (EPUB/ZIP/FB2/CBZ/PDF):**
   - Path traversal / Zip Slip during extraction.
   - Zip bombs / unbounded decompression causing DoS/OOM.
   - Malicious embedded JavaScript/HTML/SVG (XSS or IPC escape inside WebView).
2. **IPC / FFI Boundaries:**
   - Unrestricted filesystem read/write commands exposed to WebView JS.
   - Memory safety issues in `unsafe` Rust or C/C++ bindings (`llama.cpp`, `pdfium`/`mupdf`, `sqlite-vec`).
3. **Credentials & Cloud Egress:**
   - Accidental logging or plaintext storage of API keys, WebDAV/OAuth tokens, or `OPENCODE_SERVER_PASSWORD`.
   - Silent data exfiltration of private books to external endpoints.
4. **AI / Prompt Injection:**
   - Untrusted book text attempting to hijack AI tool calls or shell execution.

## Mandatory Mitigations
- **Archive sanitization (`security-core`):** Canonicalize every extracted path; enforce size/ratio/entry-count limits; reject symlinks escaping the sandbox root.
- **Sandboxed WebView:** Strict CSP; strip or block untrusted scripts in EPUBs; deny direct filesystem or arbitrary network access from book content frames.
- **No arbitrary AI command execution:** Never wire `POST /session/{id}/shell` or arbitrary tool/shell execution to AI reading features.
- **Credential isolation:** Use platform-native secure stores; redact secrets in `tracing` logs and error messages; use `zeroize` where appropriate.
- **Supply chain & auditing:** CI will run `cargo audit`, `cargo deny`, and `unsafe` boundary reviews (`# Safety:` doc comments required on every `unsafe` block).
- **Backup encryption:** Authenticated encryption (e.g., AES-256-GCM or ChaCha20-Poly1305) with Argon2id key derivation — never custom cryptography.

## Reporting Vulnerabilities
Contact details and security advisory workflow will be finalized once the public repository maintainer identity is established (currently TBD).
