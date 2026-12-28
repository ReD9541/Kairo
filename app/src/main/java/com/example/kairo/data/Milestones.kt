package com.example.kairo.data

import android.content.Context
import com.example.kairo.data.remote.ICalDataSource
import com.example.kairo.domain.model.*
import com.example.kairo.viewmodel.Milestone
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Reading and changing milestones, for the list, the planner and the day's "step done". */
object Milestones {
    private const val DAY = 86_400_000L

    fun format(millis: Long): String = SimpleDateFormat("MMM dd, yyyy", Locale.getDefault()).format(Date(millis))

    /** The iPhone writes English month names, so those are tried first. */
    fun parse(text: String): Long? = if (text.isBlank()) null else
        runCatching { SimpleDateFormat("MMM dd, yyyy", Locale.US).parse(text)?.time }.getOrNull()
            ?: runCatching { SimpleDateFormat("MMM dd, yyyy", Locale.getDefault()).parse(text)?.time }.getOrNull()

    private inline fun <reified T> decode(json: String?, or: T): T = runCatching { Json.decodeFromString<T>(json!!) }.getOrDefault(or)

    suspend fun custom(p: PreferencesManager): List<Milestone> = decode(p.customMilestonesFlow.firstOrNull(), emptyList())
    suspend fun completed(p: PreferencesManager): Set<String> = decode<List<String>>(p.completedMilestonesFlow.firstOrNull(), emptyList()).toSet()
    suspend fun starred(p: PreferencesManager): Set<String> = decode<List<String>>(p.mainGoalMilestonesFlow.firstOrNull(), emptyList()).toSet()
    suspend fun setCompleted(p: PreferencesManager, ids: Set<String>) = p.saveCompletedMilestones(Json.encodeToString(ids.toList()))

    private suspend fun college(p: PreferencesManager): List<CalendarEvent> {
        val url = p.collegeCalendarUrlFlow.firstOrNull().orEmpty()
        return if (url.isBlank()) emptyList() else ICalDataSource().fetchEvents(url)
    }

    /** Your own milestones, and what's in the college calendar from last week to four weeks ahead. */
    suspend fun all(context: Context, events: List<CalendarEvent>? = null): List<Milestone> {
        val p = PreferencesManager(context)
        val done = completed(p)
        val stars = starred(p)
        val now = System.currentTimeMillis()
        val fromCollege = (events ?: college(p))
            .filter { it.startTime in (now - 7 * DAY)..(now + 28 * DAY) }
            // Assignments, not every lecture; anything you starred or ticked stays.
            .filter { it.isAssignmentOrDeadline() || "${it.id}" in stars || "${it.id}" in done }
            .sortedBy { it.startTime }
            .map { Milestone("${it.id}", it.title, format(it.startTime)) }
        return (fromCollege + custom(p)).map { it.copy(isCompleted = it.id in done, isMainGoal = it.id in stars) }
    }

    /** The unfinished milestones to work on: your own, assignments still to come, and anything you gave a priority or steps. */
    suspend fun goals(context: Context): List<Goal> {
        val p = PreferencesManager(context)
        val extras = Extras(context)
        val events = college(p)
        val work = extras.work
        val stars = starred(p)
        val today = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
        val coming = events.filter { it.isAssignmentOrDeadline() && it.startTime >= today }.map { "${it.id}" }.toSet()
        return all(context, events)
            .filter { !it.isCompleted && (it.isCustom || it.id in coming || it.id in work || it.id in stars) }
            .map { Goal(it.id, it.title, extras.priority(it.id, stars), work[it.id]?.steps.orEmpty(), parse(it.dateStr)?.let { d -> d + DAY }) }
    }

    /** High priority is the star, which every Kairo shares. */
    suspend fun setPriority(context: Context, id: String, priority: Priority) {
        val p = PreferencesManager(context)
        val extras = Extras(context)
        val stars = starred(p)
        val own = extras.work[id] ?: Work()
        if (priority.ordinal != own.priority) extras.work = extras.work + (id to own.copy(priority = priority.ordinal))
        val wanted = if (priority == Priority.HIGH) stars + id else stars - id
        if (wanted != stars) p.saveMainGoalMilestones(Json.encodeToString(wanted.toList()))
    }

    /** True when this ticked the whole milestone off. */
    suspend fun setSteps(context: Context, id: String, steps: List<Step>): Boolean {
        val extras = Extras(context)
        extras.work = extras.work + (id to (extras.work[id] ?: Work()).copy(steps = steps))
        if (steps.isEmpty() || !steps.all { it.done }) return false
        val p = PreferencesManager(context)
        setCompleted(p, completed(p) + id)
        return true
    }
}
