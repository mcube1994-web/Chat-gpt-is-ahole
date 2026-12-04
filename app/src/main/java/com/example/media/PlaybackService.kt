package com.example.media

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.annotation.OptIn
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
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.example.audio.EqualizerController
import com.example.audio.PcmAnalyzerAudioProcessor
import java.io.File

object SharedAudioEngine {
  val pcmAnalyzer = PcmAnalyzerAudioProcessor()
  val equalizerController = EqualizerController(pcmAnalyzer)

  private var audioCache: SimpleCache? = null
  private var cacheDataSourceFactory: CacheDataSource.Factory? = null

  @OptIn(UnstableApi::class)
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
  @OptIn(UnstableApi::class)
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

@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
  private var mediaSession: MediaSession? = null

  override fun onCreate() {
    super.onCreate()
    com.example.audio.AiAudioRoutingMonitor.startMonitoring(this)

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
        }
      }
    )

    mediaSession = MediaSession.Builder(this, player).build()
  }

  override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

  override fun onTaskRemoved(rootIntent: Intent?) {
    val player = mediaSession?.player
    if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
      stopSelf()
    }
  }

  override fun onDestroy() {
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
}
