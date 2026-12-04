package com.example.audio

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class RoutingOverride(val label: String) {
  AUTO("AI Auto"),
  FORCE_360("Force 360°"),
  FORCE_MONO("Force Mono"),
}

enum class EffectiveAudioRouting(val label: String) {
  SURROUND_360("360° Surround Sound"),
  MONO("Mono Audio Mix"),
}

enum class OutputHardwareKind {
  HEADSET_DUAL_STEREO,
  HEADSET_SINGLE_MONO,
  SPEAKER_DUAL_STEREO,
  SPEAKER_SINGLE_MONO,
}

data class AudioOutputSnapshot(
  val kind: OutputHardwareKind = OutputHardwareKind.SPEAKER_SINGLE_MONO,
  val deviceName: String = "Device Speaker",
  val maxChannels: Int = 1,
  val isHeadsetConnected: Boolean = false,
)

data class AiRoutingState(
  val overrideMode: RoutingOverride = RoutingOverride.AUTO,
  val effectiveRouting: EffectiveAudioRouting = EffectiveAudioRouting.SURROUND_360,
  val hardwareKind: OutputHardwareKind = OutputHardwareKind.SPEAKER_DUAL_STEREO,
  val hardwareLabel: String = "Device Speaker",
  val reasonSummary: String = "Checking speakers & headset...",
  val channelCount: Int = 2,
)

/**
 * Inspects live Android AudioDeviceInfo outputs:
 * - Headset connected: Dual/Both sides (2+ channels) -> 360° Surround Sound; Single/Mono bud or SCO -> Mono
 * - Phone Speaker (not connected with headphones): Dual speakers (2+ channels) -> 360° Surround Sound; Single speaker -> Mono
 */
object AiAudioRoutingMonitor {
  private val _state = MutableStateFlow(AiRoutingState())
  val state: StateFlow<AiRoutingState> = _state.asStateFlow()

  @Volatile private var currentOverride: RoutingOverride = RoutingOverride.AUTO
  @Volatile private var lastSnapshot: AudioOutputSnapshot = AudioOutputSnapshot()
  @Volatile private var onRoutingChanged: ((AiRoutingState) -> Unit)? = null

  private var audioManager: AudioManager? = null
  private var deviceCallback: AudioDeviceCallback? = null

  fun setOnRoutingChangedListener(listener: ((AiRoutingState) -> Unit)?) {
    onRoutingChanged = listener
    listener?.invoke(_state.value)
  }

  fun setOverride(override: RoutingOverride, context: Context? = null) {
    currentOverride = override
    val snap = if (context != null) inspectSystemAudioDevices(context) else lastSnapshot
    publishState(snap)
  }

  fun setOverrideByName(name: String, context: Context? = null) {
    val parsed = runCatching { RoutingOverride.valueOf(name) }.getOrDefault(RoutingOverride.AUTO)
    setOverride(parsed, context)
  }

  fun startMonitoring(context: Context) {
    val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
    if (deviceCallback != null && audioManager === am) {
      refresh(context)
      return
    }
    stopMonitoring()
    audioManager = am
    val cb =
      object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
          refresh(context)
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
          refresh(context)
        }
      }
    deviceCallback = cb
    am.registerAudioDeviceCallback(cb, Handler(Looper.getMainLooper()))
    refresh(context)
  }

  fun stopMonitoring() {
    val am = audioManager
    val cb = deviceCallback
    if (am != null && cb != null) {
      runCatching { am.unregisterAudioDeviceCallback(cb) }
    }
    deviceCallback = null
    audioManager = null
  }

  fun refresh(context: Context) {
    val snapshot = inspectSystemAudioDevices(context)
    publishState(snapshot)
  }

  private fun publishState(snapshot: AudioOutputSnapshot) {
    lastSnapshot = snapshot
    val resolved = resolveAiAudioRouting(snapshot, currentOverride)
    _state.value = resolved
    onRoutingChanged?.invoke(resolved)
  }

  fun inspectSystemAudioDevices(context: Context): AudioOutputSnapshot {
    val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
      ?: return AudioOutputSnapshot()
    val outputs = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)

    // Prioritize connected headsets / Bluetooth earbuds first
    val stereoHeadsets = outputs.filter {
      it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
        it.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
        it.type == AudioDeviceInfo.TYPE_BLE_SPEAKER ||
        it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
        it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
        it.type == AudioDeviceInfo.TYPE_USB_HEADSET
    }

    val monoCallHeadsets = outputs.filter {
      it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
        it.type == AudioDeviceInfo.TYPE_HEARING_AID
    }

    if (stereoHeadsets.isNotEmpty()) {
      // If a BLE headset reports channelCounts strictly max == 1 (single-ear connection), treat as single mono!
      val best = stereoHeadsets.first()
      val counts = best.channelCounts
      val maxCh = counts.maxOrNull() ?: 2
      val isSingle = counts.isNotEmpty() && maxCh < 2
      val name = best.productName?.toString()?.takeIf { it.isNotBlank() } ?: "Headphones / Earbuds"
      return AudioOutputSnapshot(
        kind = if (isSingle) OutputHardwareKind.HEADSET_SINGLE_MONO else OutputHardwareKind.HEADSET_DUAL_STEREO,
        deviceName = name,
        maxChannels = maxCh,
        isHeadsetConnected = true,
      )
    }

    if (monoCallHeadsets.isNotEmpty()) {
      val first = monoCallHeadsets.first()
      val name = first.productName?.toString()?.takeIf { it.isNotBlank() } ?: "Single Bluetooth Earpiece"
      return AudioOutputSnapshot(
        kind = OutputHardwareKind.HEADSET_SINGLE_MONO,
        deviceName = name,
        maxChannels = 1,
        isHeadsetConnected = true,
      )
    }

    // No headphones connected -> inspect built-in device speakers
    val speakers = outputs.filter {
      it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER ||
        it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE
    }
    val supportsDualSpeakers =
      speakers.any { sp ->
        val maxCh = sp.channelCounts.maxOrNull() ?: 0
        val stereoMask =
          sp.channelMasks.any { mask ->
            mask == AudioFormat.CHANNEL_OUT_STEREO || mask == AudioFormat.CHANNEL_OUT_QUAD
          }
        maxCh >= 2 || stereoMask
      } || speakers.count { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER } >= 2

    val maxSpeakerCh =
      speakers.flatMap { it.channelCounts.toList() }.maxOrNull() ?: if (supportsDualSpeakers) 2 else 1

    return AudioOutputSnapshot(
      kind = if (supportsDualSpeakers) OutputHardwareKind.SPEAKER_DUAL_STEREO else OutputHardwareKind.SPEAKER_SINGLE_MONO,
      deviceName = if (supportsDualSpeakers) "Dual Phone Speakers" else "Single Phone Speaker",
      maxChannels = maxSpeakerCh,
      isHeadsetConnected = false,
    )
  }

  /**
   * Pure decision engine (testable on JVM/Robolectric without physical headphones).
   */
  fun resolveAiAudioRouting(
    snapshot: AudioOutputSnapshot,
    override: RoutingOverride,
  ): AiRoutingState {
    val autoRouting =
      when (snapshot.kind) {
        OutputHardwareKind.HEADSET_DUAL_STEREO -> EffectiveAudioRouting.SURROUND_360
        OutputHardwareKind.HEADSET_SINGLE_MONO -> EffectiveAudioRouting.MONO
        OutputHardwareKind.SPEAKER_DUAL_STEREO -> EffectiveAudioRouting.SURROUND_360
        OutputHardwareKind.SPEAKER_SINGLE_MONO -> EffectiveAudioRouting.MONO
      }

    val finalRouting =
      when (override) {
        RoutingOverride.AUTO -> autoRouting
        RoutingOverride.FORCE_360 -> EffectiveAudioRouting.SURROUND_360
        RoutingOverride.FORCE_MONO -> EffectiveAudioRouting.MONO
      }

    val reason =
      when {
        override == RoutingOverride.FORCE_360 -> "Forced 360° Surround (${snapshot.deviceName})"
        override == RoutingOverride.FORCE_MONO -> "Forced Mono Mix (${snapshot.deviceName})"
        snapshot.kind == OutputHardwareKind.HEADSET_DUAL_STEREO ->
          "Both headset sides active (${snapshot.maxChannels}ch) → 360° Surround"
        snapshot.kind == OutputHardwareKind.HEADSET_SINGLE_MONO ->
          "Single headset connection (${snapshot.maxChannels}ch) → Mono output"
        snapshot.kind == OutputHardwareKind.SPEAKER_DUAL_STEREO ->
          "Dual phone speakers active (${snapshot.maxChannels}ch) → 360° Surround"
        else ->
          "Single phone speaker (${snapshot.maxChannels}ch) → Mono output"
      }

    return AiRoutingState(
      overrideMode = override,
      effectiveRouting = finalRouting,
      hardwareKind = snapshot.kind,
      hardwareLabel = snapshot.deviceName,
      reasonSummary = reason,
      channelCount = snapshot.maxChannels,
    )
  }
}
