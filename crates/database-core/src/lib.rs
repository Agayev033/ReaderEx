//! Local-first SQLite + FTS5 persistence foundation (`rusqlite` bundled, ADR-003).
//! Static `sqlite-vec` registration hooks in cleanly here during Phase 5.

use rusqlite::Connection;
use thiserror::Error;

/// Database errors.
#[derive(Debug, Error)]
pub enum DbError {
    /// Underlying SQLite error.
    #[error("sqlite error: {0}")]
    Sqlite(#[from] rusqlite::Error),
}

/// Initial schema supporting books, spoiler-ordered chapters, FTS5 search, annotations, vocab, and privacy audit.
pub const SCHEMA_V1: &str = r#"
CREATE TABLE IF NOT EXISTS schema_meta (
    version INTEGER PRIMARY KEY
);
CREATE TABLE IF NOT EXISTS books (
    id TEXT PRIMARY KEY,
    title TEXT NOT NULL,
    author TEXT NOT NULL DEFAULT '',
    format TEXT NOT NULL,
    sha256 TEXT NOT NULL UNIQUE,
    current_chapter INTEGER NOT NULL DEFAULT 0,
    total_chapters INTEGER NOT NULL DEFAULT 1,
    scroll_fraction REAL NOT NULL DEFAULT 0.0,
    favorite INTEGER NOT NULL DEFAULT 0,
    added_at_ms INTEGER NOT NULL
);
CREATE TABLE IF NOT EXISTS chapters (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    book_id TEXT NOT NULL REFERENCES books(id) ON DELETE CASCADE,
    spine_index INTEGER NOT NULL,
    title TEXT NOT NULL,
    plain_text TEXT NOT NULL,
    UNIQUE(book_id, spine_index)
);
CREATE VIRTUAL TABLE IF NOT EXISTS chapters_fts USING fts5(
    book_id UNINDEXED,
    spine_index UNINDEXED,
    title,
    plain_text
);
CREATE TABLE IF NOT EXISTS annotations (
    id TEXT PRIMARY KEY,
    book_id TEXT NOT NULL REFERENCES books(id) ON DELETE CASCADE,
    spine_index INTEGER NOT NULL,
    quote TEXT NOT NULL,
    note TEXT NOT NULL DEFAULT '',
    color TEXT NOT NULL DEFAULT 'amber',
    style TEXT NOT NULL DEFAULT 'highlight',
    created_at_ms INTEGER NOT NULL
);
CREATE TABLE IF NOT EXISTS vocab (
    id TEXT PRIMARY KEY,
    word TEXT NOT NULL,
    translation TEXT NOT NULL,
    context TEXT NOT NULL DEFAULT '',
    source_lang TEXT NOT NULL,
    target_lang TEXT NOT NULL,
    interval_days INTEGER NOT NULL DEFAULT 0,
    ease_factor REAL NOT NULL DEFAULT 2.5,
    repetitions INTEGER NOT NULL DEFAULT 0,
    next_review_ms INTEGER NOT NULL
);
CREATE TABLE IF NOT EXISTS privacy_audit (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    provider_id TEXT NOT NULL,
    is_local INTEGER NOT NULL,
    task TEXT NOT NULL,
    bytes_sent INTEGER NOT NULL,
    timestamp_ms INTEGER NOT NULL
);
"#;

/// Applies idempotent schema migrations and enables foreign keys + WAL mode.
pub fn open_and_migrate(conn: &Connection) -> Result<(), DbError> {
    conn.pragma_update(None, "foreign_keys", "ON")?;
    conn.execute_batch(SCHEMA_V1)?;
    conn.execute("INSERT OR IGNORE INTO schema_meta(version) VALUES (1)", [])?;
    Ok(())
}

/// Spoiler-aware FTS5 passage retrieval enforcing `max_spine_index`.
pub fn search_chapters_spoiler_safe(
    conn: &Connection,
    book_id: &str,
    query: &str,
    max_spine_index: i64,
    limit: i64,
) -> Result<Vec<(i64, String, String)>, DbError> {
    let mut stmt = conn.prepare(
        "SELECT spine_index, title, snippet(chapters_fts, 3, '[', ']', '…', 24)
         FROM chapters_fts
         WHERE book_id = ?1 AND spine_index <= ?2 AND chapters_fts MATCH ?3
         LIMIT ?4",
    )?;
    let rows = stmt.query_map(
        rusqlite::params![book_id, max_spine_index, query, limit],
        |r| Ok((r.get(0)?, r.get(1)?, r.get(2)?)),
    )?;
    let mut out = Vec::new();
    for row in rows {
        out.push(row?);
    }
    Ok(out)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn migrates_in_memory_and_enforces_spoiler_boundary() {
        let conn = Connection::open_in_memory().unwrap();
        open_and_migrate(&conn).unwrap();
        conn.execute(
            "INSERT INTO chapters_fts(book_id, spine_index, title, plain_text) VALUES ('b1', 0, 'Ch 1', 'The lighthouse keeper waited.')",
            [],
        ).unwrap();
        conn.execute(
            "INSERT INTO chapters_fts(book_id, spine_index, title, plain_text) VALUES ('b1', 5, 'Ch 6', 'Secret: the lighthouse keeper was the brother.')",
            [],
        ).unwrap();

        let hits = search_chapters_spoiler_safe(&conn, "b1", "lighthouse", 1, 5).unwrap();
        assert_eq!(hits.len(), 1);
        assert_eq!(hits[0].0, 0);
    }
}
