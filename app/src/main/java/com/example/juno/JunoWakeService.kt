package com.example.juno

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.SpeechRecognizer
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.audio.AiAudioRoutingMonitor
import com.example.audio.OutputHardwareKind
import com.example.media.SharedAudioEngine
import kotlin.concurrent.thread
import kotlin.math.sqrt

/**
 * Foreground microphone service (API 30-36 compliant) for OK-Google-style wake sleep:
 * - Sleeps quietly using low-power RAM-only AudioRecord VAD (ZERO audio focus, ZERO chimes,
 *   NEVER interrupts or stops active speaker music).
 * - Only wakes SpeechRecognizer for a brief single check when near-field speech is detected
 *   while idle/paused (or via headset). Goes right back to sleep cleanly afterwards.
 */
class JunoWakeService : Service() {
  private val handler = Handler(Looper.getMainLooper())
  private var recognizer: SpeechRecognizer? = null
  @Volatile private var isRunning = false
  @Volatile private var isWakeVerificationActive = false
  @Volatile private var cooldownUntilMs = 0L
  private var vadThread: Thread? = null

  override fun onCreate() {
    super.onCreate()
    ensureChannel()
    JunoCoordinator.init(applicationContext)
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    if (intent?.action == ACTION_STOP_WAKE) {
      JunoCoordinator.stopAllListening()
      stopSelf()
      return START_NOT_STICKY
    }

    val hasMic =
      ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    if (!hasMic || !SpeechRecognizer.isRecognitionAvailable(this)) {
      JunoCoordinator.updateBackgroundWakeFlag(false)
      stopSelf()
      return START_NOT_STICKY
    }

    val notification = buildNotification()
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
    } else {
      startForeground(NOTIF_ID, notification)
    }

    if (!isRunning) {
      isRunning = true
      JunoCoordinator.updateBackgroundWakeFlag(true)
      startPassiveSleepVadLoop()
    }
    return START_STICKY
  }

  private fun startPassiveSleepVadLoop() {
    vadThread?.interrupt()
    vadThread =
      thread(start = true, name = "JunoSleepVadThread", isDaemon = true) {
        val sampleRate = 16_000
        val frameSize = 512 // ~32ms frames
        val minBuf =
          AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
          ).coerceAtLeast(frameSize * 4)

        var recorder: AudioRecord? = null
        var aec: AcousticEchoCanceler? = null
        try {
          recorder =
            AudioRecord(
              MediaRecorder.AudioSource.VOICE_RECOGNITION,
              sampleRate,
              AudioFormat.CHANNEL_IN_MONO,
              AudioFormat.ENCODING_PCM_16BIT,
              minBuf,
            )
          if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            return@thread
          }
          if (AcousticEchoCanceler.isAvailable()) {
            runCatching {
              aec = AcousticEchoCanceler.create(recorder.audioSessionId)?.apply { enabled = true }
            }
          }
          recorder.startRecording()
          val pcm = ShortArray(frameSize)
          var noiseFloor = 450f
          var consecutiveVoiceFrames = 0

          while (isRunning && !Thread.currentThread().isInterrupted) {
            if (directCommandPaused || isWakeVerificationActive || System.currentTimeMillis() < cooldownUntilMs) {
              consecutiveVoiceFrames = 0
              Thread.sleep(160L)
              continue
            }

            val read = recorder.read(pcm, 0, frameSize)
            if (read <= 0) {
              Thread.sleep(60L)
              continue
            }

            var sumSq = 0.0
            for (i in 0 until read) {
              val v = pcm[i].toDouble()
              sumSq += v * v
            }
            val rms = sqrt(sumSq / read).toFloat()

            // Slowly adapt background room floor upward/downward
            if (rms < noiseFloor * 1.9f) {
              noiseFloor = (noiseFloor * 0.94f + rms * 0.06f).coerceIn(220f, 3500f)
            }

            val isPlaying = SharedAudioEngine.pcmAnalyzer.isPlaying
            val hwKind = AiAudioRoutingMonitor.state.value.hardwareKind
            val isHeadset = hwKind == OutputHardwareKind.HEADSET_DUAL_STEREO ||
              hwKind == OutputHardwareKind.HEADSET_SINGLE_MONO

            if (isVoiceCandidate(rms, noiseFloor, isPlaying, isHeadset)) {
              consecutiveVoiceFrames++
            } else {
              consecutiveVoiceFrames = (consecutiveVoiceFrames - 1).coerceAtLeast(0)
            }

            if (shouldTriggerWakeFromRms(rms, noiseFloor, isPlaying, isHeadset, consecutiveVoiceFrames)) {
              consecutiveVoiceFrames = 0
              isWakeVerificationActive = true
              // Pause passive AudioRecord briefly while SpeechRecognizer checks for "Hey Juno" / "Hey Mike"
              runCatching { recorder.stop() }
              handler.post { runSingleWakeCheck() }
              while (isRunning && isWakeVerificationActive && !Thread.currentThread().isInterrupted) {
                Thread.sleep(120L)
              }
              if (isRunning) {
                runCatching { recorder.startRecording() }
              }
            }
          }
        } catch (_: SecurityException) {
          JunoCoordinator.updateBackgroundWakeFlag(false)
          handler.post { stopSelf() }
        } catch (_: InterruptedException) {
          // Expected on shutdown
        } finally {
          runCatching { aec?.release() }
          runCatching { recorder?.stop() }
          runCatching { recorder?.release() }
        }
      }
  }

  private fun runSingleWakeCheck() {
    if (!isRunning || directCommandPaused) {
      isWakeVerificationActive = false
      return
    }
    val hasMic =
      ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    if (!hasMic) {
      isWakeVerificationActive = false
      JunoCoordinator.updateBackgroundWakeFlag(false)
      stopSelf()
      return
    }

    destroyRecognizer()
    val sr = SpeechRecognizer.createSpeechRecognizer(this)
    recognizer = sr

    // Hard timeout guard so recognizer can never hang awake
    val timeoutRunnable = Runnable {
      if (isWakeVerificationActive) {
        finishWakeCheck(matched = false)
      }
    }
    handler.postDelayed(timeoutRunnable, 4_500L)

    sr.setRecognitionListener(
      object : RecognitionListener {
        private var wakeHandled = false

        override fun onReadyForSpeech(params: Bundle?) {
          wakeHandled = false
        }

        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}

        override fun onError(error: Int) {
          handler.removeCallbacks(timeoutRunnable)
          if (!wakeHandled) {
            finishWakeCheck(matched = false)
          }
        }

        override fun onPartialResults(partialResults: Bundle?) {
          if (wakeHandled) return
          val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
          if (text.isNotBlank() && JunoCommandParser.containsWakeWord(text)) {
            val parsed = JunoCommandParser.parse(text)
            if (parsed.intent !is JunoIntent.WakeOnly && parsed.intent !is JunoIntent.Unknown) {
              wakeHandled = true
              handler.removeCallbacks(timeoutRunnable)
              finishWakeCheck(matched = true)
              JunoCoordinator.handleWakePhraseDetected(text)
            }
          }
        }

        override fun onResults(results: Bundle?) {
          handler.removeCallbacks(timeoutRunnable)
          val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
          if (!wakeHandled && text.isNotBlank() && JunoCommandParser.containsWakeWord(text)) {
            wakeHandled = true
            finishWakeCheck(matched = true)
            JunoCoordinator.handleWakePhraseDetected(text)
          } else {
            finishWakeCheck(matched = false)
          }
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}
      }
    )

    val intent = JunoCoordinator.buildRecognizerIntent(this, JunoCoordinator.state.value.languageOption)
    runCatching { sr.startListening(intent) }.onFailure {
      handler.removeCallbacks(timeoutRunnable)
      finishWakeCheck(matched = false)
    }
  }

  private fun finishWakeCheck(matched: Boolean) {
    destroyRecognizer()
    cooldownUntilMs = System.currentTimeMillis() + if (matched) 3_500L else 2_500L
    isWakeVerificationActive = false
  }

  private fun destroyRecognizer() {
    runCatching {
      recognizer?.cancel()
      recognizer?.destroy()
    }
    recognizer = null
  }

  private fun ensureChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
      if (nm.getNotificationChannel(CHANNEL_ID) == null) {
        val ch = NotificationChannel(CHANNEL_ID, "Hands-Free Wake Sleep", NotificationManager.IMPORTANCE_LOW).apply {
          description = "Silent OK-Google-style standby that never interrupts playing music"
        }
        nm.createNotificationChannel(ch)
      }
    }
  }

  private fun buildNotification(): Notification {
    val openIntent =
      PendingIntent.getActivity(
        this,
        0,
        Intent(this, MainActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
      )
    val stopIntent =
      PendingIntent.getService(
        this,
        1,
        Intent(this, JunoWakeService::class.java).apply { action = ACTION_STOP_WAKE },
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
      )
    return NotificationCompat.Builder(this, CHANNEL_ID)
      .setSmallIcon(R.mipmap.ic_launcher)
      .setContentTitle("Hands-Free Sleeping (Ready)")
      .setContentText("Say \"Hey Juno\" or \"Hey Mike\" when ready • Zero audio files")
      .setOngoing(true)
      .setSilent(true)
      .setContentIntent(openIntent)
      .addAction(0, "Turn off mic", stopIntent)
      .build()
  }

  override fun onDestroy() {
    isRunning = false
    isWakeVerificationActive = false
    vadThread?.interrupt()
    vadThread = null
    handler.removeCallbacksAndMessages(null)
    destroyRecognizer()
    JunoCoordinator.updateBackgroundWakeFlag(false)
    super.onDestroy()
  }

  override fun onBind(intent: Intent?): IBinder? = null

  companion object {
    private const val CHANNEL_ID = "juno_wake_channel"
    private const val NOTIF_ID = 4102
    const val ACTION_STOP_WAKE = "com.example.juno.STOP_WAKE"

    @Volatile
    private var directCommandPaused = false

    fun pauseBurstForDirectCommand(paused: Boolean) {
      directCommandPaused = paused
    }

    internal fun isVoiceCandidate(
      rms: Float,
      noiseFloor: Float,
      isMusicPlaying: Boolean,
      isHeadsetConnected: Boolean,
    ): Boolean {
      // Never steal audio focus from active speaker music
      if (isMusicPlaying && !isHeadsetConnected) return false
      val minRms = if (isMusicPlaying) 2600f else 1700f
      val minRatio = if (isMusicPlaying) 3.1f else 2.4f
      return rms >= minRms && rms >= noiseFloor * minRatio
    }

    internal fun shouldTriggerWakeFromRms(
      rms: Float,
      noiseFloor: Float,
      isMusicPlaying: Boolean,
      isHeadsetConnected: Boolean,
      consecutiveVoiceFrames: Int,
    ): Boolean {
      return isVoiceCandidate(rms, noiseFloor, isMusicPlaying, isHeadsetConnected) &&
        consecutiveVoiceFrames >= 4
    }

    fun start(context: Context) {
      val intent = Intent(context, JunoWakeService::class.java)
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        context.startForegroundService(intent)
      } else {
        context.startService(intent)
      }
    }

    fun stop(context: Context) {
      context.stopService(Intent(context, JunoWakeService::class.java))
    }
  }
}
