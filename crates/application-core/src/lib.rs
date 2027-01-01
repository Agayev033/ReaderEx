//! Shared application facade designed to sit behind UniFFI (Android Kotlin / Apple Swift)
//! and desktop shells without duplicating domain logic across platforms.

use serde::{Deserialize, Serialize};
use thiserror::Error;

/// Unified application error type mapped across FFI boundaries.
#[derive(Debug, Error)]
pub enum AppError {
    /// Security or consent policy blocked the action.
    #[error(transparent)]
    Security(#[from] security_core::SecurityError),
    /// Database error.
    #[error(transparent)]
    Database(#[from] database_core::DbError),
    /// Host platform adapter error.
    #[error(transparent)]
    Platform(#[from] platform_core::PlatformError),
}

/// Controls which chapters may be retrieved during RAG / Ask This Book queries.
#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq)]
pub enum SpoilerMode {
    /// Restrict retrieval strictly up to the active reading position.
    CurrentPosition,
    /// Restrict retrieval up to and including the active chapter.
    CurrentChapter,
    /// Allow retrieval across the entire book.
    EntireBook,
}

/// Computes the maximum allowed spine index for spoiler-safe retrieval.
pub fn max_allowed_spine_index(
    mode: SpoilerMode,
    current_chapter: i64,
    total_chapters: i64,
) -> i64 {
    match mode {
        SpoilerMode::CurrentPosition | SpoilerMode::CurrentChapter => current_chapter.max(0),
        SpoilerMode::EntireBook => total_chapters.saturating_sub(1).max(0),
    }
}

/// Priority translation language catalog (ISO 639-1 codes).
pub const PRIORITY_LANGUAGES: &[(&str, &str)] = &[
    ("az", "Azerbaijani"),
    ("tr", "Turkish"),
    ("en", "English"),
    ("ru", "Russian"),
    ("de", "German"),
    ("zh", "Chinese"),
    ("ja", "Japanese"),
    ("es", "Spanish"),
    ("fr", "French"),
];
