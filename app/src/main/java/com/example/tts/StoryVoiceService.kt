package com.example.tts

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R

class StoryVoiceService : Service() {

  companion object {
    const val CHANNEL_ID = "mms_story_voice_channel"
    const val NOTIF_ID = 4401

    const val ACTION_PLAY_PAUSE = "com.example.tts.ACTION_PLAY_PAUSE"
    const val ACTION_PREV = "com.example.tts.ACTION_PREV"
    const val ACTION_NEXT = "com.example.tts.ACTION_NEXT"
    const val ACTION_STOP = "com.example.tts.ACTION_STOP"

    fun startOrUpdate(context: Context) {
      val intent = Intent(context, StoryVoiceService::class.java)
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        context.startForegroundService(intent)
      } else {
        context.startService(intent)
      }
    }

    fun stopService(context: Context) {
      context.stopService(Intent(context, StoryVoiceService::class.java))
    }
  }

  override fun onCreate() {
    super.onCreate()
    ensureChannel()
    StoryVoiceEngine.init(this) {
      updateNotification()
    }
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    when (intent?.action) {
      ACTION_PLAY_PAUSE -> StoryVoiceEngine.togglePlayPause()
      ACTION_PREV -> StoryVoiceEngine.previousParagraph()
      ACTION_NEXT -> StoryVoiceEngine.nextParagraph()
      ACTION_STOP -> {
        StoryVoiceEngine.stop()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
        return START_NOT_STICKY
      }
    }
    startForeground(NOTIF_ID, buildNotification())
    return START_STICKY
  }

  private fun updateNotification() {
    val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    nm.notify(NOTIF_ID, buildNotification())
  }

  private fun buildNotification(): Notification {
    val st = StoryVoiceEngine.state.value
    val openIntent =
      PendingIntent.getActivity(
        this,
        0,
        Intent(this, MainActivity::class.java).apply { flags = Intent.FLAG_ACTIVITY_SINGLE_TOP },
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
      )

    fun actionPending(action: String, code: Int): PendingIntent {
      val i = Intent(this, StoryVoiceService::class.java).apply { this.action = action }
      return PendingIntent.getService(
        this,
        code,
        i,
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
      )
    }

    val playLabel = if (st.isSpeaking) "Pause" else "Resume"
    val title = st.bookTitle.ifBlank { "MMS Story Voice" }
    val subtitle = "${st.chapterTitle.ifBlank { "Story Narration" }} • Para ${st.currentParagraphIndex + 1}/${st.paragraphs.size.coerceAtLeast(1)}"

    return NotificationCompat.Builder(this, CHANNEL_ID)
      .setSmallIcon(R.mipmap.ic_launcher)
      .setContentTitle(title)
      .setContentText(subtitle)
      .setContentIntent(openIntent)
      .setOngoing(st.isSpeaking)
      .addAction(android.R.drawable.ic_media_previous, "Prev", actionPending(ACTION_PREV, 1))
      .addAction(
        if (st.isSpeaking) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
        playLabel,
        actionPending(ACTION_PLAY_PAUSE, 2),
      )
      .addAction(android.R.drawable.ic_media_next, "Next", actionPending(ACTION_NEXT, 3))
      .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", actionPending(ACTION_STOP, 4))
      .setPriority(NotificationCompat.PRIORITY_LOW)
      .build()
  }

  private fun ensureChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
      val ch =
        NotificationChannel(
          CHANNEL_ID,
          "MMS Story Voice Narration",
          NotificationManager.IMPORTANCE_LOW,
        ).apply {
          description = "Background audiobook & eBook Story Voice controls"
        }
      nm.createNotificationChannel(ch)
    }
  }

  override fun onBind(intent: Intent?): IBinder? = null
}
