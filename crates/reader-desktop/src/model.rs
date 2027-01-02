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

/// SM-2 vocabulary card.
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct VocabCard {
    pub id: String,
    pub word: String,
    pub meaning: String,
    pub book_title: String,
    pub repetitions: u32,
    pub interval_days: u32,
    pub ease_factor: f32,
    pub due_at_ms: u64,
    pub created_at_ms: u64,
}
impl VocabCard {
    pub fn new(word: String, meaning: String, book_title: String) -> Self {
        let now = now_ms();
        Self {
            id: make_id(),
            word,
            meaning,
            book_title,
            repetitions: 0,
            interval_days: 0,
            ease_factor: 2.5,
            due_at_ms: now,
            created_at_ms: now,
        }
    }
    pub fn review(&mut self, quality: u8, now: u64) {
        let q = quality.min(5) as f32;
        let mut ef = self.ease_factor + (0.1 - (5.0 - q) * (0.08 + (5.0 - q) * 0.02));
        if ef < 1.3 {
            ef = 1.3;
        }
        if q < 3.0 {
            self.repetitions = 0;
            self.interval_days = 1;
        } else {
            self.interval_days = match self.repetitions {
                0 => 1,
                1 => 6,
                _ => ((self.interval_days as f32) * ef).round() as u32,
            };
            self.repetitions += 1;
        }
        self.ease_factor = ef;
        self.due_at_ms = now + (self.interval_days as u64) * 86_400_000;
    }
    pub fn mastered(&self) -> bool {
        self.repetitions >= 3 && self.interval_days >= 6
    }
}

#[derive(Debug, Clone, Serialize, Deserialize, Default)]
pub struct ProviderConfig {
    pub id: String,
    pub label: String,
    pub kind: String,
    pub endpoint: String,
    pub model: String,
    pub api_key: String,
    pub enabled: bool,
}
#[derive(Debug, Clone, Serialize, Deserialize, Default)]
pub struct SyncConfig {
    pub webdav_url: String,
    pub webdav_user: String,
    pub webdav_password: String,
    pub koreader_url: String,
    pub koreader_user: String,
    pub koreader_password: String,
}
#[derive(Debug, Clone, Serialize, Deserialize, Default)]
pub struct ChatMessage {
    pub id: String,
    pub book_id: String,
    pub role: String,
    pub content: String,
    pub created_at_ms: u64,
}
#[derive(Debug, Clone, Serialize, Deserialize, Default)]
pub struct TranslationEntry {
    pub id: String,
    pub source_lang: String,
    pub target_lang: String,
    pub provider: String,
    pub input: String,
    pub output: String,
    pub created_at_ms: u64,
}
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct CustomReaderTheme {
    pub bg: String,
    pub fg: String,
    pub accent: String,
}
impl Default for CustomReaderTheme {
    fn default() -> Self {
        Self {
            bg: "#FAF6EE".into(),
            fg: "#1C1B17".into(),
            accent: "#1B4D43".into(),
        }
    }
}
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct OutboundAudit {
    pub provider_id: String,
    pub task: String,
    pub bytes_sent: u64,
    pub is_local: bool,
    pub timestamp_ms: i64,
}

/// Desktop-specific preferences layered on the shared typography model.
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AppSettings {
    #[serde(flatten)]
    pub typography: TypographySettings,
    pub wpm: u32,
    pub tts_rate: f32,
    pub show_status_bar: bool,
    #[serde(default = "d_font")]
    pub font_family: String,
    #[serde(default = "d_dir")]
    pub writing_direction: String,
    #[serde(default = "d_lang")]
    pub language: String,
    #[serde(default = "d_goal")]
    pub daily_goal_minutes: u32,
    #[serde(default)]
    pub custom_reader_theme_enabled: bool,
    #[serde(default)]
    pub custom_reader_theme: CustomReaderTheme,
    #[serde(default)]
    pub providers: Vec<ProviderConfig>,
    #[serde(default)]
    pub sync: SyncConfig,
    #[serde(default)]
    pub consent_granted: Vec<String>,
}
fn d_font() -> String {
    "Serif".into()
}
fn d_dir() -> String {
    "LTR".into()
}
fn d_lang() -> String {
    "en".into()
}
fn d_goal() -> u32 {
    30
}

impl Default for AppSettings {
    fn default() -> Self {
        Self {
            typography: TypographySettings::default(),
            wpm: 220,
            tts_rate: 1.0,
            show_status_bar: true,
            font_family: d_font(),
            writing_direction: d_dir(),
            language: d_lang(),
            daily_goal_minutes: d_goal(),
            custom_reader_theme_enabled: false,
            custom_reader_theme: CustomReaderTheme::default(),
            providers: default_providers(),
            sync: SyncConfig::default(),
            consent_granted: Vec::new(),
        }
    }
}

pub fn default_providers() -> Vec<ProviderConfig> {
    vec![
        ProviderConfig {
            id: "ollama-local".into(),
            label: "Ollama (local)".into(),
            kind: "openai-compatible".into(),
            endpoint: "http://127.0.0.1:11434/v1/chat/completions".into(),
            model: "qwen2.5:3b".into(),
            api_key: String::new(),
            enabled: true,
        },
        ProviderConfig {
            id: "openai".into(),
            label: "OpenAI / Compatible".into(),
            kind: "openai-compatible".into(),
            endpoint: "https://api.openai.com/v1/chat/completions".into(),
            model: "gpt-4o-mini".into(),
            api_key: String::new(),
            enabled: false,
        },
        ProviderConfig {
            id: "deepl".into(),
            label: "DeepL Translate".into(),
            kind: "deepl".into(),
            endpoint: "https://api-free.deepl.com/v2/translate".into(),
            model: String::new(),
            api_key: String::new(),
            enabled: false,
        },
    ]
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
    #[serde(default)]
    pub vocab: Vec<VocabCard>,
    #[serde(default)]
    pub chat: Vec<ChatMessage>,
    #[serde(default)]
    pub translations: Vec<TranslationEntry>,
    #[serde(default)]
    pub audit_log: Vec<OutboundAudit>,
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

    pub fn record_outbound(
        &mut self,
        provider_id: &str,
        task: &str,
        bytes_sent: u64,
        is_local: bool,
    ) {
        self.audit_log.push(OutboundAudit {
            provider_id: provider_id.to_owned(),
            task: task.to_owned(),
            bytes_sent,
            is_local,
            timestamp_ms: now_ms() as i64,
        });
        if self.audit_log.len() > 500 {
            let drain = self.audit_log.len() - 500;
            self.audit_log.drain(0..drain);
        }
    }
    pub fn append_chat(&mut self, book_id: &str, role: &str, content: &str) {
        self.chat.push(ChatMessage {
            id: make_id(),
            book_id: book_id.to_owned(),
            role: role.to_owned(),
            content: content.to_owned(),
            created_at_ms: now_ms(),
        });
        if self.chat.len() > 400 {
            let drain = self.chat.len() - 400;
            self.chat.drain(0..drain);
        }
    }
    pub fn save_translation(
        &mut self,
        input: String,
        output: String,
        source: String,
        target: String,
        provider: String,
    ) {
        let word = input.trim().to_owned();
        self.translations.push(TranslationEntry {
            id: make_id(),
            source_lang: source,
            target_lang: target,
            provider,
            input: input.clone(),
            output: output.clone(),
            created_at_ms: now_ms(),
        });
        if self.translations.len() > 300 {
            let drain = self.translations.len() - 300;
            self.translations.drain(0..drain);
        }
        if !word.is_empty()
            && !word.contains('\n')
            && word.len() <= 80
            && !self
                .vocab
                .iter()
                .any(|c| c.word.eq_ignore_ascii_case(&word))
        {
            self.vocab
                .push(VocabCard::new(word, output, "Translator".into()));
        }
    }
    pub fn export_vocab_tsv(&self) -> String {
        let mut out = String::from("Word\tMeaning\tBook\tInterval(days)\n");
        for c in &self.vocab {
            out.push_str(&format!(
                "{}\t{}\t{}\t{}\n",
                c.word.replace('\t', " "),
                c.meaning.replace('\t', " "),
                c.book_title.replace('\t', " "),
                c.interval_days
            ));
        }
        out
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

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn vocab_sm2_review_schedules_future_reviews() {
        let now = 1_700_000_000_000u64;
        let mut card = VocabCard::new(
            "serendipity".into(),
            "finding good things by chance".into(),
            "Book".into(),
        );
        card.review(4, now);
        assert_eq!(card.interval_days, 1);
        assert_eq!(card.due_at_ms, now + 86_400_000);
        card.review(4, now + 86_400_000);
        assert!(card.interval_days >= 6);
        assert!(!card.mastered());
        card.review(5, now + 7 * 86_400_000);
        assert!(card.mastered());
        let ef_before = card.ease_factor;
        card.review(1, now + 30 * 86_400_000);
        assert_eq!(card.repetitions, 0);
        assert_eq!(card.interval_days, 1);
        assert!(card.ease_factor < ef_before);
    }

    #[test]
    fn translation_history_auto_adds_vocab() {
        let mut lib = LibraryData::default();
        lib.save_translation(
            "ephemeral".into(),
            "short-lived".into(),
            "en".into(),
            "ru".into(),
            "deepl".into(),
        );
        assert_eq!(lib.translations.len(), 1);
        assert_eq!(lib.vocab.len(), 1);
        assert_eq!(lib.vocab[0].word, "ephemeral");
        assert!(lib.export_vocab_tsv().contains("ephemeral\tshort-lived"));
        lib.record_outbound("deepl", "translate", 42, false);
        assert_eq!(lib.audit_log.len(), 1);
        assert!(!lib.audit_log[0].is_local);
    }
}
