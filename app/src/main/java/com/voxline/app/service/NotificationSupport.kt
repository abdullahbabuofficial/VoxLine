package com.voxline.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.os.Build
import androidx.core.app.NotificationCompat
import com.voxline.app.MainActivity
import com.voxline.app.R

/**
 * Notification channels and builders for the background radio service (P2).
 *
 * - The *monitor* channel is a low-importance ongoing notification shown the whole time the
 *   open frequency is live, satisfying the foreground-service requirement.
 * - The *incoming* channel is high importance with a call-style, full-screen intent so an
 *   incoming transmission surfaces over the lock screen.
 */
object NotificationSupport {
  const val MONITOR_NOTIFICATION_ID = 4625
  const val INCOMING_NOTIFICATION_ID = 4626

  fun ensureChannels(context: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
    val nm = context.getSystemService(NotificationManager::class.java) ?: return

    val monitor = NotificationChannel(
      context.getString(R.string.notif_channel_monitor_id),
      context.getString(R.string.notif_channel_monitor_name),
      NotificationManager.IMPORTANCE_LOW,
    ).apply {
      description = context.getString(R.string.notif_channel_monitor_desc)
      setShowBadge(false)
      setSound(null, null)
    }

    val incoming = NotificationChannel(
      context.getString(R.string.notif_channel_incoming_id),
      context.getString(R.string.notif_channel_incoming_name),
      NotificationManager.IMPORTANCE_HIGH,
    ).apply {
      description = context.getString(R.string.notif_channel_incoming_desc)
      enableVibration(true)
      setBypassDnd(false)
      val attrs = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_NOTIFICATION_COMMUNICATION_INSTANT)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()
      setSound(
        android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_NOTIFICATION),
        attrs,
      )
    }

    nm.createNotificationChannel(monitor)
    nm.createNotificationChannel(incoming)
  }

  private fun contentIntent(context: Context): PendingIntent {
    val intent = Intent(context, MainActivity::class.java).apply {
      flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    return PendingIntent.getActivity(
      context,
      0,
      intent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
  }

  private fun stopIntent(context: Context): PendingIntent {
    val intent = Intent(context, VoxLineRadioService::class.java).apply {
      action = VoxLineRadioService.ACTION_STOP
    }
    return PendingIntent.getService(
      context,
      1,
      intent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
  }

  /** The persistent "monitoring the frequency" foreground notification. */
  fun buildMonitorNotification(context: Context): Notification {
    return NotificationCompat.Builder(context, context.getString(R.string.notif_channel_monitor_id))
      .setSmallIcon(R.drawable.ic_launcher_foreground)
      .setContentTitle(context.getString(R.string.notif_monitor_title))
      .setContentText(context.getString(R.string.notif_monitor_text))
      .setOngoing(true)
      .setCategory(NotificationCompat.CATEGORY_SERVICE)
      .setPriority(NotificationCompat.PRIORITY_LOW)
      .setContentIntent(contentIntent(context))
      .addAction(0, context.getString(R.string.notif_action_stop), stopIntent(context))
      .build()
  }

  /** Call-style, full-screen incoming-transmission alert for the lock screen. */
  fun buildIncomingNotification(context: Context, speakerName: String?): Notification {
    val text = if (speakerName.isNullOrBlank()) {
      context.getString(R.string.notif_incoming_text_generic)
    } else {
      context.getString(R.string.notif_incoming_text, speakerName)
    }
    val fullScreen = contentIntent(context)
    return NotificationCompat.Builder(context, context.getString(R.string.notif_channel_incoming_id))
      .setSmallIcon(R.drawable.ic_launcher_foreground)
      .setContentTitle(context.getString(R.string.notif_incoming_title))
      .setContentText(text)
      .setCategory(NotificationCompat.CATEGORY_CALL)
      .setPriority(NotificationCompat.PRIORITY_HIGH)
      .setAutoCancel(true)
      .setContentIntent(fullScreen)
      .setFullScreenIntent(fullScreen, true)
      .build()
  }
}
