//! Pure-Rust GGUF binary header parser and memory compatibility estimator for mobile devices
//! (targeted at ~12 GB RAM Android hardware per ADR-005).

use serde::{Deserialize, Serialize};
use std::io::Read;
use thiserror::Error;

/// Magic 4-byte ASCII signature at the start of every valid GGUF file.
pub const GGUF_MAGIC: &[u8; 4] = b"GGUF";

/// Errors raised when inspecting GGUF model files.
#[derive(Debug, Error, PartialEq, Eq)]
pub enum ModelError {
    /// File is too short to hold a 24-byte GGUF header.
    #[error("file truncated: expected at least 24 bytes for GGUF header")]
    TruncatedHeader,
    /// File does not begin with `GGUF` magic bytes.
    #[error("invalid GGUF signature")]
    InvalidMagic,
    /// Unsupported GGUF format version.
    #[error("unsupported GGUF version: {0}")]
    UnsupportedVersion(u32),
    /// Underlying I/O error.
    #[error("io error: {0}")]
    Io(String),
}

/// Parsed GGUF binary header metadata.
#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct GgufHeader {
    /// GGUF format version (typically 2 or 3).
    pub version: u32,
    /// Number of tensors in the model file.
    pub tensor_count: u64,
    /// Number of metadata key-value pairs.
    pub metadata_kv_count: u64,
}

/// Rough RAM usage estimate to guard against mobile OOM/LMK kills.
#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct MemoryEstimate {
    /// Model file size in megabytes.
    pub file_size_mb: u64,
    /// Estimated KV-cache + compute overhead in megabytes.
    pub overhead_mb: u64,
    /// Estimated total RSS in megabytes.
    pub estimated_total_mb: u64,
    /// True when the model leaves safe headroom on the target device.
    pub fits_comfortably: bool,
}

/// Parses the 24-byte little-endian GGUF header from any reader.
pub fn parse_gguf_header<R: Read>(reader: &mut R) -> Result<GgufHeader, ModelError> {
    let mut buf = [0u8; 24];
    reader
        .read_exact(&mut buf)
        .map_err(|_| ModelError::TruncatedHeader)?;
    if &buf[0..4] != GGUF_MAGIC {
        return Err(ModelError::InvalidMagic);
    }
    let version = u32::from_le_bytes([buf[4], buf[5], buf[6], buf[7]]);
    if !(1..=3).contains(&version) {
        return Err(ModelError::UnsupportedVersion(version));
    }
    let tensor_count = u64::from_le_bytes([
        buf[8], buf[9], buf[10], buf[11], buf[12], buf[13], buf[14], buf[15],
    ]);
    let metadata_kv_count = u64::from_le_bytes([
        buf[16], buf[17], buf[18], buf[19], buf[20], buf[21], buf[22], buf[23],
    ]);
    Ok(GgufHeader {
        version,
        tensor_count,
        metadata_kv_count,
    })
}

/// Estimates runtime RAM footprint for a GGUF file given context length and total device RAM.
/// Reserves ~3.5 GB headroom for OS + WebView + SQLite on mobile targets.
pub fn estimate_memory(
    file_size_bytes: u64,
    context_length: u32,
    device_total_ram_mb: u64,
) -> MemoryEstimate {
    let file_size_mb = file_size_bytes / (1024 * 1024);
    let kv_overhead_mb = ((context_length as u64) * 192) / 1024; // ~0.18 MB/tok conservative upper bound
    let overhead_mb = 512 + kv_overhead_mb;
    let estimated_total_mb = file_size_mb + overhead_mb;
    let safe_budget_mb = device_total_ram_mb.saturating_sub(3584);
    MemoryEstimate {
        file_size_mb,
        overhead_mb,
        estimated_total_mb,
        fits_comfortably: estimated_total_mb <= safe_budget_mb,
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::io::Cursor;

    #[test]
    fn parses_valid_gguf_v3_header() {
        let mut bytes = Vec::new();
        bytes.extend_from_slice(b"GGUF");
        bytes.extend_from_slice(&3u32.to_le_bytes());
        bytes.extend_from_slice(&291u64.to_le_bytes());
        bytes.extend_from_slice(&28u64.to_le_bytes());

        let header = parse_gguf_header(&mut Cursor::new(bytes)).unwrap();
        assert_eq!(header.version, 3);
        assert_eq!(header.tensor_count, 291);
        assert_eq!(header.metadata_kv_count, 28);
    }

    #[test]
    fn rejects_invalid_magic() {
        let bytes = [0u8; 24];
        assert_eq!(
            parse_gguf_header(&mut Cursor::new(bytes)),
            Err(ModelError::InvalidMagic)
        );
    }

    #[test]
    fn estimates_12gb_android_headroom() {
        let est_small = estimate_memory(2_400 * 1024 * 1024, 4096, 12_288);
        assert!(est_small.fits_comfortably);
        let est_huge = estimate_memory(9_000 * 1024 * 1024, 8192, 12_288);
        assert!(!est_huge.fits_comfortably);
    }
}
