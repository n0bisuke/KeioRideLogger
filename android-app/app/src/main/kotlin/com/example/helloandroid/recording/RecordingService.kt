package com.example.helloandroid.recording

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import com.example.helloandroid.KeioApplication
import com.example.helloandroid.R
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Foreground service for background recording (the user's バックグラウンド計測 switch, type location).
 * It owns no collection: the app-scoped [RecordingEngine] does, and the service only shows the
 * ongoing notification and keeps the process foreground so the session continues screen-off.
 */
class RecordingService : Service() {
  private val engine get() = (application as KeioApplication).engine
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

  override fun onCreate() {
    super.onCreate()
    createChannel()
    startForegroundWithNotification()
    // Keep the countdown honest: refresh the notification text periodically, not on every tick.
    scope.launch {
      while (isActive) {
        delay(NOTIFICATION_UPDATE_MS)
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, buildNotification())
      }
    }
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    if (ACTION_STOP == intent?.action) {
      engine.stop(REASON_USER)
      stopSelf()
      return START_NOT_STICKY
    }
    if (!engine.state.value.recording) {
      // Reached after a process kill while the switch is still on: there is no session to show.
      stopSelf()
      return START_NOT_STICKY
    }
    startForegroundWithNotification()
    // Recording must survive a short process death: the system redelivers a null intent and the
    // engine (still active) re-shows the notification.
    return START_STICKY
  }

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onDestroy() {
    scope.cancel()
    super.onDestroy()
  }

  private fun createChannel() {
    val channel =
      NotificationChannel(
        CHANNEL_ID,
        "計測中の通知",
        NotificationManager.IMPORTANCE_LOW, // silent while recording
      )
    (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(channel)
  }

  private fun startForegroundWithNotification() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      startForeground(NOTIFICATION_ID, buildNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
    } else {
      // API 26..28 has no typed startForeground overload (minSdk 26); type is declared in the
      // manifest and irrelevant there.
      startForeground(NOTIFICATION_ID, buildNotification())
    }
  }

  private fun buildNotification(): Notification {
    val state = engine.state.value
    val stopAction =
      Notification.Action.Builder(
        null,
        "停止",
        PendingIntent.getService(
          this,
          0,
          stopIntent(this),
          PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        ),
      )
      .build()
    return Notification.Builder(this, CHANNEL_ID)
      .setSmallIcon(R.drawable.ic_notif_recording)
      .setContentTitle("計測中")
      .setContentText("${format(state.elapsedMs)} ・ イベント ${state.eventCount} 件 ・ ${state.gpsStatus}")
      .setOngoing(true)
      .setOnlyAlertOnce(true)
      .addAction(stopAction)
      .build()
  }

  private fun format(ms: Long): String {
    val s = ms / 1000
    return String.format(Locale.JAPAN, "%d:%02d:%02d", s / 3600, (s % 3600) / 60, s % 60)
  }

  companion object {
    const val ACTION_STOP = "com.example.helloandroid.action.STOP_RECORDING"
    const val CHANNEL_ID = "recording"
    const val NOTIFICATION_ID = 1
    const val NOTIFICATION_UPDATE_MS = 5_000L
    const val REASON_USER = "user"

    /** Intent the engine uses to stop the service; also the notification's 停止 action. */
    fun stopIntent(context: Context): Intent =
      Intent(context, RecordingService::class.java).setAction(ACTION_STOP)
  }
}
