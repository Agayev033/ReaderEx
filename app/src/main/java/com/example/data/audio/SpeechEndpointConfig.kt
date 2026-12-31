package com.example.data.audio

/**
 * Narration engines supported by [TtsManager]:
 * - [DEVICE_OFFLINE]: Android TextToSpeech or embedded sherpa-onnx TTS.
 * - [LOCAL_NEURAL_HTTP]: Kokoro-FastAPI / Piper / OpenAI-compatible local HTTP server.
 * - [OPENAI_CLOUD]: OpenAI audio/speech API (requires user-supplied key).
 * - [AZURE_NEURAL]: Azure Cognitive Services Neural TTS (requires user-supplied key).
 */
enum class TtsEngineMode(val label: String) {
  DEVICE_OFFLINE("Device Offline"),
  LOCAL_NEURAL_HTTP("Local Neural HTTP"),
  OPENAI_CLOUD("OpenAI Cloud"),
  AZURE_NEURAL("Azure Neural"),
}

data class SpeechEndpointConfig(
  val ttsEngine: TtsEngineMode = TtsEngineMode.DEVICE_OFFLINE,
  val localTtsUrl: String = "http://127.0.0.1:8880/v1/audio/speech",
  val localTtsVoice: String = "af_heart",
  val openaiTtsVoice: String = "nova",
  val azureRegion: String = "eastus",
  val azureVoice: String = "en-US-JennyNeural",
  val localAsrUrl: String = "http://127.0.0.1:8000/v1/audio/transcriptions",
  val localAsrModel: String = "nvidia/parakeet-tdt-0.6b-v2",
)
