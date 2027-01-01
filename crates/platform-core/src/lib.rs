//! Platform-agnostic OS integration boundaries for Android, Windows, Linux, macOS, and iOS.
//!
//! Native shells (Kotlin/Android, Swift/Apple, Desktop) implement these traits so shared
//! business logic never duplicates platform-specific storage, credential, or audio code.

use thiserror::Error;

/// Errors returned by host platform adapters.
#[derive(Debug, Error)]
pub enum PlatformError {
    /// Requested resource was not found or revoked (e.g., SAF URI permission revoked).
    #[error("resource unavailable or permission revoked: {0}")]
    Unavailable(String),
    /// Secure credential operation failed.
    #[error("secure store error: {0}")]
    SecureStore(String),
    /// Audio/TTS subsystem error.
    #[error("speech synthesis error: {0}")]
    Speech(String),
}

/// Abstracts secure credential persistence (Android Keystore, Windows DPAPI, Linux Secret Service, Keychain).
pub trait SecretStore: Send + Sync {
    /// Persists a secret under a provider/account key.
    fn put_secret(&self, key: &str, value: &str) -> Result<(), PlatformError>;
    /// Reads a secret without logging or leaking it.
    fn get_secret(&self, key: &str) -> Result<Option<String>, PlatformError>;
    /// Deletes a stored secret.
    fn delete_secret(&self, key: &str) -> Result<(), PlatformError>;
}

/// Abstracts platform text-to-speech engines (`TextToSpeech`, WinRT, speech-dispatcher, AVFoundation).
pub trait TtsEngine: Send + Sync {
    /// Speaks text at the given rate (1.0 = normal) and pitch (1.0 = normal).
    fn speak(
        &self,
        text: &str,
        language_tag: &str,
        rate: f32,
        pitch: f32,
    ) -> Result<(), PlatformError>;
    /// Stops active narration.
    fn stop(&self) -> Result<(), PlatformError>;
}
