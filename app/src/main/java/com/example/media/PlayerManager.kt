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
import com.example.audio.AiMusicCurator
import com.example.audio.FftSnapshot
import com.example.audio.ShuffleMode
import com.example.data.local.MIN_SONG_DURATION_MS
import com.example.data.local.TrackEntity
import com.example.data.remote.YouTubeMusicRepository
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
import kotlinx.coroutines.withContext

data class PlaybackUiState(
  val currentTrack: TrackEntity? = null,
  val queue: List<TrackEntity> = emptyList(),
  val nextReadyTrack: TrackEntity? = null,
  val isNextTrackPrebuffered: Boolean = false,
  val isPlaying: Boolean = false,
  val isBuffering: Boolean = false,
  val positionMs: Long = 0L,
  val durationMs: Long = 0L,
  val shuffleEnabled: Boolean = false,
  val shuffleMode: ShuffleMode = ShuffleMode.OFF,
  val autoNextEnabled: Boolean = true,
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
  private var prewarmJob: Job? = null
  private var playJob: Job? = null
  private var consecutiveErrorSkips = 0

  private val _uiState = MutableStateFlow(PlaybackUiState())
  val uiState: StateFlow<PlaybackUiState> = _uiState.asStateFlow()

  val fftFlow: StateFlow<FftSnapshot> = SharedAudioEngine.pcmAnalyzer.fftFlow

  private var queueTracks: List<TrackEntity> = emptyList()
  @Volatile private var discoveryPool: List<TrackEntity> = emptyList()

  fun updateDiscoveryPool(tracks: List<TrackEntity>) {
    discoveryPool =
      tracks
        .filter { it.durationMs == 0L || it.durationMs >= MIN_SONG_DURATION_MS }
        .distinctBy { it.id }
  }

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
          if (isPlaying) consecutiveErrorSkips = 0
          _uiState.value = _uiState.value.copy(isPlaying = isPlaying)
          refreshAudioOutputLabel()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
          _uiState.value =
            _uiState.value.copy(
              isBuffering = playbackState == Player.STATE_BUFFERING,
              durationMs = mc.duration.coerceAtLeast(0L),
            )
          if (playbackState == Player.STATE_ENDED && _uiState.value.autoNextEnabled && queueTracks.isNotEmpty()) {
            ensureNextSongReady(mc)
            if (mc.hasNextMediaItem()) {
              mc.seekToNextMediaItem()
              mc.prepare()
              mc.play()
            } else if (queueTracks.isNotEmpty()) {
              mc.seekTo(0, 0L)
              mc.prepare()
              mc.play()
            }
          }
        }

        override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
          if (_uiState.value.autoNextEnabled && consecutiveErrorSkips < 3 && mc.mediaItemCount > 1) {
            consecutiveErrorSkips++
            ensureNextSongReady(mc)
            if (mc.hasNextMediaItem()) {
              _uiState.value =
                _uiState.value.copy(
                  playbackError = "Skipped unavailable stream — playing next ready song",
                )
              mc.seekToNextMediaItem()
              mc.prepare()
              mc.play()
              return
            }
          }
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
            if (track.mediaUri.startsWith("mms://")) {
              mc.pause()
              _uiState.value =
                _uiState.value.copy(
                  currentTrack = track,
                  isBuffering = true,
                  durationMs = track.durationMs,
                  playbackError = null,
                )
              scope.launch {
                val resolved =
                  withContext(Dispatchers.IO) {
                    YouTubeMusicRepository.resolveTrackIfNeeded(track)
                  }
                if (resolved != null && idx in queueTracks.indices && queueTracks[idx].id == track.id) {
                  val mutable = queueTracks.toMutableList()
                  mutable[idx] = resolved
                  queueTracks = mutable
                  mc.replaceMediaItem(idx, resolved.toMediaItem())
                  mc.prepare()
                  mc.play()
                  _uiState.value =
                    _uiState.value.copy(
                      currentTrack = resolved,
                      queue = mutable,
                      playbackError = null,
                    )
                  onTrackStarted(resolved)
                } else {
                  _uiState.value =
                    _uiState.value.copy(
                      isBuffering = false,
                      playbackError = "Original stream unavailable — skipping to next track",
                    )
                  if (_uiState.value.autoNextEnabled && mc.hasNextMediaItem() && consecutiveErrorSkips < 3) {
                    consecutiveErrorSkips++
                    mc.seekToNextMediaItem()
                  }
                }
              }
            } else {
              _uiState.value =
                _uiState.value.copy(
                  currentTrack = track,
                  durationMs = mc.duration.coerceAtLeast(track.durationMs),
                  playbackError = null,
                )
              onTrackStarted(track)
            }
          }
          ensureNextSongReady(mc)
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

  /**
   * Ensures at least 2 upcoming tracks are always appended inside ExoPlayer's timeline after the
   * currently playing index AND immediately pre-caches the immediate next track on disk so transitions
   * happen cleanly with zero buffering wait.
   */
  private fun ensureNextSongReady(mc: MediaController? = controller) {
    val curIdx = mc?.currentMediaItemIndex?.takeIf { it in queueTracks.indices } ?: 0
    val current = queueTracks.getOrNull(curIdx) ?: _uiState.value.currentTrack
    val mode = _uiState.value.shuffleMode

    if (_uiState.value.autoNextEnabled && queueTracks.size - 1 - curIdx < 2) {
      val existingIds = queueTracks.map { it.id }.toSet()
      val freshCandidates =
        AiMusicCurator.buildUpcomingOrder(
          remainingInQueue = emptyList(),
          shuffleMode = if (mode == ShuffleMode.OFF) ShuffleMode.AI_SMART else mode,
          currentTrack = current,
          allKnownPool = (discoveryPool + queueTracks).distinctBy { it.id },
        ).filter { it.id !in existingIds }

      val toAppend =
        when {
          freshCandidates.isNotEmpty() -> freshCandidates.take(10)
          queueTracks.size > 1 -> queueTracks.filter { it.id != current?.id }.let { if (mode == ShuffleMode.NORMAL) it.shuffled() else it }.take(6)
          else -> emptyList()
        }

      if (toAppend.isNotEmpty()) {
        queueTracks = queueTracks + toAppend
        mc?.addMediaItems(toAppend.map { it.toMediaItem() })
      }
    }

    val nextIdx = curIdx + 1
    val nextTrack = queueTracks.getOrNull(nextIdx) ?: queueTracks.firstOrNull()?.takeIf { queueTracks.size > 1 }
    val resolvedNextIdx = if (nextIdx in queueTracks.indices) nextIdx else 0
    val alreadyLocal = nextTrack != null && !nextTrack.isOnline
    _uiState.value =
      _uiState.value.copy(
        queue = queueTracks,
        nextReadyTrack = nextTrack,
        isNextTrackPrebuffered = alreadyLocal,
      )
    if (nextTrack != null && nextTrack.isOnline) {
      prewarmNextTrackAsync(resolvedNextIdx, nextTrack)
    }
  }

  private fun prewarmNextTrackAsync(nextIndex: Int, track: TrackEntity) {
    prewarmJob?.cancel()
    prewarmJob =
      scope.launch(Dispatchers.IO) {
        val readyTrack =
          if (track.mediaUri.startsWith("mms://")) {
            val resolved = YouTubeMusicRepository.resolveTrackIfNeeded(track) ?: return@launch
            withContext(Dispatchers.Main) {
              if (nextIndex in queueTracks.indices && queueTracks[nextIndex].id == track.id) {
                val updated = queueTracks.toMutableList()
                updated[nextIndex] = resolved
                queueTracks = updated
                controller?.let { mc ->
                  if (nextIndex < mc.mediaItemCount) {
                    mc.replaceMediaItem(nextIndex, resolved.toMediaItem())
                  }
                }
                if (_uiState.value.nextReadyTrack?.id == resolved.id) {
                  _uiState.value = _uiState.value.copy(queue = updated, nextReadyTrack = resolved)
                }
              }
            }
            resolved
          } else track

        SharedAudioEngine.prewarmNextTrackToCache(context, readyTrack.mediaUri)
        if (_uiState.value.nextReadyTrack?.id == readyTrack.id) {
          _uiState.value = _uiState.value.copy(isNextTrackPrebuffered = true)
        }
      }
  }

  fun playTracks(tracks: List<TrackEntity>, startIndex: Int = 0) {
    val validTracks =
      tracks.filter {
        it.durationMs == 0L || it.durationMs >= MIN_SONG_DURATION_MS
      }
    if (validTracks.isEmpty()) {
      _uiState.value = _uiState.value.copy(playbackError = "Songs under 1 minute are not allowed.")
      return
    }
    val selectedOrigin = tracks.getOrNull(startIndex)
    val mappedStart =
      selectedOrigin?.let { orig -> validTracks.indexOfFirst { it.id == orig.id }.takeIf { it >= 0 } }
        ?: startIndex.coerceIn(0, validTracks.lastIndex)

    connect()
    consecutiveErrorSkips = 0

    val safeIdx = mappedStart.coerceIn(0, validTracks.lastIndex)
    val selected = validTracks[safeIdx]
    val mode = _uiState.value.shuffleMode

    val initialQueue =
      if (mode == ShuffleMode.OFF) {
        // Keep chosen order cleanly, and append discovery tracks if user started a 1-song or final track
        val tail =
          if (validTracks.size - 1 - safeIdx < 2 && _uiState.value.autoNextEnabled) {
            AiMusicCurator.buildUpcomingOrder(
              remainingInQueue = emptyList(),
              shuffleMode = ShuffleMode.AI_SMART,
              currentTrack = selected,
              allKnownPool = (discoveryPool + validTracks).distinctBy { it.id },
            ).filter { cand -> validTracks.none { it.id == cand.id } }.take(10)
          } else emptyList()
        validTracks + tail
      } else {
        // Selected song starts immediately at index 0; rest are ordered immediately by Normal or AI Shuffle
        val remaining = validTracks.filterIndexed { i, _ -> i != safeIdx }
        val orderedUpcoming =
          AiMusicCurator.buildUpcomingOrder(
            remainingInQueue = remaining,
            shuffleMode = mode,
            currentTrack = selected,
            allKnownPool = (discoveryPool + validTracks).distinctBy { it.id },
          )
        listOf(selected) + orderedUpcoming.filter { it.id != selected.id }
      }

    val startPosInQueue = if (mode == ShuffleMode.OFF) safeIdx else 0
    queueTracks = initialQueue
    val immediateNext = initialQueue.getOrNull(startPosInQueue + 1)

    _uiState.value =
      _uiState.value.copy(
        currentTrack = selected,
        queue = initialQueue,
        nextReadyTrack = immediateNext,
        isBuffering = selected.mediaUri.startsWith("mms://"),
        isNextTrackPrebuffered = immediateNext != null && !immediateNext.isOnline,
        playbackError = null,
      )

    playJob?.cancel()
    playJob =
      scope.launch(Dispatchers.Main) {
        val resolvedSelected =
          if (selected.mediaUri.startsWith("mms://")) {
            withContext(Dispatchers.IO) { YouTubeMusicRepository.resolveTrackIfNeeded(selected) }
          } else {
            selected
          }

        if (resolvedSelected == null) {
          _uiState.value =
            _uiState.value.copy(
              isBuffering = false,
              isPlaying = false,
              playbackError = "Unable to load official stream for '${selected.title}'. Check network or tap another song.",
            )
          return@launch
        }

        val updatedQueue = initialQueue.toMutableList().also { list ->
          if (startPosInQueue in list.indices) list[startPosInQueue] = resolvedSelected
        }
        queueTracks = updatedQueue
        _uiState.value =
          _uiState.value.copy(
            currentTrack = resolvedSelected,
            queue = updatedQueue,
            playbackError = null,
          )
        onTrackStarted(resolvedSelected)

        if (immediateNext != null && immediateNext.isOnline) {
          prewarmNextTrackAsync(startPosInQueue + 1, immediateNext)
        }

        var attempts = 0
        while (controller == null && attempts < 20) {
          delay(50)
          attempts++
        }
        val mc = controller ?: return@launch
        val mediaItems = updatedQueue.map { it.toMediaItem() }
        // Manage shuffle sequence directly inside queueTracks so ExoPlayer stays 100% deterministic & pre-buffered
        mc.shuffleModeEnabled = false
        mc.setMediaItems(mediaItems, startPosInQueue, 0L)
        mc.prepare()
        mc.play()
      }
  }

  fun setShuffleMode(mode: ShuffleMode) {
    val current = _uiState.value.currentTrack
    val curIdx = controller?.currentMediaItemIndex?.takeIf { it in queueTracks.indices } ?: 0
    val alreadyPlayedOrCurrent =
      if (current != null && curIdx in queueTracks.indices) {
        queueTracks.subList(0, curIdx + 1)
      } else emptyList()

    val remaining =
      if (curIdx + 1 <= queueTracks.lastIndex) {
        queueTracks.subList(curIdx + 1, queueTracks.size)
      } else emptyList()

    val reorderedUpcoming =
      AiMusicCurator.buildUpcomingOrder(
        remainingInQueue = remaining,
        shuffleMode = mode,
        currentTrack = current,
        allKnownPool = (discoveryPool + queueTracks).distinctBy { it.id },
      ).filter { it.id != current?.id }

    val updatedQueue = (alreadyPlayedOrCurrent + reorderedUpcoming).distinctBy { it.id }
    queueTracks = updatedQueue

    val mc = controller
    if (mc != null && updatedQueue.isNotEmpty()) {
      scope.launch(Dispatchers.Main) {
        mc.shuffleModeEnabled = false
        val splitIndex = (curIdx + 1).coerceAtMost(mc.mediaItemCount)
        val futureItems = updatedQueue.drop(curIdx + 1).map { it.toMediaItem() }
        if (splitIndex < mc.mediaItemCount) {
          mc.replaceMediaItems(splitIndex, mc.mediaItemCount, futureItems)
        } else if (futureItems.isNotEmpty()) {
          mc.addMediaItems(futureItems)
        }
      }
    }

    val nextTrack = updatedQueue.getOrNull(curIdx + 1)
    _uiState.value =
      _uiState.value.copy(
        shuffleMode = mode,
        shuffleEnabled = mode != ShuffleMode.OFF,
        queue = updatedQueue,
        nextReadyTrack = nextTrack,
        isNextTrackPrebuffered = nextTrack != null && !nextTrack.isOnline,
      )
    if (nextTrack != null && nextTrack.isOnline) {
      prewarmNextTrackAsync(curIdx + 1, nextTrack)
    }
  }

  fun toggleShuffle() {
    val nextMode =
      when (_uiState.value.shuffleMode) {
        ShuffleMode.OFF -> ShuffleMode.NORMAL
        ShuffleMode.NORMAL -> ShuffleMode.AI_SMART
        ShuffleMode.AI_SMART -> ShuffleMode.OFF
      }
    setShuffleMode(nextMode)
  }

  fun setAutoNextEnabled(enabled: Boolean) {
    _uiState.value = _uiState.value.copy(autoNextEnabled = enabled)
    if (enabled) ensureNextSongReady()
  }

  fun addToQueue(track: TrackEntity) {
    if (track.durationMs in 1 until MIN_SONG_DURATION_MS) return
    val updated = queueTracks + track
    queueTracks = updated
    controller?.addMediaItem(track.toMediaItem())
    ensureNextSongReady()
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
    nextTrack()
  }

  fun nextTrack(): Boolean {
    val mc = controller ?: return false
    ensureNextSongReady(mc)
    if (mc.hasNextMediaItem()) {
      mc.seekToNextMediaItem()
      mc.prepare()
      mc.play()
      return true
    }
    if (queueTracks.isNotEmpty()) {
      mc.seekTo(0, 0L)
      mc.prepare()
      mc.play()
      return true
    }
    return false
  }

  fun previous() {
    previousTrack()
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
    prewarmJob?.cancel()
    playJob?.cancel()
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
    if (!SharedAudioEngine.notificationVisualizerEnabled) {
      artworkUri?.let { runCatching { metaBuilder.setArtworkUri(Uri.parse(it)) } }
    }
    return MediaItem.Builder()
      .setMediaId(id)
      .setUri(Uri.parse(mediaUri))
      .setMediaMetadata(metaBuilder.build())
      .build()
  }
}
