package com.example.morgenbriefing

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

class TablettenAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        TablettenAlarmPlaner.alleGespeichertenPlanen(context)

        val name = intent.getStringExtra(EXTRA_NAME)
            ?: intent.getStringExtra(LEGACY_NAME_EXTRA)
            ?: "Tablette"
        val id = intent.getLongExtra(
            EXTRA_ID,
            intent.getLongExtra(LEGACY_ID_EXTRA, 0L)
        )
        val notificationManager =
            context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val ringtone = TablettenAlarmPlaner.alarmKlingelton(context)
        val channelId = channelIdFor(ringtone?.toString() ?: "silent")

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (notificationManager.getNotificationChannel(channelId) == null) {
                val audioAttributes = AudioAttributes.Builder()
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .build()
                val channel = NotificationChannel(
                    channelId,
                    "Tabletten-Erinnerung",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Hörbarer Alarm zur Tabletteneinnahme"
                    setSound(ringtone, audioAttributes)
                    enableVibration(true)
                    vibrationPattern = longArrayOf(0, 500, 200, 500)
                }
                notificationManager.createNotificationChannel(channel)
            }
        }

        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            id.toInt(),
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Tabletten-Erinnerung 💊")
            .setContentText("Zeit für die Einnahme: $name")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        notificationManager.notify(id.toInt(), notification)
    }

    companion object {
        const val EXTRA_NAME = "tablette_name"
        const val EXTRA_ID = "tablette_id"
        const val EXTRA_HOUR = "tablette_hour"
        const val EXTRA_MINUTE = "tablette_minute"

        private const val LEGACY_NAME_EXTRA = "TABLETTE_NAME"
        private const val LEGACY_ID_EXTRA = "TABLETTE_ID"
        private const val CHANNEL_ID_PREFIX = "tabletten_erinnerung_alarm_"

        private fun channelIdFor(ringtoneUri: String): String =
            "$CHANNEL_ID_PREFIX${Integer.toHexString(ringtoneUri.hashCode())}"
    }
}
