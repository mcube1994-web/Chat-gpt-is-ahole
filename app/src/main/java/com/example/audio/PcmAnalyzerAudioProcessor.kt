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
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

enum class SpatialSoundMode(
  val title: String,
  val subtitle: String,
  val stereoWidth: Float,
  val subPunch: Float,
  val trebleSparkle: Float,
  val reverbPreset: Short,
) {
  OFF("Standard", "Clean direct balanced profile", 1.0f, 0.0f, 0.0f, 0),
  DOLBY_MOVIE("Dolby Atmos • Movie", "Wide cinema soundstage & dialogue clarity", 1.48f, 0.25f, 0.14f, 2),
  DOLBY_MUSIC("Dolby Atmos • Music", "Rich studio warmth & crisp air", 1.36f, 0.18f, 0.18f, 1),
  IMAX_ENHANCED("IMAX Enhanced", "Deep theatrical sub-bass & towering scale", 1.55f, 0.45f, 0.16f, 3),
  DRUM_IMPACT("Drum & Bass Impact", "Tight low-end kick punch & transient snap", 1.24f, 0.52f, 0.22f, 0),
  SURROUND_3D("360° Spatial Surround", "Expanded binaural width & Haas depth", 1.65f, 0.16f, 0.22f, 4),
  CONCERT_HALL("Concert Hall", "Live acoustic hall reflections", 1.42f, 0.20f, 0.12f, 5),
}

/**
 * Real-time cascaded biquad peaking filter for persistent software EQ that never stops after 2-3s.
 */
private class BiquadBandFilter(val centerFreqHz: Float, private val q: Float = 1.15f) {
  private var b0 = 1f
  private var b1 = 0f
  private var b2 = 0f
  private var a1 = 0f
  private var a2 = 0f

  // Stereo state
  private var z1L = 0f
  private var z2L = 0f
  private var z1R = 0f
  private var z2R = 0f

  private var lastSampleRate = 0
  private var lastGainDb = Float.NaN

  fun updateIfNeeded(sampleRate: Int, gainDb: Float) {
    val clamped = gainDb.coerceIn(-15f, 15f)
    if (sampleRate == lastSampleRate && abs(clamped - lastGainDb) < 0.05f) return
    lastSampleRate = sampleRate
    lastGainDb = clamped

    if (abs(clamped) < 0.05f) {
      b0 = 1f; b1 = 0f; b2 = 0f; a1 = 0f; a2 = 0f
      return
    }

    val sr = sampleRate.coerceAtLeast(8000).toDouble()
    val freq = centerFreqHz.toDouble().coerceIn(20.0, sr * 0.45)
    val aAmp = 10.0.pow(clamped / 40.0)
    val w0 = 2.0 * PI * freq / sr
    val cosW0 = cos(w0)
    val sinW0 = sin(w0)
    val alpha = sinW0 / (2.0 * q)

    val a0 = 1.0 + alpha / aAmp
    b0 = ((1.0 + alpha * aAmp) / a0).toFloat()
    b1 = ((-2.0 * cosW0) / a0).toFloat()
    b2 = ((1.0 - alpha * aAmp) / a0).toFloat()
    a1 = ((-2.0 * cosW0) / a0).toFloat()
    a2 = ((1.0 - alpha / aAmp) / a0).toFloat()
  }

  fun processL(x: Float): Float {
    val y = b0 * x + z1L
    z1L = b1 * x - a1 * y + z2L
    z2L = b2 * x - a2 * y
    return y
  }

  fun processR(x: Float): Float {
    val y = b0 * x + z1R
    z1R = b1 * x - a1 * y + z2R
    z2R = b2 * x - a2 * y
    return y
  }

  fun reset() {
    z1L = 0f; z2L = 0f; z1R = 0f; z2R = 0f
  }
}

/**
 * Always-On Media3 AudioProcessor:
 * - Never drops after 2-3 seconds because all DSP runs inside ExoPlayer's active AudioSink.
 * - Real 5-Band Biquad EQ (60Hz, 230Hz, 910Hz, 3.6kHz, 14kHz) + Bass + Treble + Preamp + Balance
 * - AI Audio Output Enhancer (Adaptive RMS Loudness, Warm Harmonic Excitement, Crystal Clarity)
 * - Smart AI Output Routing: 360° Spatial Surround (dual earbuds / dual speakers) vs Mono Downmix (single connection / single speaker)
 * - Soft-knee tanh Limiter + 120fps 2048-pt FFT tap for Vizz.fm Visualizer.
 */
@OptIn(UnstableApi::class)
class PcmAnalyzerAudioProcessor : BaseAudioProcessor() {
  private val fftEngine = FftEngine(2048)
  private val _fftFlow = MutableStateFlow(FftSnapshot())
  val fftFlow: StateFlow<FftSnapshot> = _fftFlow.asStateFlow()

  @Volatile var isPlaying: Boolean = false
  @Volatile var eqEnabled: Boolean = true
  @Volatile var balance: Float = 0f // -1f (Left) to +1f (Right)
  @Volatile var preampDb: Float = 0f // -12dB to +12dB
  @Volatile var bassBoostStrength: Float = 0.35f // 0f..1f
  @Volatile var trebleBoost: Float = 0f // -1f to +1f
  @Volatile var spatialMode: SpatialSoundMode = SpatialSoundMode.DOLBY_MUSIC
  @Volatile var aiEnhanceEnabled: Boolean = true
  @Volatile var aiEnhanceStrength: Float = 0.72f
  @Volatile var audioReactiveEqEnabled: Boolean = true
  @Volatile var effectiveRouting: EffectiveAudioRouting = EffectiveAudioRouting.SURROUND_360

  private val bandFreqsHz = floatArrayOf(31f, 62f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f)
  private val bandGainsDb = FloatArray(10) { 0f }
  private val biquadBands = Array(10) { idx -> BiquadBandFilter(bandFreqsHz[idx], q = 1.414f) }

  private val sampleRing = FloatArray(2048)
  private var ringPos = 0
  private var lastEmitMs = 0L

  // Spatial 360° Haas crossfeed delay ring (~0.45 ms @ 48kHz = ~22 samples, up to 64 max)
  private val delayRingL = FloatArray(64)
  private val delayRingR = FloatArray(64)
  private var delayIdx = 0

  private var prevSampleL = 0f
  private var prevSampleR = 0f
  private var lowPassL = 0f
  private var lowPassR = 0f
  private var rmsEnv = 0.18f
  private var reactiveLowEnv = 0.08f
  private var reactiveHighEnv = 0.05f

  fun setBandGainsDb(gainsDb: FloatArray) {
    for (i in 0 until minOf(10, gainsDb.size)) {
      bandGainsDb[i] = gainsDb[i].coerceIn(-15f, 15f)
    }
  }

  override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
    if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
      return AudioProcessor.AudioFormat.NOT_SET
    }
    biquadBands.forEach { it.reset() }
    return inputAudioFormat
  }

  /**
   * Processes stereo or mono 16-bit PCM buffers directly (also invoked by unit tests).
   */
  override fun queueInput(inputBuffer: ByteBuffer) {
    val remaining = inputBuffer.remaining()
    if (remaining == 0) return

    val output = replaceOutputBuffer(remaining)
    val channels = inputAudioFormat.channelCount.coerceAtLeast(1)
    val sampleRate = inputAudioFormat.sampleRate.coerceAtLeast(44100)

    val activeEq = eqEnabled
    for (i in biquadBands.indices) {
      biquadBands[i].updateIfNeeded(sampleRate, if (activeEq) bandGainsDb[i] else 0f)
    }

    val gainLinear = 10.0.pow(((if (activeEq) preampDb else 0f) / 20.0)).toFloat().coerceIn(0.25f, 4.0f)
    val leftGain = (if (balance > 0f) 1f - balance else 1f) * gainLinear
    val rightGain = (if (balance < 0f) 1f + balance else 1f) * gainLinear

    val mode = if (activeEq) spatialMode else SpatialSoundMode.OFF
    val routing = effectiveRouting
    val effectiveWidth =
      when {
        routing == EffectiveAudioRouting.MONO -> 0f
        routing == EffectiveAudioRouting.SURROUND_360 -> maxOf(mode.stereoWidth, 1.48f)
        else -> mode.stereoWidth
      }
    val subPunch =
      (if (activeEq) (mode.subPunch + bassBoostStrength * 0.38f) else 0f) +
        (if (aiEnhanceEnabled) aiEnhanceStrength * 0.20f else 0f)
    val highLift =
      ((if (activeEq) (trebleBoost * 0.35f + mode.trebleSparkle) else 0f) +
        (if (aiEnhanceEnabled) aiEnhanceStrength * 0.18f else 0f)).coerceIn(-0.4f, 0.85f)

    val delaySamples = ((sampleRate * 0.00045f).toInt()).coerceIn(6, delayRingL.size - 1)
    val aiGainStrength = if (aiEnhanceEnabled) aiEnhanceStrength.coerceIn(0f, 1f) else 0f

    val readBuf = inputBuffer.order(ByteOrder.LITTLE_ENDIAN)
    val writeBuf = output.order(ByteOrder.LITTLE_ENDIAN)

    if (channels == 2) {
      while (readBuf.remaining() >= 4) {
        var l = readBuf.short / 32768f
        var r = readBuf.short / 32768f

        // 1. Continuous 10-band cascaded Biquad EQ (never drops control)
        if (activeEq) {
          for (b in 0 until 10) {
            l = biquadBands[b].processL(l)
            r = biquadBands[b].processR(r)
          }
        }

        // 2. AI Adaptive RMS Loudness & Clarity Engine
        val instantPower = (l * l + r * r) * 0.5f
        rmsEnv = rmsEnv * 0.9992f + sqrt(instantPower) * 0.0008f
        val aiGain =
          if (aiGainStrength > 0f) {
            val targetRms = 0.24f
            val boost = (targetRms / (rmsEnv + 0.05f)).coerceIn(0.95f, 1.55f)
            1f + (boost - 1f) * aiGainStrength
          } else 1f

        val mid = (l + r) * 0.5f
        lowPassL = lowPassL * 0.92f + mid * 0.08f
        lowPassR = lowPassR * 0.92f + mid * 0.08f
        val hiL = l - prevSampleL
        val hiR = r - prevSampleR
        prevSampleL = l
        prevSampleR = r

        val reactiveBassBoost: Float
        val reactiveHighBoost: Float
        if (activeEq && audioReactiveEqEnabled) {
          val absLow = abs(lowPassL)
          val absHigh = (abs(hiL) + abs(hiR)) * 0.5f
          reactiveLowEnv = reactiveLowEnv * 0.997f + absLow * 0.003f
          reactiveHighEnv = reactiveHighEnv * 0.996f + absHigh * 0.004f
          val lowTransient = ((absLow - reactiveLowEnv * 0.85f) / (reactiveLowEnv + 0.04f)).coerceIn(0f, 1f)
          val highTransient = ((absHigh - reactiveHighEnv * 0.85f) / (reactiveHighEnv + 0.03f)).coerceIn(0f, 1f)
          reactiveBassBoost = lowTransient * 0.24f
          reactiveHighBoost = highTransient * 0.22f
        } else {
          reactiveBassBoost = 0f
          reactiveHighBoost = 0f
        }

        // 3. Smart Output Routing: 360° Surround vs True Mono Mix
        var outL: Float
        var outR: Float
        if (routing == EffectiveAudioRouting.MONO) {
          // Exact mono downmix of L+R so single earbud or single speaker gets full song mix
          val monoBase = mid + lowPassL * (subPunch + reactiveBassBoost) + (hiL + hiR) * 0.5f * (highLift + reactiveHighBoost)
          val harmonic = if (aiGainStrength > 0f) tanh(monoBase * 1.4f) * 0.12f * aiGainStrength else 0f
          val mixed = (monoBase + harmonic) * aiGain * gainLinear
          val limited = if (abs(mixed) > 0.85f) tanh(mixed) else mixed
          outL = limited
          outR = limited
        } else {
          // 360° Spatial Surround (Mid-Side expansion + Haas crossfeed depth + harmonic clarity)
          val delayedIdx = (delayIdx - delaySamples + delayRingL.size) % delayRingL.size
          val crossL = delayRingR[delayedIdx] * 0.16f
          val crossR = delayRingL[delayedIdx] * 0.16f
          delayRingL[delayIdx] = l
          delayRingR[delayIdx] = r
          delayIdx = (delayIdx + 1) % delayRingL.size

          val side = (l - r) * 0.5f * effectiveWidth
          val exciterL = if (aiGainStrength > 0f) tanh(hiL * 2.2f) * 0.09f * aiGainStrength else 0f
          val exciterR = if (aiGainStrength > 0f) tanh(hiR * 2.2f) * 0.09f * aiGainStrength else 0f

          val rawOutL = (mid + side - crossL + lowPassL * (subPunch + reactiveBassBoost) + hiL * (highLift + reactiveHighBoost) + exciterL) * aiGain * leftGain
          val rawOutR = (mid - side - crossR + lowPassR * (subPunch + reactiveBassBoost) + hiR * (highLift + reactiveHighBoost) + exciterR) * aiGain * rightGain
          outL = if (abs(rawOutL) > 0.88f) tanh(rawOutL) else rawOutL
          outR = if (abs(rawOutR) > 0.88f) tanh(rawOutR) else rawOutR
        }

        val procL = outL.coerceIn(-1f, 1f)
        val procR = outR.coerceIn(-1f, 1f)

        sampleRing[ringPos] = (procL + procR) * 0.5f
        ringPos = (ringPos + 1) % sampleRing.size

        writeBuf.putShort((procL * 32767f).toInt().coerceIn(-32768, 32767).toShort())
        writeBuf.putShort((procR * 32767f).toInt().coerceIn(-32768, 32767).toShort())
      }
      while (readBuf.hasRemaining()) {
        writeBuf.put(readBuf.get())
      }
    } else {
      while (readBuf.remaining() >= 2) {
        var raw = readBuf.short / 32768f
        if (activeEq) {
          for (b in 0 until 10) {
            raw = biquadBands[b].processL(raw)
          }
        }
        lowPassL = lowPassL * 0.92f + raw * 0.08f
        val hi = raw - prevSampleL
        prevSampleL = raw
        val boosted = (raw + lowPassL * subPunch + hi * highLift) * gainLinear * (1f + aiGainStrength * 0.22f)
        val proc = (if (abs(boosted) > 0.88f) tanh(boosted) else boosted).coerceIn(-1f, 1f)
        sampleRing[ringPos] = proc
        ringPos = (ringPos + 1) % sampleRing.size
        writeBuf.putShort((proc * 32767f).toInt().coerceIn(-32768, 32767).toShort())
      }
    }

    output.flip()

    val now = System.currentTimeMillis()
    if (now - lastEmitMs >= 8L) {
      lastEmitMs = now
      val ordered = FloatArray(sampleRing.size)
      for (i in ordered.indices) {
        ordered[i] = sampleRing[(ringPos + i) % sampleRing.size]
      }
      _fftFlow.value = fftEngine.processPcm(ordered, sampleRate, isPlaying)
    }
  }

  /**
   * Direct test/helper entry point simulating configured 44.1kHz stereo frame processing.
   */
  fun processStereoTestBuffer(inputSamples: FloatArray, sampleRate: Int = 44100): FloatArray {
    configure(AudioProcessor.AudioFormat(sampleRate, 2, C.ENCODING_PCM_16BIT))
    flush()
    val buf = ByteBuffer.allocate(inputSamples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
    inputSamples.forEach { s -> buf.putShort((s.coerceIn(-1f, 1f) * 32767f).toInt().toShort()) }
    buf.flip()
    queueInput(buf)
    val out = getOutput().order(ByteOrder.LITTLE_ENDIAN)
    val res = FloatArray(out.remaining() / 2)
    for (i in res.indices) {
      res[i] = out.short / 32768f
    }
    return res
  }

  fun emitSilence() {
    isPlaying = false
    _fftFlow.value = fftEngine.processPcm(FloatArray(0), 44100, false)
  }

  override fun onFlush() {
    super.onFlush()
    biquadBands.forEach { it.reset() }
    if (!isPlaying) {
      emitSilence()
    }
  }
}
