# PLATFORM_SUPPORT.md

**Rule:** Never advertise a platform as supported until its build and core test suite have been **actually verified**. All platforms below are currently **Planned (Not yet built or verified)** in Phase 0.

---

## Target Matrix

| Platform | Priority | Architectures | Current Status | Key Native Integrations (Planned) | Major Constraints / Risks |
|---|---|---|---|---|---|
| **Android** | Tier 1 | `arm64-v8a` *(primary)* | Template only (`com.example`) | SAF, Keystore, WorkManager, `TextToSpeech`, Media3/MediaSessionService, foreground playback, widgets, share intents, Quick Settings, TalkBack | WebView version variance; ~12 GB RAM budget for local GGUF + WebView; Vulkan driver fragmentation; scoped storage; Play policy compliance |
| **Windows** | Tier 1 | `x86_64`, `ARM64` | Not started | Native FS, Credential Manager / DPAPI, notifications, WinRT TTS, file associations, HiDPI | MSVC + CMake + Vulkan SDK cross-builds; ARM64 native wheel/library availability (`llama.cpp`, `pdfium`) |
| **Linux** | Tier 1 | `x86_64`, `ARM64` | Not started | X11 + Wayland, xdg-desktop-portal, Freedesktop notifications, Secret Service (`libsecret`), `speech-dispatcher`, AT-SPI accessibility | Distro packaging (`AppImage`/`Flatpak`/`.deb`); WebKitGTK rendering quirks (if Tauri); Vulkan ICD setup |
| **macOS** | Tier 2 | `aarch64` (Apple Silicon), `x86_64` (Intel) | Not started | Keychain, VoiceOver, `AVFoundation`, notifications, native `.app`/`.dmg` notarization | Metal offload via `llama.cpp`; Apple signing/notarization requires macOS runner |
| **iOS** | Tier 2 | `arm64` | Not started | Files integration, Keychain, `AVFoundation` / `AVAudioSession`, VoiceOver, `BGTaskScheduler` | **Hardest target:** Strict RAM/Jetsam limits for local GGUF; no arbitrary dynamic `.so`/`.dylib` loading (`sqlite-vec` must be statically linked); background execution limits; App Store review (AGPL-3.0 vs App Store terms require legal review!) |

---

## Current Verification Limitations (2026-12-21)
- No Rust toolchain, Android NDK, Windows SDK, or macOS/Xcode runners are available in this workspace.
- No device/emulator/ADB access exists inside the agent container.
- All native platform claims remain **Planned** until CI runners execute verified builds and tests.

## iOS Feasibility Notes
- **Rust core + UniFFI + SwiftUI + `WKWebView` (`foliate-js`)** is technically feasible on iOS (`aarch64-apple-ios`).
- **Key blockers to watch:** (1) Static linking for `sqlite-vec` & `pdfium`/`mupdf`, (2) Memory ceiling for GGUF models on 4–8 GB RAM iPhones (restrict to smaller 1B–3B quantized models or cloud/remote Ollama), (3) **Legal check:** AGPL-3.0 distribution through Apple App Store DRM terms must be reviewed before iOS App Store submission (TestFlight/sideload/alt-store considerations differ).
