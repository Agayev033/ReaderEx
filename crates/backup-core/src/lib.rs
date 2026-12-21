//! Versioned backup manifest parsing and non-destructive merge preview statistics.

use serde::{Deserialize, Serialize};
use std::collections::HashSet;
use thiserror::Error;

/// Errors returned while inspecting backup payloads.
#[derive(Debug, Error)]
pub enum BackupError {
    /// Payload could not be parsed as valid JSON matching the backup manifest shape.
    #[error("Invalid backup manifest: {0}")]
    InvalidJson(#[from] serde_json::Error),
    /// Unsupported backup schema version.
    #[error("Unsupported backup schema version: {0}")]
    UnsupportedSchema(u32),
}

/// Minimal book descriptor stored inside a backup manifest.
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct BackupBookRef {
    /// Stable local book identifier.
    pub id: String,
}

/// Minimal annotation descriptor stored inside a backup manifest.
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct BackupAnnotationRef {
    /// Owning book identifier.
    #[serde(rename = "bookId")]
    pub book_id: String,
}

/// Minimal vocabulary card marker stored inside a backup manifest.
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct BackupVocabRef {
    /// Word/headword text.
    pub word: String,
}

/// Decrypted backup manifest metadata used before merging into local storage.
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct BackupManifest {
    /// Manifest format version (currently `1`).
    #[serde(rename = "schemaVersion", default = "default_schema_version")]
    pub schema_version: u32,
    /// Export timestamp in Unix milliseconds.
    #[serde(rename = "exportedAtMs", default)]
    pub exported_at_ms: u64,
    /// Referenced books.
    #[serde(default)]
    pub books: Vec<BackupBookRef>,
    /// Annotations included in the backup.
    #[serde(default)]
    pub annotations: Vec<BackupAnnotationRef>,
    /// Vocabulary cards included in the backup.
    #[serde(default)]
    pub vocabulary: Vec<BackupVocabRef>,
}

fn default_schema_version() -> u32 {
    1
}

/// Summary counts shown to the user before confirming a backup merge.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct BackupPreview {
    /// Manifest schema version.
    pub schema_version: u32,
    /// Export timestamp in Unix milliseconds.
    pub exported_at_ms: u64,
    /// Total books referenced in the backup.
    pub total_books: usize,
    /// Books that already exist on the current device.
    pub matching_books: usize,
    /// Total annotations stored in the backup.
    pub total_annotations: usize,
    /// Annotations belonging to books present on this device.
    pub matching_annotations: usize,
    /// Total vocabulary cards to merge.
    pub total_vocab: usize,
}

/// Parses a decrypted backup JSON payload and computes safe merge preview counts.
pub fn inspect_backup(
    decrypted_json: &str,
    local_book_ids: &HashSet<String>,
) -> Result<BackupPreview, BackupError> {
    let manifest: BackupManifest = serde_json::from_str(decrypted_json)?;
    if manifest.schema_version != 1 {
        return Err(BackupError::UnsupportedSchema(manifest.schema_version));
    }
    let matching_books = manifest
        .books
        .iter()
        .filter(|b| local_book_ids.contains(&b.id))
        .count();
    let matching_annotations = manifest
        .annotations
        .iter()
        .filter(|a| local_book_ids.contains(&a.book_id))
        .count();

    Ok(BackupPreview {
        schema_version: manifest.schema_version,
        exported_at_ms: manifest.exported_at_ms,
        total_books: manifest.books.len(),
        matching_books,
        total_annotations: manifest.annotations.len(),
        matching_annotations,
        total_vocab: manifest.vocabulary.len(),
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn computes_matching_counts_for_preview() {
        let json = r#"{
            "schemaVersion": 1,
            "exportedAtMs": 123456,
            "books": [{"id": "b1"}, {"id": "b2"}],
            "annotations": [{"bookId": "b1"}, {"bookId": "b2"}, {"bookId": "b1"}],
            "vocabulary": [{"word": "ataraxia"}]
        }"#;
        let local = HashSet::from([String::from("b1")]);
        let preview = inspect_backup(json, &local).expect("valid backup");
        assert_eq!(preview.total_books, 2);
        assert_eq!(preview.matching_books, 1);
        assert_eq!(preview.total_annotations, 3);
        assert_eq!(preview.matching_annotations, 2);
        assert_eq!(preview.total_vocab, 1);
    }

    #[test]
    fn rejects_unsupported_schema_version() {
        let json = r#"{"schemaVersion": 99}"#;
        let local = HashSet::new();
        assert!(matches!(
            inspect_backup(json, &local),
            Err(BackupError::UnsupportedSchema(99))
        ));
    }
}
