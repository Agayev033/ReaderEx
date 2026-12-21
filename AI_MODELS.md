# AI_MODELS.md

> **Status:** Design specification (Phase 0). Local inference (`ai-local`) and model management (`model-manager`) are scheduled for **Phase 5**. Cloud AI & OpenCode (`ai-cloud`, `ai-routing`) are scheduled for **Phase 6**.

## 1. Local AI Strategy (`llama.cpp` / GGUF)
- **Primary Backend:** `llama.cpp` via `llama-cpp-2` (MIT) behind a replaceable `LocalInferenceBackend` trait.
- **Alternative Backends:** Candle (MIT/Apache-2.0) and ONNX Runtime (`ort`, MIT) for embeddings, OCR, or lightweight tasks.
- **Model Formats:** GGUF (quantized Q4_K_M, Q5_K_M, Q8_0, etc.); Hugging Face-compatible download sources with explicit user selection and license display.
- **No Bundled Weights:** Model weights are never bundled into the APK/installer due to size and varying model licenses.

## 2. Planned Model Manager Capabilities
- Import local `.gguf` files (via SAF on Android / file picker on desktop).
- Resumable downloads with SHA-256 integrity verification.
- Metadata inspection (architecture, parameter count, context limit, quantization).
- Memory estimator before loading (weights + KV cache + compute buffer vs. available RAM).
- Configurable inference parameters: temperature, top-p, top-k, repetition penalty, context length, max tokens, thread count, memory limit.
- CPU inference (ARM NEON / x86 AVX) as guaranteed fallback; optional Vulkan GPU offload on supported Android/desktop GPUs.

## 3. Target Hardware Budget (~12 GB RAM Android)
- Keep OS + WebView + SQLite overhead conservative (~3–4 GB headroom).
- Recommended quantized range for mobile comfort: small-to-medium quantized models (e.g., 1B–7B/8B Q4) depending on context length; warn users before loading models likely to trigger LMK/OOM kills.
- iOS Jetsam limits are tighter (typically smaller models only or remote Ollama/cloud routing).

## 4. Cloud Providers & OpenCode
- Planned adapters: **Claude**, **Gemini**, **OpenAI**, **OpenRouter**, **Ollama**, **OpenAI-compatible**, and **OpenCode**.
- **OpenCode verified dual modes:**
  1. Cloud Inference API (`https://opencode.ai/inference/openai/v1/chat/completions`, Bearer token, SSE).
  2. Local headless server (`opencode serve` / `opencode web`, HTTP Basic Auth via `OPENCODE_SERVER_PASSWORD`, session endpoints such as `POST /session/{id}/message`). Shell/command execution endpoints are **never** exposed to book content.
- **Consent Gate:** No book content leaves the device without explicit user approval per provider/task/book.

## 5. Recommended Compact GGUF Models (Reference Only — Not Bundled)
| Model Family | Typical Quant | Approx. Size | Best For |
|---|---|---|---|
| Tencent Hy-MT3 1.8B | `Q4_K_M` | ~1.25 GB | Fast offline translation on tighter RAM budgets |
| Llama 3.2 3B Instruct | `Q4_K_M` | ~2.05 GB | Structured translation & concise Q&A |
| Qwen 3 / 2.5 4B | `Q4_K_M` | ~2.6 GB | Multilingual reading & CJK/European scripts |
| TranslateGemma 4B | `Q4_K_M` | ~2.9 GB | Natural phrasing & nuanced literary translation |
| Tencent Hy-MT3 7B | `Q4_K_M` | ~4.6 GB | High-accuracy local full-chapter translation |
| Qwen 3 / 2.5 8B | `Q4_K_M` | ~5.1 GB | All-round multilingual translation + RAG Q&A |
| Cohere Aya Expanse 8B | `Q4_K_M` | ~5.2 GB | 100+ languages including low-resource pairs |

## 6. Open-Source Local AI Reader References
- **Hyoukan** (`https://github.com/PineappleTwilight/hyoukan`) — Android manga & EPUB/light-novel reader with publisher typography and vertical writing.
- **Hyoukan Community Fork** (`https://github.com/ZenVinny/hyoukan`) — Bundled `llama.cpp` with Vulkan backend for on-device GGUF execution, plus hybrid OCR & translation pipelines.
