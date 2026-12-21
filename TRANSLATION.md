# TRANSLATION.md

> **Status:** Design specification (Phase 0). Scheduled for **Phase 4**. No translation engines are wired yet.

## Priority Languages
1. Azerbaijani (`az`)
2. Turkish (`tr`)
3. English (`en`)
4. Russian (`ru`)
5. German (`de`)
6. Chinese (`zh`)
7. Japanese (`ja`)
8. Spanish (`es`)
9. French (`fr`)

*Offline language coverage will only be advertised for verified local models/packs actually installed and tested. Do not claim unsupported offline pairs work.*

## Planned Modes & Features
- **Granularity:** Word, sentence, paragraph, and full chapter.
- **Presentation:** Side-by-side (aligned with Readest's parallel reading model) and inline translation.
- **Data Integrity:** Original book files are never modified; translations are stored separately in `database-core` with stable passage anchors.
- **Infrastructure:** Persistent caching, cancellation tokens, progress reporting, translation history, custom prompts, and one-tap vocabulary card creation.

## Planned Providers (`translation-providers`)
- DeepL (user API key)
- Google Translate (user API key)
- Azure AI Translator (user API key)
- Yandex Translate (user API key)
- Local translation models (via `ai-local` or dedicated ONNX/local models)
