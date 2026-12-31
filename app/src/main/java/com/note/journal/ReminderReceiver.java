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
import java.util.Calendar;
import java.util.Map;

public class ReminderReceiver extends BroadcastReceiver {
    private static final String CHANNEL_ID = "note_reminders";
    private static final String PREFS = "note_reminders";

    @Override public void onReceive(Context context, Intent intent) {
        if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
            restoreReminders(context);
            return;
        }

        String title = intent.getStringExtra("title");
        String message = intent.getStringExtra("message");
        String id = intent.getStringExtra("id");
        String repeat = validRepeat(intent.getStringExtra("repeat"));
        long scheduledAt = intent.getLongExtra("atMillis", System.currentTimeMillis());
        int repeatDay = intent.getIntExtra("repeatDay", dayOfMonth(scheduledAt));

        Intent open = new Intent(context, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        if (id != null) open.putExtra("note_id", id);
        PendingIntent content = PendingIntent.getActivity(
            context, id == null ? 0 : id.hashCode(), open,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
            ? new Notification.Builder(context, CHANNEL_ID)
            : new Notification.Builder(context);
        Notification notification = builder
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title == null || title.isEmpty() ? context.getString(R.string.app_name) : title)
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

        if (id == null) return;
        if (!"none".equals(repeat)) {
            scheduleNext(context, id, title, message, repeat, scheduledAt, repeatDay);
        } else {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().remove(id).apply();
        }
    }

    private String validRepeat(String repeat) {
        return "daily".equals(repeat) || "weekly".equals(repeat) || "monthly".equals(repeat)
            ? repeat : "none";
    }

    private int dayOfMonth(long millis) {
        Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(millis);
        return calendar.get(Calendar.DAY_OF_MONTH);
    }

    private long nextOccurrence(long baseMillis, String repeat, int preferredDay, long now) {
        Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(baseMillis);
        if (preferredDay < 1 || preferredDay > 31) preferredDay = calendar.get(Calendar.DAY_OF_MONTH);
        int guard = 0;
        while (calendar.getTimeInMillis() <= now && guard++ < 12000) {
            if ("daily".equals(repeat)) {
                calendar.add(Calendar.DAY_OF_YEAR, 1);
            } else if ("weekly".equals(repeat)) {
                calendar.add(Calendar.WEEK_OF_YEAR, 1);
            } else if ("monthly".equals(repeat)) {
                calendar.set(Calendar.DAY_OF_MONTH, 1);
                calendar.add(Calendar.MONTH, 1);
                int lastDay = calendar.getActualMaximum(Calendar.DAY_OF_MONTH);
                calendar.set(Calendar.DAY_OF_MONTH, Math.min(preferredDay, lastDay));
            } else {
                return 0L;
            }
        }
        long next = calendar.getTimeInMillis();
        return next > now ? next : 0L;
    }

    private void scheduleNext(Context context, String id, String title, String message,
                              String repeat, long baseMillis, int preferredDay) {
        String safeRepeat = validRepeat(repeat);
        long nextAt = nextOccurrence(baseMillis, safeRepeat, preferredDay, System.currentTimeMillis());
        if (nextAt <= 0L) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(id).apply();
            return;
        }
        try {
            Intent reminder = new Intent(context, ReminderReceiver.class);
            reminder.putExtra("id", id);
            reminder.putExtra("title", title == null ? "Note" : title);
            reminder.putExtra("message", message == null ? "" : message);
            reminder.putExtra("repeat", safeRepeat);
            reminder.putExtra("atMillis", nextAt);
            reminder.putExtra("repeatDay", preferredDay);
            PendingIntent pending = PendingIntent.getBroadcast(
                context, id.hashCode(), reminder,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            AlarmManager alarms = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
            if (alarms == null) return;
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextAt, pending);

            String encodedTitle = Base64.encodeToString(
                (title == null ? "Note" : title).getBytes(StandardCharsets.UTF_8),
                Base64.NO_WRAP | Base64.URL_SAFE);
            String encodedMessage = Base64.encodeToString(
                (message == null ? "" : message).getBytes(StandardCharsets.UTF_8),
                Base64.NO_WRAP | Base64.URL_SAFE);
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(id, nextAt + "|" + encodedTitle + "|" + encodedMessage + "|" + safeRepeat + "|" + preferredDay)
                .apply();
        } catch (Exception ignored) {}
    }

    private void restoreReminders(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        Map<String, ?> values = prefs.getAll();
        AlarmManager alarms = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarms == null) return;
        SharedPreferences.Editor cleanup = prefs.edit();
        long now = System.currentTimeMillis();
        for (Map.Entry<String, ?> entry : values.entrySet()) {
            if (!(entry.getValue() instanceof String)) continue;
            try {
                String[] parts = ((String) entry.getValue()).split("\\|", 5);
                if (parts.length < 3) { cleanup.remove(entry.getKey()); continue; }
                long at = Long.parseLong(parts[0]);
                String repeat = parts.length >= 4 ? validRepeat(parts[3]) : "none";
                int preferredDay = parts.length >= 5 ? Integer.parseInt(parts[4]) : dayOfMonth(at);
                if (preferredDay < 1 || preferredDay > 31) preferredDay = dayOfMonth(at);
                if (at <= now) {
                    if ("none".equals(repeat)) { cleanup.remove(entry.getKey()); continue; }
                    at = nextOccurrence(at, repeat, preferredDay, now);
                    if (at <= 0L) { cleanup.remove(entry.getKey()); continue; }
                }
                String title = new String(Base64.decode(parts[1], Base64.NO_WRAP | Base64.URL_SAFE), StandardCharsets.UTF_8);
                String message = new String(Base64.decode(parts[2], Base64.NO_WRAP | Base64.URL_SAFE), StandardCharsets.UTF_8);
                Intent reminder = new Intent(context, ReminderReceiver.class);
                reminder.putExtra("id", entry.getKey());
                reminder.putExtra("title", title);
                reminder.putExtra("message", message);
                reminder.putExtra("repeat", repeat);
                reminder.putExtra("atMillis", at);
                reminder.putExtra("repeatDay", preferredDay);
                PendingIntent pending = PendingIntent.getBroadcast(
                    context, entry.getKey().hashCode(), reminder,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
                alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending);
                cleanup.putString(entry.getKey(), at + "|" + parts[1] + "|" + parts[2] + "|" + repeat + "|" + preferredDay);
            } catch (Exception e) {
                cleanup.remove(entry.getKey());
            }
        }
        cleanup.apply();
    }
}
