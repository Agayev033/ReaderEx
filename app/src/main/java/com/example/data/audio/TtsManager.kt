package com.example.data.audio

import android.content.Context
import android.media.MediaPlayer
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

data class OfflineVoiceInfo(
  val name: String,
  val languageTag: String,
  val qualityLabel: String,
)

data class TtsSegment(
  val text: String,
  val languageTag: String? = null,
)

data class TtsUiState(
  val isReady: Boolean = false,
  val isPlaying: Boolean = false,
  val isBilingual: Boolean = false,
  val engineMode: TtsEngineMode = TtsEngineMode.DEVICE_OFFLINE,
  val currentSentenceIndex: Int = 0,
  val totalSentences: Int = 0,
  val activeSentence: String = "",
  val activeWordStart: Int = -1,
  val activeWordEnd: Int = -1,
  val rate: Float = 1.0f,
  val pitch: Float = 1.0f,
  val languageTag: String = "",
  val languageNote: String? = null,
  val sleepMinutesRemaining: Int = 0,
)

/**
 * Unified TTS controller supporting:
 * - Android offline TextToSpeech (Google Offline, Sherpa-ONNX TTS, RHVoice, eSpeak-NG)
 * - External local/cloud neural synthesis (Kokoro/Piper HTTP, OpenAI, Azure Neural) via [LocalSpeechAndTtsClients]
 */
class TtsManager(private val context: Context) {
  companion object {
    private const val MAX_UTTERANCE_CHARS = 3200

    fun splitSentences(fullText: String): List<String> =
      fullText
        .split(Regex("(?<=[.!?\\n])\\s+|(?<=[。！？])\\s*"))
        .map { it.trim() }
        .filter { it.length >= 2 }
        .flatMap { segment -> chunkLongUtterance(segment) }

    private fun chunkLongUtterance(text: String): List<String> {
      if (text.length <= MAX_UTTERANCE_CHARS) return listOf(text)
      val out = mutableListOf<String>()
      var idx = 0
      while (idx < text.length) {
        val rawEnd = (idx + MAX_UTTERANCE_CHARS).coerceAtMost(text.length)
        val splitAt = if (rawEnd < text.length) {
          val lastSpace = text.lastIndexOf(' ', rawEnd - 1)
          if (lastSpace > idx + MAX_UTTERANCE_CHARS / 2) lastSpace else rawEnd
        } else rawEnd
        val chunk = text.substring(idx, splitAt).trim()
        if (chunk.isNotEmpty()) out.add(chunk)
        idx = if (splitAt == rawEnd) rawEnd else splitAt + 1
      }
      return out
    }

    fun buildBilingualSegments(
      originalText: String,
      translatedText: String,
      origLangTag: String?,
      transLangTag: String?,
    ): List<TtsSegment> {
      val origParas = originalText.split(Regex("\\n\\s*\\n")).map { it.trim() }.filter { it.length >= 2 }
      val transParas = translatedText.split(Regex("\\n\\s*\\n")).map { it.trim() }.filter { it.length >= 2 }
      val maxLen = maxOf(origParas.size, transParas.size)
      val out = mutableListOf<TtsSegment>()
      for (i in 0 until maxLen) {
        origParas.getOrNull(i)?.let { out.add(TtsSegment(it, origLangTag)) }
        transParas.getOrNull(i)?.let { out.add(TtsSegment(it, transLangTag)) }
      }
      return out
    }
  }

  private val mainHandler = Handler(Looper.getMainLooper())
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
  private var tts: TextToSpeech? = null
  private var mediaPlayer: MediaPlayer? = null
  private var segments: List<TtsSegment> = emptyList()
  private var sleepRunnable: Runnable? = null

  private var engineMode: TtsEngineMode = TtsEngineMode.DEVICE_OFFLINE
  private var configProvider: (() -> SpeechEndpointConfig)? = null
  private var apiKeyProvider: ((TtsEngineMode) -> String?)? = null
  private var onExternalLogged: ((TtsEngineMode, Long, String) -> Unit)? = null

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
              advanceOrStop()
            }
          }
          @Deprecated("Deprecated in Java")
          override fun onError(utteranceId: String?) {
            mainHandler.post { stop() }
          }
          override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
              mainHandler.post {
                if (_state.value.isPlaying) {
                  _state.value = _state.value.copy(activeWordStart = start, activeWordEnd = end)
                }
              }
            }
          }
        })
        _state.value = _state.value.copy(isReady = true, languageTag = defaultLocale.toLanguageTag())
      } else {
        _state.value = _state.value.copy(isReady = false)
      }
    }
  }

  fun configureExternalProviders(
    configProvider: () -> SpeechEndpointConfig,
    apiKeyProvider: (TtsEngineMode) -> String?,
    onLogged: (TtsEngineMode, Long, String) -> Unit = { _, _, _ -> },
  ) {
    this.configProvider = configProvider
    this.apiKeyProvider = apiKeyProvider
    this.onExternalLogged = onLogged
    this.engineMode = configProvider().ttsEngine
    _state.value = _state.value.copy(engineMode = engineMode)
  }

  fun setEngineMode(mode: TtsEngineMode) {
    engineMode = mode
    _state.value = _state.value.copy(engineMode = mode, languageNote = null)
  }

  fun listOfflineVoices(): List<OfflineVoiceInfo> {
    val voices = runCatching { tts?.voices }.getOrNull().orEmpty()
    return voices
      .filter { !it.isNetworkConnectionRequired }
      .sortedWith(compareBy({ it.locale?.toLanguageTag().orEmpty() }, { -it.quality }))
      .map { v ->
        val quality = when {
          v.quality >= Voice.QUALITY_VERY_HIGH -> "Very High"
          v.quality >= Voice.QUALITY_HIGH -> "High"
          v.quality >= Voice.QUALITY_NORMAL -> "Normal"
          else -> "Low"
        }
        OfflineVoiceInfo(
          name = v.name,
          languageTag = v.locale?.toLanguageTag().orEmpty(),
          qualityLabel = quality,
        )
      }
  }

  fun selectOfflineVoice(voiceName: String): Boolean {
    val target = runCatching { tts?.voices }.getOrNull()?.firstOrNull { it.name == voiceName } ?: return false
    tts?.voice = target
    _state.value = _state.value.copy(
      languageTag = target.locale?.toLanguageTag().orEmpty(),
      languageNote = "Selected offline voice: ${target.name}",
    )
    return true
  }

  private fun advanceOrStop() {
    if (!_state.value.isPlaying) return
    val next = _state.value.currentSentenceIndex + 1
    if (next < segments.size) {
      speakSegmentAt(next)
    } else {
      stop()
    }
  }

  fun startReading(fullText: String, fromIndex: Int = 0, languageTag: String? = null) {
    if (!languageTag.isNullOrBlank()) {
      setLanguageTag(languageTag)
    }
    segments = splitSentences(fullText).map { TtsSegment(it, languageTag) }
    if (segments.isEmpty()) return
    val idx = fromIndex.coerceIn(0, segments.lastIndex)
    _state.value = _state.value.copy(
      isPlaying = true,
      isBilingual = false,
      totalSentences = segments.size,
      currentSentenceIndex = idx,
      activeSentence = segments[idx].text,
      activeWordStart = -1,
      activeWordEnd = -1,
    )
    speakSegmentAt(idx)
  }

  fun startBilingualReading(
    originalText: String,
    translatedText: String,
    origLangTag: String? = null,
    transLangTag: String? = null,
  ) {
    segments = buildBilingualSegments(originalText, translatedText, origLangTag, transLangTag)
    if (segments.isEmpty()) return
    _state.value = _state.value.copy(
      isPlaying = true,
      isBilingual = true,
      totalSentences = segments.size,
      currentSentenceIndex = 0,
      activeSentence = segments[0].text,
      activeWordStart = -1,
      activeWordEnd = -1,
    )
    speakSegmentAt(0)
  }

  fun skipNext() {
    if (segments.isEmpty()) return
    val next = (_state.value.currentSentenceIndex + 1).coerceAtMost(segments.lastIndex)
    if (next != _state.value.currentSentenceIndex || !_state.value.isPlaying) {
      speakSegmentAt(next)
    }
  }

  fun skipPrevious() {
    if (segments.isEmpty()) return
    val prev = (_state.value.currentSentenceIndex - 1).coerceAtLeast(0)
    speakSegmentAt(prev)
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

  private fun speakSegmentAt(index: Int) {
    val seg = segments.getOrNull(index) ?: return
    releaseMediaPlayer()
    _state.value = _state.value.copy(
      isPlaying = true,
      currentSentenceIndex = index,
      activeSentence = seg.text,
      activeWordStart = -1,
      activeWordEnd = -1,
    )
    val activeMode = engineMode
    val cfg = configProvider?.invoke()
    if (activeMode != TtsEngineMode.DEVICE_OFFLINE && cfg != null) {
      val key = apiKeyProvider?.invoke(activeMode)
      val outFile = File(context.cacheDir, "tts_seg_$index.mp3")
      scope.launch {
        val result = LocalSpeechAndTtsClients.synthesizeSpeechToFile(activeMode, cfg, key, seg.text, outFile)
        result.fold(
          onSuccess = { bytes ->
            onExternalLogged?.invoke(activeMode, bytes, "OK")
            if (_state.value.isPlaying && _state.value.currentSentenceIndex == index) {
              playAudioFile(outFile)
            }
          },
          onFailure = { err ->
            onExternalLogged?.invoke(activeMode, 0L, "ERROR")
            _state.value = _state.value.copy(
              languageNote = "${activeMode.label}: ${err.message ?: "Synthesis failed"} — falling back to device TTS.",
            )
            speakWithAndroidTts(seg, index)
          },
        )
      }
      return
    }
    if (activeMode == TtsEngineMode.DEVICE_OFFLINE && NativeSherpaBridge.isAvailable()) {
      val ttsModelDir = NativeSherpaBridge.findInstalledTtsModelDir(LocalVoiceCatalog.loadInstalled(context))
      if (ttsModelDir != null) {
        val outWav = File(context.cacheDir, "sherpa_tts_$index.wav")
        val speed = _state.value.rate
        scope.launch {
          val ok = kotlinx.coroutines.withContext(Dispatchers.IO) {
            NativeSherpaBridge.synthesizeToWav(
              modelDir = ttsModelDir,
              text = seg.text,
              outputWav = outWav,
              speakerId = 0,
              speed = speed,
            )
          }
          if (ok && _state.value.isPlaying && _state.value.currentSentenceIndex == index) {
            _state.value = _state.value.copy(languageNote = "On-device sherpa-onnx TTS")
            playAudioFile(outWav)
          } else if (_state.value.isPlaying && _state.value.currentSentenceIndex == index) {
            speakWithAndroidTts(seg, index)
          }
        }
        return
      }
    }
    speakWithAndroidTts(seg, index)
  }

  private fun speakWithAndroidTts(seg: TtsSegment, index: Int) {
    val engine = tts ?: return
    if (!seg.languageTag.isNullOrBlank()) {
      setLanguageTag(seg.languageTag)
    }
    engine.setSpeechRate(_state.value.rate)
    engine.setPitch(_state.value.pitch)
    engine.speak(seg.text, TextToSpeech.QUEUE_FLUSH, null, "sent_$index")
  }

  private fun playAudioFile(file: File) {
    releaseMediaPlayer()
    runCatching {
      val mp = MediaPlayer().apply {
        setDataSource(file.absolutePath)
        setOnCompletionListener {
          releaseMediaPlayer()
          mainHandler.post { advanceOrStop() }
        }
        setOnErrorListener { _, _, _ ->
          releaseMediaPlayer()
          mainHandler.post { stop() }
          true
        }
        prepare()
        start()
      }
      mediaPlayer = mp
    }.onFailure {
      stop()
    }
  }

  private fun releaseMediaPlayer() {
    runCatching {
      mediaPlayer?.stop()
    }
    runCatching {
      mediaPlayer?.release()
    }
    mediaPlayer = null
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
    sleepRunnable?.let { mainHandler.removeCallbacks(it) }
    sleepRunnable = null
    releaseMediaPlayer()
    tts?.stop()
    _state.value = _state.value.copy(
      isPlaying = false,
      isBilingual = false,
      activeSentence = "",
      activeWordStart = -1,
      activeWordEnd = -1,
      languageNote = null,
      sleepMinutesRemaining = 0,
    )
  }

  fun shutdown() {
    sleepRunnable?.let { mainHandler.removeCallbacks(it) }
    sleepRunnable = null
    releaseMediaPlayer()
    tts?.stop()
    tts?.shutdown()
    tts = null
    NativeSherpaBridge.release()
    scope.cancel()
    _state.value = _state.value.copy(
      isPlaying = false,
      isBilingual = false,
      activeSentence = "",
      sleepMinutesRemaining = 0,
    )
  }
}
