package com.example.kairo.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class PhaseTimelineTest {
    private val hour = 3_600_000L
    private val midnight = 1_000_000_000_000L

    @Test
    fun `groups by hours since the day's midnight`() {
        assertEquals(DayPhase.MORNING, phaseOf(midnight + 7 * hour, midnight))
        assertEquals(DayPhase.AFTERNOON, phaseOf(midnight + 12 * hour, midnight))
        assertEquals(DayPhase.EVENING, phaseOf(midnight + 17 * hour, midnight))
        // A wind-down that runs past midnight is still the evening of this day, not tomorrow's morning.
        assertEquals(DayPhase.EVENING, phaseOf(midnight + 24 * hour + 30 * 60_000L, midnight))
    }

    @Test
    fun `formats durations`() {
        assertEquals("45 min", formatDuration(45 * 60_000L))
        assertEquals("2 h", formatDuration(120 * 60_000L))
        assertEquals("1 h 15", formatDuration(75 * 60_000L))
    }

    @Test
    fun `places moments on the 24 hour ring clockwise from midnight`() {
        assertEquals(0f, ringAngle(midnight, midnight), 0.001f)
        assertEquals(90f, ringAngle(midnight + 6 * hour, midnight), 0.001f)
        assertEquals(180f, ringAngle(midnight + 12 * hour, midnight), 0.001f)
        assertEquals(255f, ringAngle(midnight + 17 * hour, midnight), 0.001f)
        // Anything outside the day is pinned to its ends, so a late wind-down never wraps onto the morning.
        assertEquals(360f, ringAngle(midnight + 25 * hour, midnight), 0.001f)
        assertEquals(0f, ringAngle(midnight - hour, midnight), 0.001f)
    }

    @Test
    fun `counts down in rounded-up minutes`() {
        assertEquals("14m", ringMinutes(13 * 60_000L + 1))
        assertEquals("1h 5m", ringMinutes(65 * 60_000L))
        assertEquals("1m", ringMinutes(1))
    }
}
