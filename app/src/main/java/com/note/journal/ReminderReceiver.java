package com.note.journal;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.util.Map;

public class ReminderReceiver extends BroadcastReceiver {
    private static final String CHANNEL_ID = "note_reminders";

    @Override public void onReceive(Context context, Intent intent) {
        if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
            restoreReminders(context);
            return;
        }

        String title = intent.getStringExtra("title");
        String message = intent.getStringExtra("message");
        String id = intent.getStringExtra("id");
        Intent open = new Intent(context, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent content = PendingIntent.getActivity(
            context, id == null ? 0 : id.hashCode(), open,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
            ? new Notification.Builder(context, CHANNEL_ID)
            : new Notification.Builder(context);
        Notification notification = builder
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title == null || title.isEmpty() ? "Note" : title)
            .setContentText(message == null ? "" : message)
            .setStyle(new Notification.BigTextStyle().bigText(message == null ? "" : message))
            .setContentIntent(content)
            .setAutoCancel(true)
            .build();

        try {
            NotificationManager manager =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (manager != null && manager.areNotificationsEnabled()) {
                manager.notify(id == null ? (int) System.currentTimeMillis() : id.hashCode(), notification);
            }
        } catch (SecurityException ignored) {}
        if (id != null) {
            context.getSharedPreferences("note_reminders", Context.MODE_PRIVATE)
                .edit().remove(id).apply();
        }
    }

    private void restoreReminders(Context context) {
        SharedPreferences prefs = context.getSharedPreferences("note_reminders", Context.MODE_PRIVATE);
        Map<String, ?> values = prefs.getAll();
        AlarmManager alarms = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarms == null) return;
        SharedPreferences.Editor cleanup = prefs.edit();
        long now = System.currentTimeMillis();
        for (Map.Entry<String, ?> entry : values.entrySet()) {
            if (!(entry.getValue() instanceof String)) continue;
            try {
                String[] parts = ((String) entry.getValue()).split("\\|", 3);
                if (parts.length != 3) { cleanup.remove(entry.getKey()); continue; }
                long at = Long.parseLong(parts[0]);
                if (at <= now) { cleanup.remove(entry.getKey()); continue; }
                String title = new String(Base64.decode(parts[1], Base64.NO_WRAP | Base64.URL_SAFE), StandardCharsets.UTF_8);
                String message = new String(Base64.decode(parts[2], Base64.NO_WRAP | Base64.URL_SAFE), StandardCharsets.UTF_8);
                Intent reminder = new Intent(context, ReminderReceiver.class);
                reminder.putExtra("id", entry.getKey());
                reminder.putExtra("title", title);
                reminder.putExtra("message", message);
                PendingIntent pending = PendingIntent.getBroadcast(
                    context, entry.getKey().hashCode(), reminder,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
                alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending);
            } catch (Exception e) {
                cleanup.remove(entry.getKey());
            }
        }
        cleanup.apply();
    }
}
