//! Persistent library, annotations, reading sessions, and appearance settings.

use reader_core::TypographySettings;
use serde::{Deserialize, Serialize};
use std::fs;
use std::path::PathBuf;
use std::time::{SystemTime, UNIX_EPOCH};

/// A book imported into the local library.
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct BookRecord {
    pub id: String,
    pub title: String,
    pub author: String,
    pub format: String,
    pub file_path: String,
    pub file_size: u64,
    pub sha256: String,
    pub added_at_ms: u64,
    pub last_opened_ms: u64,
    pub chapter_count: usize,
    pub word_count: u64,
    pub chapter_index: usize,
    pub scroll_fraction: f32,
    pub shelf: String,
    pub bookmarked: bool,
}

impl BookRecord {
    /// Fraction of chapters completed, in `[0.0, 1.0]`.
    pub fn progress(&self) -> f32 {
        if self.chapter_count == 0 {
            0.0
        } else {
            (self.chapter_index as f32 / self.chapter_count as f32).clamp(0.0, 1.0)
        }
    }
}

/// A saved highlight, underline, note, or bookmark.
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Annotation {
    pub id: String,
    pub book_id: String,
    pub chapter_index: usize,
    pub quote: String,
    pub note: String,
    pub style: String,
    pub color: String,
    pub created_at_ms: u64,
}

/// One day's accumulated reading duration (seconds since Unix epoch day).
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ReadingSession {
    pub day_epoch: i64,
    pub duration_seconds: u64,
}

/// Desktop-specific preferences layered on the shared typography model.
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AppSettings {
    #[serde(flatten)]
    pub typography: TypographySettings,
    pub wpm: u32,
    pub tts_rate: f32,
    pub show_status_bar: bool,
}

impl Default for AppSettings {
    fn default() -> Self {
        Self {
            typography: TypographySettings::default(),
            wpm: 220,
            tts_rate: 1.0,
            show_status_bar: true,
        }
    }
}

/// Complete on-disk library state.
#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct LibraryData {
    #[serde(default)]
    pub version: u32,
    #[serde(default)]
    pub books: Vec<BookRecord>,
    #[serde(default)]
    pub annotations: Vec<Annotation>,
    #[serde(default)]
    pub sessions: Vec<ReadingSession>,
    #[serde(default)]
    pub settings: AppSettings,
}

impl LibraryData {
    /// Returns the platform-appropriate path for the persisted library index.
    pub fn storage_path() -> PathBuf {
        let base = dirs::data_dir().unwrap_or_else(|| PathBuf::from("."));
        base.join("ReaderEX").join("library.json")
    }

    /// Loads the library index, returning an empty library if absent or corrupt.
    pub fn load() -> Self {
        let path = Self::storage_path();
        fs::read_to_string(&path)
            .ok()
            .and_then(|raw| serde_json::from_str(&raw).ok())
            .unwrap_or_default()
    }

    /// Atomically writes the library index to disk.
    pub fn save(&self) -> std::io::Result<()> {
        let path = Self::storage_path();
        if let Some(parent) = path.parent() {
            fs::create_dir_all(parent)?;
        }
        let tmp = path.with_extension("json.tmp");
        fs::write(
            &tmp,
            serde_json::to_string_pretty(self).map_err(std::io::Error::other)?,
        )?;
        fs::rename(tmp, path)
    }

    /// Looks up a book by its content SHA-256.
    pub fn find_by_sha256(&self, sha256: &str) -> Option<&BookRecord> {
        self.books.iter().find(|b| b.sha256 == sha256)
    }

    /// Looks up a book by its identifier.
    pub fn find_by_id(&self, id: &str) -> Option<&BookRecord> {
        self.books.iter().find(|b| b.id == id)
    }

    /// Records reading activity for the current UTC day.
    pub fn record_reading_seconds(&mut self, seconds: u64) {
        if seconds == 0 {
            return;
        }
        let day = (now_ms() / 86_400_000) as i64;
        if let Some(session) = self.sessions.iter_mut().find(|s| s.day_epoch == day) {
            session.duration_seconds = session.duration_seconds.saturating_add(seconds);
        } else {
            self.sessions.push(ReadingSession {
                day_epoch: day,
                duration_seconds: seconds,
            });
            self.sessions.truncate(365);
        }
    }

    /// Annotations for a given book, ordered newest first.
    pub fn annotations_for(&self, book_id: &str) -> Vec<&Annotation> {
        let mut items: Vec<&Annotation> = self
            .annotations
            .iter()
            .filter(|a| a.book_id == book_id)
            .collect();
        items.sort_by_key(|a| std::cmp::Reverse(a.created_at_ms));
        items
    }

    /// Renders all annotations for a book as Markdown.
    pub fn export_annotations_markdown(&self, book_id: &str) -> String {
        let title = self
            .find_by_id(book_id)
            .map(|b| b.title.as_str())
            .unwrap_or("Unknown Book");
        let mut out = format!("# Reading Notes — {title}\n\n");
        for a in self.annotations_for(book_id) {
            out.push_str(&format!(
                "## {} · Chapter {} ({})\n\n> {}\n\n",
                a.style,
                a.chapter_index + 1,
                a.color,
                a.quote.replace('\n', "\n> ")
            ));
            if !a.note.is_empty() {
                out.push_str(&format!("Note: {}\n\n", a.note));
            }
        }
        out
    }

    /// Renders all annotations for a book as JSON.
    pub fn export_annotations_json(&self, book_id: &str) -> String {
        let items: Vec<&Annotation> = self.annotations_for(book_id);
        serde_json::to_string_pretty(&items).unwrap_or_else(|_| "[]".to_owned())
    }
}

/// Current Unix timestamp in milliseconds.
pub fn now_ms() -> u64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_millis() as u64)
        .unwrap_or(0)
}

/// Generates a short unique identifier without external dependencies.
pub fn make_id() -> String {
    use std::sync::atomic::{AtomicU64, Ordering};
    static COUNTER: AtomicU64 = AtomicU64::new(0);
    format!(
        "{:x}-{:x}-{:x}",
        now_ms(),
        std::process::id(),
        COUNTER.fetch_add(1, Ordering::Relaxed)
    )
}
