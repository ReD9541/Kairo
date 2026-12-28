package com.example.kairo.notifications

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.compose.ui.graphics.toArgb
import androidx.core.app.NotificationCompat
import com.example.kairo.MainActivity
import com.example.kairo.R
import com.example.kairo.data.Extras
import com.example.kairo.data.Trips
import com.example.kairo.domain.model.byCar
import com.example.kairo.domain.model.ScheduleItem
import com.example.kairo.domain.model.TransitLeg
import com.example.kairo.domain.model.parseTfnswTime
import com.example.kairo.domain.planner.DayPlan
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Date
import kotlin.math.abs

/**
 * "Leave now" for every trip of today's plan:
 * 1. [schedule] arms an alarm [LEAD_MILLIS] before each departure (called whenever today's plan is made, see [DayRefresh]).
 * 2. When it fires, the trip is re-planned with TfNSW real-time data; if the leave time moved,
 *    a delay alert says so. Then the leave reminder shows a live countdown and a "Start trip" button.
 * 3. "Start trip" shows trip progress: a promoted Live Update on Android 16+, an ongoing notification before that.
 *
 * Everything the alarms need travels in the intent extras, so nothing here depends on the app being open.
 */
object LeaveReminder {
    const val LEAD_MILLIS = 15 * 60 * 1000L

    const val ACTION_REMIND = "com.example.kairo.action.REMIND_LEAVE"
    const val ACTION_START_TRIP = "com.example.kairo.action.START_TRIP"
    const val ACTION_TRIP_TICK = "com.example.kairo.action.TRIP_TICK"

    const val ACTION_END_TRIP = "com.example.kairo.action.END_TRIP"
    private const val REQ_END = 3
    private const val KEY_GOING = "going_trip"

    private const val CHANNEL_ID = "leave_reminders"
    private const val NOTIF_LEAVE = 1001
    private const val NOTIF_DELAY = 1002
    private const val NOTIF_TRIP = 1003
    private const val REQ_START = 1
    private const val REQ_TICK = 2

    private const val X_TITLE = "title"
    private const val X_ORIGIN = "origin"
    private const val X_DEST = "dest"
    private const val X_LEAVE = "leave"
    private const val X_ARRIVE = "arrive"
    private const val X_PLAN_TIME = "plan_time"
    private const val X_PLAN_MACRO = "plan_macro"
    private const val X_ID = "id"
    private const val X_CAR = "car"
    private const val X_LEG_TYPES = "leg_types"
    private const val X_LEG_PLATFORMS = "leg_platforms"
    private const val X_LEG_MILLIS = "leg_millis"

    @Synchronized
    fun schedule(context: Context, plan: DayPlan, now: Long = System.currentTimeMillis()) {
        DayRefresh.arm(context)
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return
        val trips = toRemind(plan.items, fired(context), now)
        // Offline, a plan can come out without its trips; the reminders already set are better than none.
        if (trips.isEmpty() && !plan.complete) return

        // One alarm per trip, told apart by request code.
        val remind = Intent(context, LeaveReminderReceiver::class.java).setAction(ACTION_REMIND)
        trips.forEachIndexed { i, trip ->
            val extras = tripExtras(trip) ?: return@forEachIndexed
            setAlarm(alarms, maxOf(now, trip.startTime - LEAD_MILLIS), broadcast(context, i, Intent(remind).putExtras(extras)))
        }
        // At least 1: older versions set one alarm without counting it.
        for (i in trips.size until prefs(context).getInt(KEY_SET, 1)) alarms.cancel(broadcast(context, i, remind))
        // commit: a count lost with the process would leave a cancelled trip's alarm behind.
        prefs(context).edit().putInt(KEY_SET, trips.size.coerceAtLeast(1)).commit()
    }

    /** Trips still ahead whose reminder hasn't fired yet, so reloading the app doesn't re-alert. */
    internal fun toRemind(items: List<ScheduleItem>, fired: Set<String>, now: Long): List<ScheduleItem> =
        items.filter { it.startTime > now && tripKey(it)?.let { key -> key !in fired } == true }

    private fun tripExtras(trip: ScheduleItem): Bundle? {
        val (origin, dest, legs) = when (trip) {
            is ScheduleItem.TransitTo -> Triple(trip.origin, trip.destination, trip.legs)
            is ScheduleItem.TransitHome -> Triple(trip.origin, trip.destination, trip.legs)
            else -> return null
        }
        val goingHome = trip is ScheduleItem.TransitHome
        val (planTime, planMacro, purpose) = when (trip) {
            is ScheduleItem.TransitTo -> Triple(trip.planTime, trip.planMacro, trip.purpose)
            is ScheduleItem.TransitHome -> Triple(trip.planTime, trip.planMacro, trip.purpose)
            else -> return null
        }
        return Bundle().apply {
            putString(X_TITLE, purpose.ifBlank { if (goingHome) "home" else dest })
            putString(X_ID, trip.id)
            putBoolean(X_CAR, trip.byCar)
            putString(X_ORIGIN, origin)
            putString(X_DEST, dest)
            putLong(X_LEAVE, trip.startTime)
            putLong(X_ARRIVE, trip.endTime)
            // Re-plan the way the schedule did: arrive by the event's start, or leave after the last event.
            putString(X_PLAN_MACRO, planMacro)
            putLong(X_PLAN_TIME, planTime)
            putLegs(this, legs)
        }
    }

    /** Alarm fired: re-check with real-time data, alert on a delay, then show the leave reminder. */
    internal suspend fun onRemind(context: Context, extras: Bundle) {
        val b = Bundle(extras)
        markFired(context, tripKey(b))
        val oldLeave = b.getLong(X_LEAVE)

        val fresh = withTimeoutOrNull(8_000L) {
            Trips(context).plan(
                b.getString(X_ORIGIN) ?: return@withTimeoutOrNull null,
                b.getString(X_DEST) ?: return@withTimeoutOrNull null,
                b.getLong(X_PLAN_TIME), b.getString(X_PLAN_MACRO) ?: "arr", b.getBoolean(X_CAR)
            )
        }
        val newLeave = fresh?.legs?.firstOrNull()?.departureTime?.let(::parseTfnswTime)
        if (fresh != null && newLeave != null) {
            val newArrive = fresh.legs.lastOrNull()?.arrivalTime?.let(::parseTfnswTime) ?: (newLeave + fresh.durationMillis)
            if (abs(newLeave - oldLeave) >= 2 * 60_000L) notifyDelay(context, b.getString(X_TITLE) ?: "", oldLeave, newLeave, b.getBoolean(X_CAR))
            b.putLong(X_LEAVE, newLeave)
            b.putLong(X_ARRIVE, newArrive)
            putLegs(b, fresh.legs)
        }
        notifyLeave(context, b, checked = newLeave != null)
    }

    private fun notifyDelay(context: Context, title: String, oldLeave: Long, newLeave: Long, car: Boolean) {
        val earlier = newLeave < oldLeave
        val heading = if (car) {
            if (earlier) "Slower drive: leave at ${time(context, newLeave)}" else "Quicker drive: no rush"
        } else if (earlier) "Delays on your trip: leave at ${time(context, newLeave)}" else "Your service is running late"
        val body = if (earlier) {
            "Leave ${minutes(oldLeave - newLeave)} min earlier than planned (${time(context, oldLeave)}) to make $title on time."
        } else {
            "You can leave at ${time(context, newLeave)} instead of ${time(context, oldLeave)}."
        }
        post(context, NOTIF_DELAY, compat(context).setContentTitle(heading).setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .build())
    }

    private fun notifyLeave(context: Context, b: Bundle, checked: Boolean) {
        val leave = b.getLong(X_LEAVE)
        val unchecked = if (b.getBoolean(X_CAR)) "Couldn't check the drive again" else "Couldn't check live times"
        // First, so it still shows when the notification is collapsed.
        val route = if (checked) summary(b) else "$unchecked. These are the planned times.\n${summary(b)}"
        val start = Intent(context, LeaveReminderReceiver::class.java).setAction(ACTION_START_TRIP).putExtras(b)
        post(context, NOTIF_LEAVE, compat(context)
            .setContentTitle("Leave at ${time(context, leave)} for ${b.getString(X_TITLE)}")
            .setContentText(route)
            .setStyle(NotificationCompat.BigTextStyle().bigText(route))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            // Counts down to departure; gone 10 min after you'd have left.
            .setWhen(leave).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true)
            .setTimeoutAfter(maxOf(60_000L, leave - System.currentTimeMillis() + 10 * 60_000L))
            .addAction(0, "Start trip", broadcast(context, REQ_START, start))
            .addAction(0, "Directions", maps(context, b.getString(X_DEST).orEmpty(), b.getBoolean(X_CAR)))
            .build())
    }

    /** "Start trip" or a leg boundary: show progress, then wake again at the next leg or at arrival. */
    internal fun onTrip(context: Context, extras: Bundle, starting: Boolean) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (starting) nm.cancel(NOTIF_LEAVE)
        val now = System.currentTimeMillis()
        prefs(context).edit().putString(KEY_GOING, extras.getString(X_ID)).apply()
        val leave = extras.getLong(X_LEAVE)
        val arrive = extras.getLong(X_ARRIVE)
        if (now >= arrive) {
            prefs(context).edit().remove(KEY_GOING).apply()
            nm.cancel(NOTIF_TRIP)
            return
        }
        val types = extras.getStringArray(X_LEG_TYPES) ?: arrayOf("Trip")
        val platforms = extras.getStringArray(X_LEG_PLATFORMS) ?: arrayOf("")
        val millis = extras.getLongArray(X_LEG_MILLIS)?.takeIf { it.isNotEmpty() } ?: longArrayOf(arrive - leave)
        val (leg, legStart) = currentLeg(now - leave, millis)
        val title = "Arrive ${time(context, arrive)} · ${extras.getString(X_TITLE)}"
        val text = "Now: " + legLabel(types.getOrElse(leg) { "Trip" }, platforms.getOrNull(leg), millis[leg]) +
            (types.getOrNull(leg + 1)?.let { " · then $it" } ?: "")
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)

        val notification = if (Build.VERSION.SDK_INT >= 36) {
            val segments = millis.mapIndexed { i, m ->
                Notification.ProgressStyle.Segment(maxOf(1, (m / 60_000L).toInt())).setColor(legColor(types.getOrElse(i) { "" }))
            }
            Notification.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_transit)
                .setContentTitle(title)
                .setContentText(text)
                .setContentIntent(open)
                .setOngoing(true)
                .setWhen(arrive).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true)
                .addAction(Notification.Action.Builder(null, "Directions", maps(context, extras.getString(X_DEST).orEmpty(), extras.getBoolean(X_CAR))).build())
                .addAction(Notification.Action.Builder(null, "End trip", broadcast(context, REQ_END, Intent(context, LeaveReminderReceiver::class.java).setAction(ACTION_END_TRIP).putExtras(extras))).build())
                .setStyle(
                    Notification.ProgressStyle()
                        .setStyledByProgress(false)
                        .setProgressSegments(segments)
                        .setProgress(((now - leave).coerceAtLeast(0) / 60_000L).toInt())
                )
                // Asks Android 16+ to promote this to a Live Update (lock screen + status-bar chip).
                // shortcut: raw extra key; switch to Builder.setRequestPromotedOngoing once compileSdk/core expose it everywhere.
                .addExtras(Bundle().apply { putBoolean("android.requestPromotedOngoing", true) })
                .build()
        } else {
            val total = ((arrive - leave) / 60_000L).toInt().coerceAtLeast(1)
            compat(context).setContentTitle(title).setContentText(text).setOngoing(true)
                .setCategory(NotificationCompat.CATEGORY_NAVIGATION)
                .setWhen(arrive).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true)
                .setProgress(total, ((now - leave) / 60_000L).toInt().coerceIn(0, total), false)
                .addAction(0, "Directions", maps(context, extras.getString(X_DEST).orEmpty(), extras.getBoolean(X_CAR)))
                .addAction(0, "End trip", broadcast(context, REQ_END, Intent(context, LeaveReminderReceiver::class.java).setAction(ACTION_END_TRIP).putExtras(extras)))
                .build()
        }
        post(context, NOTIF_TRIP, notification)

        val nextAt = if (leg < millis.size - 1) leave + legStart + millis[leg] else arrive
        val tick = Intent(context, LeaveReminderReceiver::class.java).setAction(ACTION_TRIP_TICK).putExtras(extras)
        // Inexact is fine here: a progress step landing a minute late doesn't matter.
        context.getSystemService(AlarmManager::class.java)
            ?.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextAt, broadcast(context, REQ_TICK, tick))
    }

    /** The trip started and not yet ended, by the id it has in today's plan. */
    fun going(context: Context): String? = prefs(context).getString(KEY_GOING, null)

    /** Start the trip from the app, as the reminder's button does. */
    fun start(context: Context, trip: ScheduleItem) {
        tripExtras(trip)?.let { onTrip(context, it, starting = true) }
    }

    fun end(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        prefs(context).edit().remove(KEY_GOING).apply()
        nm.cancel(NOTIF_TRIP)
        val tick = Intent(context, LeaveReminderReceiver::class.java).setAction(ACTION_TRIP_TICK)
        context.getSystemService(AlarmManager::class.java)?.cancel(broadcast(context, REQ_TICK, tick))
    }

    /** Forget which reminder has fired, after a change that moves trips. */
    fun forget(context: Context) { prefs(context).edit().remove(KEY_FIRED).apply() }

    /** Google Maps directions from wherever you are now. */
    fun mapsIntent(context: Context, destination: String, car: Boolean): Intent {
        val avoid = if (car) Extras(context).avoid.joinToString(",") else ""
        val uri = android.net.Uri.parse("https://www.google.com/maps/dir/").buildUpon()
            .appendQueryParameter("api", "1").appendQueryParameter("destination", destination)
            .appendQueryParameter("travelmode", if (car) "driving" else "transit")
        if (avoid.isNotEmpty()) uri.appendQueryParameter("avoid", avoid)
        return Intent(Intent.ACTION_VIEW, uri.build()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    private fun maps(context: Context, destination: String, car: Boolean): PendingIntent = PendingIntent.getActivity(
        context, destination.hashCode(), mapsIntent(context, destination, car), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    /** Which leg [elapsed] ms after leaving falls in, and when that leg started (ms after leaving). */
    internal fun currentLeg(elapsed: Long, legMillis: LongArray): Pair<Int, Long> {
        var start = 0L
        var i = 0
        while (i < legMillis.size - 1 && start + legMillis[i] <= elapsed) {
            start += legMillis[i]
            i++
        }
        return i to start
    }

    private fun putLegs(b: Bundle, legs: List<TransitLeg>) {
        b.putStringArray(X_LEG_TYPES, legs.map { it.transportationType }.toTypedArray())
        b.putStringArray(X_LEG_PLATFORMS, legs.map { it.originPlatform ?: "" }.toTypedArray())
        b.putLongArray(X_LEG_MILLIS, legs.map { it.durationMillis }.toLongArray())
    }

    private fun summary(b: Bundle): String {
        val types = b.getStringArray(X_LEG_TYPES) ?: return ""
        val platforms = b.getStringArray(X_LEG_PLATFORMS)
        val millis = b.getLongArray(X_LEG_MILLIS) ?: return ""
        return types.indices.joinToString(" › ") { i -> legLabel(types[i], platforms?.getOrNull(i), millis.getOrElse(i) { 0L }) }
    }

    private fun legLabel(type: String, platform: String?, ms: Long): String =
        type + (if (platform.isNullOrBlank()) "" else ", $platform") + " ${minutes(ms)} min"

    private fun legColor(type: String): Int = com.example.kairo.ui.theme.transitModeColor(type).toArgb()

    private fun exact(alarms: AlarmManager) = Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()

    /** Whether reminders come on time, or "Alarms & reminders" is off for Kairo. */
    fun onTime(context: Context): Boolean = context.getSystemService(AlarmManager::class.java)?.let(::exact) ?: true

    private fun setAlarm(alarms: AlarmManager, at: Long, pi: PendingIntent) {
        if (exact(alarms)) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        } else {
            // Without the "Alarms & reminders" permission Android may fire this up to ~10 min off; the dashboard links to the setting.
            alarms.setWindow(AlarmManager.RTC_WAKEUP, at - 5 * 60_000L, 5 * 60_000L, pi)
        }
    }

    private fun compat(context: Context) = NotificationCompat.Builder(context, CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_stat_transit)
        .setPriority(NotificationCompat.PRIORITY_HIGH)
        .setAutoCancel(true)
        .setContentIntent(PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))

    private fun post(context: Context, id: Int, notification: Notification) {
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Leave reminders", NotificationManager.IMPORTANCE_HIGH)
                    .apply { description = "When to leave for your next trip, delays, and trip progress" }
            )
        }
        nm.notify(id, notification)
    }

    private fun broadcast(context: Context, requestCode: Int, intent: Intent): PendingIntent =
        PendingIntent.getBroadcast(context, requestCode, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private const val KEY_FIRED = "fired_trips"
    private const val KEY_SET = "alarms_set"
    private fun fired(context: Context): Set<String> = prefs(context).getStringSet(KEY_FIRED, null).orEmpty()
    @Synchronized
    private fun markFired(context: Context, key: String) {
        // Keys end with the trip's time, so old ones can be dropped.
        val recent = fired(context).filter { (it.substringAfterLast('|').toLongOrNull() ?: 0) > System.currentTimeMillis() - 24 * 3_600_000L }
        prefs(context).edit().putStringSet(KEY_FIRED, recent.toSet() + key).apply()
    }
    private fun prefs(context: Context) = context.getSharedPreferences("leave_reminder", Context.MODE_PRIVATE)
    private fun tripKey(b: Bundle) = "${b.getString(X_ORIGIN)}|${b.getString(X_DEST)}|${b.getLong(X_PLAN_TIME)}"
    private fun tripKey(trip: ScheduleItem): String? = when (trip) {
        is ScheduleItem.TransitTo -> "${trip.origin}|${trip.destination}|${trip.planTime}"
        is ScheduleItem.TransitHome -> "${trip.origin}|${trip.destination}|${trip.planTime}"
        else -> null
    }
    private fun time(context: Context, millis: Long): String = android.text.format.DateFormat.getTimeFormat(context).format(Date(millis))
    private fun minutes(ms: Long): Long = (ms + 30_000L) / 60_000L
}

class LeaveReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        val extras = intent.extras ?: return
        when (intent.action) {
            LeaveReminder.ACTION_REMIND -> {
                val pending = goAsync() // the real-time re-check is a network call
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        LeaveReminder.onRemind(app, extras)
                    } finally {
                        pending.finish()
                    }
                }
            }
            LeaveReminder.ACTION_START_TRIP -> LeaveReminder.onTrip(app, extras, starting = true)
            LeaveReminder.ACTION_TRIP_TICK -> if (LeaveReminder.going(app) != null) LeaveReminder.onTrip(app, extras, starting = false)
            LeaveReminder.ACTION_END_TRIP -> LeaveReminder.end(app)
        }
    }
}
