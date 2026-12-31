package com.example.data.ai

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

/**
 * Android hardware tiers used to filter and recommend downloadable GGUF models.
 */
enum class AndroidDeviceTier(
  val label: String,
  val hardwareSummary: String,
) {
  ENTRY_4GB(
    label = "Entry (3–4 GB RAM)",
    hardwareSummary = "Compact 0.5B–1.8B Q4_K_M models keep memory safely below Android's LMK threshold.",
  ),
  MID_6_8GB(
    label = "Mid-Range (6–8 GB RAM)",
    hardwareSummary = "3B–4B Q4_K_M models offer strong translation & reading comprehension with balanced speed.",
  ),
  FLAGSHIP_12GB(
    label = "Flagship (12+ GB RAM)",
    hardwareSummary = "7B–9B Q4_K_M models deliver high-accuracy literary translation and RAG Q&A with Vulkan acceleration.",
  ),
}

data class DeviceSpecProfile(
  val ramMb: Long,
  val cpuCores: Int,
  val primaryAbi: String,
  val hasVulkanGpu: Boolean,
  val freeStorageBytes: Long,
  val deviceTier: AndroidDeviceTier,
  val recommendedBackend: String,
)

/**
 * Curated catalog of downloadable GGUF models organized by Android device RAM tier.
 * Model weights are never bundled in the APK and are downloaded on-demand over HTTPS.
 */
data class RecommendedGgufModel(
  val id: String,
  val name: String,
  val family: String,
  val quantization: String,
  val approxFileMb: Long,
  val estimatedRamMb: Long,
  val minRamMb: Long,
  val deviceTier: AndroidDeviceTier,
  val recommendedBackend: String,
  val bestFor: String,
  val languagesNote: String,
  val referenceUrl: String,
  val directDownloadUrl: String,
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
    // --- ENTRY TIER (3-4 GB RAM) ---
    RecommendedGgufModel(
      id = "qwen2.5-0.5b",
      name = "Qwen 2.5 0.5B Instruct",
      family = "Alibaba Qwen",
      quantization = "Q4_K_M",
      approxFileMb = 400L,
      estimatedRamMb = 900L,
      minRamMb = 3_072L,
      deviceTier = AndroidDeviceTier.ENTRY_4GB,
      recommendedBackend = "CPU (ARM64 NEON)",
      bestFor = "Ultra-fast lookups, short definitions, and older 3–4 GB phones",
      languagesNote = "Multilingual starter incl. TR / RU / EN / CJK",
      referenceUrl = "https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF",
      directDownloadUrl = "https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF/resolve/main/qwen2.5-0.5b-instruct-q4_k_m.gguf",
    ),
    RecommendedGgufModel(
      id = "llama-3.2-1b",
      name = "Llama 3.2 1B Instruct",
      family = "Meta Llama",
      quantization = "Q4_K_M",
      approxFileMb = 808L,
      estimatedRamMb = 1_450L,
      minRamMb = 4_096L,
      deviceTier = AndroidDeviceTier.ENTRY_4GB,
      recommendedBackend = "CPU (ARM64 NEON)",
      bestFor = "Quick chapter summaries and concise flashcard generation",
      languagesNote = "Strong English & major European languages",
      referenceUrl = "https://huggingface.co/bartowski/Llama-3.2-1B-Instruct-GGUF",
      directDownloadUrl = "https://huggingface.co/bartowski/Llama-3.2-1B-Instruct-GGUF/resolve/main/Llama-3.2-1B-Instruct-Q4_K_M.gguf",
    ),
    RecommendedGgufModel(
      id = "qwen2.5-1.5b",
      name = "Qwen 2.5 1.5B Instruct",
      family = "Alibaba Qwen",
      quantization = "Q4_K_M",
      approxFileMb = 986L,
      estimatedRamMb = 1_750L,
      minRamMb = 4_096L,
      deviceTier = AndroidDeviceTier.ENTRY_4GB,
      recommendedBackend = "CPU (ARM64 NEON)",
      bestFor = "Best all-round lightweight multilingual translator on 4 GB RAM",
      languagesNote = "29+ languages incl. Turkish, Russian, Azerbaijani basics",
      referenceUrl = "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF",
      directDownloadUrl = "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/qwen2.5-1.5b-instruct-q4_k_m.gguf",
    ),
    RecommendedGgufModel(
      id = "smollm2-1.7b",
      name = "SmolLM2 1.7B Instruct",
      family = "Hugging Face SmolLM",
      quantization = "Q4_K_M",
      approxFileMb = 1_050L,
      estimatedRamMb = 1_850L,
      minRamMb = 4_096L,
      deviceTier = AndroidDeviceTier.ENTRY_4GB,
      recommendedBackend = "CPU (ARM64 NEON)",
      bestFor = "Low-power offline reading companion & study quizzes",
      languagesNote = "English-focused compact model",
      referenceUrl = "https://huggingface.co/bartowski/SmolLM2-1.7B-Instruct-GGUF",
      directDownloadUrl = "https://huggingface.co/bartowski/SmolLM2-1.7B-Instruct-GGUF/resolve/main/SmolLM2-1.7B-Instruct-Q4_K_M.gguf",
    ),
    RecommendedGgufModel(
      id = "gemma-2-2b",
      name = "Gemma 2 2B IT",
      family = "Google Gemma",
      quantization = "Q4_K_M",
      approxFileMb = 1_630L,
      estimatedRamMb = 2_450L,
      minRamMb = 4_096L,
      deviceTier = AndroidDeviceTier.ENTRY_4GB,
      recommendedBackend = "CPU / Vulkan (if available)",
      bestFor = "Clear literary phrasing and vocabulary explanations",
      languagesNote = "Broad multilingual coverage",
      referenceUrl = "https://huggingface.co/bartowski/gemma-2-2b-it-GGUF",
      directDownloadUrl = "https://huggingface.co/bartowski/gemma-2-2b-it-GGUF/resolve/main/gemma-2-2b-it-Q4_K_M.gguf",
    ),

    // --- MID-RANGE TIER (6-8 GB RAM) ---
    RecommendedGgufModel(
      id = "qwen2.5-3b",
      name = "Qwen 2.5 3B Instruct",
      family = "Alibaba Qwen",
      quantization = "Q4_K_M",
      approxFileMb = 1_930L,
      estimatedRamMb = 3_200L,
      minRamMb = 6_144L,
      deviceTier = AndroidDeviceTier.MID_6_8GB,
      recommendedBackend = "Vulkan GPU or ARM64 CPU",
      bestFor = "Top balanced model for offline paragraph translation & Q&A",
      languagesNote = "Strong TR, RU, ES, ZH, FR, DE, AR, JA, KO",
      referenceUrl = "https://huggingface.co/Qwen/Qwen2.5-3B-Instruct-GGUF",
      directDownloadUrl = "https://huggingface.co/Qwen/Qwen2.5-3B-Instruct-GGUF/resolve/main/qwen2.5-3b-instruct-q4_k_m.gguf",
    ),
    RecommendedGgufModel(
      id = "llama-3.2-3b",
      name = "Llama 3.2 3B Instruct",
      family = "Meta Llama",
      quantization = "Q4_K_M",
      approxFileMb = 2_020L,
      estimatedRamMb = 3_400L,
      minRamMb = 6_144L,
      deviceTier = AndroidDeviceTier.MID_6_8GB,
      recommendedBackend = "Vulkan GPU or ARM64 CPU",
      bestFor = "Structured JSON flashcards, summaries & concise book Q&A",
      languagesNote = "Strong instruction following across 8+ core languages",
      referenceUrl = "https://huggingface.co/bartowski/Llama-3.2-3B-Instruct-GGUF",
      directDownloadUrl = "https://huggingface.co/bartowski/Llama-3.2-3B-Instruct-GGUF/resolve/main/Llama-3.2-3B-Instruct-Q4_K_M.gguf",
    ),
    RecommendedGgufModel(
      id = "phi-3.5-mini",
      name = "Phi-3.5 Mini 3.8B Instruct",
      family = "Microsoft Phi",
      quantization = "Q4_K_M",
      approxFileMb = 2_390L,
      estimatedRamMb = 3_800L,
      minRamMb = 6_144L,
      deviceTier = AndroidDeviceTier.MID_6_8GB,
      recommendedBackend = "Vulkan GPU preferred",
      bestFor = "Analytical reading, technical PDFs, and reasoning questions",
      languagesNote = "Good English + 20+ multilingual pairs",
      referenceUrl = "https://huggingface.co/bartowski/Phi-3.5-mini-instruct-GGUF",
      directDownloadUrl = "https://huggingface.co/bartowski/Phi-3.5-mini-instruct-GGUF/resolve/main/Phi-3.5-mini-instruct-Q4_K_M.gguf",
    ),
    RecommendedGgufModel(
      id = "qwen3-4b",
      name = "Qwen 3 4B",
      family = "Alibaba Qwen",
      quantization = "Q4_K_M",
      approxFileMb = 2_500L,
      estimatedRamMb = 4_100L,
      minRamMb = 8_192L,
      deviceTier = AndroidDeviceTier.MID_6_8GB,
      recommendedBackend = "Vulkan GPU preferred",
      bestFor = "High-quality multilingual reading & nuanced literary translation",
      languagesNote = "100+ languages incl. Turkish, Azerbaijani, Russian",
      referenceUrl = "https://huggingface.co/Qwen/Qwen3-4B-GGUF",
      directDownloadUrl = "https://huggingface.co/Qwen/Qwen3-4B-GGUF/resolve/main/Qwen3-4B-Q4_K_M.gguf",
    ),
    RecommendedGgufModel(
      id = "gemma-3-4b",
      name = "Gemma 3 4B IT",
      family = "Google Gemma",
      quantization = "Q4_K_M",
      approxFileMb = 2_490L,
      estimatedRamMb = 4_200L,
      minRamMb = 8_192L,
      deviceTier = AndroidDeviceTier.MID_6_8GB,
      recommendedBackend = "Vulkan GPU preferred",
      bestFor = "Natural phrasing & cultural idiom explanation",
      languagesNote = "140+ languages supported",
      referenceUrl = "https://huggingface.co/bartowski/google_gemma-3-4b-it-GGUF",
      directDownloadUrl = "https://huggingface.co/bartowski/google_gemma-3-4b-it-GGUF/resolve/main/google_gemma-3-4b-it-Q4_K_M.gguf",
    ),

    // --- FLAGSHIP TIER (12+ GB RAM) ---
    RecommendedGgufModel(
      id = "qwen2.5-7b",
      name = "Qwen 2.5 7B Instruct",
      family = "Alibaba Qwen",
      quantization = "Q4_K_M",
      approxFileMb = 4_680L,
      estimatedRamMb = 6_400L,
      minRamMb = 10_240L,
      deviceTier = AndroidDeviceTier.FLAGSHIP_12GB,
      recommendedBackend = "Vulkan GPU (llama.cpp)",
      bestFor = "Full-chapter literary translation & deep spoiler-aware RAG",
      languagesNote = "Excellent Turkish, Russian, CJK & European fidelity",
      referenceUrl = "https://huggingface.co/Qwen/Qwen2.5-7B-Instruct-GGUF",
      directDownloadUrl = "https://huggingface.co/Qwen/Qwen2.5-7B-Instruct-GGUF/resolve/main/qwen2.5-7b-instruct-q4_k_m.gguf",
    ),
    RecommendedGgufModel(
      id = "mistral-7b-v0.3",
      name = "Mistral 7B Instruct v0.3",
      family = "Mistral AI",
      quantization = "Q4_K_M",
      approxFileMb = 4_370L,
      estimatedRamMb = 6_200L,
      minRamMb = 10_240L,
      deviceTier = AndroidDeviceTier.FLAGSHIP_12GB,
      recommendedBackend = "Vulkan GPU (llama.cpp)",
      bestFor = "Fast prose summarization and European-language translation",
      languagesNote = "Strong EN, FR, DE, ES, IT",
      referenceUrl = "https://huggingface.co/bartowski/Mistral-7B-Instruct-v0.3-GGUF",
      directDownloadUrl = "https://huggingface.co/bartowski/Mistral-7B-Instruct-v0.3-GGUF/resolve/main/Mistral-7B-Instruct-v0.3-Q4_K_M.gguf",
    ),
    RecommendedGgufModel(
      id = "llama-3.1-8b",
      name = "Llama 3.1 8B Instruct",
      family = "Meta Llama",
      quantization = "Q4_K_M",
      approxFileMb = 4_920L,
      estimatedRamMb = 6_900L,
      minRamMb = 12_288L,
      deviceTier = AndroidDeviceTier.FLAGSHIP_12GB,
      recommendedBackend = "Vulkan GPU (llama.cpp)",
      bestFor = "Desktop-class book discussion, character tracking & study notes",
      languagesNote = "High fluency across major global languages",
      referenceUrl = "https://huggingface.co/bartowski/Meta-Llama-3.1-8B-Instruct-GGUF",
      directDownloadUrl = "https://huggingface.co/bartowski/Meta-Llama-3.1-8B-Instruct-GGUF/resolve/main/Meta-Llama-3.1-8B-Instruct-Q4_K_M.gguf",
    ),
    RecommendedGgufModel(
      id = "qwen3-8b",
      name = "Qwen 3 8B",
      family = "Alibaba Qwen",
      quantization = "Q4_K_M",
      approxFileMb = 5_030L,
      estimatedRamMb = 7_100L,
      minRamMb = 12_288L,
      deviceTier = AndroidDeviceTier.FLAGSHIP_12GB,
      recommendedBackend = "Vulkan GPU (llama.cpp)",
      bestFor = "Top-tier local multilingual translation + complex Q&A",
      languagesNote = "100+ languages incl. Turkish, Azerbaijani, Russian",
      referenceUrl = "https://huggingface.co/Qwen/Qwen3-8B-GGUF",
      directDownloadUrl = "https://huggingface.co/Qwen/Qwen3-8B-GGUF/resolve/main/Qwen3-8B-Q4_K_M.gguf",
    ),
    RecommendedGgufModel(
      id = "aya-expanse-8b",
      name = "Cohere Aya Expanse 8B",
      family = "Cohere Aya",
      quantization = "Q4_K_M",
      approxFileMb = 5_060L,
      estimatedRamMb = 7_200L,
      minRamMb = 12_288L,
      deviceTier = AndroidDeviceTier.FLAGSHIP_12GB,
      recommendedBackend = "Vulkan GPU (llama.cpp)",
      bestFor = "Cross-lingual literary translation across 23+ specialist languages",
      languagesNote = "Dedicated multilingual specialist incl. TR, RU, AR, FA, HI",
      referenceUrl = "https://huggingface.co/bartowski/aya-expanse-8b-GGUF",
      directDownloadUrl = "https://huggingface.co/bartowski/aya-expanse-8b-GGUF/resolve/main/aya-expanse-8b-Q4_K_M.gguf",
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

  fun inspectDeviceSpecs(
    context: Context,
    ramMb: Long = detectRamMb(context),
    freeStorageBytes: Long = LocalModelManager.availableStorageBytes(context),
    cpuCoresOverride: Int? = null,
    vulkanOverride: Boolean? = null,
  ): DeviceSpecProfile {
    val cpuCores = (cpuCoresOverride ?: Runtime.getRuntime().availableProcessors()).coerceAtLeast(1)
    val primaryAbi = Build.SUPPORTED_ABIS?.firstOrNull().orEmpty().ifBlank { "arm64-v8a" }
    val hasVulkan = vulkanOverride ?: runCatching {
      context.packageManager.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_LEVEL)
    }.getOrDefault(false)
    val tier = when {
      ramMb >= 10_240L -> AndroidDeviceTier.FLAGSHIP_12GB
      ramMb >= 5_600L -> AndroidDeviceTier.MID_6_8GB
      else -> AndroidDeviceTier.ENTRY_4GB
    }
    val backend = when {
      hasVulkan && tier != AndroidDeviceTier.ENTRY_4GB -> "llama.cpp + Vulkan GPU ($primaryAbi)"
      primaryAbi.contains("arm64") -> "llama.cpp CPU NEON ($primaryAbi, $cpuCores threads)"
      else -> "llama.cpp CPU ($primaryAbi)"
    }
    return DeviceSpecProfile(
      ramMb = ramMb,
      cpuCores = cpuCores,
      primaryAbi = primaryAbi,
      hasVulkanGpu = hasVulkan,
      freeStorageBytes = freeStorageBytes,
      deviceTier = tier,
      recommendedBackend = backend,
    )
  }

  fun primaryRecommendation(spec: DeviceSpecProfile): RecommendedGgufModel {
    val tierModels = models.filter { it.deviceTier == spec.deviceTier }
    return when (spec.deviceTier) {
      AndroidDeviceTier.ENTRY_4GB -> tierModels.firstOrNull { it.id == "qwen2.5-1.5b" } ?: tierModels.first()
      AndroidDeviceTier.MID_6_8GB -> tierModels.firstOrNull { it.id == "qwen2.5-3b" } ?: tierModels.first()
      AndroidDeviceTier.FLAGSHIP_12GB -> tierModels.firstOrNull { it.id == "qwen3-8b" } ?: tierModels.first()
    }
  }

  fun recommendModelsForDevice(spec: DeviceSpecProfile): List<RecommendedGgufModel> {
    val exactTier = models.filter { it.deviceTier == spec.deviceTier }
    val comfortableFallback = models.filter {
      it.deviceTier != spec.deviceTier &&
        evaluateRamFit(it.estimatedRamMb, spec.ramMb) == RamFitStatus.COMFORTABLE
    }
    return (exactTier + comfortableFallback).distinctBy { it.id }
  }

  private fun detectRamMb(context: Context): Long {
    val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    val memInfo = ActivityManager.MemoryInfo()
    am?.getMemoryInfo(memInfo)
    return if (memInfo.totalMem > 0L) memInfo.totalMem / (1024L * 1024L) else 8_192L
  }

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
