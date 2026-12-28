package com.example.kairo.data

import android.content.Context
import com.example.kairo.data.local.CalendarProviderDataSource
import com.example.kairo.data.remote.ICalDataSource
import com.example.kairo.data.remote.RetrofitClient
import com.example.kairo.data.repository.CommuteRepositoryImpl
import com.example.kairo.data.repository.ScheduleRepositoryImpl
import com.example.kairo.domain.model.*
import com.example.kairo.domain.planner.DayPlan
import com.example.kairo.domain.planner.PlanSettings
import com.example.kairo.domain.planner.Planner
import com.example.kairo.domain.usecase.CalculateCommuteUseCase
import com.example.kairo.notifications.LeaveReminder
import com.example.kairo.widget.KairoWidget
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.util.Calendar

/** A trip by whichever way you travel, with the names the planner uses for places. */
class Trips(context: Context, private val transit: CommuteRepositoryImpl = CommuteRepositoryImpl(RetrofitClient.tfNSWApiService)) {
    private val preferences = PreferencesManager(context)
    private val road = Road(context)
    private val extras = Extras(context)

    suspend fun plan(from: String, to: String, time: Long, macro: String, drives: Boolean): CommuteResult? {
        val home = preferences.homeLocationFlow.firstOrNull().orEmpty()
        // Without a home address, "Home" would match some stop of that name.
        if (home.isBlank() && (from == "Home" || to == "Home")) return null
        if (drives) return road.drive(from, to, time, macro, if (to == home) extras.car.copy(parking = 0) else extras.car)
        val mode = preferences.transportModeFlow.firstOrNull() ?: "All Public Transport"
        return CalculateCommuteUseCase(transit)(from, to, time, macro, mode)
    }
}

/** Puts a day together from your settings and calendars. */
object DayMaker {
    @Serializable private data class Begun(val start: Long, val pick: Pick)

    suspend fun make(context: Context, day: Long, transit: CommuteRepositoryImpl = CommuteRepositoryImpl(RetrofitClient.tfNSWApiService)): DayPlan = coroutineScope {
        val app = context.applicationContext
        val p = PreferencesManager(app)
        val extras = Extras(app)
        suspend fun text(f: Flow<String>, or: String) = f.firstOrNull()?.takeIf { it.isNotBlank() } ?: or
        suspend fun mins(f: Flow<String>, or: Long) = f.firstOrNull()?.toLongOrNull() ?: or

        val now = System.currentTimeMillis()
        val today = Calendar.getInstance().let { a -> val b = Calendar.getInstance().apply { timeInMillis = day }; a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR) }
        if (today && extras.tweaks.seen == 0L) extras.tweaks = extras.tweaks.copy(seen = now)
        val tweaks = if (today) extras.tweaks else com.example.kairo.domain.planner.Tweaks()
        val drives = if (today) extras.drivesToday else extras.drives
        val settings = PlanSettings(
            wake = text(p.wakeUpTimeFlow, "07:00"), sleep = text(p.sleepTimeFlow, "22:30"),
            home = text(p.homeLocationFlow, ""), work = text(p.workLocationFlow, ""), college = text(p.collegeLocationFlow, ""),
            drives = drives,
            focus = mins(p.pomodoroWorkDurationFlow, 90), pause = mins(p.pomodoroBreakDurationFlow, 15),
            morning = mins(p.morningRoutineMinsFlow, 40), unwind = mins(p.postCommuteDecompressMinsFlow, 35),
            setup = mins(p.studyPrepBufferMinsFlow, 15), lunch = mins(p.lunchDurationMinsFlow, 45),
            dinner = mins(p.dinnerPrepAndEatMinsFlow, 60), minStudy = mins(p.minStudySlotMinsFlow, 35),
            quickMeal = p.quickMealModeFlow.firstOrNull() == true, late = p.runningLateMinsFlow.firstOrNull() ?: 0,
            blocks = extras.blocks, tweaks = tweaks
        )

        val file = app.getSharedPreferences("kairo_day", Context.MODE_PRIVATE)
        val stamp = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(java.util.Date(day))
        val begun = if (today && file.getString("day", "") == stamp)
            runCatching { Extras.json.decodeFromString<List<Begun>>(file.getString("begun", "[]")!!) }.getOrDefault(emptyList()).filter { it.start <= now }.associate { it.start to it.pick }
        else emptyMap()

        val trips = Trips(app, transit)
        val change = tweaks.carAt ?: 0L
        val goals = async { Milestones.goals(app) }
        // Find TfNSW stops for your saved places while the calendars download.
        if (!drives) launchPrefetch(transit, listOf(settings.home, settings.work, settings.college))
        val midnight = Calendar.getInstance().apply { timeInMillis = day; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
        val feeds = ICalDataSource()
        val events = ScheduleRepositoryImpl(CalendarProviderDataSource(app), feeds, p)
            .getEvents(midnight - 4 * 3_600_000L, midnight + 36 * 3_600_000L)

        val plan = Planner(settings, day, now, goals.await(), begun) { from, to, time, macro ->
            trips.plan(from, to, time, macro, if (time < change) !drives else drives)
        }.build(events)

        if (today) {
            // The whole plan is remembered: a block that starts later must keep its name once it has begun.
            val planned = plan.items.filterIsInstance<ScheduleItem.DeepStudy>()
                .map { Begun(it.startTime, Pick(it.title, it.goalId, it.stepId)) }
            file.edit().putString("day", stamp).putString("begun", Extras.json.encodeToString(planned)).apply()
        }
        plan.copy(complete = plan.complete && !feeds.failed)
    }

    /** Makes today's plan and passes it to the reminders and the widget. Returns whether it was complete. */
    suspend fun refresh(context: Context): Boolean {
        val plan = make(context, System.currentTimeMillis())
        LeaveReminder.schedule(context, plan)
        KairoWidget.show(context, plan.items)
        return plan.complete
    }

    private fun kotlinx.coroutines.CoroutineScope.launchPrefetch(transit: CommuteRepositoryImpl, places: List<String>) {
        val known = places.filter { it.isNotBlank() }
        if (known.isNotEmpty()) async { transit.prefetchPlaces(known) }
    }
}
