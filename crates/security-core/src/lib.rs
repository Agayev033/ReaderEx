//! Security invariants: archive path sanitization (Zip Slip guard), explicit cloud consent gate,
//! and secret-redacted outbound audit logging.

use serde::{Deserialize, Serialize};
use std::path::{Component, Path, PathBuf};
use thiserror::Error;

/// Errors raised by security guards.
#[derive(Debug, Error, PartialEq, Eq)]
pub enum SecurityError {
    /// Archive entry escaped the sandbox directory.
    #[error("unsafe archive entry path rejected: {0}")]
    UnsafeArchivePath(String),
    /// Archive exceeded configured decompression limits.
    #[error("archive exceeds safety limit ({limit} bytes)")]
    ArchiveLimitExceeded {
        /// Configured byte cap.
        limit: u64,
    },
    /// Outbound cloud transmission blocked until user consents.
    #[error("explicit user consent required before sending book content to {provider}")]
    ConsentRequired {
        /// Target external provider identifier.
        provider: String,
    },
}

/// Validates that an archive entry path stays strictly inside `sandbox_root`.
pub fn safe_archive_destination(
    sandbox_root: &Path,
    entry_name: &str,
) -> Result<PathBuf, SecurityError> {
    if entry_name.contains('\0') {
        return Err(SecurityError::UnsafeArchivePath(entry_name.to_owned()));
    }
    let rel = Path::new(entry_name);
    if rel.is_absolute() {
        return Err(SecurityError::UnsafeArchivePath(entry_name.to_owned()));
    }
    let mut clean = PathBuf::new();
    for component in rel.components() {
        match component {
            Component::Normal(part) => clean.push(part),
            Component::CurDir => {}
            Component::ParentDir | Component::RootDir | Component::Prefix(_) => {
                return Err(SecurityError::UnsafeArchivePath(entry_name.to_owned()));
            }
        }
    }
    Ok(sandbox_root.join(clean))
}

/// Records an outbound network transmission without ever storing API keys or full book text.
#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct AuditRecord {
    /// Provider name (e.g., `opencode-local`, `claude`, `deepl`).
    pub provider_id: String,
    /// True when endpoint is strictly local/loopback.
    pub is_local: bool,
    /// Task type (`chat`, `translate`, `connection_test`).
    pub task: String,
    /// Payload size in bytes.
    pub bytes_sent: u64,
    /// Unix epoch milliseconds.
    pub timestamp_ms: i64,
}

/// Ensures book content never leaves the device without explicit permission.
pub fn enforce_consent(
    provider_id: &str,
    is_local: bool,
    user_consented: bool,
) -> Result<(), SecurityError> {
    if is_local || user_consented {
        Ok(())
    } else {
        Err(SecurityError::ConsentRequired {
            provider: provider_id.to_owned(),
        })
    }
}

/// Redacts credentials for safe display/logging.
pub fn redact_secret(secret: &str) -> String {
    if secret.len() <= 6 {
        return "••••••".to_owned();
    }
    let char_count = secret.chars().count();
    let suffix: String = secret.chars().skip(char_count.saturating_sub(4)).collect();
    format!("••••{suffix}")
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn rejects_zip_slip_traversal() {
        let root = Path::new("/sandbox/books");
        assert!(safe_archive_destination(root, "../evil.sh").is_err());
        assert!(safe_archive_destination(root, "/etc/passwd").is_err());
        assert_eq!(
            safe_archive_destination(root, "OEBPS/ch1.xhtml").unwrap(),
            PathBuf::from("/sandbox/books/OEBPS/ch1.xhtml")
        );
    }

    #[test]
    fn blocks_cloud_without_consent() {
        assert!(enforce_consent("ollama-local", true, false).is_ok());
        assert!(enforce_consent("claude", false, false).is_err());
        assert!(enforce_consent("claude", false, true).is_ok());
    }

    #[test]
    fn redacts_multibyte_secrets_without_panicking() {
        assert_eq!(redact_secret("abc"), "••••••");
        assert_eq!(redact_secret("süper-çış"), "••••-çış");
    }
}
