# PRIVACY.md

**Privacy is an architectural invariant, not an optional toggle.**

## Mandatory Commitments
- **No advertisements.**
- **No mandatory accounts.** All core reading, library, annotations, and local AI features work fully offline without login.
- **No telemetry or analytics by default.**
- **No hidden network requests.** Outbound network activity occurs only in response to user-configured actions (cloud AI, cloud translation, OPDS/sync, model download).
- **No automatic book or model uploads.**
- **No hardcoded credentials.** API keys and sync tokens live strictly in OS-secure storage (Android Keystore, Windows Credential Manager/DPAPI, Linux Secret Service, Apple Keychain).
- **Explicit cloud consent.** Before transmitting selected passages or chapters to any cloud AI or translation provider, the user must explicitly approve the provider/scope.

## Planned Privacy Dashboard (Phase 6)
Will display in real time from `security-core`:
- Active AI & translation provider for each task type.
- Local vs. cloud execution indicator.
- Count/log of external transmissions (provider, timestamp, byte size, book/task scope — never logging API keys or full book text).
- Connected sync services and one-tap disconnect/revoke.
- Per-provider network activity and data usage totals.
