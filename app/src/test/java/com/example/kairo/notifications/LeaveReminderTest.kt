package com.example.kairo.notifications

import org.junit.Assert.assertEquals
import org.junit.Test

class LeaveReminderTest {
    private val min = 60_000L
    private val legs = longArrayOf(6 * min, 36 * min, 4 * min) // walk, train, walk

    @Test
    fun `picks the leg in progress and when it started`() {
        assertEquals(0 to 0L, LeaveReminder.currentLeg(0, legs))
        assertEquals(0 to 0L, LeaveReminder.currentLeg(5 * min, legs))
        assertEquals(1 to 6 * min, LeaveReminder.currentLeg(6 * min, legs))
        assertEquals(2 to 42 * min, LeaveReminder.currentLeg(45 * min, legs))
    }

    @Test
    fun `stays on the first leg before leaving and the last leg after it ends`() {
        assertEquals(0 to 0L, LeaveReminder.currentLeg(-5, legs))
        assertEquals(2 to 42 * min, LeaveReminder.currentLeg(99 * min, legs))
    }
}
