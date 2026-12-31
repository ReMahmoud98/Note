package com.note.journal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Calendar;
import java.util.TimeZone;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

public class ReminderScheduleTest {
    private TimeZone previousTimeZone;

    @Before public void useUtcForStableTests() {
        previousTimeZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
    }

    @After public void restoreTimeZone() {
        if (previousTimeZone != null) TimeZone.setDefault(previousTimeZone);
    }

    private long at(int year, int month, int day, int hour, int minute) {
        Calendar calendar = Calendar.getInstance();
        calendar.clear();
        calendar.set(year, month - 1, day, hour, minute, 0);
        return calendar.getTimeInMillis();
    }

    private void assertDate(long millis, int year, int month, int day, int hour, int minute) {
        Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(millis);
        assertEquals(year, calendar.get(Calendar.YEAR));
        assertEquals(month, calendar.get(Calendar.MONTH) + 1);
        assertEquals(day, calendar.get(Calendar.DAY_OF_MONTH));
        assertEquals(hour, calendar.get(Calendar.HOUR_OF_DAY));
        assertEquals(minute, calendar.get(Calendar.MINUTE));
    }

    @Test public void invalidRepeatFallsBackToNone() {
        assertEquals("none", ReminderSchedule.validRepeat(null));
        assertEquals("none", ReminderSchedule.validRepeat("hourly"));
        assertEquals("weekly", ReminderSchedule.validRepeat("weekly"));
    }

    @Test public void dailyRepeatsAtSameLocalTime() {
        long first = at(2026, 6, 10, 8, 25);
        long next = ReminderSchedule.nextOccurrence(first, "daily", 10, first + 1000);
        assertDate(next, 2026, 6, 11, 8, 25);
    }

    @Test public void weeklyRepeatsAfterSevenDays() {
        long first = at(2026, 6, 10, 8, 25);
        long next = ReminderSchedule.nextOccurrence(first, "weekly", 10, first + 1000);
        assertDate(next, 2026, 6, 17, 8, 25);
    }

    @Test public void monthlyRepeatRetainsDayAcrossShortMonth() {
        long january = at(2026, 1, 31, 9, 15);
        long february = ReminderSchedule.nextOccurrence(january, "monthly", 31, january + 1000);
        assertDate(february, 2026, 2, 28, 9, 15);

        long march = ReminderSchedule.nextOccurrence(february, "monthly", 31, february + 1000);
        assertDate(march, 2026, 3, 31, 9, 15);
    }

    @Test public void monthlyRepeatHandlesLeapFebruary() {
        long january = at(2028, 1, 31, 7, 0);
        long next = ReminderSchedule.nextOccurrence(january, "monthly", 31, january + 1000);
        assertDate(next, 2028, 2, 29, 7, 0);
    }

    @Test public void futureReminderIsNotMoved() {
        long future = at(2026, 6, 10, 8, 25);
        long next = ReminderSchedule.nextOccurrence(future, "daily", 10, future - 1000);
        assertEquals(future, next);
    }

    @Test public void oneTimeReminderDoesNotRepeat() {
        long past = at(2026, 6, 10, 8, 25);
        assertEquals(0L, ReminderSchedule.nextOccurrence(past, "none", 10, past + 1000));
        assertTrue(ReminderSchedule.dayOfMonth(past) == 10);
    }
}
