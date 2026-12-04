package com.example.media

import android.content.ComponentName
import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.example.audio.FftSnapshot
import com.example.data.local.TrackEntity
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class PlaybackUiState(
  val currentTrack: TrackEntity? = null,
  val queue: List<TrackEntity> = emptyList(),
  val isPlaying: Boolean = false,
  val isBuffering: Boolean = false,
  val positionMs: Long = 0L,
  val durationMs: Long = 0L,
  val shuffleEnabled: Boolean = false,
  val repeatMode: Int = Player.REPEAT_MODE_OFF,
  val audioOutputLabel: String = "Device Speaker",
  val playbackError: String? = null,
)

class PlayerManager(
  private val context: Context,
  private val scope: CoroutineScope,
  private val onTrackStarted: (TrackEntity) -> Unit,
) {
  private var controllerFuture: ListenableFuture<MediaController>? = null
  private var controller: MediaController? = null
  private var progressJob: Job? = null

  private val _uiState = MutableStateFlow(PlaybackUiState())
  val uiState: StateFlow<PlaybackUiState> = _uiState.asStateFlow()

  val fftFlow: StateFlow<FftSnapshot> = SharedAudioEngine.pcmAnalyzer.fftFlow

  private var queueTracks: List<TrackEntity> = emptyList()

  fun connect() {
    if (controller != null || controllerFuture != null) return
    val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
    val future = MediaController.Builder(context, token).buildAsync()
    controllerFuture = future
    future.addListener(
      {
        runCatching {
          val mc = future.get()
          controller = mc
          attachListener(mc)
          startProgressLoop()
          refreshAudioOutputLabel()
        }
      },
      MoreExecutors.directExecutor(),
    )
  }

  private fun attachListener(mc: MediaController) {
    mc.addListener(
      object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
          _uiState.value = _uiState.value.copy(isPlaying = isPlaying)
          refreshAudioOutputLabel()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
          _uiState.value =
            _uiState.value.copy(
              isBuffering = playbackState == Player.STATE_BUFFERING,
              durationMs = mc.duration.coerceAtLeast(0L),
            )
        }

        override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
          _uiState.value =
            _uiState.value.copy(
              isPlaying = false,
              isBuffering = false,
              playbackError = error.localizedMessage ?: "Unable to stream this track",
            )
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
          val idx = mc.currentMediaItemIndex
          val track = queueTracks.getOrNull(idx)
          if (track != null) {
            _uiState.value =
              _uiState.value.copy(
                currentTrack = track,
                durationMs = mc.duration.coerceAtLeast(track.durationMs),
                playbackError = null,
              )
            onTrackStarted(track)
          }
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
          _uiState.value = _uiState.value.copy(shuffleEnabled = shuffleModeEnabled)
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
          _uiState.value = _uiState.value.copy(repeatMode = repeatMode)
        }
      }
    )
  }

  private fun startProgressLoop() {
    progressJob?.cancel()
    progressJob =
      scope.launch(Dispatchers.Main) {
        while (isActive) {
          val mc = controller
          if (mc != null && (mc.isPlaying || mc.playbackState == Player.STATE_READY)) {
            _uiState.value =
              _uiState.value.copy(
                positionMs = mc.currentPosition.coerceAtLeast(0L),
                durationMs = mc.duration.coerceAtLeast(_uiState.value.currentTrack?.durationMs ?: 0L),
              )
          }
          delay(250L)
        }
      }
  }

  fun playTracks(tracks: List<TrackEntity>, startIndex: Int = 0) {
    if (tracks.isEmpty()) return
    connect()
    queueTracks = tracks
    val safeIdx = startIndex.coerceIn(0, tracks.lastIndex)
    val selected = tracks[safeIdx]
    _uiState.value =
      _uiState.value.copy(
        currentTrack = selected,
        queue = tracks,
        playbackError = null,
      )
    onTrackStarted(selected)

    val mediaItems = tracks.map { it.toMediaItem() }
    scope.launch(Dispatchers.Main) {
      // Wait briefly if controller is still connecting
      var attempts = 0
      while (controller == null && attempts < 20) {
        delay(50)
        attempts++
      }
      val mc = controller ?: return@launch
      mc.setMediaItems(mediaItems, safeIdx, 0L)
      mc.prepare()
      mc.play()
    }
  }

  fun addToQueue(track: TrackEntity) {
    val updated = queueTracks + track
    queueTracks = updated
    _uiState.value = _uiState.value.copy(queue = updated)
    controller?.addMediaItem(track.toMediaItem())
  }

  fun togglePlayPause() {
    val mc = controller ?: return
    if (mc.isPlaying) mc.pause() else mc.play()
  }

  fun pause(): Boolean {
    val mc = controller ?: return false
    if (_uiState.value.currentTrack == null && mc.mediaItemCount == 0) return false
    mc.pause()
    return true
  }

  fun resume(): Boolean {
    val mc = controller ?: return false
    if (_uiState.value.currentTrack == null && mc.mediaItemCount == 0) return false
    mc.prepare()
    mc.play()
    return true
  }

  fun seekTo(ms: Long) {
    controller?.seekTo(ms.coerceAtLeast(0L))
    _uiState.value = _uiState.value.copy(positionMs = ms.coerceAtLeast(0L))
  }

  fun next() {
    controller?.let { if (it.hasNextMediaItem()) it.seekToNextMediaItem() }
  }

  fun nextTrack(): Boolean {
    val mc = controller ?: return false
    if (!mc.hasNextMediaItem()) return false
    mc.seekToNextMediaItem()
    return true
  }

  fun previous() {
    controller?.let {
      if (it.currentPosition > 3000L) it.seekTo(0L) else if (it.hasPreviousMediaItem()) it.seekToPreviousMediaItem()
    }
  }

  fun previousTrack(): Boolean {
    val mc = controller ?: return false
    return when {
      mc.currentPosition > 3000L -> {
        mc.seekTo(0L)
        true
      }
      mc.hasPreviousMediaItem() -> {
        mc.seekToPreviousMediaItem()
        true
      }
      else -> false
    }
  }

  fun toggleShuffle() {
    val mc = controller ?: return
    mc.shuffleModeEnabled = !mc.shuffleModeEnabled
  }

  fun cycleRepeatMode() {
    val mc = controller ?: return
    mc.repeatMode =
      when (mc.repeatMode) {
        Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
        Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
        else -> Player.REPEAT_MODE_OFF
      }
  }

  fun refreshAudioOutputLabel() {
    val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
    val outputs = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
    val label =
      when {
        outputs.any {
          it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
            it.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
            it.type == AudioDeviceInfo.TYPE_BLE_SPEAKER
        } -> "Bluetooth Audio"
        outputs.any {
          it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
            it.type == AudioDeviceInfo.TYPE_USB_HEADSET
        } -> "Wired / USB Headphones"
        outputs.any { it.type == AudioDeviceInfo.TYPE_HDMI || it.type == AudioDeviceInfo.TYPE_HDMI_ARC } -> "HDMI Output"
        else -> "Device Speaker"
      }
    _uiState.value = _uiState.value.copy(audioOutputLabel = label)
  }

  fun clearError() {
    _uiState.value = _uiState.value.copy(playbackError = null)
  }

  fun release() {
    progressJob?.cancel()
    controllerFuture?.let { MediaController.releaseFuture(it) }
    controllerFuture = null
    controller = null
  }

  private fun TrackEntity.toMediaItem(): MediaItem {
    val metaBuilder =
      MediaMetadata.Builder()
        .setTitle(title)
        .setArtist(artist)
        .setAlbumTitle(album)
    artworkUri?.let { runCatching { metaBuilder.setArtworkUri(Uri.parse(it)) } }
    return MediaItem.Builder()
      .setMediaId(id)
      .setUri(Uri.parse(mediaUri))
      .setMediaMetadata(metaBuilder.build())
      .build()
  }
}
