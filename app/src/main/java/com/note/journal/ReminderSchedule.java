package com.note.journal;

import java.util.Calendar;

/**
 * Shared, deterministic reminder recurrence helpers.
 *
 * Calendar uses the device timezone so reminders retain their local wall-clock time.
 */
final class ReminderSchedule {
    private ReminderSchedule() {}

    static String validRepeat(String repeat) {
        return "daily".equals(repeat) || "weekly".equals(repeat) || "monthly".equals(repeat)
            ? repeat : "none";
    }

    static int dayOfMonth(long millis) {
        Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(millis);
        return calendar.get(Calendar.DAY_OF_MONTH);
    }

    static long nextOccurrence(long baseMillis, String repeat, int preferredDay, long now) {
        String safeRepeat = validRepeat(repeat);
        if ("none".equals(safeRepeat)) return 0L;

        Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(baseMillis);

        int day = preferredDay;
        if (day < 1 || day > 31) day = calendar.get(Calendar.DAY_OF_MONTH);

        int guard = 0;
        while (calendar.getTimeInMillis() <= now && guard++ < 12000) {
            if ("daily".equals(safeRepeat)) {
                calendar.add(Calendar.DAY_OF_YEAR, 1);
            } else if ("weekly".equals(safeRepeat)) {
                calendar.add(Calendar.WEEK_OF_YEAR, 1);
            } else {
                calendar.set(Calendar.DAY_OF_MONTH, 1);
                calendar.add(Calendar.MONTH, 1);
                int lastDay = calendar.getActualMaximum(Calendar.DAY_OF_MONTH);
                calendar.set(Calendar.DAY_OF_MONTH, Math.min(day, lastDay));
            }
        }

        long next = calendar.getTimeInMillis();
        return next > now ? next : 0L;
    }
}
