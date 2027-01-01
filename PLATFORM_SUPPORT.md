# PLATFORM_SUPPORT.md

**Rule:** Never advertise a platform as supported until its build and core test suite have been **actually verified**. Statuses below distinguish CI-compiled artifacts from on-device verification.

---

## Target Matrix

| Platform | Priority | Architectures | Current Status | Implemented Native Integrations | Major Constraints / Risks |
|---|---|---|---|---|---|
| **Android** | Tier 1 | `arm64-v8a` *(primary)* | **CI verified + signed release APK** (`app-release.apk`, 74/74 Robolectric tests); device testing pending | SAF, Keystore, WorkManager, `TextToSpeech`, Media3/MediaSessionService, foreground playback, share intents, WebView reader, `libreader_core.so`, `libllama.so` (Vulkan), `libsherpa-onnx-jni.so`, `libdjvulibre.so` | WebView version variance; ~12 GB RAM budget for local GGUF + WebView; Vulkan driver fragmentation; scoped storage |
| **Windows** | Tier 1 | `x86_64` | **CI compiled** (`readerex-desktop-windows-x86_64.tar.gz`, `readerex-core-windows-x86_64.tar.gz`); host testing pending | Native FS (`rfd`), `eframe`/egui shell, shared Rust core (`reader-core`, `stats-core`, `security-core`) | Credential Manager/DPAPI, WinRT TTS, file associations, HiDPI, ARM64 build and Vulkan SDK cross-builds remain unimplemented |
| **Linux** | Tier 1 | `x86_64` | **CI compiled** (`readerex-desktop-linux-x86_64.tar.gz`, `readerex-core-linux-x86_64.tar.gz`); host testing pending | Native FS (`rfd`), `eframe`/egui shell (GTK 3), shared Rust core | Distro packaging (`AppImage`/`Flatpak`/`.deb`), Secret Service (`libsecret`), `speech-dispatcher`, AT-SPI, ARM64 build remain unimplemented |
| **macOS** | Tier 2 | `aarch64` (Apple Silicon) | **CI compiled** (`readerex-desktop-macos-arm64.tar.gz`, `readerex-core-macos-arm64.tar.gz`); host testing pending | `eframe`/egui shell, shared Rust core | Keychain, VoiceOver, `AVFoundation`, native `.app`/`.dmg` notarization, Intel build remain unimplemented |
| **iOS** | Tier 2 | `arm64` | **CI compiled** (`readerex-core-ios-arm64.tar.gz` + unsigned SwiftUI simulator `readerex-ios-simulator-arm64.tar.gz`); device build/testing pending | SwiftUI shell (`apple/ReaderEX`) + C ABI staticlib `libreaderex_core_ffi.a` (`crates/reader-core-ffi`); progress/ETA via Rust core | Files integration, Keychain, `AVAudioSession`, VoiceOver, `BGTaskScheduler`, signed device build; strict RAM/Jetsam limits for local GGUF; **legal check:** AGPL-3.0 vs App Store DRM terms before submission |

---

## Current Verification Limitations (2027-01-01)
- All CI builds and Rust unit tests above were executed on GitHub Actions runners; no local Android device/emulator, Windows host, macOS host, or iOS device testing has been performed.
- Desktop/iOS shells currently cover library import, TXT/MD/HTML/FB2 reading, search, themes, typography, and progress/ETA. Rich formats (EPUB/PDF/CBZ/MOBI/DjVu), local GGUF, TTS, and cloud sync remain Android-only.

## iOS Feasibility Notes
- **Rust core + C ABI staticlib + SwiftUI** is implemented and compiles for `aarch64-apple-ios` and `aarch64-apple-ios-sim` (`apple/ReaderEX/project.yml`).
- **Key blockers to watch:** (1) Static linking for `sqlite-vec`, `pdfium`/`mupdf`, and `llama.cpp` (no arbitrary dynamic `.so`/`.dylib` loading on iOS), (2) memory ceiling for GGUF models on 4–8 GB RAM iPhones, (3) **legal check:** AGPL-3.0 distribution through Apple App Store DRM terms before submission (TestFlight/sideload/alt-store considerations differ).
