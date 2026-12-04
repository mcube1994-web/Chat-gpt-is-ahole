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

/**
 * Foreground microphone service (API 30-36 compliant) for opt-in "Hey Juno" wake-word standby.
 * Listens in short memory-only SpeechRecognizer bursts and NEVER records or writes audio files.
 */
class JunoWakeService : Service() {
  private val handler = Handler(Looper.getMainLooper())
  private var recognizer: SpeechRecognizer? = null
  private var isRunning = false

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

    isRunning = true
    JunoCoordinator.updateBackgroundWakeFlag(true)
    scheduleNextBurst(150L)
    return START_STICKY
  }

  private fun scheduleNextBurst(delayMs: Long) {
    if (!isRunning) return
    handler.removeCallbacks(restartRunnable)
    handler.postDelayed(restartRunnable, delayMs)
  }

  private val restartRunnable = Runnable {
    if (!isRunning || directCommandPaused) {
      if (isRunning && directCommandPaused) scheduleNextBurst(800L)
      return@Runnable
    }
    startWakeBurst()
  }

  private fun startWakeBurst() {
    val hasMic =
      ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    if (!hasMic) {
      JunoCoordinator.updateBackgroundWakeFlag(false)
      stopSelf()
      return
    }

    destroyRecognizer()
    val sr = SpeechRecognizer.createSpeechRecognizer(this)
    recognizer = sr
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
          destroyRecognizer()
          if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
            JunoCoordinator.updateBackgroundWakeFlag(false)
            stopSelf()
            return
          }
          val delay =
            when (error) {
              SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> 1200L
              SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> 2500L
              else -> 450L
            }
          scheduleNextBurst(delay)
        }

        override fun onPartialResults(partialResults: Bundle?) {
          if (wakeHandled) return
          val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
          if (text.isNotBlank() && JunoCommandParser.containsWakeWord(text)) {
            // Only handle full "Hey Juno <command>" immediately or wait briefly for onResults
            val parsed = JunoCommandParser.parse(text)
            if (parsed.intent !is JunoIntent.WakeOnly && parsed.intent !is JunoIntent.Unknown) {
              wakeHandled = true
              destroyRecognizer()
              JunoCoordinator.handleWakePhraseDetected(text)
              scheduleNextBurst(1800L)
            }
          }
        }

        override fun onResults(results: Bundle?) {
          val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
          destroyRecognizer()
          if (!wakeHandled && text.isNotBlank() && JunoCommandParser.containsWakeWord(text)) {
            wakeHandled = true
            JunoCoordinator.handleWakePhraseDetected(text)
            scheduleNextBurst(1600L)
          } else {
            scheduleNextBurst(350L)
          }
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}
      }
    )

    val intent = JunoCoordinator.buildRecognizerIntent(this, JunoCoordinator.state.value.languageOption)
    runCatching { sr.startListening(intent) }.onFailure {
      destroyRecognizer()
      scheduleNextBurst(1500L)
    }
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
        val ch = NotificationChannel(CHANNEL_ID, "Hey Juno Wake Standby", NotificationManager.IMPORTANCE_LOW).apply {
          description = "Privacy-first wake-word listener (does not record audio files)"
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
      .setContentTitle("Hands-Free Voice Standby")
      .setContentText("Say \"Hey Mike\" or \"Hey Juno\" • No audio files stored")
      .setOngoing(true)
      .setSilent(true)
      .setContentIntent(openIntent)
      .addAction(0, "Stop listening", stopIntent)
      .build()
  }

  override fun onDestroy() {
    isRunning = false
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
