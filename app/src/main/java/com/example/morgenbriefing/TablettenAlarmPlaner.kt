package com.example.morgenbriefing

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.util.Log
import org.json.JSONArray
import org.json.JSONException
import java.io.File
import java.io.IOException
import java.util.Calendar

internal object TablettenAlarmPlaner {
    private const val TAG = "TablettenAlarmPlaner"
    private const val PREFERENCES = "tabletten_alarm_settings"
    private const val KEY_RINGTONE_URI = "ringtone_uri"

    fun exakteAlarmeErlaubt(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        return alarmManager.canScheduleExactAlarms()
    }

    fun planen(context: Context, id: Long, name: String, stunde: Int, minute: Int): Boolean {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pendingIntent = pendingIntent(
            context = context,
            id = id,
            name = name,
            stunde = stunde,
            minute = minute,
            flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        if (!exakteAlarmeErlaubt(context)) {
            alarmManager.cancel(pendingIntent)
            return false
        }

        return try {
            alarmManager.setExactAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                nextAlarmTime(System.currentTimeMillis(), stunde, minute),
                pendingIntent
            )
            true
        } catch (error: SecurityException) {
            alarmManager.cancel(pendingIntent)
            Log.e(TAG, "Exact alarm permission was denied while scheduling reminder $id", error)
            false
        }
    }

    fun loeschen(context: Context, id: Long) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            id.toInt(),
            Intent(context, TablettenAlarmReceiver::class.java),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pendingIntent != null) {
            alarmManager.cancel(pendingIntent)
            pendingIntent.cancel()
        }
    }

    fun alleGespeichertenPlanen(context: Context) {
        val file = File(context.filesDir, "tabletten.json")
        if (!file.exists()) return

        try {
            val stored = JSONArray(file.readText(Charsets.UTF_8))
            for (index in 0 until stored.length()) {
                val pill = stored.getJSONObject(index)
                if (
                    pill.optString("status") == TablettenStatus.AKTIV.name &&
                    pill.optBoolean("erinnerungAktiv", true)
                ) {
                    planen(
                        context = context,
                        id = pill.getLong("id"),
                        name = pill.getString("name"),
                        stunde = pill.optInt("stunde", 8),
                        minute = pill.optInt("minute", 0)
                    )
                }
            }
        } catch (error: IOException) {
            Log.e(TAG, "Could not read saved medication reminders", error)
        } catch (error: JSONException) {
            Log.e(TAG, "Saved medication reminders are not valid JSON", error)
        }
    }

    fun gespeicherterKlingelton(context: Context): Uri? =
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .getString(KEY_RINGTONE_URI, null)
            ?.let(Uri::parse)

    fun klingeltonSpeichern(context: Context, uri: Uri?) {
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_RINGTONE_URI, uri?.toString())
            .apply()
    }

    fun alarmKlingelton(context: Context): Uri? =
        gespeicherterKlingelton(context)
            ?: RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)

    internal fun nextAlarmTime(nowMillis: Long, stunde: Int, minute: Int): Long {
        val now = Calendar.getInstance().apply { timeInMillis = nowMillis }
        val target = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, stunde)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (!after(now)) add(Calendar.DAY_OF_YEAR, 1)
        }
        return target.timeInMillis
    }

    private fun pendingIntent(
        context: Context,
        id: Long,
        name: String,
        stunde: Int,
        minute: Int,
        flags: Int
    ): PendingIntent = PendingIntent.getBroadcast(
        context,
        id.toInt(),
        Intent(context, TablettenAlarmReceiver::class.java).apply {
            putExtra(TablettenAlarmReceiver.EXTRA_ID, id)
            putExtra(TablettenAlarmReceiver.EXTRA_NAME, name)
            putExtra(TablettenAlarmReceiver.EXTRA_HOUR, stunde)
            putExtra(TablettenAlarmReceiver.EXTRA_MINUTE, minute)
        },
        flags
    )
}
