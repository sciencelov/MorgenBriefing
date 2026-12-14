package com.example.morgenbriefing

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar

class TablettenAlarmPlanerTest {

    @Test
    fun `next alarm is today when the selected time is still ahead`() {
        val now = calendarAt(2026, Calendar.DECEMBER, 14, 7, 30)

        val result = TablettenAlarmPlaner.nextAlarmTime(now.timeInMillis, 8, 0)

        assertEquals(calendarAt(2026, Calendar.DECEMBER, 14, 8, 0).timeInMillis, result)
    }

    @Test
    fun `next alarm is tomorrow when the selected time has passed`() {
        val now = calendarAt(2026, Calendar.DECEMBER, 14, 8, 0)

        val result = TablettenAlarmPlaner.nextAlarmTime(now.timeInMillis, 8, 0)

        assertEquals(calendarAt(2026, Calendar.DECEMBER, 15, 8, 0).timeInMillis, result)
    }

    private fun calendarAt(year: Int, month: Int, day: Int, hour: Int, minute: Int): Calendar =
        Calendar.getInstance().apply {
            set(year, month, day, hour, minute, 0)
            set(Calendar.MILLISECOND, 0)
        }
}
