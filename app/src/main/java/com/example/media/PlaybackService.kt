package com.example.media

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaNotification
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.example.MainActivity
import com.example.audio.EqualizerController
import com.example.audio.PcmAnalyzerAudioProcessor
import com.example.data.local.MmsPreferences
import com.google.common.collect.ImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

@OptIn(UnstableApi::class)
object SharedAudioEngine {
  val pcmAnalyzer = PcmAnalyzerAudioProcessor()
  val equalizerController = EqualizerController(pcmAnalyzer)

  @Volatile var notificationVisualizerEnabled: Boolean = true

  private var audioCache: SimpleCache? = null
  private var cacheDataSourceFactory: CacheDataSource.Factory? = null

  @Synchronized
  fun getOrCreateCacheDataSourceFactory(context: Context): CacheDataSource.Factory {
    cacheDataSourceFactory?.let { return it }
    val appCtx = context.applicationContext
    val cacheDir = File(appCtx.cacheDir, "mms_audio_cache").apply { mkdirs() }
    val cache =
      audioCache
        ?: SimpleCache(
          cacheDir,
          LeastRecentlyUsedCacheEvictor(96L * 1024L * 1024L),
          StandaloneDatabaseProvider(appCtx),
        ).also { audioCache = it }

    val httpFactory =
      DefaultHttpDataSource.Factory()
        .setAllowCrossProtocolRedirects(true)
        .setConnectTimeoutMs(8_000)
        .setReadTimeoutMs(12_000)
        .setUserAgent("MMS-Android/1.0")

    val upstream = DefaultDataSource.Factory(appCtx, httpFactory)

    return CacheDataSource.Factory()
      .setCache(cache)
      .setUpstreamDataSourceFactory(upstream)
      .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
      .also { cacheDataSourceFactory = it }
  }

  /**
   * Pre-caches the first ~640 KB of an upcoming online song into Media3 SimpleCache
   * while the current track is playing, so advancing to Next Song is instantaneous with zero buffering.
   */
  fun prewarmNextTrackToCache(context: Context, mediaUri: String) {
    if (!mediaUri.startsWith("http://") && !mediaUri.startsWith("https://")) return
    runCatching {
      val factory = getOrCreateCacheDataSourceFactory(context)
      val dataSource = factory.createDataSource()
      val dataSpec =
        DataSpec.Builder()
          .setUri(Uri.parse(mediaUri))
          .setPosition(0L)
          .setLength(655_360L)
          .build()
      CacheWriter(dataSource, dataSpec, null, null).cache()
    }
  }
}

/**
 * Custom Media3 MediaNotification.Provider that replaces static album art with a live
 * audio-reactive FFT spectrum badge whenever [SharedAudioEngine.notificationVisualizerEnabled] is true.
 */
@OptIn(UnstableApi::class)
private class RoyalVisualizerMediaNotificationProvider(
  private val context: Context,
  private val phaseProvider: () -> Float,
) : MediaNotification.Provider {
  private val delegate = DefaultMediaNotificationProvider(context)

  private var lastSession: MediaSession? = null
  private var lastButtons: ImmutableList<CommandButton>? = null
  private var lastActionFactory: MediaNotification.ActionFactory? = null
  private var lastCallback: MediaNotification.Provider.Callback? = null

  override fun createNotification(
    mediaSession: MediaSession,
    mediaButtonPreferences: ImmutableList<CommandButton>,
    actionFactory: MediaNotification.ActionFactory,
    onNotificationChangedCallback: MediaNotification.Provider.Callback,
  ): MediaNotification {
    lastSession = mediaSession
    lastButtons = mediaButtonPreferences
    lastActionFactory = actionFactory
    lastCallback = onNotificationChangedCallback

    val base =
      delegate.createNotification(
        mediaSession,
        mediaButtonPreferences,
        actionFactory,
        onNotificationChangedCallback,
      )
    if (!SharedAudioEngine.notificationVisualizerEnabled) return base

    val snapshot = SharedAudioEngine.pcmAnalyzer.fftFlow.value
    val isPlaying = mediaSession.player.isPlaying
    val squareBmp =
      NotificationVisualizerRenderer.renderSquareBadge(
        snapshot = snapshot,
        isPlaying = isPlaying,
        phase = phaseProvider(),
      )
    val rebuilt =
      Notification.Builder.recoverBuilder(context, base.notification)
        .setLargeIcon(squareBmp)
        .setOnlyAlertOnce(true)
        .build()
    return MediaNotification(base.notificationId, rebuilt)
  }

  fun refreshLiveNotification() {
    val session = lastSession ?: return
    val buttons = lastButtons ?: return
    val factory = lastActionFactory ?: return
    val callback = lastCallback ?: return
    runCatching {
      val updated = createNotification(session, buttons, factory, callback)
      callback.onNotificationChanged(updated)
    }
  }

  override fun handleCustomCommand(
    session: MediaSession,
    action: String,
    extras: Bundle,
  ): Boolean = delegate.handleCustomCommand(session, action, extras)

  override fun getNotificationChannelInfo(): MediaNotification.Provider.NotificationChannelInfo =
    delegate.getNotificationChannelInfo()
}

@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
  private var mediaSession: MediaSession? = null
  private var notifProvider: RoyalVisualizerMediaNotificationProvider? = null
  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private var liveVisualizerJob: Job? = null
  private var animPhase = 0f

  override fun onCreate() {
    super.onCreate()
    com.example.audio.AiAudioRoutingMonitor.startMonitoring(this)
    ensureLiveVisualizerChannel()

    serviceScope.launch(Dispatchers.IO) {
      val pref = MmsPreferences(this@PlaybackService).settingsFlow.firstOrNull()
      if (pref != null) {
        SharedAudioEngine.notificationVisualizerEnabled = pref.notificationVisualizerEnabled
      }
    }

    val provider = RoyalVisualizerMediaNotificationProvider(this) { animPhase }
    notifProvider = provider
    setMediaNotificationProvider(provider)

    val renderersFactory =
      object : DefaultRenderersFactory(this) {
        override fun buildAudioSink(
          context: Context,
          enableFloatOutput: Boolean,
          enableAudioTrackPlaybackParams: Boolean,
        ): AudioSink {
          return DefaultAudioSink.Builder(context)
            .setEnableFloatOutput(false)
            .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
            .setAudioProcessors(arrayOf(SharedAudioEngine.pcmAnalyzer))
            .build()
        }
      }

    val cacheDsFactory = SharedAudioEngine.getOrCreateCacheDataSourceFactory(this)

    // Generous forward lookahead buffer + ultra-low 350ms start latency so the next song is always pre-buffered
    val loadControl =
      DefaultLoadControl.Builder()
        .setBufferDurationsMs(
          15_000,
          90_000,
          350,
          1_200,
        )
        .setBackBuffer(12_000, true)
        .build()

    val player =
      ExoPlayer.Builder(this, renderersFactory)
        .setMediaSourceFactory(DefaultMediaSourceFactory(this).setDataSourceFactory(cacheDsFactory))
        .setLoadControl(loadControl)
        .setAudioAttributes(
          AudioAttributes.Builder()
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .setUsage(C.USAGE_MEDIA)
            .build(),
          true,
        )
        .setHandleAudioBecomingNoisy(true)
        .build()

    player.addListener(
      object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
          SharedAudioEngine.pcmAnalyzer.isPlaying = isPlaying
          if (!isPlaying) {
            SharedAudioEngine.pcmAnalyzer.emitSilence()
          }
          if (player.audioSessionId != C.AUDIO_SESSION_ID_UNSET && player.audioSessionId != 0) {
            SharedAudioEngine.equalizerController.attachToSession(player.audioSessionId)
          }
          syncLiveVisualizerLoop(player)
        }

        override fun onAudioSessionIdChanged(audioSessionId: Int) {
          if (audioSessionId != C.AUDIO_SESSION_ID_UNSET && audioSessionId != 0) {
            SharedAudioEngine.equalizerController.attachToSession(audioSessionId)
          }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
          if (player.audioSessionId != C.AUDIO_SESSION_ID_UNSET && player.audioSessionId != 0) {
            SharedAudioEngine.equalizerController.attachToSession(player.audioSessionId)
          }
          updateNotificationVisualizerNow(player)
        }
      }
    )

    mediaSession = MediaSession.Builder(this, player).build()
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    val player = mediaSession?.player
    when (intent?.action) {
      ACTION_VIS_PREV -> {
        if (player != null) {
          if (player.currentPosition > 3_000L) player.seekTo(0L)
          else if (player.hasPreviousMediaItem()) player.seekToPreviousMediaItem()
          updateNotificationVisualizerNow(player)
        }
      }
      ACTION_VIS_PLAY_PAUSE -> {
        if (player != null) {
          if (player.isPlaying) player.pause() else {
            player.prepare()
            player.play()
          }
          updateNotificationVisualizerNow(player)
        }
      }
      ACTION_VIS_NEXT -> {
        if (player != null && player.hasNextMediaItem()) {
          player.seekToNextMediaItem()
          player.prepare()
          player.play()
          updateNotificationVisualizerNow(player)
        }
      }
    }
    return super.onStartCommand(intent, flags, startId)
  }

  private fun syncLiveVisualizerLoop(player: Player) {
    liveVisualizerJob?.cancel()
    if (!SharedAudioEngine.notificationVisualizerEnabled || player.mediaItemCount == 0) {
      cancelLiveVisualizerNotification()
      return
    }
    if (!player.isPlaying) {
      updateNotificationVisualizerNow(player)
      return
    }
    liveVisualizerJob =
      serviceScope.launch {
        while (isActive && player.isPlaying && SharedAudioEngine.notificationVisualizerEnabled) {
          animPhase += 0.55f
          updateNotificationVisualizerNow(player)
          delay(380L)
        }
      }
  }

  private fun updateNotificationVisualizerNow(player: Player) {
    if (!SharedAudioEngine.notificationVisualizerEnabled) {
      cancelLiveVisualizerNotification()
      return
    }
    if (player.mediaItemCount == 0) return

    notifProvider?.refreshLiveNotification()
    postLiveVisualizerShadeNotification(player)
  }

  private fun postLiveVisualizerShadeNotification(player: Player) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      val granted =
        ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
          PackageManager.PERMISSION_GRANTED
      if (!granted) return
    }
    val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    ensureLiveVisualizerChannel()

    val snapshot = SharedAudioEngine.pcmAnalyzer.fftFlow.value
    val isPlaying = player.isPlaying
    val wideBmp =
      NotificationVisualizerRenderer.renderWideBanner(
        snapshot = snapshot,
        isPlaying = isPlaying,
        phase = animPhase,
      )
    val squareBmp =
      NotificationVisualizerRenderer.renderSquareBadge(
        snapshot = snapshot,
        isPlaying = isPlaying,
        phase = animPhase,
        size = 240,
      )

    val meta = player.mediaMetadata
    val title = meta.title?.takeIf { it.isNotBlank() } ?: "m²s Live Audio Stream"
    val artist = meta.artist?.takeIf { it.isNotBlank() } ?: "360° AI EQ • Live Visualizer"

    val openVisualizerIntent =
      Intent(this, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        putExtra(EXTRA_OPEN_ROUTE, "VISUALIZER")
      }
    val contentPi =
      PendingIntent.getActivity(
        this,
        2040,
        openVisualizerIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    val prevPi =
      PendingIntent.getService(
        this,
        2041,
        Intent(this, PlaybackService::class.java).setAction(ACTION_VIS_PREV),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )
    val playPausePi =
      PendingIntent.getService(
        this,
        2042,
        Intent(this, PlaybackService::class.java).setAction(ACTION_VIS_PLAY_PAUSE),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )
    val nextPi =
      PendingIntent.getService(
        this,
        2043,
        Intent(this, PlaybackService::class.java).setAction(ACTION_VIS_NEXT),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    val style =
      NotificationCompat.BigPictureStyle()
        .bigPicture(wideBmp)
        .bigLargeIcon(null as Bitmap?)
        .setBigContentTitle("$title • Live Visualizer")
        .setSummaryText("$artist • Pure FFT Mode")

    val notification =
      NotificationCompat.Builder(this, CHANNEL_LIVE_VISUALIZER)
        .setSmallIcon(android.R.drawable.ic_media_play)
        .setContentTitle(title)
        .setContentText("Live FFT Visualizer • $artist")
        .setLargeIcon(squareBmp)
        .setStyle(style)
        .setContentIntent(contentPi)
        .setOnlyAlertOnce(true)
        .setSilent(true)
        .setOngoing(isPlaying)
        .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        .setPriority(NotificationCompat.PRIORITY_LOW)
        .addAction(android.R.drawable.ic_media_previous, "Prev", prevPi)
        .addAction(
          if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
          if (isPlaying) "Pause" else "Play",
          playPausePi,
        )
        .addAction(android.R.drawable.ic_media_next, "Next", nextPi)
        .build()

    nm.notify(NOTIF_ID_LIVE_VISUALIZER, notification)
  }

  private fun cancelLiveVisualizerNotification() {
    val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    nm.cancel(NOTIF_ID_LIVE_VISUALIZER)
  }

  private fun ensureLiveVisualizerChannel() {
    val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    if (nm.getNotificationChannel(CHANNEL_LIVE_VISUALIZER) == null) {
      val ch =
        NotificationChannel(
          CHANNEL_LIVE_VISUALIZER,
          "Live Audio Visualizer",
          NotificationManager.IMPORTANCE_LOW,
        ).apply {
          description = "Shows real-time audio spectrum visualization in the notifications shade instead of album art"
          setShowBadge(false)
          enableVibration(false)
          setSound(null, null)
        }
      nm.createNotificationChannel(ch)
    }
  }

  override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

  override fun onTaskRemoved(rootIntent: Intent?) {
    val player = mediaSession?.player
    if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
      cancelLiveVisualizerNotification()
      stopSelf()
    }
  }

  override fun onDestroy() {
    liveVisualizerJob?.cancel()
    serviceScope.cancel()
    cancelLiveVisualizerNotification()
    SharedAudioEngine.pcmAnalyzer.emitSilence()
    SharedAudioEngine.equalizerController.releaseEffects()
    com.example.audio.AiAudioRoutingMonitor.stopMonitoring()
    mediaSession?.run {
      player.release()
      release()
      mediaSession = null
    }
    super.onDestroy()
  }

  companion object {
    const val CHANNEL_LIVE_VISUALIZER = "mms_live_visualizer"
    const val NOTIF_ID_LIVE_VISUALIZER = 2042
    const val EXTRA_OPEN_ROUTE = "open_route"
    private const val ACTION_VIS_PREV = "com.example.media.ACTION_VIS_PREV"
    private const val ACTION_VIS_PLAY_PAUSE = "com.example.media.ACTION_VIS_PLAY_PAUSE"
    private const val ACTION_VIS_NEXT = "com.example.media.ACTION_VIS_NEXT"
  }
}
