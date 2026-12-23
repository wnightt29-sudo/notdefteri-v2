package com.kisisel.notdefteri

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val noteId = intent.getStringExtra(EXTRA_NOTE_ID) ?: "note"
        val title = intent.getStringExtra(EXTRA_TITLE) ?: "Not Hatırlatıcısı"
        val body = intent.getStringExtra(EXTRA_BODY) ?: "Planlanmış not zamanı geldi."

        showFullScreenAlarm(context, noteId, title, body)
    }

    companion object {
        const val CHANNEL_ID = "not_defteri_alarm_channel_v3"
        const val EXTRA_NOTE_ID = "extra_note_id"
        const val EXTRA_OPEN_NOTE_ID = "extra_open_note_id"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_BODY = "extra_body"

        fun ensureChannel(nm: NotificationManager) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                val attrs = AudioAttributes.Builder()
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .build()
                val ch = NotificationChannel(
                    CHANNEL_ID,
                    "Not Alarmları (Tam Ekran)",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Sesli ve tam ekran not hatırlatıcıları"
                    enableVibration(true)
                    vibrationPattern = longArrayOf(0, 500, 300, 500)
                    setSound(soundUri, attrs)
                }
                nm.createNotificationChannel(ch)
            }
        }

        fun showFullScreenAlarm(context: Context, noteId: String, title: String, body: String) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            ensureChannel(nm)

            // Full-screen alarm ekranı (ses çalar + notu tek dokunuşla açar)
            val fullScreenIntent = Intent(context, AlarmActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_NOTE_ID, noteId)
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_BODY, body)
            }
            val fullScreenPi = PendingIntent.getActivity(
                context,
                noteId.hashCode() + 1,
                fullScreenIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            // Bildirime dokunulursa doğrudan ilgili notu açar
            val openNoteIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(EXTRA_OPEN_NOTE_ID, noteId)
            }
            val openNotePi = PendingIntent.getActivity(
                context,
                noteId.hashCode(),
                openNoteIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle(title.ifBlank { "Not Hatırlatıcısı" })
                .setContentText(body.ifBlank { "Alarm zamanı geldi." }.take(140))
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setAutoCancel(true)
                .setContentIntent(openNotePi)
                .setFullScreenIntent(fullScreenPi, true)
                .build()

            nm.notify(noteId.hashCode(), notification)
        }

        fun showNotification(context: Context, notifId: Int, title: String, body: String) {
            showFullScreenAlarm(context, "test_$notifId", title, body)
        }

        fun schedule(context: Context, note: NoteItem, triggerAtMillis: Long) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            ensureChannel(nm)

            val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val intent = Intent(context, AlarmReceiver::class.java).apply {
                putExtra(EXTRA_NOTE_ID, note.id)
                putExtra(EXTRA_TITLE, note.title.ifBlank { "Not Hatırlatıcısı" })
                putExtra(EXTRA_BODY, note.body)
            }
            val pi = PendingIntent.getBroadcast(
                context,
                note.id.hashCode(),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            // setAlarmClock en güvenilir alarm API'sidir: kilitli/uyku modunda bile tam saatinde çalar
            val showIntent = PendingIntent.getActivity(
                context,
                note.id.hashCode() + 2,
                Intent(context, MainActivity::class.java).apply {
                    putExtra(EXTRA_OPEN_NOTE_ID, note.id)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            try {
                val info = AlarmManager.AlarmClockInfo(triggerAtMillis, showIntent)
                am.setAlarmClock(info, pi)
            } catch (_: SecurityException) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
                } else {
                    am.set(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
                }
            }
        }

        fun cancel(context: Context, noteId: String) {
            val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val intent = Intent(context, AlarmReceiver::class.java)
            val pi = PendingIntent.getBroadcast(
                context,
                noteId.hashCode(),
                intent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
            if (pi != null) {
                am.cancel(pi)
                pi.cancel()
            }
        }
    }
}
