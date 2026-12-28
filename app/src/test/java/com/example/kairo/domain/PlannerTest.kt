package com.example.kairo.domain

import com.example.kairo.data.Road
import com.example.kairo.domain.model.*
import com.example.kairo.domain.planner.PlanSettings
import com.example.kairo.domain.planner.Planner
import com.example.kairo.domain.planner.Tweaks
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.util.Calendar

class PlannerTest {
    private val day = Calendar.getInstance().apply { set(2026, 11, 14, 12, 0, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
    private fun at(h: Int, m: Int = 0) = Calendar.getInstance().apply { timeInMillis = day; set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, m) }.timeInMillis
    private val past = day - 10 * 86_400_000L
    private fun drive(from: String, to: String, time: Long, macro: String) = Road.trip(from, to, time, macro, 30 * 60_000L, if (to == "1 Home St") 0 else 5 * 60_000L, 12.0)

    private fun plan(events: List<CalendarEvent> = emptyList(), goals: List<Goal> = emptyList(), tweaks: Tweaks = Tweaks(), now: Long = past, late: Int = 0) = runBlocking {
        Planner(PlanSettings(home = "1 Home St", tweaks = tweaks, drives = true, late = late), day, now, goals) { a, b, t, m -> drive(a, b, t, m) }.build(events)
    }
    private fun List<ScheduleItem>.study() = filterIsInstance<ScheduleItem.DeepStudy>()
    private fun assertNoOverlap(items: List<ScheduleItem>) = items.zipWithNext().forEach { (a, b) -> assertTrue("${a.title} runs into ${b.title}", a.endTime <= b.startTime) }

    @Test fun `a free day has three study blocks, meals near mealtimes and free time`() {
        val items = plan().items
        assertEquals(3, items.study().size)
        assertEquals(listOf("Study"), items.study().map { it.title }.distinct())
        assertTrue(items.first { it.title == "Lunch" }.startTime in at(11, 45)..at(14))
        assertTrue(items.first { it.title == "Dinner" }.startTime in at(18)..at(20))
        assertTrue(items.any { it.title == "Free time" })
        assertNoOverlap(items)
    }

    @Test fun `trips surround an event, with parking on the way there only`() {
        val items = plan(listOf(CalendarEvent(1, "Work shift", at(9), at(17), "Office"))).items
        val to = items.filterIsInstance<ScheduleItem.TransitTo>().single()
        assertEquals(at(8, 25), to.startTime)
        assertEquals(listOf("Car", "Walk"), to.legs.map { it.transportationType })
        assertEquals("Work shift", to.purpose)
        assertEquals(listOf("Car"), items.filterIsInstance<ScheduleItem.TransitHome>().single().legs.map { it.transportationType })
        assertTrue(items.study().size < 3)
        assertNoOverlap(items)
    }

    @Test fun `high priority gets the first block and steps are taken in order`() {
        val goals = listOf(Goal("a", "Essay", Priority.LOW), Goal("b", "Exam", Priority.HIGH, Work.split(4)), Goal("c", "Parked", Priority.OFF))
        val study = plan(goals = goals).items.study()
        assertEquals("b", study.first().goalId)
        assertEquals(goals[1].steps[0].id, study.first().stepId)
        assertTrue(study.none { it.goalId == "c" })
        assertEquals(study.mapNotNull { it.stepId }.distinct(), study.mapNotNull { it.stepId })
    }

    @Test fun `skipping leaves the time free and finishing early moves the next thing up`() {
        val first = plan().items.study().first()
        val skipped = plan(tweaks = Tweaks(skipped = listOf(Tweaks.Span(first.startTime, first.endTime))), now = at(6)).items
        assertTrue(skipped.any { it.wasSkipped && it.startTime == first.startTime })
        val done = first.startTime + 20 * 60_000L
        val early = plan(tweaks = Tweaks(done = listOf(done)), now = at(6)).items
        assertEquals(done, early.study().first().endTime)
        assertNoOverlap(early)
    }

    @Test fun `a missed trip leaves later`() {
        val events = listOf(CalendarEvent(1, "Work shift", at(9), at(17), "Office"))
        val items = plan(events, tweaks = Tweaks(later = mapOf("transit_to_1" to at(9, 30))), now = at(6)).items
        assertEquals(at(9, 30), items.filterIsInstance<ScheduleItem.TransitTo>().single().startTime)
    }

    @Test fun `no plan is pretended for before the app was opened`() {
        val items = plan(tweaks = Tweaks(seen = at(14, 2)), now = at(14, 2)).items
        assertTrue(items.none { it.startTime < at(14, 5) })
    }

    @Test fun `running late during the day stretches what you are doing`() {
        val first = plan().items.study().first()
        val items = plan(tweaks = Tweaks(lateAt = first.startTime + 60_000L), now = first.startTime + 60_000L, late = 15).items
        assertEquals(first.endTime + 15 * 60_000L, items.study().first().endTime)
        assertNoOverlap(items)
    }

    @Test fun `settings of zero still finish`() {
        val items = runBlocking { Planner(PlanSettings(focus = 0, pause = 0, lunch = 0, dinner = 0, minStudy = 0, setup = 0, morning = 0), day, past) { _, _, _, _ -> null }.build(emptyList()) }.items
        assertNoOverlap(items)
    }
}
