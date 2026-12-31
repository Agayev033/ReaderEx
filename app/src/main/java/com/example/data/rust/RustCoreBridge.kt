package com.example.data.rust

/**
 * Optional native bridge to the workspace Rust `reader-core` cdylib compiled via `.github/workflows/rust-android-ndk.yml`.
 * Falls back transparently to pure Kotlin when running without prebuilt NDK `.so` artifacts.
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
    if (isNativeAvailable()) "Rust reader-core native FFI active"
    else "Pure Kotlin engine active (Rust NDK artifacts available via rust-android-ndk.yml)"

  fun computeProgress(currentIndex: usize, totalUnits: Int, innerFraction: Float): Float {
    if (totalUnits <= 0) return 0f
    val clamped = innerFraction.coerceIn(0f, 1f)
    return ((currentIndex.toFloat() + clamped) / totalUnits.toFloat()).coerceIn(0f, 1f)
  }
}

private typealias usize = Int
