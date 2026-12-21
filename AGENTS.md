# AGENTS.md — Shared Engineering Instructions

This document defines mandatory operating rules shared by **all** coding agents working on this repository (**Gemini**, **Claude**, **OpenCode**, and human contributors).

> **Project Identity:** TBD (do **not** invent application names, package IDs, developer identities, or branding).  
> **Upstream Basis:** [readest/readest](https://github.com/readest/readest) (AGPL-3.0-or-later).  
> **Current Phase:** **Phase 0 — Audit & Architecture (Complete, awaiting review/approval before Phase 1)**.

---

## 1. Source of Truth & Session Recovery Protocol

The repository — never conversational memory — is the sole source of truth.

### Before Starting Any Task
1. Read `AGENTS.md` (this file).
2. Read agent-specific instructions (`GEMINI.md`, if present).
3. Read `PROJECT_STATUS.md`, `ROADMAP.md`, `DECISIONS.md`, and `TASKS.md`.
4. Run `git status`, inspect current branch, recent commits, and uncommitted changes *(Note: git is not yet initialized in this AI Studio workspace; initialize or clone upstream Readest before Phase 1).*
5. Confirm the current development phase and identify any parallel agent modifications.

### Before Ending Any Session / Approaching Context Limits
1. Save all completed work.
2. Update `PROJECT_STATUS.md` and `TASKS.md`.
3. Record unfinished implementation details, exact file paths, build errors, and failed tests.
4. Record decisions and unresolved questions in `DECISIONS.md`.
5. Record the exact next recommended action.

---

## 2. Operating Principles

1. Investigate before implementing; read existing code before modifying it.
2. Preserve working functionality and existing uncommitted changes.
3. Prefer **Rust** for shared business logic, reading state, library management, database, translation/AI orchestration, sync, backup, and security.
4. Isolate platform-specific integrations behind clean traits/FFI boundaries (Kotlin/Android, C++/WinRT/Windows, GTK/Portals/Linux, Swift/macOS/iOS).
5. Make evidence-based architectural decisions; record trade-offs in `DECISIONS.md`.
6. Implement incrementally in buildable, testable slices.
7. Never claim a feature works, compiles, or passes tests without verifying it. Explicitly label state as: `Implemented`, `Compiled`, `Tested`, `Verified on device`, or `Not yet verified`.
8. Never invent repository contents, APIs, package versions, test results, or branding.
9. Never silently replace an existing implementation (e.g., `foliate-js`).
10. Preserve all upstream copyright notices and **AGPL-3.0-or-later** license compliance (and MIT notices for `foliate-js` / third-party crates).

---

## 3. Multi-Agent Coordination Rules (Gemini / Claude / OpenCode)

- **Parallel work:** Use feature branches (e.g., `feat/<agent>/<scope>`) once Git is initialized.
- **Non-interference:** Never overwrite uncommitted changes belonging to another agent.
- **Interfaces first:** Define Rust traits, schemas, and FFI contracts before delegating parallel crate work.
- **Checkpoints:** Make focused commits after each verified milestone.
- **Reviewing peer changes:** When another agent edits the repo:
  1. Inspect `git diff` / changed files.
  2. Understand the intent and check against `ARCHITECTURE.md` and `DECISIONS.md`.
  3. Run relevant tests (`cargo test`, `cargo clippy`, Gradle checks as available).
  4. Integrate only when verified safe.
- **Git safety:** Never force-push, rewrite shared history, delete user data, or perform destructive Git operations without explicit authorization.

---

## 4. Phase Gates

Do not skip phases without recording the justification in `DECISIONS.md`:

- **Phase 0:** Repository, licensing, dependency, UI & architecture audit *(Current — STOP for approval)*.
- **Phase 1:** Rust workspace & cross-platform FFI foundation.
- **Phase 2:** Library & reading engine.
- **Phase 3:** Annotations, dictionaries & knowledge management.
- **Phase 4:** Translation subsystem.
- **Phase 5:** Local AI & GGUF inference (`llama.cpp` abstraction).
- **Phase 6:** Cloud AI & OpenCode integration.
- **Phase 7:** Audio/TTS, PDF/OCR & accessibility.
- **Phase 8:** Sync & encrypted backup.
- **Phase 9:** Advanced platform features.
- **Phase 10:** Security hardening, performance & releases.

---

## 5. Privacy, Security & Non-Negotiables

- No advertisements, mandatory accounts, default telemetry, hidden network requests, or automatic book/model uploads.
- No hardcoded API keys or credentials; use platform-secure storage (Android Keystore, Windows Credential Manager/DPAPI, Linux Secret Service, Apple Keychain).
- Require explicit user consent before transmitting book content to any cloud AI or translation provider.
- Never execute arbitrary AI-generated shell commands.
- Sanitize imported EPUB/ZIP/HTML/FB2 archives against path traversal (Zip Slip), XSS, and malicious scripts.
- Audit all `unsafe` Rust and FFI boundaries.

---

## 6. Verification Checklist (When Toolchains Are Available)

- `cargo fmt --check`
- `cargo clippy --workspace --all-targets`
- `cargo test --workspace`
- Platform-specific builds (Android Gradle/NDK, desktop, iOS) only reported as passing when actually executed.
