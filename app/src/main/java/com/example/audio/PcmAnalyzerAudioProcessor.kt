package com.example.audio

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.pow

enum class SpatialSoundMode(
  val title: String,
  val subtitle: String,
  val stereoWidth: Float,
  val subPunch: Float,
  val trebleSparkle: Float,
  val reverbPreset: Short,
) {
  OFF("Standard Stereo", "Uncolored direct output", 1.0f, 0.0f, 0.0f, 0),
  DOLBY_MOVIE("Dolby Atmos • Movie", "Wide cinema soundstage & dialogue clarity", 1.45f, 0.25f, 0.12f, 2),
  DOLBY_MUSIC("Dolby Atmos • Music", "Rich studio warmth & crisp air", 1.32f, 0.18f, 0.18f, 1),
  IMAX_ENHANCED("IMAX Enhanced", "Deep theatrical sub-bass & towering scale", 1.55f, 0.48f, 0.15f, 3),
  DRUM_IMPACT("Drum & Bass Impact", "Tight low-end kick punch & transient snap", 1.22f, 0.55f, 0.22f, 0),
  SURROUND_3D("3D Spatial Surround", "Expanded binaural width & depth", 1.65f, 0.15f, 0.2f, 4),
  CONCERT_HALL("Concert Hall", "Live acoustic hall reflections", 1.4f, 0.2f, 0.1f, 5),
}

/**
 * Media3 AudioProcessor tapping live decoded 16-bit PCM frames for real-time FFT visualization
 * AND applying real-time L/R Balance, Preamp Gain, and Dolby/IMAX/Drum spatial DSP!
 */
@OptIn(UnstableApi::class)
class PcmAnalyzerAudioProcessor : BaseAudioProcessor() {
  private val fftEngine = FftEngine(2048)
  private val _fftFlow = MutableStateFlow(FftSnapshot())
  val fftFlow: StateFlow<FftSnapshot> = _fftFlow.asStateFlow()

  @Volatile var isPlaying: Boolean = false
  @Volatile var balance: Float = 0f // -1f (Left) to +1f (Right)
  @Volatile var preampDb: Float = 0f // -12dB to +12dB
  @Volatile var trebleBoost: Float = 0f // -1f to +1f
  @Volatile var spatialMode: SpatialSoundMode = SpatialSoundMode.OFF

  private val sampleRing = FloatArray(2048)
  private var ringPos = 0
  private var lastEmitMs = 0L
  private var prevSampleL = 0f
  private var prevSampleR = 0f
  private var lowPassL = 0f
  private var lowPassR = 0f

  override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
    if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
      return AudioProcessor.AudioFormat.NOT_SET
    }
    return inputAudioFormat
  }

  override fun queueInput(inputBuffer: ByteBuffer) {
    val remaining = inputBuffer.remaining()
    if (remaining == 0) return

    val output = replaceOutputBuffer(remaining)
    val channels = inputAudioFormat.channelCount.coerceAtLeast(1)
    val sampleRate = inputAudioFormat.sampleRate.coerceAtLeast(44100)
    val gainLinear = 10.0.pow((preampDb / 20.0)).toFloat().coerceIn(0.25f, 3.5f)
    val leftGain = (if (balance > 0f) 1f - balance else 1f) * gainLinear
    val rightGain = (if (balance < 0f) 1f + balance else 1f) * gainLinear
    val mode = spatialMode
    val width = mode.stereoWidth
    val subPunch = mode.subPunch
    val highLift = (trebleBoost * 0.35f + mode.trebleSparkle).coerceIn(-0.4f, 0.7f)

    val readBuf = inputBuffer.order(ByteOrder.LITTLE_ENDIAN)
    val writeBuf = output.order(ByteOrder.LITTLE_ENDIAN)

    if (channels == 2) {
      while (readBuf.remaining() >= 4) {
        val rawL = readBuf.short / 32768f
        val rawR = readBuf.short / 32768f

        // Mid-Side spatial widening
        val mid = (rawL + rawR) * 0.5f
        val side = (rawL - rawR) * 0.5f * width

        // Simple 1-pole low-pass for sub-bass drum punch + high-pass differentiation for treble air
        lowPassL = lowPassL * 0.92f + mid * 0.08f
        lowPassR = lowPassR * 0.92f + mid * 0.08f
        val hiL = rawL - prevSampleL
        val hiR = rawR - prevSampleR
        prevSampleL = rawL
        prevSampleR = rawR

        val procL = ((mid + side + lowPassL * subPunch + hiL * highLift) * leftGain).coerceIn(-1f, 1f)
        val procR = ((mid - side + lowPassR * subPunch + hiR * highLift) * rightGain).coerceIn(-1f, 1f)

        val monoTap = (procL + procR) * 0.5f
        sampleRing[ringPos] = monoTap
        ringPos = (ringPos + 1) % sampleRing.size

        writeBuf.putShort((procL * 32767f).toInt().coerceIn(-32768, 32767).toShort())
        writeBuf.putShort((procR * 32767f).toInt().coerceIn(-32768, 32767).toShort())
      }
      // Copy any leftover odd bytes safely
      while (readBuf.hasRemaining()) {
        writeBuf.put(readBuf.get())
      }
    } else {
      while (readBuf.remaining() >= 2) {
        val raw = readBuf.short / 32768f
        lowPassL = lowPassL * 0.92f + raw * 0.08f
        val hi = raw - prevSampleL
        prevSampleL = raw
        val proc = ((raw + lowPassL * subPunch + hi * highLift) * gainLinear).coerceIn(-1f, 1f)
        sampleRing[ringPos] = proc
        ringPos = (ringPos + 1) % sampleRing.size
        writeBuf.putShort((proc * 32767f).toInt().coerceIn(-32768, 32767).toShort())
      }
    }

    output.flip()

    val now = System.currentTimeMillis()
    if (now - lastEmitMs >= 8L) { // Up to 120fps FFT snapshot update for Android 11-17 high-refresh screens
      lastEmitMs = now
      val ordered = FloatArray(sampleRing.size)
      for (i in ordered.indices) {
        ordered[i] = sampleRing[(ringPos + i) % sampleRing.size]
      }
      _fftFlow.value = fftEngine.processPcm(ordered, sampleRate, isPlaying)
    }
  }

  fun emitSilence() {
    isPlaying = false
    _fftFlow.value = fftEngine.processPcm(FloatArray(0), 44100, false)
  }

  override fun onFlush() {
    super.onFlush()
    if (!isPlaying) {
      emitSilence()
    }
  }
}
