package com.example.kairo.domain.planner

import com.example.kairo.domain.model.*
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.Calendar

private const val MIN = 60_000L
private const val HOUR = 3_600_000L

/** The settings the planner works from. Lengths are in minutes. */
data class PlanSettings(
    val wake: String = "07:00", val sleep: String = "22:30",
    val home: String = "", val work: String = "", val college: String = "", val drives: Boolean = false,
    val focus: Long = 90, val pause: Long = 15, val morning: Long = 40, val unwind: Long = 35, val setup: Long = 15,
    val lunch: Long = 45, val dinner: Long = 60, val minStudy: Long = 35,
    val quickMeal: Boolean = false, val late: Int = 0,
    /** Study blocks on a free day. Hours spent at events bring it down. */
    val blocks: Int = 3,
    val tweaks: Tweaks = Tweaks()
)

/** [items] for the day, and the places no trip could be planned to. Not [complete] when a trip or a whole calendar is missing. */
data class DayPlan(val items: List<ScheduleItem>, val missed: List<String>, val complete: Boolean = missed.isEmpty())

/**
 * Builds a day: your events, the trips between them, and study, meals and rest in the gaps.
 * The same rules as the iPhone app: a few study blocks rather than back to back, meals near mealtimes, and free time.
 */
class Planner(
    private val settings: PlanSettings,
    /** Any moment on the day being planned. */
    private val day: Long,
    private val now: Long = System.currentTimeMillis(),
    /** Unfinished milestones, which the study blocks are shared between. */
    private val goals: List<Goal> = emptyList(),
    /** Study blocks already begun today, by their start. */
    private val begun: Map<Long, Pick> = emptyMap(),
    /** (from, to, time, "arr" or "dep") */
    private val commute: suspend (String, String, Long, String) -> CommuteResult?
) {
    private fun at(h: Int, m: Int, add: Int = 0): Long = Calendar.getInstance().apply {
        timeInMillis = day
        set(Calendar.HOUR_OF_DAY, h.coerceIn(0, 23)); set(Calendar.MINUTE, m.coerceIn(0, 59)); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        add(Calendar.DAY_OF_YEAR, add)
    }.timeInMillis

    val midnight = at(0, 0)
    private val nextMidnight = at(0, 0, 1)
    val isToday = now in midnight until nextMidnight

    fun clock(text: String, hour: Int, minute: Int): Long {
        val p = text.split(":").map { it.toIntOrNull() ?: 0 }
        return if (text.isBlank()) at(hour, minute) else at(p[0], p.getOrElse(1) { 0 })
    }

    private val CommuteResult.leave get() = legs.firstOrNull()?.departureTime?.let(::parseTfnswTime)
    private val CommuteResult.arrive get() = legs.lastOrNull()?.arrivalTime?.let(::parseTfnswTime)

    suspend fun build(events: List<CalendarEvent>): DayPlan {
        // "Running late" and "Quick meal" are about today only.
        val late = if (isToday) settings.late else 0
        val quick = isToday && settings.quickMeal
        val dinnerLength = (if (quick) 25 else settings.dinner) * MIN
        val tweaks = if (isToday) settings.tweaks else Tweaks()
        val wake = clock(settings.wake, 7, 0)
        // Late before the day is going moves the morning. Later on, only what you're doing now runs over.
        val over = if (late > 0 && tweaks.lateAt > wake + maxOf(settings.morning, 30) * MIN) late * MIN else 0L
        val overAt = tweaks.lateAt
        val start = wake + (if (over > 0) 0 else late * MIN)
        val nextWake = wake + (nextMidnight - midnight)
        var end = clock(settings.sleep, 22, 30)
        if (end < wake) end += 24 * HOUR

        val today = events.filter { it.startTime in midnight until nextMidnight }.sortedBy { it.startTime }
        val lastEnd = today.maxOfOrNull { it.endTime } ?: 0L
        if (lastEnd > end) end = minOf(nextWake, lastEnd + 2 * HOUR)

        val nine = at(21, 0)
        val workWords = Regex("Work|Shift|Class", RegexOption.IGNORE_CASE)
        val shift = today.firstOrNull { it.endTime >= nine || (it.startTime >= nine - 4 * HOUR && workWords.containsMatchIn(it.title)) }
        // Dinner and rest before a late shift belong in the hours right before it, not all day.
        val shiftStart = shift?.startTime ?: Long.MAX_VALUE
        val beforeShift = shift?.let { it.startTime - 3 * HOUR } ?: Long.MAX_VALUE

        val home = settings.home.ifBlank { "Home" }
        val work = settings.work.ifBlank { null }
        val college = settings.college.ifBlank { null }
        val list = today.map { e ->
            var out = e
            val place = e.location?.trim()
            if (place != null && (place.contains("Teams Meeting", true) || place.equals("Teams", true))) out = out.copy(location = home)
            if (out.location?.isBlank() == true) out = out.copy(location = null)
            if (over > 0 && e.startTime <= overAt && overAt < e.endTime) out = out.copy(endTime = e.endTime + over)   // the shift ran over
            // Driving home early means the shift ended early.
            tweaks.later["transit_home_${e.id}"]?.let { if (it >= e.startTime + MIN && it < out.endTime) out = out.copy(endTime = it) }
            out
        }
        fun nextPlace(i: Int) = list.drop(i + 1).firstOrNull { it.location != null }
        /** Whether you'd stay out before the next event rather than go home. */
        fun staysOut(i: Int): Boolean {
            val n = nextPlace(i) ?: return false
            return n.location != home && n.startTime - list[i].endTime < 3 * HOUR
        }

        // Ask for every trip of the day at once; the loop below then gets its answers from memory.
        // TfNSW allows 5 questions a second, so 4 are asked at a time.
        val asks = mutableListOf<Pair<Pair<String, String>, Pair<Long, String>>>()
        var place = home
        list.forEachIndexed { i, e ->
            val l = e.location ?: return@forEachIndexed
            if (l != place) { asks += (place to l) to (e.startTime to "arr"); place = l }
            if (l != home && !staysOut(i)) { asks += (l to home) to (e.endTime to "dep"); place = home }
        }
        coroutineScope {
            val gate = Semaphore(4)
            asks.map { (p, t) -> async { gate.withPermit { commute(p.first, p.second, t.first, t.second) } } }.awaitAll()
        }

        var items = mutableListOf<ScheduleItem>()
        val missed = mutableListOf<String>()
        place = home
        var busyUntil = start

        list.forEachIndexed { i, e ->
            val to = e.location
            if (to != null && to != place) {
                val name = "transit_to_${e.id}"
                var trip = commute(place, to, e.startTime, "arr")
                var leaveAfter = tweaks.later[name]
                // Late while getting ready means a later service, not the same one.
                val planned = trip?.leave
                if (leaveAfter == null && over > 0 && planned != null && overAt >= planned - 45 * MIN && overAt < planned) leaveAfter = planned + over
                leaveAfter?.let { trip = commute(place, to, it, "dep") ?: trip }
                val got = trip
                if (got != null && got.durationMillis > 0) {
                    val leave = got.leave ?: (e.startTime - got.durationMillis)
                    val arrive = got.arrive ?: e.startTime
                    val free = leave - maxOf(busyUntil, start)
                    if (place == home) {
                        val big = to == work || to == college || listOf("Work", "College", "Class").any { e.title.contains(it, true) }
                        if (free > 0) {
                            items += ScheduleItem.FocusBlock("get_ready_${e.id}", if (big) "Get ready" else "Quick prep",
                                leave - minOf((if (big) 45 else 15) * MIN, free), leave, listOf("Shower & dress", "Pack bag", "Grab essentials"))
                            busyUntil = leave
                        }
                    } else if (free > 0) {
                        items += ScheduleItem.FocusBlock("buffer_${e.id}", if (settings.drives) "Head to the car" else "Head to the stop",
                            leave - minOf(15 * MIN, free), leave, listOf(if (settings.drives) "Walk back to the car" else "Walk to transit stop"))
                        busyUntil = leave
                    }
                    items += ScheduleItem.TransitTo(name, "To " + to.substringBefore(',').take(24), leave, arrive, place, to,
                        maxOf(got.durationMillis, arrive - leave), got.legs, leaveAfter ?: e.startTime, if (leaveAfter == null) "arr" else "dep", e.title)
                    busyUntil = maxOf(busyUntil, arrive)
                } else missed += to
                place = to
            }

            val from = maxOf(e.startTime, busyUntil)
            if (e.endTime > from) {
                items += ScheduleItem.Event("event_${e.id}", e.title, from, e.endTime, e.location, e.description, e.id)
                busyUntil = maxOf(busyUntil, e.endTime)
            }

            // Stay out between close events instead of going home and straight back out.
            val here = e.location
            if (here != null && here != home && !staysOut(i)) {
                val next = nextPlace(i)
                val nextStart = next?.startTime ?: end
                val name = "transit_home_${e.id}"
                val trip = commute(here, home, maxOf(e.endTime, tweaks.later[name] ?: 0L), "dep")
                if (trip != null && trip.durationMillis > 0) {
                    val leave = trip.leave ?: e.endTime
                    val arrive = trip.arrive ?: (leave + trip.durationMillis)
                    items += ScheduleItem.TransitHome(name, "Home", leave, arrive, here, home,
                        maxOf(trip.durationMillis, arrive - leave), trip.legs, leave, "dep", "home")
                    busyUntil = arrive
                    val rest = if (next == null) settings.unwind * MIN else minOf(settings.unwind * MIN, maxOf(0L, nextStart - arrive))
                    if (rest >= 5 * MIN) {
                        items += ScheduleItem.Decompression("decompress_${e.id}", startTime = arrive, endTime = arrive + rest)
                        busyUntil = arrive + rest
                    }
                    place = home
                    if (next == null && busyUntil > end) end = busyUntil + 30 * MIN
                } else missed += home
            }
        }

        items.sortBy { it.startTime }
        val morning = maxOf(0L, (items.firstOrNull()?.startTime ?: end) - start)
        if (morning >= 10 * MIN && settings.morning > 0 && tweaks.seen < start + minOf(settings.morning * MIN, morning)) {
            items.add(0, ScheduleItem.MorningRoutine("morning_routine", "Morning routine", start, start + minOf(settings.morning * MIN, morning),
                listOf("Shower & hygiene", "Healthy breakfast", "Hydrate & plan day")))
        }
        items.sortBy { it.startTime }

        val windDown = maxOf(start, end - HOUR)
        val anchor = "day_end_anchor"
        val targets = items.toMutableList()
        if (targets.lastOrNull()?.let { it.endTime < windDown } != false) targets += ScheduleItem.FocusBlock(anchor, "", windDown, windDown)

        val noon = at(12, 0)
        val dinnerTime = at(18, 30)
        val shortest = settings.minStudy * MIN
        val prep = settings.setup * MIN
        val focus = maxOf(1L, settings.focus) * MIN
        val pause = maxOf(0L, settings.pause) * MIN
        // After a long day out there's little study left in you; a high priority still gets one block.
        val away = today.sumOf { it.endTime - it.startTime }
        val blocks = minOf(settings.blocks, maxOf(if (goals.any { it.priority == Priority.HIGH }) 1 else 0, settings.blocks - Math.round(away.toDouble() / (3 * HOUR)).toInt()))
        val share = Sharing(goals, midnight, if (isToday) begun else emptyMap(), if (isToday) now else 0)
        val out = mutableListOf<ScheduleItem>()
        var n = 0
        var studied = 0.0
        var hadLunch = false
        var hadDinner = false
        var cursor = start
        var last: ScheduleItem? = null

        // Finishing something seconds after it began leaves nothing worth showing.
        fun add(item: ScheduleItem) { if (item.endTime - item.startTime >= MIN) out += item }
        fun rest(id: String, title: String, a: Long, b: Long, note: String) = add(ScheduleItem.MicroBreak("${id}_${++n}", title, a, b, note))
        fun meal(id: String, title: String, a: Long, b: Long, type: String) = add(ScheduleItem.MealPrepAndEat("${id}_${++n}", title, a, b, type))
        /** Where a suggestion really ends: sooner if you finished early, later if you're running late. */
        fun ending(from: Long, to: Long, limit: Long): Long {
            var e = minOf(to, limit)
            (tweaks.done + tweaks.skipped.map { it.start }).filter { it > from && it < e }.minOrNull()?.let { e = it }
            if (over > 0 && from <= overAt && overAt < e) e = minOf(e + over, limit)
            return e
        }

        for (item in targets) {
            var t = cursor
            var fresh = true
            val gapEnd = item.startTime
            // Out between two events, rather than at your own desk.
            val isOut = last.let { (it is ScheduleItem.Event && it.location != null && it.location != home) || (it is ScheduleItem.TransitTo && it.destination != home) }
            // Home after half past nine: eat something light, then it's your evening. Only a high priority still asks for work.
            val homeLate = last?.let { it.endTime >= dinnerTime + 3 * HOUR } == true
            if (t < tweaks.seen) t = minOf(gapEnd, (tweaks.seen + 5 * MIN - 1) / (5 * MIN) * 5 * MIN)
            while (t < gapEnd) {
                val left = gapEnd - t
                val lunchNow = !hadLunch && (t >= noon - 15 * MIN || (t >= noon - HOUR && gapEnd <= noon + 30 * MIN)) && t < noon + 3 * HOUR
                val dinnerNow = !hadDinner && (homeLate || (t < shiftStart && (t >= beforeShift || (t >= dinnerTime - 30 * MIN && t < dinnerTime + 3 * HOUR))))
                val skip = tweaks.skipped.firstOrNull { it.start <= t && t < it.end }
                if (skip != null) {
                    if (lunchNow) hadLunch = true else if (dinnerNow) hadDinner = true
                    val e = minOf(skip.end, gapEnd)
                    rest("skipped", "Free time", t, e, "You skipped what was here"); t = e; fresh = true
                    continue
                }
                if (last is ScheduleItem.TransitTo && t == cursor && left <= 20 * MIN) {
                    rest("settle_in", "Settle in", t, gapEnd, "You're a little early. Find your spot and catch your breath")
                    break
                }
                // A meal needs a proper gap, not five minutes at a bus stop.
                // At least a minute, so a setting of 0 can't leave this standing still.
                if (lunchNow && left >= minOf(15L, maxOf(1L, settings.lunch)) * MIN) {
                    val e = ending(t, t + maxOf(1L, settings.lunch) * MIN, gapEnd)
                    meal("lunch_anchor", "Lunch", t, e, "Lunch"); t = e; hadLunch = true; fresh = true
                    continue
                }
                if (dinnerNow && left >= minOf(15 * MIN, maxOf(MIN, dinnerLength))) {
                    val e = ending(t, t + maxOf(MIN, if (homeLate) minOf(dinnerLength, 40 * MIN) else dinnerLength), gapEnd)
                    val title = if (shift != null && t < shiftStart && !homeLate) "Dinner before your shift" else if (homeLate) "Late dinner" else if (quick) "Quick dinner" else "Dinner"
                    meal("dinner_anchor", title, t, e, "Dinner"); t = e; hadDinner = true; fresh = true
                    continue
                }
                if (t >= beforeShift && t < shiftStart) {
                    rest("pre_shift_rest", "Rest before your shift", t, gapEnd, "Put your feet up before work")
                    break
                }
                if (left < shortest) {
                    if (hadDinner) rest("free", "Free time", t, gapEnd, "Nothing you have to do. It's yours")
                    else rest("micro_break", "Short break", t, gapEnd, "Too short to start anything. Stretch, get some water")
                    break
                }
                // The next meal, if it falls in this gap: study stops for it and free time runs up to it.
                val nextMeal = listOfNotNull(if (hadLunch) null else noon + 15 * MIN, if (hadDinner || shift != null) null else dinnerTime).firstOrNull { it > t && it < gapEnd }
                var pick = share.next(t)
                if (homeLate && goals.none { it.id == pick?.goal && it.priority == Priority.HIGH }) pick = null
                if (blocks - studied < 0.4 || pick == null) {
                    // Straight through to the next thing, or to where a skipped block begins.
                    val stop = listOfNotNull(nextMeal, if (shift != null && beforeShift > t) beforeShift else null, tweaks.skipped.map { it.start }.filter { it > t }.minOrNull()).minOrNull() ?: gapEnd
                    val e = minOf(stop, gapEnd)
                    rest("free", "Free time", t, e, "Nothing you have to do. It's yours"); t = e; fresh = true
                    continue
                }
                // The desk only needs setting up once, not after every break.
                if (fresh && !isOut && prep > 0 && left >= prep + shortest) {
                    val e = ending(t, t + prep, gapEnd)
                    add(ScheduleItem.StudySetup("study_setup_${++n}", "Set up to study", t, e, "Clear the desk, open your notes")); t = e; fresh = false
                    continue
                }
                var stop = minOf(t + focus, gapEnd)
                if (nextMeal != null && stop > nextMeal + 30 * MIN && nextMeal - t >= maxOf(shortest, MIN)) stop = nextMeal
                val e = ending(t, stop, gapEnd)
                add(ScheduleItem.DeepStudy("deep_study_${++n}", pick.title, t, e, pick.title, goalId = pick.goal, stepId = pick.step))
                share.use(pick, e)
                // Plain study from before you added milestones doesn't use up the day.
                if (pick.goal != null || goals.isEmpty() || e > now || !isToday) {
                    // A step finished early only uses the time it took, so the next one can move up.
                    val ticked = goals.any { g -> g.steps.any { it.id == pick.step && it.done } }
                    studied += if (ticked) minOf(1.0, (e - t).toDouble() / focus) else 1.0
                }
                t = e; fresh = false
                if (gapEnd > t && pause > 0 && blocks - studied >= 0.4) {
                    val p = ending(t, t + pause, gapEnd)
                    rest("break", "Break", t, p, "Look away from the screen, walk around")
                    t = p
                }
            }
            if (item.id != anchor) { out += item; last = item }
            cursor = maxOf(cursor, item.endTime)
        }

        // In after your usual wind-down and still not fed: a quick bite first, even if bed waits a little.
        if (!hadDinner && last != null && cursor >= dinnerTime + 2 * HOUR && cursor > windDown - 15 * MIN && cursor < nextMidnight) {
            val e = cursor + minOf(dinnerLength, 25 * MIN)
            meal("dinner_anchor", "Late dinner", cursor, e, "Dinner")
            cursor = e; end = maxOf(end, e + 30 * MIN)
        }
        val restFrom = maxOf(cursor, windDown)
        if (restFrom < end) out += ScheduleItem.Sleep("evening_wind_down", "Wind down", restFrom, end, "Pack for tomorrow, then screens off")

        // Last pass: suggestions give way so nothing overlaps. Events before you wake are real, so they stay.
        val done = mutableListOf<ScheduleItem>()
        var until = Long.MIN_VALUE
        for (it in out.sortedBy { it.startTime }) {
            var item = it
            if (item.startTime < until) {
                if (item.endTime <= until) continue
                item = item.from(until)
            }
            done += item; until = item.endTime
        }
        return DayPlan(done, missed.distinct())
    }

    /** A suggestion starting later. Events, trips and sleep keep their times. */
    private fun ScheduleItem.from(t: Long): ScheduleItem = when (this) {
        is ScheduleItem.FocusBlock -> copy(startTime = t)
        is ScheduleItem.MorningRoutine -> copy(startTime = t)
        is ScheduleItem.Decompression -> copy(startTime = t)
        is ScheduleItem.MealPrepAndEat -> copy(startTime = t)
        is ScheduleItem.StudySetup -> copy(startTime = t)
        is ScheduleItem.DeepStudy -> copy(startTime = t)
        is ScheduleItem.MicroBreak -> copy(startTime = t)
        else -> this
    }
}
