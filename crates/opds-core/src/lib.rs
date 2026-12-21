//! OPDS 1.2 catalog data structures and strict HTTPS URL safety validation.

use serde::{Deserialize, Serialize};
use thiserror::Error;

/// Errors returned when validating an OPDS feed or acquisition URL.
#[derive(Debug, Error, PartialEq, Eq)]
pub enum OpdsPolicyError {
    /// Non-HTTPS URL scheme rejected.
    #[error("Only HTTPS OPDS URLs are permitted")]
    NonHttpsScheme,
    /// Hostname missing from URL.
    #[error("OPDS URL is missing a valid host")]
    MissingHost,
    /// Embedded credentials rejected.
    #[error("Embedded URL credentials are not permitted")]
    EmbeddedCredentials,
    /// Local or private host blocked for remote catalog downloads.
    #[error("Local or private hostnames are blocked for remote OPDS catalogs")]
    BlockedHost,
}

/// Acquisition or navigation link inside an OPDS Atom entry.
#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct OpdsLink {
    /// Validated absolute HTTPS href.
    pub href: String,
    /// Atom link relation.
    pub rel: String,
    /// Media MIME type.
    pub media_type: String,
}

/// Single catalog entry inside an OPDS 1.2 feed.
#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct OpdsEntry {
    /// Stable entry ID.
    pub id: String,
    /// Display title.
    pub title: String,
    /// Author names.
    pub author: String,
    /// Short summary excerpt.
    pub summary: String,
    /// Downloadable acquisition links.
    pub acquisition_links: Vec<OpdsLink>,
}

/// Validates that a remote OPDS catalog URL uses HTTPS, omits credentials, and avoids local hostnames.
pub fn validate_public_https_url(raw_url: &str) -> Result<String, OpdsPolicyError> {
    let trimmed = raw_url.trim();
    let rest = trimmed
        .strip_prefix("https://")
        .or_else(|| trimmed.strip_prefix("HTTPS://"))
        .ok_or(OpdsPolicyError::NonHttpsScheme)?;

    let authority = rest.split(['/', '?', '#']).next().unwrap_or("");
    if authority.contains('@') {
        return Err(OpdsPolicyError::EmbeddedCredentials);
    }
    let host = authority
        .split(':')
        .next()
        .unwrap_or("")
        .trim()
        .to_ascii_lowercase();
    if host.is_empty() {
        return Err(OpdsPolicyError::MissingHost);
    }
    if host == "localhost"
        || host.ends_with(".localhost")
        || host.ends_with(".local")
        || host == "127.0.0.1"
        || host == "0.0.0.0"
        || host.starts_with("10.")
        || host.starts_with("192.168.")
        || host.starts_with("169.254.")
    {
        return Err(OpdsPolicyError::BlockedHost);
    }
    Ok(trimmed.to_string())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn allows_public_https_catalog_urls() {
        let url = "https://standardebooks.org/feeds/opds";
        assert_eq!(validate_public_https_url(url), Ok(url.to_string()));
    }

    #[test]
    fn rejects_insecure_and_local_targets() {
        assert_eq!(
            validate_public_https_url("http://example.com/opds"),
            Err(OpdsPolicyError::NonHttpsScheme)
        );
        assert_eq!(
            validate_public_https_url("https://user:pass@example.com/opds"),
            Err(OpdsPolicyError::EmbeddedCredentials)
        );
        assert_eq!(
            validate_public_https_url("https://127.0.0.1:4096/session"),
            Err(OpdsPolicyError::BlockedHost)
        );
        assert_eq!(
            validate_public_https_url("https://localhost/feed"),
            Err(OpdsPolicyError::BlockedHost)
        );
    }
}
