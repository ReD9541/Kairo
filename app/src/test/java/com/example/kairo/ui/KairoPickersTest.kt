package com.example.kairo.ui

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class KairoPickersTest {
    private val original = TimeZone.getDefault()
    @After fun restore() = TimeZone.setDefault(original)

    private fun local(y: Int, m: Int, d: Int, h: Int) = Calendar.getInstance().apply { clear(); set(y, m, d, h, 0) }.timeInMillis
    private fun day(ms: Long) = Calendar.getInstance().apply { timeInMillis = ms }.let {
        Triple(it.get(Calendar.YEAR), it.get(Calendar.MONTH), it.get(Calendar.DAY_OF_MONTH))
    }

    @Test
    fun `a day survives the round trip through the picker's UTC dates`() {
        for (tz in listOf("Australia/Sydney", "America/Los_Angeles", "Pacific/Kiritimati")) {
            TimeZone.setDefault(TimeZone.getTimeZone(tz))
            // Includes Sydney's daylight-saving start (4 Oct 2026) and the small hours, where off-by-one bugs live.
            for ((y, m, d) in listOf(Triple(2026, 11, 14), Triple(2026, 9, 4), Triple(2026, 11, 31))) {
                for (h in listOf(0, 1, 12, 23)) {
                    assertEquals("$tz $y-$m-$d $h:00", Triple(y, m, d), day(utcMidnightToLocalNoon(localDayToUtcMidnight(local(y, m, d, h)))))
                }
            }
        }
    }
}
