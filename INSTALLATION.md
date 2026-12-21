# INSTALLATION.md

> **Status:** Pre-Phase-1. No release binaries exist yet.

## Current Workspace
This repository currently contains Phase 0 architecture documentation and the starter Android Gradle/Compose template (`com.example`).

## Prerequisites for Phase 1 Development
Once Phase 0 architecture (`DECISIONS.md`) is approved, set up a development environment with:

- **Git** (clone/fork `https://github.com/readest/readest` preserving history and `LICENSE`)
- **Rust** via `rustup` (`stable`, plus `rustfmt` and `clippy`)
- **Node.js + pnpm** (for `foliate-js` and any Tauri/Web frontend tooling)
- **Android Builds (Tier 1):** Android SDK, Android NDK (`arm64-v8a`), `cmake`, Java 17/21
- **Windows / Linux Builds (Tier 1):** C/C++ build toolchain, `cmake`, optional Vulkan SDK (`glslc`/`shaderc`) for GPU-accelerated `llama.cpp`
- **macOS / iOS Builds (Tier 2):** Xcode, Apple Developer toolchain, `aarch64-apple-ios` / `aarch64-apple-darwin` Rust targets

Exact build and packaging commands will be added here as soon as Phase 1 Cargo manifests and verified CI scripts are committed.
