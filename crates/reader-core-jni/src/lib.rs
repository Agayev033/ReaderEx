//! Safe Android JNI export crate wrapping pure-Rust domain crates with zero `unsafe` blocks.
//! Produces `libreader_core.so` for `com.example.data.rust.RustCoreBridge`.

use application_core::SpoilerMode;
use core::ffi::c_void;
use vocabulary_core::CardSchedule;

/// Computes normalized reading progress (`0.0..=1.0`) via `reader_core::compute_progress`.
#[unsafe(no_mangle)]
pub extern "C" fn Java_com_example_data_rust_RustCoreBridge_nativeComputeProgress(
    _env: *mut c_void,
    _clazz: *mut c_void,
    current_index: i32,
    total_units: i32,
    inner_fraction: f32,
) -> f32 {
    let idx = current_index.max(0) as usize;
    let total = total_units.max(0) as usize;
    reader_core::compute_progress(idx, total, inner_fraction)
}

/// Computes the maximum allowed spine index for spoiler-safe RAG retrieval.
/// `mode_code`: `0` = CurrentPosition, `1` = CurrentChapter, `2` = EntireBook.
#[unsafe(no_mangle)]
pub extern "C" fn Java_com_example_data_rust_RustCoreBridge_nativeMaxAllowedSpineIndex(
    _env: *mut c_void,
    _clazz: *mut c_void,
    mode_code: i32,
    current_chapter: i64,
    total_chapters: i64,
) -> i64 {
    let mode = match mode_code {
        2 => SpoilerMode::EntireBook,
        1 => SpoilerMode::CurrentChapter,
        _ => SpoilerMode::CurrentPosition,
    };
    application_core::max_allowed_spine_index(mode, current_chapter, total_chapters)
}

/// Estimates remaining reading minutes via `stats_core::estimate_remaining_minutes`.
/// Returns `-1` when finished or when word count is zero.
#[unsafe(no_mangle)]
pub extern "C" fn Java_com_example_data_rust_RustCoreBridge_nativeEstimateRemainingMinutes(
    _env: *mut c_void,
    _clazz: *mut c_void,
    total_words: i64,
    progress_fraction: f32,
    wpm: i32,
) -> i64 {
    if total_words <= 0 {
        return -1;
    }
    stats_core::estimate_remaining_minutes(total_words as u64, progress_fraction, wpm.max(0) as u32)
        .map(|m| m as i64)
        .unwrap_or(-1)
}

/// Computes the next SM-2 interval in days via `vocabulary_core::compute_next_sm2`.
#[unsafe(no_mangle)]
pub extern "C" fn Java_com_example_data_rust_RustCoreBridge_nativeComputeNextSm2IntervalDays(
    _env: *mut c_void,
    _clazz: *mut c_void,
    repetitions: i32,
    interval_days: i32,
    ease_factor: f32,
    quality: i32,
) -> i32 {
    let schedule = CardSchedule {
        repetitions: repetitions.max(0) as u32,
        interval_days: interval_days.max(0) as u32,
        ease_factor: if ease_factor.is_finite() {
            ease_factor
        } else {
            2.5
        },
        next_review_ms: 0,
    };
    let next = vocabulary_core::compute_next_sm2(&schedule, quality.clamp(0, 5) as u8, 0);
    next.interval_days as i32
}

/// Estimates total runtime RAM in MB for a GGUF model via `model_manager::estimate_memory`.
/// Returns a negative value (`-estimated_total_mb`) if the model does not fit comfortably.
#[unsafe(no_mangle)]
pub extern "C" fn Java_com_example_data_rust_RustCoreBridge_nativeEstimateModelMemoryMb(
    _env: *mut c_void,
    _clazz: *mut c_void,
    file_size_bytes: i64,
    context_length: i32,
    device_total_ram_mb: i64,
) -> i64 {
    let est = model_manager::estimate_memory(
        file_size_bytes.max(0) as u64,
        context_length.max(0) as u32,
        device_total_ram_mb.max(0) as u64,
    );
    let mb = est.estimated_total_mb as i64;
    if est.fits_comfortably {
        mb
    } else {
        -mb
    }
}

/// Checks cloud transmission consent policy via `security_core::enforce_consent`.
/// Returns `1` when permitted, `0` when explicit user consent is required.
#[unsafe(no_mangle)]
pub extern "C" fn Java_com_example_data_rust_RustCoreBridge_nativeEnforceConsent(
    _env: *mut c_void,
    _clazz: *mut c_void,
    is_local: i32,
    user_consented: i32,
) -> i32 {
    match security_core::enforce_consent("cloud", is_local != 0, user_consented != 0) {
        Ok(()) => 1,
        Err(_) => 0,
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use core::ptr;

    #[test]
    fn jni_compute_progress_clamps_inputs() {
        let p = Java_com_example_data_rust_RustCoreBridge_nativeComputeProgress(
            ptr::null_mut(),
            ptr::null_mut(),
            1,
            4,
            0.5,
        );
        assert!((p - 0.375).abs() < 1e-4);
        let neg = Java_com_example_data_rust_RustCoreBridge_nativeComputeProgress(
            ptr::null_mut(),
            ptr::null_mut(),
            -2,
            4,
            0.0,
        );
        assert_eq!(neg, 0.0);
    }

    #[test]
    fn jni_max_allowed_spine_index_respects_modes() {
        assert_eq!(
            Java_com_example_data_rust_RustCoreBridge_nativeMaxAllowedSpineIndex(
                ptr::null_mut(),
                ptr::null_mut(),
                0,
                3,
                10,
            ),
            3
        );
        assert_eq!(
            Java_com_example_data_rust_RustCoreBridge_nativeMaxAllowedSpineIndex(
                ptr::null_mut(),
                ptr::null_mut(),
                2,
                3,
                10,
            ),
            9
        );
    }

    #[test]
    fn jni_estimate_remaining_minutes_handles_finished_and_active() {
        assert_eq!(
            Java_com_example_data_rust_RustCoreBridge_nativeEstimateRemainingMinutes(
                ptr::null_mut(),
                ptr::null_mut(),
                1000,
                0.5,
                250,
            ),
            2
        );
        assert_eq!(
            Java_com_example_data_rust_RustCoreBridge_nativeEstimateRemainingMinutes(
                ptr::null_mut(),
                ptr::null_mut(),
                1000,
                1.0,
                250,
            ),
            -1
        );
    }

    #[test]
    fn jni_sm2_interval_progresses_and_resets() {
        assert_eq!(
            Java_com_example_data_rust_RustCoreBridge_nativeComputeNextSm2IntervalDays(
                ptr::null_mut(),
                ptr::null_mut(),
                0,
                0,
                2.5,
                4,
            ),
            1
        );
        assert_eq!(
            Java_com_example_data_rust_RustCoreBridge_nativeComputeNextSm2IntervalDays(
                ptr::null_mut(),
                ptr::null_mut(),
                1,
                1,
                2.5,
                4,
            ),
            6
        );
        assert_eq!(
            Java_com_example_data_rust_RustCoreBridge_nativeComputeNextSm2IntervalDays(
                ptr::null_mut(),
                ptr::null_mut(),
                4,
                20,
                2.5,
                0,
            ),
            1
        );
    }

    #[test]
    fn jni_model_memory_encodes_fit_sign() {
        let small = Java_com_example_data_rust_RustCoreBridge_nativeEstimateModelMemoryMb(
            ptr::null_mut(),
            ptr::null_mut(),
            2_400 * 1024 * 1024,
            4096,
            12_288,
        );
        assert!(small > 0);
        let huge = Java_com_example_data_rust_RustCoreBridge_nativeEstimateModelMemoryMb(
            ptr::null_mut(),
            ptr::null_mut(),
            9_000 * 1024 * 1024,
            8192,
            12_288,
        );
        assert!(huge < 0);
    }

    #[test]
    fn jni_enforce_consent_blocks_unconsented_cloud() {
        assert_eq!(
            Java_com_example_data_rust_RustCoreBridge_nativeEnforceConsent(
                ptr::null_mut(),
                ptr::null_mut(),
                1,
                0,
            ),
            1
        );
        assert_eq!(
            Java_com_example_data_rust_RustCoreBridge_nativeEnforceConsent(
                ptr::null_mut(),
                ptr::null_mut(),
                0,
                0,
            ),
            0
        );
        assert_eq!(
            Java_com_example_data_rust_RustCoreBridge_nativeEnforceConsent(
                ptr::null_mut(),
                ptr::null_mut(),
                0,
                1,
            ),
            1
        );
    }
}
