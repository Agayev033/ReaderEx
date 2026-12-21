package com.example.data.audio

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

data class TtsUiState(
  val isReady: Boolean = false,
  val isPlaying: Boolean = false,
  val currentSentenceIndex: Int = 0,
  val totalSentences: Int = 0,
  val activeSentence: String = "",
  val rate: Float = 1.0f,
  val pitch: Float = 1.0f,
  val languageTag: String = "",
  val languageNote: String? = null,
  val sleepMinutesRemaining: Int = 0,
)

/**
 * Real Android TextToSpeech controller with sentence queue, skip controls, language switching,
 * speed/pitch controls, and sleep timer.
 */
class TtsManager(context: Context) {
  companion object {
    fun splitSentences(fullText: String): List<String> =
      fullText
        .split(Regex("(?<=[.!?\\n])\\s+"))
        .map { it.trim() }
        .filter { it.length >= 2 }
  }

  private val mainHandler = Handler(Looper.getMainLooper())
  private var tts: TextToSpeech? = null
  private var sentences: List<String> = emptyList()
  private var sleepRunnable: Runnable? = null

  private val _state = MutableStateFlow(TtsUiState())
  val state: StateFlow<TtsUiState> = _state.asStateFlow()

  init {
    tts = TextToSpeech(context.applicationContext) { status ->
      val ok = status == TextToSpeech.SUCCESS
      if (ok) {
        val defaultLocale = Locale.getDefault()
        tts?.language = defaultLocale
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
          override fun onStart(utteranceId: String?) {}
          override fun onDone(utteranceId: String?) {
            mainHandler.post {
              if (_state.value.isPlaying) {
                val next = _state.value.currentSentenceIndex + 1
                if (next < sentences.size) {
                  speakSentenceAt(next)
                } else {
                  stop()
                }
              }
            }
          }
          @Deprecated("Deprecated in Java")
          override fun onError(utteranceId: String?) {
            mainHandler.post { stop() }
          }
        })
        _state.value = _state.value.copy(isReady = true, languageTag = defaultLocale.toLanguageTag())
      } else {
        _state.value = _state.value.copy(isReady = false)
      }
    }
  }

  fun startReading(fullText: String, fromIndex: Int = 0, languageTag: String? = null) {
    if (!languageTag.isNullOrBlank()) {
      setLanguageTag(languageTag)
    }
    sentences = splitSentences(fullText)
    if (sentences.isEmpty()) return
    val idx = fromIndex.coerceIn(0, sentences.lastIndex)
    _state.value = _state.value.copy(
      isPlaying = true,
      totalSentences = sentences.size,
      currentSentenceIndex = idx,
      activeSentence = sentences[idx],
    )
    speakSentenceAt(idx)
  }

  fun skipNext() {
    if (sentences.isEmpty()) return
    val next = (_state.value.currentSentenceIndex + 1).coerceAtMost(sentences.lastIndex)
    if (next != _state.value.currentSentenceIndex || !_state.value.isPlaying) {
      speakSentenceAt(next)
    }
  }

  fun skipPrevious() {
    if (sentences.isEmpty()) return
    val prev = (_state.value.currentSentenceIndex - 1).coerceAtLeast(0)
    speakSentenceAt(prev)
  }

  fun setLanguageTag(tag: String) {
    val clean = tag.trim()
    val engine = tts
    if (clean.isEmpty() || engine == null) return
    val locale = Locale.forLanguageTag(clean)
    val result = runCatching { engine.setLanguage(locale) }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
    val note = when (result) {
      TextToSpeech.LANG_MISSING_DATA -> "Voice data missing for ${clean.uppercase()}; using device voice."
      TextToSpeech.LANG_NOT_SUPPORTED -> "TTS voice unavailable for ${clean.uppercase()}; using device voice."
      else -> null
    }
    if (note != null) {
      runCatching { engine.language = Locale.getDefault() }
    }
    _state.value = _state.value.copy(
      languageTag = if (note == null) locale.toLanguageTag() else _state.value.languageTag,
      languageNote = note,
    )
  }

  private fun speakSentenceAt(index: Int) {
    val engine = tts ?: return
    val line = sentences.getOrNull(index) ?: return
    _state.value = _state.value.copy(
      isPlaying = true,
      currentSentenceIndex = index,
      activeSentence = line,
    )
    engine.setSpeechRate(_state.value.rate)
    engine.setPitch(_state.value.pitch)
    engine.speak(line, TextToSpeech.QUEUE_FLUSH, null, "sent_$index")
  }

  fun setRate(rate: Float) {
    val clamped = rate.coerceIn(0.6f, 2.0f)
    _state.value = _state.value.copy(rate = clamped)
    tts?.setSpeechRate(clamped)
  }

  fun setPitch(pitch: Float) {
    val clamped = pitch.coerceIn(0.7f, 1.5f)
    _state.value = _state.value.copy(pitch = clamped)
    tts?.setPitch(clamped)
  }

  fun setSleepTimer(minutes: Int) {
    sleepRunnable?.let { mainHandler.removeCallbacks(it) }
    if (minutes <= 0) {
      _state.value = _state.value.copy(sleepMinutesRemaining = 0)
      return
    }
    _state.value = _state.value.copy(sleepMinutesRemaining = minutes)
    val r = Runnable {
      stop()
      _state.value = _state.value.copy(sleepMinutesRemaining = 0)
    }
    sleepRunnable = r
    mainHandler.postDelayed(r, minutes * 60_000L)
  }

  fun stop() {
    tts?.stop()
    _state.value = _state.value.copy(isPlaying = false, activeSentence = "")
  }

  fun shutdown() {
    sleepRunnable?.let { mainHandler.removeCallbacks(it) }
    tts?.stop()
    tts?.shutdown()
    tts = null
  }
}
