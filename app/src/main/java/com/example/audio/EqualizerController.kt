package com.example.audio

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.PresetReverb
import android.media.audiofx.Virtualizer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

data class EqBandInfo(
  val index: Int,
  val centerFreqHz: Int,
  val levelMb: Int,
  val minMb: Int,
  val maxMb: Int,
) {
  val label: String
    get() =
      if (centerFreqHz >= 1000) {
        "${(centerFreqHz / 1000f).let { if (it % 1f == 0f) it.toInt().toString() else String.format("%.1f", it) }}k"
      } else "${centerFreqHz}Hz"
}

data class EqualizerState(
  val isAttached: Boolean = false,
  val isSoftwareDspAlwaysOn: Boolean = true,
  val isEnabled: Boolean = true,
  val bands: List<EqBandInfo> = default10BandIsoEq(),
  val minLevelMb: Int = -1500,
  val maxLevelMb: Int = 1500,
  val bassStrength: Int = 350, // 0..1000
  val trebleBoost: Float = 0f, // -1f..+1f
  val balance: Float = 0f, // -1f..+1f
  val preampDb: Float = 0f, // -12f..+12f
  val selectedPreset: String = "Normal",
  val spatialMode: SpatialSoundMode = SpatialSoundMode.DOLBY_MUSIC,
  val virtualizerStrength: Int = 650,
  val aiEnhanceEnabled: Boolean = true,
  val aiEnhanceStrength: Float = 0.72f,
  val audioReactiveEqEnabled: Boolean = true,
  val routingState: AiRoutingState = AiRoutingState(),
)

val ISO_10_BAND_FREQS_HZ = listOf(31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)

private fun default10BandIsoEq(): List<EqBandInfo> =
  ISO_10_BAND_FREQS_HZ.mapIndexed { idx, freq ->
    EqBandInfo(index = idx, centerFreqHz = freq, levelMb = 0, minMb = -1500, maxMb = 1500)
  }

/**
 * Persistent Hybrid 10-Band Audio EQ & AI Output Engine:
 * - Always exposes 10 ISO octave bands (31Hz, 62Hz, 125Hz, 250Hz, 500Hz, 1k, 2k, 4k, 8k, 16k)
 *   processed continuously in-PCM inside PcmAnalyzerAudioProcessor (never stops after 2-3s).
 * - Hardware Android Equalizer/BassBoost/Virtualizer map smoothly to the closest bands & stay alive
 *   with a 1500ms watchdog + HAL control listeners.
 */
class EqualizerController(private val pcmProcessor: PcmAnalyzerAudioProcessor) {
  private var equalizer: Equalizer? = null
  private var bassBoost: BassBoost? = null
  private var virtualizer: Virtualizer? = null
  private var presetReverb: PresetReverb? = null
  private var currentSessionId: Int = 0

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
  private var watchdogJob: Job? = null

  private val _state = MutableStateFlow(EqualizerState())
  val state: StateFlow<EqualizerState> = _state.asStateFlow()

  val builtInPresets = listOf(
    "Normal",
    "AI Studio",
    "Bass Boost",
    "Rock",
    "Pop",
    "Jazz",
    "Classical",
    "Vocal",
    "Electronic",
    "Custom",
  )

  init {
    AiAudioRoutingMonitor.setOnRoutingChangedListener { routing ->
      _state.value = _state.value.copy(routingState = routing)
      pcmProcessor.effectiveRouting = routing.effectiveRouting
      applyCurrentSettingsToEffects()
    }
    applyCurrentSettingsToEffects()
  }

  @Synchronized
  fun attachToSession(audioSessionId: Int) {
    if (audioSessionId == 0) return
    if (audioSessionId == currentSessionId && equalizer != null) {
      ensureHardwareAliveAndApplied()
      return
    }
    releaseHardwareEffectsOnly()
    currentSessionId = audioSessionId

    runCatching {
      val eq =
        Equalizer(0, audioSessionId).apply {
          enabled = _state.value.isEnabled
          setControlStatusListener { _, controlGranted ->
            if (controlGranted && _state.value.isEnabled) {
              applyCurrentSettingsToEffects()
            }
          }
          setEnableStatusListener { _, enabled ->
            if (!enabled && _state.value.isEnabled) {
              runCatching { this.enabled = true }
            }
          }
        }
      val bb =
        runCatching {
          BassBoost(0, audioSessionId).apply {
            enabled = _state.value.isEnabled
            setControlStatusListener { _, granted ->
              if (granted && _state.value.isEnabled) applyCurrentSettingsToEffects()
            }
          }
        }.getOrNull()
      val virt =
        runCatching {
          Virtualizer(0, audioSessionId).apply {
            enabled = _state.value.isEnabled &&
              _state.value.routingState.effectiveRouting == EffectiveAudioRouting.SURROUND_360
          }
        }.getOrNull()
      val rev = runCatching { PresetReverb(0, audioSessionId) }.getOrNull()

      equalizer = eq
      bassBoost = bb
      virtualizer = virt
      presetReverb = rev

      // Preserve all 10 ISO software bands in UI/DSP so bands never collapse down to 5!
      _state.value = _state.value.copy(isAttached = true)
      applyCurrentSettingsToEffects()
      startWatchdogLoop()
    }.onFailure {
      _state.value = _state.value.copy(isAttached = false, isSoftwareDspAlwaysOn = true)
      applyCurrentSettingsToEffects()
    }
  }

  private fun startWatchdogLoop() {
    watchdogJob?.cancel()
    watchdogJob =
      scope.launch {
        while (isActive && currentSessionId != 0) {
          delay(1500L)
          ensureHardwareAliveAndApplied()
        }
      }
  }

  private fun ensureHardwareAliveAndApplied() {
    val s = _state.value
    if (!s.isEnabled) return
    val eq = equalizer ?: return
    val dropped = runCatching { !eq.enabled || !eq.hasControl() }.getOrDefault(true)
    if (dropped) {
      applyCurrentSettingsToEffects()
    }
  }

  private fun applyCurrentSettingsToEffects() {
    val s = _state.value
    val is360Active = s.routingState.effectiveRouting == EffectiveAudioRouting.SURROUND_360

    // 1. Always push all 10 ISO bands into continuous in-PCM Biquad DSP (never stops after 2-3s)
    val bandGainsDb = FloatArray(10) { idx ->
      val rawMb = s.bands.getOrNull(idx)?.levelMb ?: 0
      rawMb / 100f
    }
    pcmProcessor.eqEnabled = s.isEnabled
    pcmProcessor.setBandGainsDb(bandGainsDb)
    pcmProcessor.balance = s.balance
    pcmProcessor.preampDb = if (s.isEnabled) s.preampDb else 0f
    pcmProcessor.bassBoostStrength = if (s.isEnabled) s.bassStrength / 1000f else 0f
    pcmProcessor.trebleBoost = if (s.isEnabled) s.trebleBoost else 0f
    pcmProcessor.spatialMode = if (s.isEnabled) s.spatialMode else SpatialSoundMode.OFF
    pcmProcessor.aiEnhanceEnabled = s.isEnabled && s.aiEnhanceEnabled
    pcmProcessor.aiEnhanceStrength = s.aiEnhanceStrength
    pcmProcessor.audioReactiveEqEnabled = s.isEnabled && s.audioReactiveEqEnabled
    pcmProcessor.effectiveRouting = s.routingState.effectiveRouting

    // 2. Also map the 10 bands smoothly onto hardware Equalizer bands (subtle supplement)
    equalizer?.let { eq ->
      runCatching {
        eq.enabled = s.isEnabled
        val hwRange = eq.bandLevelRange
        val hwMin = hwRange[0].toInt()
        val hwMax = hwRange[1].toInt()
        val hwCount = eq.numberOfBands.toInt().coerceAtLeast(0)
        for (i in 0 until hwCount) {
          val hwFreqHz = (eq.getCenterFreq(i.toShort()) / 1000).coerceAtLeast(20)
          val nearest = s.bands.minByOrNull { abs(it.centerFreqHz - hwFreqHz) }
          // Apply gentle 35% hardware mirror so combined with 10-band in-PCM biquad it doesn't over-boost
          val targetMb = ((nearest?.levelMb ?: 0) * 0.35f).roundToInt().coerceIn(hwMin, hwMax)
          eq.setBandLevel(i.toShort(), targetMb.toShort())
        }
      }
    }
    bassBoost?.let { bb ->
      runCatching {
        val aiExtra = if (s.aiEnhanceEnabled) (s.aiEnhanceStrength * 180).roundToInt() else 0
        val effectiveBass = (s.bassStrength + aiExtra).coerceIn(0, 1000)
        bb.enabled = s.isEnabled && effectiveBass > 0
        if (bb.strengthSupported) bb.setStrength(effectiveBass.toShort())
      }
    }
    virtualizer?.let { virt ->
      runCatching {
        val active = s.isEnabled && is360Active && s.spatialMode != SpatialSoundMode.OFF
        virt.enabled = active
        val strength =
          if (active) {
            maxOf(((s.spatialMode.stereoWidth - 1f).coerceIn(0f, 1f) * 1000).roundToInt(), 700).coerceIn(0, 1000)
          } else 0
        if (virt.strengthSupported) virt.setStrength(strength.toShort())
      }
    }
    presetReverb?.let { rev ->
      runCatching {
        val preset = if (s.isEnabled && is360Active) s.spatialMode.reverbPreset else 0
        rev.enabled = preset > 0
        rev.preset = preset
      }
    }
  }

  fun setEnabled(enabled: Boolean) {
    _state.value = _state.value.copy(isEnabled = enabled)
    applyCurrentSettingsToEffects()
  }

  fun setAiEnhance(enabled: Boolean, strength: Float = _state.value.aiEnhanceStrength) {
    _state.value =
      _state.value.copy(
        aiEnhanceEnabled = enabled,
        aiEnhanceStrength = strength.coerceIn(0f, 1f),
      )
    applyCurrentSettingsToEffects()
  }

  fun setAudioReactiveEq(enabled: Boolean) {
    _state.value = _state.value.copy(audioReactiveEqEnabled = enabled)
    applyCurrentSettingsToEffects()
  }

  fun setBandLevel(bandIndex: Int, levelMb: Int) {
    val current = _state.value
    val updated =
      current.bands.map { b ->
        if (b.index == bandIndex) b.copy(levelMb = levelMb.coerceIn(current.minLevelMb, current.maxLevelMb)) else b
      }
    _state.value = current.copy(bands = updated, selectedPreset = "Custom")
    applyCurrentSettingsToEffects()
  }

  fun resetFlat() {
    applyPreset("Normal")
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

    val levels =
      when (presetName) {
        "Normal" -> norm(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)
        "AI Studio" -> norm(0.45f, 0.55f, 0.35f, 0.15f, 0.05f, 0.15f, 0.35f, 0.50f, 0.58f, 0.50f)
        "Bass Boost" -> norm(0.90f, 0.85f, 0.65f, 0.35f, 0.10f, 0f, 0f, 0.05f, 0.10f, 0.12f)
        "Rock" -> norm(0.65f, 0.50f, 0.30f, -0.10f, -0.25f, -0.15f, 0.25f, 0.55f, 0.70f, 0.65f)
        "Pop" -> norm(-0.15f, -0.10f, 0.15f, 0.35f, 0.55f, 0.50f, 0.30f, 0.10f, -0.10f, -0.15f)
        "Jazz" -> norm(0.45f, 0.35f, 0.15f, 0.20f, -0.15f, -0.10f, 0.15f, 0.35f, 0.50f, 0.55f)
        "Classical" -> norm(0.50f, 0.40f, 0.25f, 0.10f, -0.10f, -0.05f, 0.15f, 0.35f, 0.50f, 0.60f)
        "Vocal" -> norm(-0.40f, -0.30f, -0.10f, 0.20f, 0.55f, 0.75f, 0.65f, 0.40f, 0.15f, 0.05f)
        "Electronic" -> norm(0.85f, 0.75f, 0.45f, 0.05f, -0.20f, 0.05f, 0.35f, 0.55f, 0.75f, 0.80f)
        "Custom" -> {
          val parsed = customCsv.split(",").mapNotNull { it.trim().toIntOrNull() }
          when {
            parsed.size == bands.size -> parsed
            parsed.size >= 2 -> {
              // Interpolate legacy 5-band custom CSV cleanly onto 10 bands
              bands.indices.map { i ->
                val pos = i.toFloat() / (bands.size - 1) * (parsed.size - 1)
                val lo = pos.toInt().coerceIn(0, parsed.lastIndex)
                val hi = (lo + 1).coerceIn(0, parsed.lastIndex)
                val f = pos - lo
                (parsed[lo] * (1f - f) + parsed[hi] * f).roundToInt().coerceIn(current.minLevelMb, current.maxLevelMb)
              }
            }
            else -> bands.map { it.levelMb }
          }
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
    _state.value =
      _state.value.copy(
        spatialMode = mode,
        virtualizerStrength = ((mode.stereoWidth - 1f).coerceIn(0f, 1f) * 1000).roundToInt(),
      )
    applyCurrentSettingsToEffects()
  }

  private fun releaseHardwareEffectsOnly() {
    watchdogJob?.cancel()
    watchdogJob = null
    runCatching { equalizer?.release() }
    runCatching { bassBoost?.release() }
    runCatching { virtualizer?.release() }
    runCatching { presetReverb?.release() }
    equalizer = null
    bassBoost = null
    virtualizer = null
    presetReverb = null
  }

  @Synchronized
  fun releaseEffects() {
    releaseHardwareEffectsOnly()
    currentSessionId = 0
  }
}
