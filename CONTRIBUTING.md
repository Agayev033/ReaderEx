# CONTRIBUTING.md

Welcome! This project is developed collaboratively by human engineers and AI coding agents (**Gemini**, **Claude**, **OpenCode**).

## Before Contributing
1. Read `AGENTS.md`, `ARCHITECTURE.md`, `DECISIONS.md`, and `PROJECT_STATUS.md`.
2. Check `TASKS.md` and current Phase gate — do not start future-phase rewrites without an approved ADR.
3. Preserve all **AGPL-3.0-or-later** copyright notices and third-party licenses (`LICENSE_AUDIT.md`).

## Workflow
- Work on focused feature branches (once Git is initialized): `feat/<scope>` or `fix/<scope>`.
- Keep pull requests small, reviewable, and scoped to a single concern.
- Define Rust traits and interfaces before implementing platform bindings.
- Update `TASKS.md`, `PROJECT_STATUS.md`, and `CHANGELOG.md` alongside behavioral changes.

## Quality Gates (When Toolchains Are Configured)
- `cargo fmt --check`
- `cargo clippy --workspace --all-targets`
- `cargo test --workspace`
- Include unit/integration tests covering error paths, offline behavior, and security edge cases (e.g., malformed archives, Zip Slip, revoked permissions).
- Never claim tests or platform builds passed unless they actually executed cleanly.

## Governance & Issue/PR Templates
Issue templates, PR templates, and GitHub Actions workflows are scheduled for Phase 1 (CI checks) and Phase 10 (full release automation).
