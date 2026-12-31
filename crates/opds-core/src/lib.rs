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

use std::net::{IpAddr, Ipv4Addr, Ipv6Addr};

/// Validates a remote OPDS URL: HTTPS only, no credentials, no local/private hosts.
pub fn validate_public_https_url(raw_url: &str) -> Result<String, OpdsPolicyError> {
    let trimmed = raw_url.trim();
    let prefix = trimmed.get(..8).ok_or(OpdsPolicyError::NonHttpsScheme)?;
    if !prefix.eq_ignore_ascii_case("https://") {
        return Err(OpdsPolicyError::NonHttpsScheme);
    }
    let rest = &trimmed[8..];

    let authority = rest.split(['/', '?', '#']).next().unwrap_or("");
    if authority.contains('@') {
        return Err(OpdsPolicyError::EmbeddedCredentials);
    }
    let bare_host = if let Some(after_open) = authority.strip_prefix('[') {
        let end = after_open.find(']').ok_or(OpdsPolicyError::MissingHost)?;
        &after_open[..end]
    } else {
        authority.split(':').next().unwrap_or("")
    };
    let host = bare_host.trim().to_ascii_lowercase();
    if host.is_empty() {
        return Err(OpdsPolicyError::MissingHost);
    }
    if host == "localhost"
        || host.ends_with(".localhost")
        || host.ends_with(".local")
        || host.parse::<IpAddr>().is_ok_and(is_private_or_reserved_ip)
    {
        return Err(OpdsPolicyError::BlockedHost);
    }
    Ok(trimmed.to_string())
}

fn is_private_or_reserved_v4(v4: Ipv4Addr) -> bool {
    let o = v4.octets();
    v4.is_loopback()
        || v4.is_private()
        || v4.is_link_local()
        || v4.is_multicast()
        || v4.is_unspecified()
        || o[0] == 0
        || (o[0] == 100 && (64..=127).contains(&o[1]))
}

fn is_private_or_reserved_ip(ip: IpAddr) -> bool {
    match ip {
        IpAddr::V4(v4) => is_private_or_reserved_v4(v4),
        IpAddr::V6(v6) => {
            if let Some(mapped) = v6.to_ipv4_mapped() {
                return is_private_or_reserved_v4(mapped);
            }
            let seg0 = v6.segments()[0];
            let is_ula = (seg0 & 0xfe00) == 0xfc00;
            let is_link_local = (seg0 & 0xffc0) == 0xfe80;
            v6 == Ipv6Addr::LOCALHOST
                || v6.is_unspecified()
                || v6.is_multicast()
                || is_ula
                || is_link_local
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn allows_public_https_catalog_urls() {
        let url = "https://standardebooks.org/feeds/opds";
        assert_eq!(validate_public_https_url(url), Ok(url.to_string()));
        let mixed = "Https://standardebooks.org/feeds/opds";
        assert_eq!(validate_public_https_url(mixed), Ok(mixed.to_string()));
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
            validate_public_https_url("https://172.16.0.1/feed"),
            Err(OpdsPolicyError::BlockedHost)
        );
        assert_eq!(
            validate_public_https_url("https://[::1]:443/feed"),
            Err(OpdsPolicyError::BlockedHost)
        );
        assert_eq!(
            validate_public_https_url("https://[fd00::1]/feed"),
            Err(OpdsPolicyError::BlockedHost)
        );
        assert_eq!(
            validate_public_https_url("https://localhost/feed"),
            Err(OpdsPolicyError::BlockedHost)
        );
    }
}
