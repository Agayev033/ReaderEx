//! Paragraph-aware chunking for resumable full-book translation pipelines.

use serde::{Deserialize, Serialize};

/// Default maximum characters per translation request chunk.
pub const DEFAULT_CHUNK_MAX_CHARS: usize = 1800;

/// Progress snapshot for a resumable book translation job.
#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct BookTranslationProgress {
    /// Book identifier.
    pub book_id: String,
    /// Target language BCP-47/ISO code (e.g., `"az"`, `"tr"`, `"ja"`).
    pub target_lang: String,
    /// Completed chapter count saved locally.
    pub completed_chapters: usize,
    /// Total chapters in the book.
    pub total_chapters: usize,
}

/// Splits chapter text along paragraph boundaries without exceeding `max_chars`.
///
/// Oversized single paragraphs are split along whitespace boundaries so no chunk
/// exceeds `max_chars` characters.
pub fn split_into_chunks(text: &str, max_chars: usize) -> Vec<String> {
    let limit = max_chars.max(200);
    let normalized = text.replace("\r\n", "\n");
    let mut chunks = Vec::new();
    let mut current = String::new();

    for raw_para in normalized.split("\n\n") {
        let para = raw_para.trim();
        if para.is_empty() {
            continue;
        }
        let para_len = para.chars().count();
        if para_len > limit {
            if !current.is_empty() {
                chunks.push(std::mem::take(&mut current));
            }
            let mut slice = String::new();
            for word in para.split_whitespace() {
                let extra = if slice.is_empty() { 0 } else { 1 };
                if slice.chars().count() + extra + word.chars().count() > limit && !slice.is_empty()
                {
                    chunks.push(std::mem::take(&mut slice));
                }
                if !slice.is_empty() {
                    slice.push(' ');
                }
                slice.push_str(word);
            }
            if !slice.is_empty() {
                chunks.push(slice);
            }
        } else if current.is_empty() {
            current.push_str(para);
        } else if current.chars().count() + 2 + para_len <= limit {
            current.push_str("\n\n");
            current.push_str(para);
        } else {
            chunks.push(std::mem::take(&mut current));
            current.push_str(para);
        }
    }
    if !current.is_empty() {
        chunks.push(current);
    }
    chunks
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn groups_short_paragraphs_within_limit() {
        let text = "First paragraph.\n\nSecond paragraph.\n\nThird paragraph.";
        let chunks = split_into_chunks(text, 200);
        assert_eq!(chunks.len(), 1);
        assert!(chunks[0].contains("First paragraph."));
        assert!(chunks[0].contains("Third paragraph."));
    }

    #[test]
    fn splits_long_paragraphs_cleanly() {
        let long = "word ".repeat(120);
        let chunks = split_into_chunks(&long, 220);
        assert!(chunks.len() >= 2);
        assert!(chunks.iter().all(|c| c.chars().count() <= 220));
    }
}
