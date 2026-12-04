package com.example.audio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class FftSnapshot(
  val spectrum: FloatArray = FloatArray(64), // 64 log-spaced bands [0..1]
  val waveform: FloatArray = FloatArray(128), // Normalized waveform [-1..1]
  val bass: Float = 0f,
  val lowMid: Float = 0f,
  val mid: Float = 0f,
  val highMid: Float = 0f,
  val treble: Float = 0f,
  val energy: Float = 0f,
  val isBeat: Boolean = false,
  val beatIntensity: Float = 0f,
  val isPlayingAudio: Boolean = false,
  val frameId: Long = 0L,
) {
  /**
   * Maps the 64 log-spaced FFT bins (28Hz..16.5kHz) cleanly onto the 10 ISO EQ frequencies
   * (31Hz, 62Hz, 125Hz, 250Hz, 500Hz, 1k, 2k, 4k, 8k, 16k) for audio-reactive 10-band EQ.
   */
  fun tenBandLevels(): FloatArray {
    if (spectrum.isEmpty()) return FloatArray(10)
    val ranges = arrayOf(
      0..3,    // 31 Hz
      4..7,    // 62 Hz
      8..12,   // 125 Hz
      13..18,  // 250 Hz
      19..24,  // 500 Hz
      25..31,  // 1 kHz
      32..39,  // 2 kHz
      40..47,  // 4 kHz
      48..55,  // 8 kHz
      56..63,  // 16 kHz
    )
    return FloatArray(10) { idx ->
      val r = ranges[idx]
      var peak = 0f
      var sum = 0f
      var cnt = 0
      for (b in r.first..min(r.last, spectrum.lastIndex)) {
        val v = spectrum[b]
        if (v > peak) peak = v
        sum += v
        cnt++
      }
      if (cnt == 0) 0f else ((peak * 0.65f + (sum / cnt) * 0.35f)).coerceIn(0f, 1f)
    }
  }

  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (other !is FftSnapshot) return false
    return frameId == other.frameId &&
      bass == other.bass &&
      mid == other.mid &&
      treble == other.treble &&
      energy == other.energy &&
      isBeat == other.isBeat &&
      beatIntensity == other.beatIntensity &&
      isPlayingAudio == other.isPlayingAudio
  }

  override fun hashCode(): Int {
    var result = frameId.hashCode()
    result = 31 * result + bass.hashCode()
    result = 31 * result + mid.hashCode()
    result = 31 * result + treble.hashCode()
    result = 31 * result + energy.hashCode()
    result = 31 * result + isBeat.hashCode()
    result = 31 * result + beatIntensity.hashCode()
    result = 31 * result + isPlayingAudio.hashCode()
    return result
  }
}

/**
 * High-resolution Real-time Cooley-Tukey Radix-2 2048-point FFT + Spectral Flux Beat Detector.
 * Processes live decoded PCM audio frames from ExoPlayer for Android 11-17 high-refresh displays.
 */
class FftEngine(private val fftSize: Int = 2048) {
  private val real = DoubleArray(fftSize)
  private val imag = DoubleArray(fftSize)
  private val hannWindow = DoubleArray(fftSize) { i ->
    0.5 * (1.0 - cos(2.0 * PI * i / (fftSize - 1)))
  }

  private val smoothSpectrum = FloatArray(64)
  private val prevMagnitudes = FloatArray(fftSize / 2)
  private var energyHistory = FloatArray(43) // ~1 second rolling energy buffer
  private var historyIdx = 0
  private var beatDecay = 0f
  private var lastBeatTimeMs = 0L
  private var frameCounter = 0L

  @Synchronized
  fun processPcm(samples: FloatArray, sampleRateHz: Int, isPlaying: Boolean): FftSnapshot {
    if (!isPlaying || samples.isEmpty()) {
      return decayToSilence()
    }

    // Populate FFT buffer with Hann window
    val count = min(fftSize, samples.size)
    var sumSquares = 0.0
    for (i in 0 until fftSize) {
      val s = if (i < count) samples[i].toDouble() else 0.0
      sumSquares += s * s
      real[i] = s * hannWindow[i]
      imag[i] = 0.0
    }
    val rms = sqrt(sumSquares / fftSize).toFloat().coerceIn(0f, 1f)
    if (rms < 0.0008f) {
      return decayToSilence()
    }

    // Build 128-point downsampled waveform
    val wave = FloatArray(128)
    val step = max(1, count / 128)
    for (i in 0 until 128) {
      val idx = min(count - 1, i * step)
      wave[i] = samples[idx].coerceIn(-1f, 1f)
    }

    // In-place Cooley-Tukey Radix-2 FFT
    fftInPlace(real, imag)

    val half = fftSize / 2
    val magnitudes = FloatArray(half)
    var spectralFlux = 0f
    for (i in 0 until half) {
      val mag = (hypot(real[i], imag[i]) / (fftSize * 0.25)).toFloat()
      val scaled = (ln(1.0 + mag * 18.0) / ln(19.0)).toFloat().coerceIn(0f, 1f)
      magnitudes[i] = scaled
      val diff = scaled - prevMagnitudes[i]
      if (diff > 0f) spectralFlux += diff
      prevMagnitudes[i] = scaled
    }

    // Map FFT bins logarithmically into 64 bands across 28Hz .. 16.5kHz with fractional interpolation + pink-noise tilt
    val nyquist = (sampleRateHz.coerceAtLeast(16000)) / 2f
    val minFreq = 28f
    val maxFreq = min(16500f, nyquist)
    val spectrum = FloatArray(64)
    for (band in 0 until 64) {
      val fStart = minFreq * (maxFreq / minFreq).pow(band / 64f)
      val fEnd = minFreq * (maxFreq / minFreq).pow((band + 1) / 64f)
      val fCenter = (fStart + fEnd) * 0.5f
      val exactBin = ((fCenter / nyquist) * half).coerceIn(1f, (half - 2).toFloat())
      val binStart = ((fStart / nyquist) * half).toInt().coerceIn(1, half - 1)
      val binEnd = ((fEnd / nyquist) * half).toInt().coerceIn(binStart, half - 1)

      val rawMag =
        if (binEnd <= binStart) {
          val lo = exactBin.toInt().coerceIn(1, half - 2)
          val frac = exactBin - lo
          magnitudes[lo] * (1f - frac) + magnitudes[lo + 1] * frac
        } else {
          var peak = 0f
          var sum = 0f
          for (b in binStart..binEnd) {
            val v = magnitudes[b]
            if (v > peak) peak = v
            sum += v
          }
          val avg = sum / (binEnd - binStart + 1)
          peak * 0.68f + avg * 0.32f
        }

      // Perceptual pink-noise (+3dB/oct) tilt compensation so mids/treble sparkle alongside kick bass
      val tiltGain = 0.78f + (band / 63f) * 1.12f
      val rawBand = (rawMag * tiltGain).coerceIn(0f, 1f)

      // Snappy Vizz.fm transient attack, silky logarithmic decay
      val smoothed =
        if (rawBand > smoothSpectrum[band]) {
          smoothSpectrum[band] * 0.18f + rawBand * 0.82f
        } else {
          smoothSpectrum[band] * 0.76f + rawBand * 0.24f
        }
      smoothSpectrum[band] = smoothed
      spectrum[band] = smoothed
    }

    // Compute 5 perceptual bands: Bass (0..7), LowMid (8..17), Mid (18..33), HighMid (34..49), Treble (50..63)
    val bass = averageBand(spectrum, 0, 7)
    val lowMid = averageBand(spectrum, 8, 17)
    val mid = averageBand(spectrum, 18, 33)
    val highMid = averageBand(spectrum, 34, 49)
    val treble = averageBand(spectrum, 50, 63)

    // Adaptive Beat Detection using bass + spectral flux over rolling window
    val instantEnergy = (bass * 0.65f + lowMid * 0.25f + (spectralFlux / 14f) * 0.1f)
    var avgHistory = 0f
    for (v in energyHistory) avgHistory += v
    avgHistory /= energyHistory.size

    val now = System.currentTimeMillis()
    val isBeat =
      instantEnergy > avgHistory * 1.38f &&
        instantEnergy > 0.18f &&
        (now - lastBeatTimeMs) > 170L

    if (isBeat) {
      lastBeatTimeMs = now
      beatDecay = 1f
    } else {
      beatDecay = (beatDecay * 0.84f).coerceAtLeast(0f)
    }

    energyHistory[historyIdx] = instantEnergy
    historyIdx = (historyIdx + 1) % energyHistory.size

    return FftSnapshot(
      spectrum = spectrum,
      waveform = wave,
      bass = bass,
      lowMid = lowMid,
      mid = mid,
      highMid = highMid,
      treble = treble,
      energy = (rms * 1.6f).coerceIn(0f, 1f),
      isBeat = isBeat,
      beatIntensity = beatDecay,
      isPlayingAudio = true,
      frameId = ++frameCounter,
    )
  }

  private fun decayToSilence(): FftSnapshot {
    var anyActive = false
    for (i in smoothSpectrum.indices) {
      smoothSpectrum[i] *= 0.75f
      if (smoothSpectrum[i] < 0.005f) smoothSpectrum[i] = 0f else anyActive = true
    }
    beatDecay *= 0.75f
    if (beatDecay < 0.01f) beatDecay = 0f
    return FftSnapshot(
      spectrum = smoothSpectrum.copyOf(),
      waveform = FloatArray(128),
      bass = averageBand(smoothSpectrum, 0, 7),
      lowMid = averageBand(smoothSpectrum, 8, 17),
      mid = averageBand(smoothSpectrum, 18, 33),
      highMid = averageBand(smoothSpectrum, 34, 49),
      treble = averageBand(smoothSpectrum, 50, 63),
      energy = if (anyActive) smoothSpectrum.average().toFloat() else 0f,
      isBeat = false,
      beatIntensity = beatDecay,
      isPlayingAudio = false,
      frameId = if (anyActive || beatDecay > 0f) ++frameCounter else 0L,
    )
  }

  private fun averageBand(arr: FloatArray, start: Int, end: Int): Float {
    var sum = 0f
    for (i in start..end) sum += arr[i]
    return (sum / (end - start + 1)).coerceIn(0f, 1f)
  }

  private fun fftInPlace(re: DoubleArray, im: DoubleArray) {
    val n = re.size
    var j = 0
    for (i in 1 until n) {
      var bit = n shr 1
      while (j and bit != 0) {
        j = j xor bit
        bit = bit shr 1
      }
      j = j xor bit
      if (i < j) {
        val tr = re[i]; re[i] = re[j]; re[j] = tr
        val ti = im[i]; im[i] = im[j]; im[j] = ti
      }
    }
    var len = 2
    while (len <= n) {
      val ang = -2.0 * PI / len
      val wlenRe = cos(ang)
      val wlenIm = sin(ang)
      var i = 0
      while (i < n) {
        var wRe = 1.0
        var wIm = 0.0
        for (k in 0 until len / 2) {
          val uRe = re[i + k]
          val uIm = im[i + k]
          val vRe = re[i + k + len / 2] * wRe - im[i + k + len / 2] * wIm
          val vIm = re[i + k + len / 2] * wIm + im[i + k + len / 2] * wRe
          re[i + k] = uRe + vRe
          im[i + k] = uIm + vIm
          re[i + k + len / 2] = uRe - vRe
          im[i + k + len / 2] = uIm - vIm
          val nextWRe = wRe * wlenRe - wIm * wlenIm
          wIm = wRe * wlenIm + wIm * wlenRe
          wRe = nextWRe
        }
        i += len
      }
      len = len shl 1
    }
  }
}
