package com.example.data.rust

import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Memory fit estimate returned by [RustCoreBridge.estimateModelMemory].
 */
data class RustMemoryEstimate(
  val estimatedTotalMb: Long,
  val fitsComfortably: Boolean,
)

/**
 * Optional native bridge to the workspace Rust `reader-core-jni` cdylib (`libreader_core.so`)
 * compiled via `.github/workflows/rust-android-ndk.yml`.
 * Wraps safe pure-Rust functions from:
 * - `reader-core`
 * - `application-core`
 * - `stats-core`
 * - `vocabulary-core`
 * - `model-manager`
 * - `security-core`
 *
 * Falls back transparently to equivalent pure Kotlin when running without prebuilt NDK `.so` artifacts.
 */
object RustCoreBridge {
  @Volatile
  private var nativeLoaded: Boolean? = null

  fun isNativeAvailable(): Boolean {
    nativeLoaded?.let { return it }
    val ok = runCatching {
      System.loadLibrary("reader_core")
      true
    }.getOrDefault(false)
    nativeLoaded = ok
    return ok
  }

  fun statusSummary(): String =
    if (isNativeAvailable()) "Rust core native FFI active (6 crates, arm64-v8a)"
    else "Pure Kotlin engine active (Rust NDK artifacts built via rust-android-ndk.yml)"

  fun computeProgress(currentIndex: Int, totalUnits: Int, innerFraction: Float): Float {
    if (isNativeAvailable()) {
      return runCatching {
        nativeComputeProgress(currentIndex, totalUnits, innerFraction).coerceIn(0f, 1f)
      }.getOrElse {
        computeProgressKotlin(currentIndex, totalUnits, innerFraction)
      }
    }
    return computeProgressKotlin(currentIndex, totalUnits, innerFraction)
  }

  /**
   * Computes max allowed spine index for spoiler-safe RAG retrieval.
   * `modeCode`: `0` = CurrentPosition, `1` = CurrentChapter, `2` = EntireBook.
   */
  fun maxAllowedSpineIndex(modeCode: Int, currentChapter: Long, totalChapters: Long): Long {
    if (isNativeAvailable()) {
      return runCatching {
        nativeMaxAllowedSpineIndex(modeCode, currentChapter, totalChapters)
      }.getOrElse {
        maxAllowedSpineIndexKotlin(modeCode, currentChapter, totalChapters)
      }
    }
    return maxAllowedSpineIndexKotlin(modeCode, currentChapter, totalChapters)
  }

  fun estimateRemainingMinutes(totalWords: Long, progressFraction: Float, wpm: Int): Long? {
    if (isNativeAvailable()) {
      return runCatching {
        val raw = nativeEstimateRemainingMinutes(totalWords, progressFraction, wpm)
        if (raw < 0L) null else raw
      }.getOrElse {
        estimateRemainingMinutesKotlin(totalWords, progressFraction, wpm)
      }
    }
    return estimateRemainingMinutesKotlin(totalWords, progressFraction, wpm)
  }

  fun computeNextSm2IntervalDays(
    repetitions: Int,
    intervalDays: Int,
    easeFactor: Float,
    quality: Int,
  ): Int {
    if (isNativeAvailable()) {
      return runCatching {
        nativeComputeNextSm2IntervalDays(repetitions, intervalDays, easeFactor, quality).coerceAtLeast(1)
      }.getOrElse {
        computeNextSm2IntervalDaysKotlin(repetitions, intervalDays, easeFactor, quality)
      }
    }
    return computeNextSm2IntervalDaysKotlin(repetitions, intervalDays, easeFactor, quality)
  }

  fun estimateModelMemory(
    fileSizeBytes: Long,
    contextLength: Int,
    deviceTotalRamMb: Long,
  ): RustMemoryEstimate {
    if (isNativeAvailable()) {
      return runCatching {
        val signedMb = nativeEstimateModelMemoryMb(fileSizeBytes, contextLength, deviceTotalRamMb)
        RustMemoryEstimate(
          estimatedTotalMb = kotlin.math.abs(signedMb),
          fitsComfortably = signedMb >= 0L,
        )
      }.getOrElse {
        estimateModelMemoryKotlin(fileSizeBytes, contextLength, deviceTotalRamMb)
      }
    }
    return estimateModelMemoryKotlin(fileSizeBytes, contextLength, deviceTotalRamMb)
  }

  fun isOutboundAllowed(isLocal: Boolean, userConsented: Boolean): Boolean {
    if (isNativeAvailable()) {
      return runCatching {
        nativeEnforceConsent(if (isLocal) 1 else 0, if (userConsented) 1 else 0) == 1
      }.getOrElse {
        isLocal || userConsented
      }
    }
    return isLocal || userConsented
  }

  private fun computeProgressKotlin(currentIndex: Int, totalUnits: Int, innerFraction: Float): Float {
    if (totalUnits <= 0) return 0f
    val clamped = innerFraction.coerceIn(0f, 1f)
    return ((currentIndex.toFloat() + clamped) / totalUnits.toFloat()).coerceIn(0f, 1f)
  }

  private fun maxAllowedSpineIndexKotlin(modeCode: Int, currentChapter: Long, totalChapters: Long): Long =
    if (modeCode == 2) (totalChapters - 1L).coerceAtLeast(0L)
    else currentChapter.coerceAtLeast(0L)

  private fun estimateRemainingMinutesKotlin(totalWords: Long, progressFraction: Float, wpm: Int): Long? {
    if (totalWords <= 0L || progressFraction >= 0.999f) return null
    val safeWpm = wpm.coerceIn(80, 600).toLong()
    val clamped = progressFraction.coerceIn(0f, 1f).toDouble()
    val remainingWords = ceil(totalWords.toDouble() * (1.0 - clamped)).toLong()
    if (remainingWords <= 0L) return null
    return ((remainingWords + safeWpm - 1L) / safeWpm).coerceAtLeast(1L)
  }

  private fun computeNextSm2IntervalDaysKotlin(
    repetitions: Int,
    intervalDays: Int,
    easeFactor: Float,
    quality: Int,
  ): Int {
    val q = quality.coerceIn(0, 5)
    if (q < 3) return 1
    return when (repetitions.coerceAtLeast(0) + 1) {
      1 -> 1
      2 -> 6
      else -> (intervalDays.coerceAtLeast(0) * easeFactor).roundToInt().coerceAtLeast(1)
    }
  }

  private fun estimateModelMemoryKotlin(
    fileSizeBytes: Long,
    contextLength: Int,
    deviceTotalRamMb: Long,
  ): RustMemoryEstimate {
    val fileSizeMb = fileSizeBytes.coerceAtLeast(0L) / (1024L * 1024L)
    val kvOverheadMb = (contextLength.coerceAtLeast(0).toLong() * 192L) / 1024L
    val estimatedTotalMb = fileSizeMb + 512L + kvOverheadMb
    val safeBudgetMb = (deviceTotalRamMb.coerceAtLeast(0L) - 3_584L).coerceAtLeast(0L)
    return RustMemoryEstimate(
      estimatedTotalMb = estimatedTotalMb,
      fitsComfortably = estimatedTotalMb <= safeBudgetMb,
    )
  }

  @JvmStatic
  private external fun nativeComputeProgress(
    currentIndex: Int,
    totalUnits: Int,
    innerFraction: Float,
  ): Float

  @JvmStatic
  private external fun nativeMaxAllowedSpineIndex(
    modeCode: Int,
    currentChapter: Long,
    totalChapters: Long,
  ): Long

  @JvmStatic
  private external fun nativeEstimateRemainingMinutes(
    totalWords: Long,
    progressFraction: Float,
    wpm: Int,
  ): Long

  @JvmStatic
  private external fun nativeComputeNextSm2IntervalDays(
    repetitions: Int,
    intervalDays: Int,
    easeFactor: Float,
    quality: Int,
  ): Int

  @JvmStatic
  private external fun nativeEstimateModelMemoryMb(
    fileSizeBytes: Long,
    contextLength: Int,
    deviceTotalRamMb: Long,
  ): Long

  @JvmStatic
  private external fun nativeEnforceConsent(
    isLocal: Int,
    userConsented: Int,
  ): Int
}
