//! Provider-agnostic AI traits decoupling reading/UI layers from specific local (`llama.cpp`,
//! Candle, ONNX Runtime) or cloud (Claude, Gemini, OpenAI, OpenRouter, Ollama, OpenCode) engines.

use serde::{Deserialize, Serialize};
use thiserror::Error;

/// Errors raised by AI providers and routing policies.
#[derive(Debug, Error)]
pub enum AiError {
    /// Model is not loaded or unavailable offline.
    #[error("model unavailable: {0}")]
    ModelUnavailable(String),
    /// Provider rejected credentials or returned HTTP error.
    #[error("provider error ({provider}): {message}")]
    Provider {
        /// Provider identifier.
        provider: String,
        /// Safe error message (never includes secrets).
        message: String,
    },
    /// User cancelled active generation.
    #[error("generation cancelled")]
    Cancelled,
}

/// Generation parameters shared across local GGUF and cloud adapters.
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct GenerationParams {
    /// Sampling temperature (`0.0..=2.0`).
    pub temperature: f32,
    /// Nucleus sampling cutoff (`0.0..=1.0`).
    pub top_p: f32,
    /// Top-k token cap (0 = disabled).
    pub top_k: u32,
    /// Repetition penalty (`1.0` = neutral).
    pub repeat_penalty: f32,
    /// Maximum tokens to generate.
    pub max_tokens: u32,
    /// Active context window size in tokens.
    pub context_length: u32,
    /// CPU thread count for local inference.
    pub threads: u32,
}

impl Default for GenerationParams {
    fn default() -> Self {
        Self {
            temperature: 0.3,
            top_p: 0.9,
            top_k: 40,
            repeat_penalty: 1.1,
            max_tokens: 1024,
            context_length: 4096,
            threads: 4,
        }
    }
}

/// Task class used by `ai-routing` to dispatch requests cleanly.
#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq)]
pub enum TaskKind {
    /// Short definitions and quick explanations (good candidate for local models).
    SimpleExplanation,
    /// Deep story, character, or comparative analysis.
    ComplexAnalysis,
    /// Chapter or full-book summarization.
    Summary,
    /// Text translation (prefer dedicated translation providers).
    Translation,
    /// Dense vector embeddings for RAG indexing (prefer local).
    Embedding,
}

/// Swappable local inference backend trait (`llama.cpp` primary per ADR-005).
pub trait LocalInferenceBackend: Send + Sync {
    /// Backend identifier (e.g., `llama.cpp`, `candle`, `onnx`).
    fn backend_id(&self) -> &'static str;
    /// Loads a model file after compatibility and RAM checks succeed.
    fn load_model(&self, path: &str, context_length: u32, gpu_layers: u32) -> Result<(), AiError>;
    /// Unloads the active model and releases native memory.
    fn unload_model(&self);
    /// Generates text completion for a prompt.
    fn complete(
        &self,
        system: &str,
        prompt: &str,
        params: &GenerationParams,
    ) -> Result<String, AiError>;
}

/// Swappable embedding backend trait for local RAG.
pub trait EmbeddingBackend: Send + Sync {
    /// Vector dimensionality emitted by this backend.
    fn dimensions(&self) -> usize;
    /// Computes dense embeddings for input text chunks.
    fn embed(&self, texts: &[String]) -> Result<Vec<Vec<f32>>, AiError>;
}
