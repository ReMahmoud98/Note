package com.note.journal.nativeapp

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Base64
import com.note.journal.ReminderReceiver
import java.nio.charset.StandardCharsets
import java.util.Calendar

object NativeReminderScheduler {
    private const val PREFS = "note_reminders"

    fun schedule(
        context: Context,
        noteId: String,
        title: String,
        message: String,
        atMillis: Long,
        repeat: String
    ): Boolean {
        if (noteId.isBlank() || atMillis <= System.currentTimeMillis()) return false
        val safeRepeat = repeat.takeIf { it in setOf("none", "daily", "weekly", "monthly") } ?: "none"
        val repeatDay = Calendar.getInstance().apply { timeInMillis = atMillis }
            .get(Calendar.DAY_OF_MONTH)
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            putExtra("id", noteId)
            putExtra("title", title)
            putExtra("message", message)
            putExtra("repeat", safeRepeat)
            putExtra("atMillis", atMillis)
            putExtra("repeatDay", repeatDay)
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            noteId.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val alarms = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return false
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pendingIntent)
            } else {
                alarms.set(AlarmManager.RTC_WAKEUP, atMillis, pendingIntent)
            }
            val encodedTitle = Base64.encodeToString(
                title.toByteArray(StandardCharsets.UTF_8),
                Base64.NO_WRAP or Base64.URL_SAFE
            )
            val encodedMessage = Base64.encodeToString(
                message.toByteArray(StandardCharsets.UTF_8),
                Base64.NO_WRAP or Base64.URL_SAFE
            )
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(
                    noteId,
                    listOf(atMillis, encodedTitle, encodedMessage, safeRepeat, repeatDay).joinToString("|")
                )
                .apply()
            true
        }.getOrDefault(false)
    }

    fun cancel(context: Context, noteId: String) {
        if (noteId.isBlank()) return
        runCatching {
            val intent = Intent(context, ReminderReceiver::class.java)
            val pending = PendingIntent.getBroadcast(
                context,
                noteId.hashCode(),
                intent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
            if (pending != null) {
                (context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager)?.cancel(pending)
                pending.cancel()
            }
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .remove(noteId)
            .apply()
    }
}
