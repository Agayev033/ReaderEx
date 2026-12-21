# GEMINI.md — Gemini Agent Operating Context

This file complements `AGENTS.md` with session-recovery guidance specific to **Gemini** acting as autonomous senior software engineering agent.

## Quick Resume Checklist
1. Read `AGENTS.md` and `PROJECT_STATUS.md`.
2. Read `ROADMAP.md`, `DECISIONS.md`, and `TASKS.md`.
3. Inspect Git status, branch, recent commits, and uncommitted work.
4. Confirm environment toolchains (`rustc`, `cargo`, `node`, `pnpm`, `java`, `gradle`, `git`, Android NDK).
5. Stay within the currently approved phase gate.

## Current Environment Facts (Verified 2026-12-21)
- **Workspace type:** AI Studio Android project template (`com.example`, Kotlin + Jetpack Compose + Gradle 9.3.1).
- **Git repository:** Not initialized (`fatal: not a git repository`).
- **Upstream Readest checkout:** Not cloned locally in this workspace. All Phase 0 audit facts about `readest/readest` come from **public web search results** and must be re-verified line-by-line against a local clone before Phase 1 migration code is written.
- **Installed tools verified:** `node`, `npm`, `java`, `gradle` (`9.3.1`), `git`.
- **Missing tools verified:** `rustc` and `cargo` are **not installed** in this container (`not found`). Rust compilation, `cargo test`, `cargo clippy`, and `cargo fmt` cannot run here until a Rust toolchain is provisioned.
- **Android execution:** No emulator or `adb` access in this environment; device verification must be performed externally or via streaming emulator.

## Phase 0 Boundary
- **Do NOT** begin Phase 1 implementation until the user reviews and approves the Phase 0 architecture, UI strategy, and workspace plan.
- **Do NOT** modify the Android template's `applicationId`, `app_name`, `metadata.json`, or Kotlin UI files during Phase 0 because project name and branding are TBD.
- **Next Recommended Action:** Wait for user approval of Phase 0 deliverables (`DECISIONS.md` ADR-001 through ADR-005), then clone `readest/readest` (preserving AGPL-3.0-or-later notices) into a Git-initialized repository on a machine/container with `rustc`/`cargo`, Android NDK, and `pnpm`.

## Related Files
- `AGENTS.md` — Shared multi-agent rules
- `PROJECT_STATUS.md` — Current verified state
- `REPOSITORY_AUDIT.md` — Readest inspection findings & gaps
- `LICENSE_AUDIT.md` — AGPL-3.0-or-later & dependency licensing
- `MIGRATION_STRATEGY.md` — Incremental Rust-first transition plan
