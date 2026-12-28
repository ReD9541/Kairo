package com.example.kairo.notifications

import com.example.kairo.domain.model.ScheduleItem
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar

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
    fun `reminds about every trip ahead that hasn't been announced`() {
        fun to(at: Long) = ScheduleItem.TransitTo("to$at", "", at, at + min, "Home", "Work", min, planTime = at)
        val back = ScheduleItem.TransitHome("back", "", 90 * min, 99 * min, "Work", "Home", min, planTime = 90 * min)
        val items = listOf(to(10 * min), to(50 * min), ScheduleItem.MorningRoutine("m", startTime = 60 * min, endTime = 70 * min), back)
        assertEquals(listOf(items[1], back), LeaveReminder.toRemind(items, emptySet(), 20 * min))
        assertEquals(listOf(back), LeaveReminder.toRemind(items, setOf("Home|Work|${50 * min}"), 20 * min))
    }

    @Test
    fun `next morning is always ahead, at 3`() {
        val three = Calendar.getInstance().apply { set(2026, 11, 14, 3, 0, 0); set(Calendar.MILLISECOND, 0) }
        assertEquals(three.timeInMillis, DayRefresh.nextMorning(three.timeInMillis - 1))
        val next = (three.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, 1) }.timeInMillis
        assertEquals(next, DayRefresh.nextMorning(three.timeInMillis))
    }

    @Test
    fun `stays on the first leg before leaving and the last leg after it ends`() {
        assertEquals(0 to 0L, LeaveReminder.currentLeg(-5, legs))
        assertEquals(2 to 42 * min, LeaveReminder.currentLeg(99 * min, legs))
    }
}
