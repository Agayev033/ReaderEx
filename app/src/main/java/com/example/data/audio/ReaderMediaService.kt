package com.example.data.audio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaDescription
import android.media.MediaMetadata
import android.media.browse.MediaBrowser
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.Bundle
import android.service.media.MediaBrowserService
import com.example.data.db.AppDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Android Auto & Bluetooth head-unit [MediaBrowserService] exposing local library books
 * and playback controls backed by ReaderEX's offline TTS narrator.
 */
class ReaderMediaService : MediaBrowserService() {
  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private lateinit var session: MediaSession
  private lateinit var tts: TtsManager

  override fun onCreate() {
    super.onCreate()
    tts = TtsManager(applicationContext)
    ensureNotificationChannel()

    session = MediaSession(this, "ReaderEXMediaSession").apply {
      setCallback(object : MediaSession.Callback() {
        override fun onPlayFromMediaId(mediaId: String?, extras: Bundle?) {
          if (mediaId.isNullOrBlank()) return
          startForegroundSafely("Narrating book")
          serviceScope.launch(Dispatchers.IO) {
            val db = AppDatabase.get(applicationContext)
            val book = db.bookDao().getBookById(mediaId) ?: return@launch
            val chapters = db.chapterDao().getAllChapters(book.id)
            val ch = chapters.getOrNull(book.currentChapter.coerceIn(0, (chapters.size - 1).coerceAtLeast(0)))
              ?: chapters.firstOrNull()
              ?: return@launch
            serviceScope.launch(Dispatchers.Main.immediate) {
              session.setMetadata(
                MediaMetadata.Builder()
                  .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, book.id)
                  .putString(MediaMetadata.METADATA_KEY_TITLE, book.title)
                  .putString(MediaMetadata.METADATA_KEY_ARTIST, book.author.ifBlank { "ReaderEX" })
                  .build()
              )
              session.isActive = true
              tts.startReading(ch.plainText)
              updatePlaybackState(PlaybackState.STATE_PLAYING)
            }
          }
        }

        override fun onPlay() {
          session.isActive = true
          updatePlaybackState(PlaybackState.STATE_PLAYING)
        }

        override fun onPause() {
          tts.stop()
          updatePlaybackState(PlaybackState.STATE_PAUSED)
        }

        override fun onSkipToNext() {
          tts.skipNext()
          updatePlaybackState(PlaybackState.STATE_PLAYING)
        }

        override fun onSkipToPrevious() {
          tts.skipPrevious()
          updatePlaybackState(PlaybackState.STATE_PLAYING)
        }

        override fun onStop() {
          tts.stop()
          updatePlaybackState(PlaybackState.STATE_STOPPED)
          stopForeground(STOP_FOREGROUND_REMOVE)
        }
      })
    }
    sessionToken = session.sessionToken
    updatePlaybackState(PlaybackState.STATE_NONE)
  }

  override fun onGetRoot(clientPackageName: String, clientUid: Int, rootHints: Bundle?): BrowserRoot {
    return BrowserRoot(ROOT_ID, null)
  }

  override fun onLoadChildren(parentId: String, result: Result<MutableList<MediaBrowser.MediaItem>>) {
    if (parentId != ROOT_ID) {
      result.sendResult(mutableListOf())
      return
    }
    result.detach()
    serviceScope.launch(Dispatchers.IO) {
      val books = runCatching { AppDatabase.get(applicationContext).bookDao().getAllBooksOnce() }
        .getOrDefault(emptyList())
      val items = books
        .filter { it.format != "PDF" && it.format != "CBZ" }
        .take(40)
        .map { b ->
          val desc = MediaDescription.Builder()
            .setMediaId(b.id)
            .setTitle(b.title)
            .setSubtitle(b.author.ifBlank { b.format })
            .build()
          MediaBrowser.MediaItem(desc, MediaBrowser.MediaItem.FLAG_PLAYABLE)
        }
        .toMutableList()
      result.sendResult(items)
    }
  }

  override fun onTaskRemoved(rootIntent: Intent?) {
    tts.stop()
    stopSelf()
  }

  override fun onDestroy() {
    tts.shutdown()
    session.release()
    serviceScope.cancel()
    super.onDestroy()
  }

  private fun updatePlaybackState(state: Int) {
    val actions = PlaybackState.ACTION_PLAY or
      PlaybackState.ACTION_PAUSE or
      PlaybackState.ACTION_STOP or
      PlaybackState.ACTION_PLAY_FROM_MEDIA_ID or
      PlaybackState.ACTION_SKIP_TO_NEXT or
      PlaybackState.ACTION_SKIP_TO_PREVIOUS
    session.setPlaybackState(
      PlaybackState.Builder()
        .setActions(actions)
        .setState(state, 0L, 1.0f)
        .build()
    )
  }

  private fun ensureNotificationChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val nm = getSystemService(NotificationManager::class.java)
      if (nm?.getNotificationChannel(CHANNEL_ID) == null) {
        nm?.createNotificationChannel(
          NotificationChannel(CHANNEL_ID, "Audiobook Narration", NotificationManager.IMPORTANCE_LOW)
        )
      }
    }
  }

  private fun startForegroundSafely(contentText: String) {
    val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      Notification.Builder(this, CHANNEL_ID)
    } else {
      @Suppress("DEPRECATION")
      Notification.Builder(this)
    }
    val notification = builder
      .setContentTitle("ReaderEX Audio")
      .setContentText(contentText)
      .setSmallIcon(android.R.drawable.ic_media_play)
      .setOngoing(true)
      .build()
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
    } else {
      startForeground(NOTIF_ID, notification)
    }
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    if (intent?.action == ACTION_START_BOOK_ID) {
      val bookId = intent.getStringExtra(EXTRA_BOOK_ID)
      if (!bookId.isNullOrBlank()) {
        session.controller.transportControls.playFromMediaId(bookId, null)
      }
    }
    return START_NOT_STICKY
  }

  companion object {
    private const val ROOT_ID = "readerex_books_root"
    private const val CHANNEL_ID = "readerex_media_channel"
    private const val NOTIF_ID = 4201
    const val ACTION_START_BOOK_ID = "com.example.readerex.action.START_BOOK_NARRATION"
    const val EXTRA_BOOK_ID = "book_id"

    fun startBookNarration(context: android.content.Context, bookId: String) {
      val intent = Intent(context, ReaderMediaService::class.java).apply {
        action = ACTION_START_BOOK_ID
        putExtra(EXTRA_BOOK_ID, bookId)
      }
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        context.startForegroundService(intent)
      } else {
        context.startService(intent)
      }
    }
  }
}
