package com.example.audio

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.PresetReverb
import android.media.audiofx.Virtualizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.roundToInt

data class EqBandInfo(
  val index: Int,
  val centerFreqHz: Int,
  val levelMb: Int,
  val minMb: Int,
  val maxMb: Int,
) {
  val label: String
    get() = if (centerFreqHz >= 1000) "${(centerFreqHz / 1000f).let { if (it % 1f == 0f) it.toInt().toString() else String.format("%.1f", it) }}k" else "${centerFreqHz}Hz"
}

data class EqualizerState(
  val isAttached: Boolean = false,
  val isEnabled: Boolean = true,
  val bands: List<EqBandInfo> = emptyList(),
  val minLevelMb: Int = -1500,
  val maxLevelMb: Int = 1500,
  val bassStrength: Int = 350, // 0..1000
  val trebleBoost: Float = 0f, // -1f..+1f
  val balance: Float = 0f, // -1f..+1f
  val preampDb: Float = 0f, // -12f..+12f
  val selectedPreset: String = "Normal",
  val spatialMode: SpatialSoundMode = SpatialSoundMode.OFF,
  val virtualizerStrength: Int = 0,
)

class EqualizerController(private val pcmProcessor: PcmAnalyzerAudioProcessor) {
  private var equalizer: Equalizer? = null
  private var bassBoost: BassBoost? = null
  private var virtualizer: Virtualizer? = null
  private var presetReverb: PresetReverb? = null
  private var currentSessionId: Int = 0

  private val _state = MutableStateFlow(EqualizerState())
  val state: StateFlow<EqualizerState> = _state.asStateFlow()

  val builtInPresets = listOf(
    "Normal",
    "Bass Boost",
    "Rock",
    "Pop",
    "Jazz",
    "Classical",
    "Vocal",
    "Electronic",
    "Custom",
  )

  @Synchronized
  fun attachToSession(audioSessionId: Int) {
    if (audioSessionId == 0 || audioSessionId == currentSessionId) return
    releaseEffects()
    currentSessionId = audioSessionId

    runCatching {
      val eq = Equalizer(0, audioSessionId).apply { enabled = _state.value.isEnabled }
      val bb = runCatching { BassBoost(0, audioSessionId).apply { enabled = _state.value.isEnabled } }.getOrNull()
      val virt = runCatching { Virtualizer(0, audioSessionId).apply { enabled = _state.value.spatialMode != SpatialSoundMode.OFF } }.getOrNull()
      val rev = runCatching { PresetReverb(0, audioSessionId) }.getOrNull()

      equalizer = eq
      bassBoost = bb
      virtualizer = virt
      presetReverb = rev

      val range = eq.bandLevelRange
      val minMb = range[0].toInt()
      val maxMb = range[1].toInt()
      val numBands = eq.numberOfBands.toInt().coerceAtLeast(0)
      val bands = (0 until numBands).map { i ->
        val freqHz = (eq.getCenterFreq(i.toShort()) / 1000).coerceAtLeast(20)
        EqBandInfo(
          index = i,
          centerFreqHz = freqHz,
          levelMb = eq.getBandLevel(i.toShort()).toInt(),
          minMb = minMb,
          maxMb = maxMb,
        )
      }
      _state.value = _state.value.copy(
        isAttached = true,
        bands = bands,
        minLevelMb = minMb,
        maxLevelMb = maxMb,
      )
      applyCurrentSettingsToEffects()
    }.onFailure {
      _state.value = _state.value.copy(isAttached = false)
    }
  }

  private fun applyCurrentSettingsToEffects() {
    val s = _state.value
    equalizer?.let { eq ->
      eq.enabled = s.isEnabled
      s.bands.forEach { b ->
        runCatching { eq.setBandLevel(b.index.toShort(), b.levelMb.coerceIn(s.minLevelMb, s.maxLevelMb).toShort()) }
      }
    }
    bassBoost?.let { bb ->
      runCatching {
        bb.enabled = s.isEnabled && s.bassStrength > 0
        if (bb.strengthSupported) bb.setStrength(s.bassStrength.coerceIn(0, 1000).toShort())
      }
    }
    virtualizer?.let { virt ->
      runCatching {
        val active = s.isEnabled && s.spatialMode != SpatialSoundMode.OFF
        virt.enabled = active
        val strength = ((s.spatialMode.stereoWidth - 1f).coerceIn(0f, 1f) * 1000).roundToInt().coerceIn(0, 1000)
        if (virt.strengthSupported) virt.setStrength(strength.toShort())
      }
    }
    presetReverb?.let { rev ->
      runCatching {
        val preset = if (s.isEnabled) s.spatialMode.reverbPreset else 0
        rev.enabled = preset > 0
        rev.preset = preset
      }
    }
    pcmProcessor.balance = s.balance
    pcmProcessor.preampDb = if (s.isEnabled) s.preampDb else 0f
    pcmProcessor.trebleBoost = if (s.isEnabled) s.trebleBoost else 0f
    pcmProcessor.spatialMode = if (s.isEnabled) s.spatialMode else SpatialSoundMode.OFF
  }

  fun setEnabled(enabled: Boolean) {
    _state.value = _state.value.copy(isEnabled = enabled)
    applyCurrentSettingsToEffects()
  }

  fun setBandLevel(bandIndex: Int, levelMb: Int) {
    val current = _state.value
    val updated = current.bands.map { b ->
      if (b.index == bandIndex) b.copy(levelMb = levelMb.coerceIn(current.minLevelMb, current.maxLevelMb)) else b
    }
    _state.value = current.copy(bands = updated, selectedPreset = "Custom")
    applyCurrentSettingsToEffects()
  }

  fun applyPreset(presetName: String, customCsv: String = "") {
    val current = _state.value
    val bands = current.bands
    if (bands.isEmpty()) {
      _state.value = current.copy(selectedPreset = presetName)
      return
    }
    val minMb = current.minLevelMb.toFloat()
    val maxMb = current.maxLevelMb.toFloat()
    val span = maxMb - minMb
    val mid = (maxMb + minMb) / 2f

    fun norm(vararg factors: Float): List<Int> {
      return bands.indices.map { i ->
        val pos = if (bands.size <= 1) 0f else i.toFloat() / (bands.size - 1)
        val fIdx = (pos * (factors.size - 1)).coerceIn(0f, (factors.size - 1).toFloat())
        val lo = fIdx.toInt()
        val hi = (lo + 1).coerceAtMost(factors.size - 1)
        val frac = fIdx - lo
        val valNorm = factors[lo] * (1f - frac) + factors[hi] * frac
        (mid + valNorm * (span * 0.45f)).roundToInt().coerceIn(current.minLevelMb, current.maxLevelMb)
      }
    }

    val levels = when (presetName) {
      "Normal" -> norm(0f, 0f, 0f, 0f, 0f)
      "Bass Boost" -> norm(0.85f, 0.55f, 0.1f, 0f, 0.1f)
      "Rock" -> norm(0.65f, 0.2f, -0.25f, 0.35f, 0.7f)
      "Pop" -> norm(-0.2f, 0.35f, 0.6f, 0.35f, -0.15f)
      "Jazz" -> norm(0.45f, 0.2f, -0.2f, 0.3f, 0.55f)
      "Classical" -> norm(0.5f, 0.1f, -0.1f, 0.25f, 0.6f)
      "Vocal" -> norm(-0.35f, 0.1f, 0.75f, 0.55f, 0.1f)
      "Electronic" -> norm(0.8f, 0.45f, -0.2f, 0.45f, 0.8f)
      "Custom" -> {
        val parsed = customCsv.split(",").mapNotNull { it.trim().toIntOrNull() }
        if (parsed.size == bands.size) parsed else bands.map { it.levelMb }
      }
      else -> bands.map { it.levelMb }
    }

    val updated = bands.mapIndexed { idx, b -> b.copy(levelMb = levels.getOrElse(idx) { 0 }) }
    _state.value = current.copy(bands = updated, selectedPreset = presetName)
    applyCurrentSettingsToEffects()
  }

  fun serializeBandsCsv(): String = _state.value.bands.joinToString(",") { it.levelMb.toString() }

  fun setBassStrength(strength: Int) {
    _state.value = _state.value.copy(bassStrength = strength.coerceIn(0, 1000))
    applyCurrentSettingsToEffects()
  }

  fun setTrebleBoost(treble: Float) {
    _state.value = _state.value.copy(trebleBoost = treble.coerceIn(-1f, 1f))
    applyCurrentSettingsToEffects()
  }

  fun setBalance(balance: Float) {
    _state.value = _state.value.copy(balance = balance.coerceIn(-1f, 1f))
    applyCurrentSettingsToEffects()
  }

  fun setPreampDb(db: Float) {
    _state.value = _state.value.copy(preampDb = db.coerceIn(-12f, 12f))
    applyCurrentSettingsToEffects()
  }

  fun setSpatialMode(mode: SpatialSoundMode) {
    _state.value = _state.value.copy(
      spatialMode = mode,
      virtualizerStrength = ((mode.stereoWidth - 1f).coerceIn(0f, 1f) * 1000).roundToInt(),
    )
    applyCurrentSettingsToEffects()
  }

  @Synchronized
  fun releaseEffects() {
    runCatching { equalizer?.release() }
    runCatching { bassBoost?.release() }
    runCatching { virtualizer?.release() }
    runCatching { presetReverb?.release() }
    equalizer = null
    bassBoost = null
    virtualizer = null
    presetReverb = null
    currentSessionId = 0
  }
}
