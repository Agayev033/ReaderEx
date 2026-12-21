package com.example.data.ai

/**
 * Curated catalog of verified compact GGUF model families and open-source local AI reading
 * projects (such as Hyoukan's llama.cpp + Vulkan pipeline). Weights are never bundled in the APK.
 */
data class RecommendedGgufModel(
  val id: String,
  val name: String,
  val family: String,
  val quantization: String,
  val approxFileMb: Long,
  val estimatedRamMb: Long,
  val bestFor: String,
  val languagesNote: String,
  val referenceUrl: String,
)

data class EcosystemReference(
  val id: String,
  val name: String,
  val summary: String,
  val url: String,
)

enum class RamFitStatus(val label: String) {
  COMFORTABLE("Fits comfortably"),
  TIGHT("Tight RAM"),
  HIGH_RAM("High RAM needed"),
}

object RecommendedGgufCatalog {
  val models: List<RecommendedGgufModel> = listOf(
    RecommendedGgufModel(
      id = "hy-mt3-1.8b",
      name = "Tencent Hy-MT3 1.8B",
      family = "Dedicated Translation",
      quantization = "Q4_K_M",
      approxFileMb = 1_250L,
      estimatedRamMb = 2_200L,
      bestFor = "Fast offline full-book translation on tighter RAM budgets",
      languagesNote = "Parallel-corpus MT model",
      referenceUrl = "https://huggingface.co/models?search=Hy-MT3-1.8B-GGUF",
    ),
    RecommendedGgufModel(
      id = "llama-3.2-3b",
      name = "Llama 3.2 3B Instruct",
      family = "Meta Llama",
      quantization = "Q4_K_M",
      approxFileMb = 2_050L,
      estimatedRamMb = 3_400L,
      bestFor = "Structured translation & concise book Q&A",
      languagesNote = "Strong instruction following",
      referenceUrl = "https://huggingface.co/models?search=Llama-3.2-3B-Instruct-GGUF",
    ),
    RecommendedGgufModel(
      id = "qwen3-4b",
      name = "Qwen 3 / 2.5 4B",
      family = "Alibaba Qwen",
      quantization = "Q4_K_M",
      approxFileMb = 2_600L,
      estimatedRamMb = 4_100L,
      bestFor = "Balanced multilingual reading & Asian/European scripts",
      languagesNote = "Efficient CJK & multilingual tokenizer",
      referenceUrl = "https://huggingface.co/models?search=Qwen3-4B-GGUF",
    ),
    RecommendedGgufModel(
      id = "translategemma-4b",
      name = "TranslateGemma 4B",
      family = "Google Gemma",
      quantization = "Q4_K_M",
      approxFileMb = 2_900L,
      estimatedRamMb = 4_400L,
      bestFor = "Natural phrasing & nuanced literary translation",
      languagesNote = "Translation-tuned Gemma variant",
      referenceUrl = "https://huggingface.co/models?search=TranslateGemma-4B-GGUF",
    ),
    RecommendedGgufModel(
      id = "hy-mt3-7b",
      name = "Tencent Hy-MT3 7B",
      family = "Dedicated Translation",
      quantization = "Q4_K_M",
      approxFileMb = 4_600L,
      estimatedRamMb = 6_400L,
      bestFor = "High-accuracy local full-chapter translation",
      languagesNote = "Dedicated parallel-corpus MT",
      referenceUrl = "https://huggingface.co/models?search=Hy-MT3-7B-GGUF",
    ),
    RecommendedGgufModel(
      id = "qwen3-8b",
      name = "Qwen 3 / 2.5 8B",
      family = "Alibaba Qwen",
      quantization = "Q4_K_M",
      approxFileMb = 5_100L,
      estimatedRamMb = 7_000L,
      bestFor = "Rich multilingual translation + spoiler-aware RAG",
      languagesNote = "Top mid-size multilingual coverage",
      referenceUrl = "https://huggingface.co/models?search=Qwen3-8B-GGUF",
    ),
    RecommendedGgufModel(
      id = "aya-expanse-8b",
      name = "Cohere Aya Expanse 8B",
      family = "Cohere Aya",
      quantization = "Q4_K_M",
      approxFileMb = 5_200L,
      estimatedRamMb = 7_200L,
      bestFor = "100+ languages including low-resource pairs",
      languagesNote = "Cross-lingual specialist",
      referenceUrl = "https://huggingface.co/models?search=aya-expanse-8b-GGUF",
    ),
  )

  val ecosystemReferences: List<EcosystemReference> = listOf(
    EcosystemReference(
      id = "hyoukan_base",
      name = "Hyoukan (PineappleTwilight/hyoukan)",
      summary = "Open-source Android manga & EPUB/light-novel reader with publisher typography and vertical writing.",
      url = "https://github.com/PineappleTwilight/hyoukan",
    ),
    EcosystemReference(
      id = "hyoukan_fork",
      name = "Hyoukan Community Fork (ZenVinny/hyoukan)",
      summary = "Demonstrates bundled llama.cpp with Vulkan backend for on-device GGUF models, plus hybrid OCR & translation pipelines.",
      url = "https://github.com/ZenVinny/hyoukan",
    ),
  )

  /** Leaves ~3.5 GB OS/UI headroom on Android devices before classifying a model as comfortable. */
  fun evaluateRamFit(estimatedRamMb: Long, deviceRamMb: Long): RamFitStatus {
    val usableMb = (deviceRamMb - 3_500L).coerceAtLeast(1_024L)
    return when {
      estimatedRamMb <= usableMb -> RamFitStatus.COMFORTABLE
      estimatedRamMb <= (deviceRamMb - 1_500L).coerceAtLeast(1_536L) -> RamFitStatus.TIGHT
      else -> RamFitStatus.HIGH_RAM
    }
  }
}
