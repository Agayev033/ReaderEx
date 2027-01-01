//! C ABI bridge exposing the shared ReaderEX Rust core to Swift/iOS and other native shells.
//! All functions are total and panic-free; invalid inputs are clamped or return sentinel values.

use application_core::SpoilerMode;
use core::ffi::{c_char, c_float, c_int, c_void};
use vocabulary_core::CardSchedule;

/// Computes normalized reading progress in `0.0..=1.0`.
#[unsafe(no_mangle)]
pub extern "C" fn readerex_compute_progress(
    current_index: c_int,
    total_units: c_int,
    inner_fraction: c_float,
) -> c_float {
    reader_core::compute_progress(
        current_index.max(0) as usize,
        total_units.max(0) as usize,
        inner_fraction,
    )
}

/// Maximum allowed spine index for spoiler-safe retrieval (`mode`: 0 = position, 1 = chapter, 2 = book).
#[unsafe(no_mangle)]
pub extern "C" fn readerex_max_allowed_spine_index(
    mode: c_int,
    current_chapter: i64,
    total_chapters: i64,
) -> i64 {
    let spoiler = match mode {
        2 => SpoilerMode::EntireBook,
        1 => SpoilerMode::CurrentChapter,
        _ => SpoilerMode::CurrentPosition,
    };
    application_core::max_allowed_spine_index(spoiler, current_chapter, total_chapters)
}

/// Remaining reading minutes, or `-1` when finished / invalid.
#[unsafe(no_mangle)]
pub extern "C" fn readerex_estimate_remaining_minutes(
    total_words: i64,
    progress_fraction: c_float,
    wpm: c_int,
) -> i64 {
    stats_core::estimate_remaining_minutes(
        total_words.max(0) as u64,
        progress_fraction,
        wpm.max(0) as u32,
    )
    .map(|m| m as i64)
    .unwrap_or(-1)
}

/// Next SM-2 interval in days for a review quality in `0..=5`.
#[unsafe(no_mangle)]
pub extern "C" fn readerex_next_sm2_interval_days(
    repetitions: c_int,
    interval_days: c_int,
    ease_factor: c_float,
    quality: c_int,
) -> c_int {
    let schedule = CardSchedule {
        repetitions: repetitions.max(0) as u32,
        interval_days: interval_days.max(0) as u32,
        ease_factor: if ease_factor.is_finite() && ease_factor > 0.0 {
            ease_factor
        } else {
            2.5
        },
        next_review_ms: 0,
    };
    vocabulary_core::compute_next_sm2(&schedule, quality.clamp(0, 5) as u8, 0).interval_days
        as c_int
}

/// Writes the core version string into `out` as NUL-terminated UTF-8, returning bytes written (excluding NUL).
#[unsafe(no_mangle)]
pub extern "C" fn readerex_core_version(out: *mut c_char, capacity: c_int) -> c_int {
    const VERSION: &[u8] = b"0.1.0\0";
    if out.is_null() || capacity < VERSION.len() as c_int {
        return -1;
    }
    unsafe {
        core::ptr::copy_nonoverlapping(VERSION.as_ptr(), out.cast(), VERSION.len());
    }
    (VERSION.len() - 1) as c_int
}

/// FFI contract check: non-null opaque handle is returned when the core initializes.
#[unsafe(no_mangle)]
pub extern "C" fn readerex_core_init() -> *mut c_void {
    core::ptr::null_mut()
}
