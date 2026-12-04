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
  val attachedSessionId: Int = 0,
  val hardwareHasControl: Boolean = false,
  val hardwareEngineActive: Boolean = true,
  val hardwareBands: List<EqBandInfo> = emptyList(),
  val hardwarePresetNames: List<String> = emptyList(),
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
 * Media3 AudioSession Hardware Equalizer & 10-Band Hybrid Engine:
 * - Binds directly to ExoPlayer's `audioSessionId` using Android's `Equalizer`, `BassBoost`,
 *   `Virtualizer`, and `PresetReverb` APIs, exposing native hardware bands & device presets.
 * - Includes built-in `'Bass Boost'`, `'Vocal Enhancer'`, `'Normal'`, `'AI Studio'`, `'Rock'`,
 *   `'Pop'`, `'Jazz'`, `'Classical'`, `'Electronic'`, and `'Custom'` presets.
 * - Keeps continuous in-PCM Biquad EQ synced as a zero-drop fallback/extension across all 10 ISO bands.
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
    "Bass Boost",
    "Vocal Enhancer",
    "AI Studio",
    "Rock",
    "Pop",
    "Jazz",
    "Classical",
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
          enabled = _state.value.isEnabled && _state.value.hardwareEngineActive
          setControlStatusListener { _, controlGranted ->
            _state.value = _state.value.copy(hardwareHasControl = controlGranted)
            if (controlGranted && _state.value.isEnabled) {
              applyCurrentSettingsToEffects()
            }
          }
          setEnableStatusListener { _, enabled ->
            if (!enabled && _state.value.isEnabled && _state.value.hardwareEngineActive) {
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

      val hwPresetCount = runCatching { eq.numberOfPresets.toInt().coerceAtLeast(0) }.getOrDefault(0)
      val hwPresets =
        (0 until hwPresetCount).mapNotNull { idx ->
          runCatching { eq.getPresetName(idx.toShort()).toString() }.getOrNull()
        }

      _state.value =
        _state.value.copy(
          isAttached = true,
          attachedSessionId = audioSessionId,
          hardwareHasControl = runCatching { eq.hasControl() }.getOrDefault(true),
          hardwarePresetNames = hwPresets,
        )
      applyCurrentSettingsToEffects()
      startWatchdogLoop()
    }.onFailure {
      _state.value =
        _state.value.copy(
          isAttached = false,
          attachedSessionId = audioSessionId,
          hardwareHasControl = false,
          hardwareBands = emptyList(),
          hardwarePresetNames = emptyList(),
          isSoftwareDspAlwaysOn = true,
        )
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
    if (!s.isEnabled || !s.hardwareEngineActive) return
    val eq = equalizer ?: return
    val hasCtrl = runCatching { eq.hasControl() }.getOrDefault(false)
    val dropped = runCatching { !eq.enabled || !hasCtrl }.getOrDefault(true)
    if (dropped) {
      applyCurrentSettingsToEffects()
    }
  }

  private fun readHardwareBandsSnapshot(eq: Equalizer): List<EqBandInfo> {
    return runCatching {
      val hwRange = eq.bandLevelRange
      val hwMin = hwRange[0].toInt()
      val hwMax = hwRange[1].toInt()
      val hwCount = eq.numberOfBands.toInt().coerceAtLeast(0)
      (0 until hwCount).map { i ->
        val freqHz = (eq.getCenterFreq(i.toShort()) / 1000).coerceAtLeast(20)
        val level = eq.getBandLevel(i.toShort()).toInt()
        EqBandInfo(index = i, centerFreqHz = freqHz, levelMb = level, minMb = hwMin, maxMb = hwMax)
      }
    }.getOrDefault(emptyList())
  }

  private fun applyCurrentSettingsToEffects() {
    val s = _state.value
    val is360Active = s.routingState.effectiveRouting == EffectiveAudioRouting.SURROUND_360
    val hwActive = s.isAttached && s.hardwareEngineActive && equalizer != null

    // Calibrate software biquad ratio when hardware Equalizer HAL is actively driving output
    val swWeight = if (hwActive && s.hardwareHasControl) 0.45f else 1.0f
    val bandGainsDb = FloatArray(10) { idx ->
      val rawMb = s.bands.getOrNull(idx)?.levelMb ?: 0
      (rawMb / 100f) * swWeight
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

    // Push bands to attached Media3 AudioSession Hardware Equalizer
    equalizer?.let { eq ->
      runCatching {
        eq.enabled = s.isEnabled && s.hardwareEngineActive
        val hwRange = eq.bandLevelRange
        val hwMin = hwRange[0].toInt()
        val hwMax = hwRange[1].toInt()
        val hwCount = eq.numberOfBands.toInt().coerceAtLeast(0)
        for (i in 0 until hwCount) {
          val hwFreqHz = (eq.getCenterFreq(i.toShort()) / 1000).coerceAtLeast(20)
          val nearest = s.bands.minByOrNull { abs(it.centerFreqHz - hwFreqHz) }
          val targetMb = ((nearest?.levelMb ?: 0) * 0.75f).roundToInt().coerceIn(hwMin, hwMax)
          eq.setBandLevel(i.toShort(), targetMb.toShort())
        }
        val snapshot = readHardwareBandsSnapshot(eq)
        _state.value =
          _state.value.copy(
            hardwareBands = snapshot,
            hardwareHasControl = runCatching { eq.hasControl() }.getOrDefault(false),
          )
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

  fun setHardwareEngineActive(active: Boolean) {
    _state.value = _state.value.copy(hardwareEngineActive = active)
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

  /**
   * Adjusts an individual hardware `android.media.audiofx.Equalizer` frequency band directly
   * and maps its gain smoothly onto nearby ISO bands.
   */
  fun setHardwareBandLevel(hwBandIndex: Int, levelMb: Int) {
    val current = _state.value
    val targetBand = current.hardwareBands.getOrNull(hwBandIndex) ?: return
    val clamped = levelMb.coerceIn(targetBand.minMb, targetBand.maxMb)

    equalizer?.let { eq ->
      runCatching { eq.setBandLevel(hwBandIndex.toShort(), clamped.toShort()) }
    }

    // Mirror onto matching 10-band ISO neighborhood
    val targetFreq = targetBand.centerFreqHz.coerceAtLeast(20)
    val updatedIso =
      current.bands.map { iso ->
        val distRatio = abs(iso.centerFreqHz - targetFreq).toFloat() / maxOf(iso.centerFreqHz, targetFreq)
        if (distRatio < 0.45f) {
          iso.copy(levelMb = clamped.coerceIn(current.minLevelMb, current.maxLevelMb))
        } else iso
      }
    val updatedHw =
      current.hardwareBands.map { hb ->
        if (hb.index == hwBandIndex) hb.copy(levelMb = clamped) else hb
      }
    _state.value = current.copy(bands = updatedIso, hardwareBands = updatedHw, selectedPreset = "Custom")
    applyCurrentSettingsToEffects()
  }

  /**
   * Applies an Android hardware system Equalizer preset by index when available on the device.
   */
  fun applyHardwareSystemPreset(hwPresetIndex: Int) {
    val eq = equalizer ?: return
    runCatching {
      eq.usePreset(hwPresetIndex.toShort())
      val snapshot = readHardwareBandsSnapshot(eq)
      val presetName = eq.getPresetName(hwPresetIndex.toShort()).toString()
      val mappedIso =
        _state.value.bands.map { iso ->
          val nearest = snapshot.minByOrNull { abs(it.centerFreqHz - iso.centerFreqHz) }
          iso.copy(levelMb = (nearest?.levelMb ?: 0).coerceIn(_state.value.minLevelMb, _state.value.maxLevelMb))
        }
      _state.value =
        _state.value.copy(
          hardwareBands = snapshot,
          bands = mappedIso,
          selectedPreset = normalizePresetName(presetName),
        )
      applyCurrentSettingsToEffects()
    }
  }

  fun resetFlat() {
    applyPreset("Normal")
  }

  fun normalizePresetName(rawPresetName: String): String {
    return when {
      rawPresetName.equals("Vocal", ignoreCase = true) -> "Vocal Enhancer"
      rawPresetName.equals("Vocal Enhancer", ignoreCase = true) -> "Vocal Enhancer"
      rawPresetName.equals("Bass Boost", ignoreCase = true) -> "Bass Boost"
      else -> rawPresetName
    }
  }

  fun applyPreset(presetName: String, customCsv: String = "") {
    val normalizedName = normalizePresetName(presetName)
    val current = _state.value
    val bands = current.bands
    if (bands.isEmpty()) {
      _state.value = current.copy(selectedPreset = normalizedName)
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
      when (normalizedName) {
        "Normal" -> norm(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)
        "AI Studio" -> norm(0.45f, 0.55f, 0.35f, 0.15f, 0.05f, 0.15f, 0.35f, 0.50f, 0.58f, 0.50f)
        "Bass Boost" -> norm(0.95f, 0.88f, 0.68f, 0.35f, 0.10f, 0f, 0f, 0.05f, 0.10f, 0.12f)
        "Vocal Enhancer" -> norm(-0.45f, -0.35f, -0.15f, 0.25f, 0.65f, 0.85f, 0.80f, 0.50f, 0.20f, 0.05f)
        "Rock" -> norm(0.65f, 0.50f, 0.30f, -0.10f, -0.25f, -0.15f, 0.25f, 0.55f, 0.70f, 0.65f)
        "Pop" -> norm(-0.15f, -0.10f, 0.15f, 0.35f, 0.55f, 0.50f, 0.30f, 0.10f, -0.10f, -0.15f)
        "Jazz" -> norm(0.45f, 0.35f, 0.15f, 0.20f, -0.15f, -0.10f, 0.15f, 0.35f, 0.50f, 0.55f)
        "Classical" -> norm(0.50f, 0.40f, 0.25f, 0.10f, -0.10f, -0.05f, 0.15f, 0.35f, 0.50f, 0.60f)
        "Electronic" -> norm(0.85f, 0.75f, 0.45f, 0.05f, -0.20f, 0.05f, 0.35f, 0.55f, 0.75f, 0.80f)
        "Custom" -> {
          val parsed = customCsv.split(",").mapNotNull { it.trim().toIntOrNull() }
          when {
            parsed.size == bands.size -> parsed
            parsed.size >= 2 -> {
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

    val tunedBassStrength =
      when (normalizedName) {
        "Bass Boost" -> maxOf(current.bassStrength, 760)
        "Vocal Enhancer" -> minOf(current.bassStrength, 220)
        "Normal" -> 0
        else -> current.bassStrength
      }
    val tunedTreble =
      when (normalizedName) {
        "Vocal Enhancer" -> maxOf(current.trebleBoost, 0.18f)
        "Normal" -> 0f
        else -> current.trebleBoost
      }

    val updated = bands.mapIndexed { idx, b -> b.copy(levelMb = levels.getOrElse(idx) { 0 }) }
    _state.value =
      current.copy(
        bands = updated,
        selectedPreset = normalizedName,
        bassStrength = tunedBassStrength,
        trebleBoost = tunedTreble,
      )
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
    _state.value =
      _state.value.copy(
        isAttached = false,
        attachedSessionId = 0,
        hardwareHasControl = false,
        hardwareBands = emptyList(),
        hardwarePresetNames = emptyList(),
      )
  }
}
