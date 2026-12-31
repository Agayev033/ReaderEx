package com.example.ui.state

import android.app.Application
import android.net.Uri
import com.example.data.audio.CuratedVoiceModel
import com.example.data.audio.InstalledVoicePack
import com.example.data.audio.LocalSpeechAndTtsClients
import com.example.data.audio.LocalVoiceCatalog
import com.example.data.audio.SpeechEndpointConfig
import com.example.data.audio.TtsEngineMode
import com.example.data.audio.TtsManager
import com.example.data.db.BookEntity
import com.example.data.db.NotebookEntity
import com.example.data.reader.WebLookupClient
import com.example.data.reader.WebLookupEntry
import com.example.data.repository.AnkiDeckDownloader
import com.example.data.repository.DefaultAnkiDeck
import com.example.data.repository.DefaultDictionary
import com.example.data.repository.DefaultDictionaryDownloader
import com.example.data.repository.ReaderRepository
import com.example.data.sync.CloudOAuthConfig
import com.example.data.sync.CloudOAuthSyncClient
import com.example.data.sync.KoReaderConfig
import com.example.data.sync.KoReaderSyncClient
import com.example.data.sync.OAuthCloudProvider
import com.example.data.sync.S3SyncClient
import com.example.data.sync.S3SyncConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Modular coordinator attached to [ReaderViewModel] managing Notebooks, Parallel Split Reader state,
 * Wiktionary/Wikipedia lookups, KOReader/S3/Drive/OneDrive sync, Local/Cloud TTS & Parakeet ASR.
 */
class SyncAndSpeechCoordinator(
  private val app: Application,
  private val scope: CoroutineScope,
  private val repository: ReaderRepository,
  private val ttsManager: TtsManager,
  private val onBanner: (String) -> Unit,
  private val onRestorePreview: (encryptedEnvelope: String, passphrase: String) -> Unit,
  private val buildEncryptedBackup: suspend (String) -> Result<String>,
) {
  val allNotebooks: StateFlow<List<NotebookEntity>> =
    repository.allNotebooks.stateIn(scope, SharingStarted.WhileSubscribed(5000), emptyList())

  private val _parallelReaderOpen = MutableStateFlow(false)
  val parallelReaderOpen: StateFlow<Boolean> = _parallelReaderOpen.asStateFlow()

  private val _parallelInitialBookId = MutableStateFlow<String?>(null)
  val parallelInitialBookId: StateFlow<String?> = _parallelInitialBookId.asStateFlow()

  private val _webLookupEntries = MutableStateFlow<List<WebLookupEntry>>(emptyList())
  val webLookupEntries: StateFlow<List<WebLookupEntry>> = _webLookupEntries.asStateFlow()

  private val _webLookupBusy = MutableStateFlow(false)
  val webLookupBusy: StateFlow<Boolean> = _webLookupBusy.asStateFlow()

  private val _webLookupError = MutableStateFlow<String?>(null)
  val webLookupError: StateFlow<String?> = _webLookupError.asStateFlow()

  private val _koReaderConfig = MutableStateFlow(
    KoReaderSyncClient.loadConfig(app, repository.credentials.hasSecret(KoReaderSyncClient.CREDENTIAL_ID))
  )
  val koReaderConfig: StateFlow<KoReaderConfig> = _koReaderConfig.asStateFlow()

  private val _s3Config = MutableStateFlow(
    S3SyncClient.loadConfig(app, repository.credentials.hasSecret(S3SyncClient.CREDENTIAL_ID))
  )
  val s3Config: StateFlow<S3SyncConfig> = _s3Config.asStateFlow()

  private val _oAuthConfig = MutableStateFlow(loadOAuthConfig())
  val oAuthConfig: StateFlow<CloudOAuthConfig> = _oAuthConfig.asStateFlow()

  private val _syncBusy = MutableStateFlow(false)
  val syncBusy: StateFlow<Boolean> = _syncBusy.asStateFlow()

  private val _oauthLaunchUri = MutableStateFlow<Uri?>(null)
  val oauthLaunchUri: StateFlow<Uri?> = _oauthLaunchUri.asStateFlow()

  private val _speechConfig = MutableStateFlow(LocalSpeechAndTtsClients.loadConfig(app))
  val speechConfig: StateFlow<SpeechEndpointConfig> = _speechConfig.asStateFlow()

  private val _hasAzureTtsKey = MutableStateFlow(
    repository.credentials.hasSecret(LocalSpeechAndTtsClients.AZURE_TTS_CREDENTIAL_ID)
  )
  val hasAzureTtsKey: StateFlow<Boolean> = _hasAzureTtsKey.asStateFlow()

  private val _installedVoicePacks = MutableStateFlow(LocalVoiceCatalog.loadInstalled(app))
  val installedVoicePacks: StateFlow<List<InstalledVoicePack>> = _installedVoicePacks.asStateFlow()

  private val _voiceDownloadProgress = MutableStateFlow<Pair<String, Float>?>(null)
  val voiceDownloadProgress: StateFlow<Pair<String, Float>?> = _voiceDownloadProgress.asStateFlow()

  private val _isRecordingAsr = MutableStateFlow(false)
  val isRecordingAsr: StateFlow<Boolean> = _isRecordingAsr.asStateFlow()

  private val _lastTranscript = MutableStateFlow("")
  val lastTranscript: StateFlow<String> = _lastTranscript.asStateFlow()

  private val _downloadingAnkiDeckId = MutableStateFlow<String?>(null)
  val downloadingAnkiDeckId: StateFlow<String?> = _downloadingAnkiDeckId.asStateFlow()

  private val _downloadingDictionaryId = MutableStateFlow<String?>(null)
  val downloadingDictionaryId: StateFlow<String?> = _downloadingDictionaryId.asStateFlow()

  private val stopRecordingFlag = AtomicBoolean(false)
  private var asrJob: Job? = null

  init {
    ttsManager.configureExternalProviders(
      configProvider = { _speechConfig.value },
      apiKeyProvider = { mode ->
        when (mode) {
          TtsEngineMode.OPENAI_CLOUD -> repository.credentials.getSecret("openai")
          TtsEngineMode.AZURE_NEURAL -> repository.credentials.getSecret(LocalSpeechAndTtsClients.AZURE_TTS_CREDENTIAL_ID)
          else -> null
        }
      },
      onLogged = { mode, bytesSent, status ->
        scope.launch {
          val isLocal = mode == TtsEngineMode.LOCAL_NEURAL_HTTP &&
            LocalSpeechAndTtsClients.isLoopbackUrl(_speechConfig.value.localTtsUrl)
          repository.logNetworkEvent(
            providerId = "tts_${mode.name.lowercase()}",
            providerLabel = mode.label,
            isLocal = isLocal,
            task = "tts_synthesize",
            subject = "Reader narration",
            bytesSent = bytesSent,
            status = status,
          )
        }
      },
    )
  }

  private fun loadOAuthConfig(): CloudOAuthConfig = CloudOAuthSyncClient.loadConfig(
    context = app,
    hasDriveToken = repository.credentials.hasSecret(CloudOAuthSyncClient.DRIVE_TOKEN_KEY),
    hasOneDriveToken = repository.credentials.hasSecret(CloudOAuthSyncClient.ONEDRIVE_TOKEN_KEY),
  )

  fun openParallelReader(bookId: String?) {
    _parallelInitialBookId.value = bookId
    _parallelReaderOpen.value = true
  }

  fun closeParallelReader() {
    _parallelReaderOpen.value = false
  }

  fun saveNotebook(notebook: NotebookEntity) {
    scope.launch { repository.saveNotebook(notebook) }
  }

  fun deleteNotebook(id: String) {
    scope.launch {
      repository.deleteNotebook(id)
      onBanner("Deleted notebook.")
    }
  }

  fun clearWebLookup() {
    _webLookupEntries.value = emptyList()
    _webLookupError.value = null
  }

  fun lookupWiktionary(query: String, langCode: String = "en") {
    val clean = query.trim()
    if (clean.isEmpty() || _webLookupBusy.value) return
    scope.launch {
      _webLookupBusy.value = true
      _webLookupError.value = null
      WebLookupClient.lookupWiktionary(clean, langCode).fold(
        onSuccess = { list ->
          _webLookupEntries.value = list
          val bytes = list.sumOf { it.bytesTransferred }
          repository.logNetworkEvent("wiktionary", "Wiktionary", false, "web_lookup", clean, bytes, "OK")
        },
        onFailure = { err ->
          _webLookupError.value = err.message ?: "Wiktionary lookup failed."
          repository.logNetworkEvent("wiktionary", "Wiktionary", false, "web_lookup", clean, 0L, "ERROR")
        },
      )
      _webLookupBusy.value = false
    }
  }

  fun lookupWikipedia(query: String, langCode: String = "en") {
    val clean = query.trim()
    if (clean.isEmpty() || _webLookupBusy.value) return
    scope.launch {
      _webLookupBusy.value = true
      _webLookupError.value = null
      WebLookupClient.lookupWikipedia(clean, langCode).fold(
        onSuccess = { entry ->
          _webLookupEntries.value = listOf(entry)
          repository.logNetworkEvent("wikipedia", "Wikipedia", false, "web_lookup", clean, entry.bytesTransferred, "OK")
        },
        onFailure = { err ->
          _webLookupError.value = err.message ?: "Wikipedia lookup failed."
          repository.logNetworkEvent("wikipedia", "Wikipedia", false, "web_lookup", clean, 0L, "ERROR")
        },
      )
      _webLookupBusy.value = false
    }
  }

  fun saveKoReaderConfig(serverUrl: String, username: String, password: String?) {
    KoReaderSyncClient.saveConfig(app, serverUrl, username)
    if (password != null) {
      repository.credentials.putSecret(KoReaderSyncClient.CREDENTIAL_ID, password)
    }
    _koReaderConfig.value = KoReaderSyncClient.loadConfig(
      app,
      repository.credentials.hasSecret(KoReaderSyncClient.CREDENTIAL_ID),
    )
    onBanner("Saved KOReader sync settings.")
  }

  fun testKoReader(registerIfMissing: Boolean) {
    val cfg = _koReaderConfig.value
    if (_syncBusy.value) return
    scope.launch {
      _syncBusy.value = true
      val pass = repository.credentials.getSecret(KoReaderSyncClient.CREDENTIAL_ID).orEmpty()
      KoReaderSyncClient.testOrRegister(cfg, pass, registerIfMissing).fold(
        onSuccess = { msg ->
          KoReaderSyncClient.saveStatus(app, msg)
          repository.logNetworkEvent("koreader_sync", "KOReader Sync", LocalSpeechAndTtsClients.isLoopbackUrl(cfg.serverUrl), "auth", cfg.username, 64L, "OK")
          onBanner(msg)
        },
        onFailure = { err ->
          val msg = err.message ?: "KOReader auth failed."
          KoReaderSyncClient.saveStatus(app, msg)
          repository.logNetworkEvent("koreader_sync", "KOReader Sync", LocalSpeechAndTtsClients.isLoopbackUrl(cfg.serverUrl), "auth", cfg.username, 0L, "ERROR")
          onBanner(msg)
        },
      )
      _syncBusy.value = false
      _koReaderConfig.value = KoReaderSyncClient.loadConfig(app, repository.credentials.hasSecret(KoReaderSyncClient.CREDENTIAL_ID))
    }
  }

  fun syncKoReaderProgress(book: BookEntity) {
    val cfg = _koReaderConfig.value
    val pass = repository.credentials.getSecret(KoReaderSyncClient.CREDENTIAL_ID).orEmpty()
    if (cfg.username.isBlank() || pass.isBlank()) return
    scope.launch {
      val docHash = book.sha256.take(32)
      val pct = if (book.totalChapters > 0) (book.currentChapter + 1).toFloat() / book.totalChapters.toFloat() else 0f
      KoReaderSyncClient.pushProgress(cfg, pass, docHash, "ch:${book.currentChapter}", pct)
    }
  }

  fun saveS3Config(endpoint: String, bucket: String, region: String, objectKey: String, accessKey: String, secretKey: String?) {
    S3SyncClient.saveConfig(app, endpoint, bucket, region, objectKey, accessKey)
    if (secretKey != null) {
      repository.credentials.putSecret(S3SyncClient.CREDENTIAL_ID, secretKey)
    }
    _s3Config.value = S3SyncClient.loadConfig(app, repository.credentials.hasSecret(S3SyncClient.CREDENTIAL_ID))
    onBanner("Saved S3 / R2 backup configuration.")
  }

  fun uploadBackupToS3(passphrase: String) {
    val cfg = _s3Config.value
    if (_syncBusy.value) return
    scope.launch {
      _syncBusy.value = true
      val secret = repository.credentials.getSecret(S3SyncClient.CREDENTIAL_ID).orEmpty()
      val built = buildEncryptedBackup(passphrase)
      built.fold(
        onSuccess = { envelope ->
          S3SyncClient.uploadEncryptedBackup(cfg, secret, envelope).fold(
            onSuccess = { bytes ->
              S3SyncClient.saveStatus(app, "Uploaded $bytes B")
              repository.logNetworkEvent("s3_sync", "S3 / R2 Sync", false, "s3_upload", cfg.objectKey, bytes, "OK")
              onBanner("Encrypted backup uploaded to S3 bucket \"${cfg.bucket}\".")
            },
            onFailure = { err ->
              val msg = err.message ?: "S3 upload failed."
              S3SyncClient.saveStatus(app, msg)
              onBanner(msg)
            },
          )
        },
        onFailure = { onBanner("Encryption failed: ${it.message}") },
      )
      _syncBusy.value = false
      _s3Config.value = S3SyncClient.loadConfig(app, repository.credentials.hasSecret(S3SyncClient.CREDENTIAL_ID))
    }
  }

  fun pullBackupFromS3(passphrase: String) {
    val cfg = _s3Config.value
    if (_syncBusy.value) return
    scope.launch {
      _syncBusy.value = true
      val secret = repository.credentials.getSecret(S3SyncClient.CREDENTIAL_ID).orEmpty()
      S3SyncClient.downloadEncryptedBackup(cfg, secret).fold(
        onSuccess = { envelope ->
          S3SyncClient.saveStatus(app, "Downloaded backup")
          repository.logNetworkEvent("s3_sync", "S3 / R2 Sync", false, "s3_download", cfg.objectKey, envelope.length.toLong(), "OK")
          onRestorePreview(envelope, passphrase)
        },
        onFailure = { err ->
          val msg = err.message ?: "S3 download failed."
          S3SyncClient.saveStatus(app, msg)
          onBanner(msg)
        },
      )
      _syncBusy.value = false
      _s3Config.value = S3SyncClient.loadConfig(app, repository.credentials.hasSecret(S3SyncClient.CREDENTIAL_ID))
    }
  }

  fun saveOAuthClientIds(driveId: String, oneDriveId: String) {
    CloudOAuthSyncClient.saveClientIds(app, driveId, oneDriveId)
    _oAuthConfig.value = loadOAuthConfig()
    onBanner("Saved OAuth2 client IDs.")
  }

  fun beginOAuth(provider: OAuthCloudProvider) {
    val cfg = _oAuthConfig.value
    val clientId = if (provider == OAuthCloudProvider.GOOGLE_DRIVE) cfg.driveClientId else cfg.oneDriveClientId
    CloudOAuthSyncClient.beginPkceAuth(app, provider, clientId).fold(
      onSuccess = { uri -> _oauthLaunchUri.value = uri },
      onFailure = { err -> onBanner(err.message ?: "OAuth setup error.") },
    )
  }

  fun consumeOAuthLaunchUri() {
    _oauthLaunchUri.value = null
  }

  fun completeOAuthCallback(uri: Uri) {
    scope.launch {
      _syncBusy.value = true
      CloudOAuthSyncClient.completePkceCallback(app, uri).fold(
        onSuccess = { provider ->
          CloudOAuthSyncClient.saveStatus(app, "Connected to ${provider.label}")
          repository.logNetworkEvent("oauth_${provider.name.lowercase()}", provider.label, false, "oauth_connect", "AppData", 128L, "OK")
          onBanner("Signed in to ${provider.label}.")
        },
        onFailure = { err ->
          CloudOAuthSyncClient.saveStatus(app, err.message ?: "OAuth failed")
          onBanner(err.message ?: "OAuth sign-in failed.")
        },
      )
      _syncBusy.value = false
      _oAuthConfig.value = loadOAuthConfig()
    }
  }

  fun uploadBackupToOAuth(provider: OAuthCloudProvider, passphrase: String) {
    if (_syncBusy.value) return
    scope.launch {
      _syncBusy.value = true
      val keyName = if (provider == OAuthCloudProvider.GOOGLE_DRIVE) CloudOAuthSyncClient.DRIVE_TOKEN_KEY else CloudOAuthSyncClient.ONEDRIVE_TOKEN_KEY
      val token = repository.credentials.getSecret(keyName).orEmpty()
      val built = buildEncryptedBackup(passphrase)
      built.fold(
        onSuccess = { envelope ->
          CloudOAuthSyncClient.uploadEncryptedBackup(provider, token, envelope).fold(
            onSuccess = { bytes ->
              CloudOAuthSyncClient.saveStatus(app, "Uploaded $bytes B to ${provider.label}")
              repository.logNetworkEvent("oauth_${provider.name.lowercase()}", provider.label, false, "backup_upload", "AppData", bytes, "OK")
              onBanner("Encrypted backup uploaded to ${provider.label}.")
            },
            onFailure = { err -> onBanner(err.message ?: "${provider.label} upload failed.") },
          )
        },
        onFailure = { onBanner("Encryption failed: ${it.message}") },
      )
      _syncBusy.value = false
      _oAuthConfig.value = loadOAuthConfig()
    }
  }

  fun pullBackupFromOAuth(provider: OAuthCloudProvider, passphrase: String) {
    if (_syncBusy.value) return
    scope.launch {
      _syncBusy.value = true
      val keyName = if (provider == OAuthCloudProvider.GOOGLE_DRIVE) CloudOAuthSyncClient.DRIVE_TOKEN_KEY else CloudOAuthSyncClient.ONEDRIVE_TOKEN_KEY
      val token = repository.credentials.getSecret(keyName).orEmpty()
      CloudOAuthSyncClient.downloadEncryptedBackup(provider, token).fold(
        onSuccess = { envelope ->
          CloudOAuthSyncClient.saveStatus(app, "Downloaded from ${provider.label}")
          repository.logNetworkEvent("oauth_${provider.name.lowercase()}", provider.label, false, "backup_pull", "AppData", envelope.length.toLong(), "OK")
          onRestorePreview(envelope, passphrase)
        },
        onFailure = { err -> onBanner(err.message ?: "${provider.label} pull failed.") },
      )
      _syncBusy.value = false
      _oAuthConfig.value = loadOAuthConfig()
    }
  }

  fun saveSpeechConfig(cfg: SpeechEndpointConfig, azureKey: String?) {
    LocalSpeechAndTtsClients.saveConfig(app, cfg)
    if (azureKey != null) {
      repository.credentials.putSecret(LocalSpeechAndTtsClients.AZURE_TTS_CREDENTIAL_ID, azureKey)
    }
    _hasAzureTtsKey.value = repository.credentials.hasSecret(LocalSpeechAndTtsClients.AZURE_TTS_CREDENTIAL_ID)
    _speechConfig.value = LocalSpeechAndTtsClients.loadConfig(app)
    ttsManager.setEngineMode(cfg.ttsEngine)
    onBanner("Saved TTS & Parakeet speech configuration.")
  }

  fun downloadVoicePack(item: CuratedVoiceModel) {
    if (_voiceDownloadProgress.value != null) return
    scope.launch {
      _voiceDownloadProgress.value = item.name to -1f
      LocalVoiceCatalog.downloadVoicePack(app, item) { done, total ->
        val frac = if (total > 0L) (done.toFloat() / total.toFloat()).coerceIn(0f, 1f) else -1f
        _voiceDownloadProgress.value = item.name to frac
      }.fold(
        onSuccess = { pack ->
          repository.logNetworkEvent("voice_pack", "Voice / Parakeet Pack", false, "download", pack.name, pack.sizeBytes, "OK")
          _installedVoicePacks.value = LocalVoiceCatalog.loadInstalled(app)
          onBanner("Downloaded \"${pack.name}\".")
        },
        onFailure = { err ->
          onBanner("Voice download failed: ${err.message}")
        },
      )
      _voiceDownloadProgress.value = null
    }
  }

  fun deleteVoicePack(pack: InstalledVoicePack) {
    LocalVoiceCatalog.deleteVoicePack(app, pack.id)
    _installedVoicePacks.value = LocalVoiceCatalog.loadInstalled(app)
    onBanner("Removed \"${pack.name}\".")
  }

  fun toggleAsrRecording() {
    if (_isRecordingAsr.value) {
      stopRecordingFlag.set(true)
      return
    }
    stopRecordingFlag.set(false)
    _isRecordingAsr.value = true
    val wavFile = File(app.cacheDir, "asr_dictation_${System.currentTimeMillis()}.wav")
    asrJob?.cancel()
    asrJob = scope.launch {
      try {
        val cfg = _speechConfig.value
        val recorded = LocalSpeechAndTtsClients.recordWavClip(
          outFile = wavFile,
          shouldStop = { stopRecordingFlag.get() },
          maxDurationMs = 15_000L,
        )
        _isRecordingAsr.value = false
        recorded.fold(
          onSuccess = { bytes ->
            if (bytes < 640L) {
              onBanner("Recording was empty; hold longer and speak.")
            } else {
              val nativeAsrDir = if (com.example.data.audio.NativeSherpaBridge.isAvailable()) {
                com.example.data.audio.NativeSherpaBridge.findInstalledAsrModelDir(_installedVoicePacks.value)
              } else null
              val nativeText = if (nativeAsrDir != null) {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                  com.example.data.audio.NativeSherpaBridge.transcribeWav(nativeAsrDir, wavFile)
                }
              } else null

              if (nativeText != null) {
                _lastTranscript.value = nativeText.ifBlank { "(No speech recognized)" }
                repository.logNetworkEvent("asr_sherpa_local", "On-Device sherpa-onnx ASR", true, "transcribe", nativeAsrDir?.name ?: "sherpa", bytes, "OK")
              } else {
                val isLocal = LocalSpeechAndTtsClients.isLoopbackUrl(cfg.localAsrUrl)
                val key = if (isLocal) null else repository.credentials.getSecret("openai")
                LocalSpeechAndTtsClients.transcribeAudioFile(cfg.localAsrUrl, cfg.localAsrModel, wavFile, key).fold(
                  onSuccess = { text ->
                    _lastTranscript.value = text.ifBlank { "(No speech recognized)" }
                    repository.logNetworkEvent("asr_parakeet", "Parakeet / Whisper ASR", isLocal, "transcribe", cfg.localAsrModel, bytes, "OK")
                  },
                  onFailure = { err ->
                    repository.logNetworkEvent("asr_parakeet", "Parakeet / Whisper ASR", isLocal, "transcribe", cfg.localAsrModel, bytes, "ERROR")
                    onBanner(err.message ?: "ASR transcription failed.")
                  },
                )
              }
            }
          },
          onFailure = { err ->
            _isRecordingAsr.value = false
            onBanner(err.message ?: "Microphone capture failed.")
          },
        )
      } finally {
        _isRecordingAsr.value = false
        wavFile.delete()
      }
    }
  }

  fun downloadDefaultAnkiDeck(deck: DefaultAnkiDeck) {
    if (_downloadingAnkiDeckId.value != null) return
    scope.launch {
      _downloadingAnkiDeckId.value = deck.id
      AnkiDeckDownloader.downloadAndParseDeck(app, deck).fold(
        onSuccess = { (cards, bytes) ->
          val inserted = repository.importVocabCards(cards)
          repository.logNetworkEvent("anki_deck", deck.sourceRepo, false, "anki_download", deck.title, bytes, "OK")
          onBanner("Downloaded \"${deck.title}\": added $inserted flashcards (${cards.size} parsed).")
        },
        onFailure = { err ->
          repository.logNetworkEvent("anki_deck", deck.sourceRepo, false, "anki_download", deck.title, 0L, "ERROR")
          onBanner("Anki download failed: ${err.message}")
        },
      )
      _downloadingAnkiDeckId.value = null
    }
  }

  fun downloadAnkiDeckFromUrl(url: String, sourceLang: String, targetLang: String) {
    if (_downloadingAnkiDeckId.value != null) return
    scope.launch {
      _downloadingAnkiDeckId.value = "custom_url"
      AnkiDeckDownloader.downloadAndParseUrl(
        context = app,
        url = url,
        sourceLang = sourceLang,
        targetLang = targetLang,
        deckTitle = url.substringAfterLast('/').ifBlank { "Online Anki Deck" },
      ).fold(
        onSuccess = { (cards, bytes) ->
          val inserted = repository.importVocabCards(cards)
          repository.logNetworkEvent("anki_deck", "Custom HTTPS Anki URL", false, "anki_download", url.take(64), bytes, "OK")
          onBanner("Downloaded URL deck: added $inserted flashcards (${cards.size} parsed).")
        },
        onFailure = { err ->
          repository.logNetworkEvent("anki_deck", "Custom HTTPS Anki URL", false, "anki_download", url.take(64), 0L, "ERROR")
          onBanner("Anki URL download failed: ${err.message}")
        },
      )
      _downloadingAnkiDeckId.value = null
    }
  }

  fun downloadDefaultDictionary(dictionary: DefaultDictionary) {
    if (_downloadingDictionaryId.value != null) return
    scope.launch {
      _downloadingDictionaryId.value = dictionary.id
      DefaultDictionaryDownloader.downloadAndParseDictionary(app, dictionary).fold(
        onSuccess = { (entries, bytes) ->
          val inserted = repository.importDictionaryEntries(entries)
          repository.logNetworkEvent("dictionary_pack", dictionary.sourceRepo, false, "dictionary_download", dictionary.title, bytes, "OK")
          onBanner("Downloaded \"${dictionary.title}\": added $inserted dictionary entries.")
        },
        onFailure = { err ->
          repository.logNetworkEvent("dictionary_pack", dictionary.sourceRepo, false, "dictionary_download", dictionary.title, 0L, "ERROR")
          onBanner("Dictionary download failed: ${err.message}")
        },
      )
      _downloadingDictionaryId.value = null
    }
  }

  fun downloadDictionaryFromUrl(url: String, sourceLang: String, targetLang: String) {
    if (_downloadingDictionaryId.value != null) return
    scope.launch {
      _downloadingDictionaryId.value = "custom_dict_url"
      DefaultDictionaryDownloader.downloadAndParseUrl(
        context = app,
        url = url,
        sourceLang = sourceLang,
        sourceName = url.substringAfterLast('/').ifBlank { "Online Dictionary" },
      ).fold(
        onSuccess = { (entries, bytes) ->
          val inserted = repository.importDictionaryEntries(entries)
          repository.logNetworkEvent("dictionary_pack", "Custom HTTPS Dictionary URL", false, "dictionary_download", url.take(64), bytes, "OK")
          onBanner("Downloaded dictionary ($sourceLang→$targetLang): added $inserted entries.")
        },
        onFailure = { err ->
          repository.logNetworkEvent("dictionary_pack", "Custom HTTPS Dictionary URL", false, "dictionary_download", url.take(64), 0L, "ERROR")
          onBanner("Dictionary URL download failed: ${err.message}")
        },
      )
      _downloadingDictionaryId.value = null
    }
  }
}
