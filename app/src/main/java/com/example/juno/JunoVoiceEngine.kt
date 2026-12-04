package com.example.juno

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

enum class JunoMicMode {
  IDLE,
  WAKE_STANDBY,
  LISTENING_COMMAND,
  EXECUTING,
  ERROR,
}

enum class JunoLanguageOption(val label: String, val bcp47: String?) {
  AUTO("Auto (En/Bn/Hi)", null),
  ENGLISH("English", "en-US"),
  BENGALI("বাংলা", "bn-IN"),
  HINDI("हिन्दी", "hi-IN"),
}

data class JunoExecutionOutcome(
  val success: Boolean,
  val replyText: String,
  val languageCode: String = "en",
)

data class JunoUiState(
  val micMode: JunoMicMode = JunoMicMode.IDLE,
  val hasMicPermission: Boolean = false,
  val speechAvailable: Boolean = true,
  val backgroundWakeEnabled: Boolean = false,
  val languageOption: JunoLanguageOption = JunoLanguageOption.AUTO,
  val lastTranscript: String = "",
  val lastStatusMessage: String = "Tap Mic or say \"Hey Mike\" / \"Hey Juno\" to start",
  val lastActionSucceeded: Boolean? = null,
  val isVoiceReplyEnabled: Boolean = true,
)

/**
 * Central privacy-first coordinator for Hey Juno:
 * - Never saves audio recordings to disk.
 * - Uses on-device SpeechRecognizer bursts on demand or opt-in wake standby.
 * - Speaks concise responses only after real command execution succeeds or fails.
 */
object JunoCoordinator {
  private val mainHandler = Handler(Looper.getMainLooper())
  private val _state = MutableStateFlow(JunoUiState())
  val state: StateFlow<JunoUiState> = _state.asStateFlow()

  private var appContext: Context? = null
  private var tts: TextToSpeech? = null
  private var ttsReady = false
  private var activeRecognizer: SpeechRecognizer? = null
  private var commandExecutor: (suspend (JunoParsedResult, (JunoExecutionOutcome) -> Unit) -> Unit)? = null
  private var scopeDispatch: ((suspend () -> Unit) -> Unit)? = null

  fun init(context: Context) {
    appContext = context.applicationContext
    refreshPermissionsAndAvailability()
    if (tts == null) {
      tts =
        TextToSpeech(context.applicationContext) { status ->
          ttsReady = (status == TextToSpeech.SUCCESS)
        }
    }
  }

  fun attachExecutor(
    dispatcher: (suspend () -> Unit) -> Unit,
    executor: suspend (JunoParsedResult, (JunoExecutionOutcome) -> Unit) -> Unit,
  ) {
    scopeDispatch = dispatcher
    commandExecutor = executor
  }

  fun refreshPermissionsAndAvailability() {
    val ctx = appContext ?: return
    val granted =
      ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    val avail = runCatching { SpeechRecognizer.isRecognitionAvailable(ctx) }.getOrDefault(false)
    _state.value = _state.value.copy(hasMicPermission = granted, speechAvailable = avail)
  }

  fun setLanguageOption(option: JunoLanguageOption) {
    _state.value = _state.value.copy(languageOption = option)
  }

  fun setVoiceReplyEnabled(enabled: Boolean) {
    _state.value = _state.value.copy(isVoiceReplyEnabled = enabled)
  }

  fun updateBackgroundWakeFlag(enabled: Boolean) {
    _state.value =
      _state.value.copy(
        backgroundWakeEnabled = enabled,
        micMode =
          when {
            enabled && _state.value.micMode == JunoMicMode.IDLE -> JunoMicMode.WAKE_STANDBY
            !enabled && _state.value.micMode == JunoMicMode.WAKE_STANDBY -> JunoMicMode.IDLE
            else -> _state.value.micMode
          },
      )
  }

  fun startSingleCommandListen() {
    val ctx = appContext ?: return
    refreshPermissionsAndAvailability()
    if (!_state.value.hasMicPermission) {
      reportOutcome(JunoExecutionOutcome(false, "Microphone permission is required for Hey Juno."))
      return
    }
    if (!_state.value.speechAvailable) {
      reportOutcome(JunoExecutionOutcome(false, "Speech recognition service is unavailable on this device. Use typed command below."))
      return
    }

    // Temporarily pause wake service listener while taking direct foreground command
    JunoWakeService.pauseBurstForDirectCommand(true)

    mainHandler.post {
      destroyRecognizer()
      val recognizer = SpeechRecognizer.createSpeechRecognizer(ctx)
      activeRecognizer = recognizer
      _state.value =
        _state.value.copy(
          micMode = JunoMicMode.LISTENING_COMMAND,
          lastStatusMessage = "Listening... Say a command in English, বাংলা, or हिन्दी",
          lastActionSucceeded = null,
        )

      recognizer.setRecognitionListener(
        object : RecognitionListener {
          override fun onReadyForSpeech(params: Bundle?) {
            _state.value = _state.value.copy(lastStatusMessage = "Listening now (not saving audio)...")
          }

          override fun onBeginningOfSpeech() {}
          override fun onRmsChanged(rmsdB: Float) {}
          override fun onBufferReceived(buffer: ByteArray?) {}
          override fun onEndOfSpeech() {}

          override fun onError(error: Int) {
            destroyRecognizer()
            JunoWakeService.pauseBurstForDirectCommand(false)
            val errMsg =
              when (error) {
                SpeechRecognizer.ERROR_AUDIO -> "Audio input error — microphone unavailable"
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission denied"
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                  "Speech network error — check connection or type command"
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                  "Didn't catch any speech. Tap Mic and try again."
                else -> "Speech recognizer stopped (code $error)"
              }
            _state.value =
              _state.value.copy(
                micMode = if (_state.value.backgroundWakeEnabled) JunoMicMode.WAKE_STANDBY else JunoMicMode.ERROR,
                lastStatusMessage = errMsg,
                lastActionSucceeded = false,
              )
          }

          override fun onResults(results: Bundle?) {
            val best = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
            destroyRecognizer()
            JunoWakeService.pauseBurstForDirectCommand(false)
            if (best.isBlank()) {
              reportOutcome(JunoExecutionOutcome(false, "Didn't catch that command."))
            } else {
              submitTextCommand(best, triggeredByVoice = true)
            }
          }

          override fun onPartialResults(partialResults: Bundle?) {
            val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
            if (partial.isNotBlank()) {
              _state.value = _state.value.copy(lastTranscript = partial)
            }
          }

          override fun onEvent(eventType: Int, params: Bundle?) {}
        }
      )

      val intent = buildRecognizerIntent(ctx, _state.value.languageOption)
      runCatching { recognizer.startListening(intent) }.onFailure {
        destroyRecognizer()
        JunoWakeService.pauseBurstForDirectCommand(false)
        reportOutcome(JunoExecutionOutcome(false, "Unable to start microphone recognizer."))
      }
    }
  }

  fun submitTextCommand(rawText: String, triggeredByVoice: Boolean = false) {
    val trimmed = rawText.trim()
    if (trimmed.isEmpty()) return
    val parsed = JunoCommandParser.parse(trimmed)
    _state.value =
      _state.value.copy(
        lastTranscript = trimmed,
        micMode = JunoMicMode.EXECUTING,
        lastStatusMessage = "Running: ${parsed.commandText.ifBlank { trimmed }}",
      )

    if (parsed.intent == JunoIntent.WakeOnly) {
      val lang = parsed.detectedLanguage
      val reply =
        when (lang) {
          "bn" -> "হ্যাঁ, বলো শুনছি।"
          "hi" -> "हाँ, बोलिए सुन रही हूँ।"
          else -> "Yes, listening."
        }
      reportOutcome(JunoExecutionOutcome(true, reply, lang))
      if (triggeredByVoice) {
        val delayMs = if (_state.value.isVoiceReplyEnabled) 1250L else 250L
        mainHandler.postDelayed({ startSingleCommandListen() }, delayMs)
      }
      return
    }

    if (parsed.intent == JunoIntent.GoToSleep) {
      mainHandler.post { destroyRecognizer() }
      JunoWakeService.pauseBurstForDirectCommand(false)
      _state.value =
        _state.value.copy(
          micMode = if (_state.value.backgroundWakeEnabled) JunoMicMode.WAKE_STANDBY else JunoMicMode.IDLE,
          lastStatusMessage = "Sleeping like OK Google — say \"Hey Juno\" or \"Hey Mike\" anytime",
          lastActionSucceeded = true,
        )
      return
    }

    if (parsed.intent == JunoIntent.StopListening) {
      stopAllListening()
      reportOutcome(JunoExecutionOutcome(true, "Stopped listening.", parsed.detectedLanguage))
      return
    }

    val exec = commandExecutor
    val dispatch = scopeDispatch
    if (exec == null || dispatch == null) {
      reportOutcome(JunoExecutionOutcome(false, "MMS player controller is not ready yet.", parsed.detectedLanguage))
      return
    }

    dispatch {
      exec(parsed) { outcome ->
        reportOutcome(outcome)
      }
    }
  }

  fun stopAllListening() {
    mainHandler.post { destroyRecognizer() }
    appContext?.let { JunoWakeService.stop(it) }
    _state.value =
      _state.value.copy(
        backgroundWakeEnabled = false,
        micMode = JunoMicMode.IDLE,
      )
  }

  fun enableBackgroundWake(enable: Boolean): Boolean {
    val ctx = appContext ?: return false
    refreshPermissionsAndAvailability()
    if (enable) {
      if (!_state.value.hasMicPermission) {
        reportOutcome(JunoExecutionOutcome(false, "Grant microphone permission first to enable Hey Juno wake word."))
        return false
      }
      if (!_state.value.speechAvailable) {
        reportOutcome(JunoExecutionOutcome(false, "Speech recognition service unavailable on this device."))
        return false
      }
      JunoWakeService.start(ctx)
      _state.value =
        _state.value.copy(
          backgroundWakeEnabled = true,
          micMode = JunoMicMode.WAKE_STANDBY,
          lastStatusMessage = "Sleeping (OK Google mode) — say \"Hey Mike\" or \"Hey Juno\"",
          lastActionSucceeded = true,
        )
      return true
    } else {
      JunoWakeService.stop(ctx)
      _state.value =
        _state.value.copy(
          backgroundWakeEnabled = false,
          micMode = JunoMicMode.IDLE,
          lastStatusMessage = "Wake-word standby stopped.",
          lastActionSucceeded = true,
        )
      return true
    }
  }

  fun adjustMediaVolume(deltaSteps: Int, mute: Boolean = false): Pair<Boolean, Int> {
    val ctx = appContext ?: return false to 0
    val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false to 0
    val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    if (mute) {
      am.setStreamVolume(AudioManager.STREAM_MUSIC, 0, AudioManager.FLAG_SHOW_UI)
      return true to 0
    }
    val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC)
    val next = (cur + deltaSteps).coerceIn(0, maxVol)
    am.setStreamVolume(AudioManager.STREAM_MUSIC, next, AudioManager.FLAG_SHOW_UI)
    val pct = ((next.toFloat() / maxVol.toFloat()) * 100f).toInt()
    return true to pct
  }

  internal fun handleWakePhraseDetected(rawPhrase: String) {
    val parsed = JunoCommandParser.parse(rawPhrase)
    if (!parsed.hasWakeWord) return
    if (parsed.intent == JunoIntent.WakeOnly) {
      speakReply("Yes, listening.", parsed.detectedLanguage)
      _state.value =
        _state.value.copy(
          lastTranscript = rawPhrase,
          lastStatusMessage = "Heard you! Listening for command...",
          lastActionSucceeded = true,
        )
      val delayMs = if (_state.value.isVoiceReplyEnabled) 1250L else 150L
      mainHandler.postDelayed({ startSingleCommandListen() }, delayMs)
    } else {
      submitTextCommand(rawPhrase, triggeredByVoice = false)
    }
  }

  private fun reportOutcome(outcome: JunoExecutionOutcome) {
    _state.value =
      _state.value.copy(
        micMode =
          when {
            _state.value.backgroundWakeEnabled -> JunoMicMode.WAKE_STANDBY
            else -> JunoMicMode.IDLE
          },
        lastStatusMessage = outcome.replyText,
        lastActionSucceeded = outcome.success,
      )
    speakReply(outcome.replyText, outcome.languageCode)
  }

  fun speakReply(text: String, languageCode: String = "en") {
    if (!_state.value.isVoiceReplyEnabled || !ttsReady || text.isBlank()) return
    val engine = tts ?: return
    val locale =
      when (languageCode) {
        "bn" -> Locale("bn", "IN")
        "hi" -> Locale("hi", "IN")
        else -> Locale.US
      }
    runCatching {
      engine.language = locale
      engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "juno_reply_${System.currentTimeMillis()}")
    }
  }

  fun buildRecognizerIntent(context: Context, option: JunoLanguageOption): Intent {
    return Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
      putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
      putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
      putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
      putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
      option.bcp47?.let { tag ->
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, tag)
      }
    }
  }

  private fun destroyRecognizer() {
    runCatching {
      activeRecognizer?.cancel()
      activeRecognizer?.destroy()
    }
    activeRecognizer = null
  }
}
