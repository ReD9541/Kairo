package com.example.kairo.ui

import com.example.kairo.ui.theme.KairoIcons
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.kairo.domain.model.ScheduleItem
import com.example.kairo.ui.theme.DisplayFontFamily
import com.example.kairo.ui.theme.KairoCardShape
import com.example.kairo.ui.theme.NotoSansJPFontFamily
import com.example.kairo.ui.theme.kairoPress
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import com.example.kairo.ui.theme.kairoPanel
import com.example.kairo.ui.theme.KairoSectionTitle
import com.example.kairo.ui.theme.KairoPillShape
import com.example.kairo.ui.theme.KairoCommute
import com.example.kairo.ui.theme.KairoEvent
import com.example.kairo.ui.theme.KairoMeal
import com.example.kairo.ui.theme.KairoRest
import com.example.kairo.ui.theme.KairoRoutine
import com.example.kairo.ui.theme.KairoStudy
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import com.example.kairo.ui.theme.KairoEyebrow
import com.example.kairo.ui.theme.OrbitMoon
import com.example.kairo.ui.theme.OrbitMuted
import com.example.kairo.ui.theme.OrbitPanel
import com.example.kairo.ui.theme.OrbitPanelDeep
import com.example.kairo.ui.theme.OrbitSpace
import com.example.kairo.ui.theme.OrbitStarlight
import com.example.kairo.ui.theme.OrbitTrack
import com.example.kairo.ui.theme.transitModeColor
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** Orbit Home: the day ring, the next trip, then Morning / Afternoon / Evening sections that fold away once done. */

internal enum class DayPhase(val label: String, val kanji: String) { MORNING("Morning", "朝"), AFTERNOON("Afternoon", "昼"), EVENING("Evening", "夜") }

/** Phase by hours since the viewed day's midnight, so a wind-down past 12am still counts as evening. */
internal fun phaseOf(startMillis: Long, dayMidnight: Long): DayPhase {
    val hours = (startMillis - dayMidnight) / 3_600_000L
    return when {
        hours < 12 -> DayPhase.MORNING
        hours < 17 -> DayPhase.AFTERNOON
        else -> DayPhase.EVENING
    }
}

private class ItemStyle(val color: Color, val icon: Int, val suggested: Boolean)

/** Fixed commitments (calendar events, commutes) vs blocks Kairo suggests around them. */
private fun styleOf(item: ScheduleItem): ItemStyle = when (item) {
    is ScheduleItem.Event -> ItemStyle(KairoEvent, KairoIcons.Event, false)
    is ScheduleItem.TransitTo -> ItemStyle(KairoCommute, KairoIcons.Trip, false)
    is ScheduleItem.TransitHome -> ItemStyle(KairoCommute, KairoIcons.Home, false)
    is ScheduleItem.DeepStudy -> ItemStyle(KairoStudy, KairoIcons.Study, true)
    is ScheduleItem.StudySetup -> ItemStyle(KairoStudy, KairoIcons.Setup, true)
    is ScheduleItem.MealPrepAndEat -> ItemStyle(KairoMeal, KairoIcons.Meal, true)
    is ScheduleItem.MorningRoutine -> ItemStyle(KairoRoutine, KairoIcons.Routine, true)
    is ScheduleItem.FocusBlock -> ItemStyle(KairoRoutine, KairoIcons.Getready, true)
    is ScheduleItem.Decompression -> ItemStyle(KairoRoutine, KairoIcons.Unwind, true)
    is ScheduleItem.MicroBreak -> ItemStyle(KairoRest, KairoIcons.Break, true)
    is ScheduleItem.Sleep -> ItemStyle(KairoRest, KairoIcons.Rest, true)
}

/** A trip's legs, when the item is a trip that has them. */
private fun tripLegs(item: ScheduleItem) = when (item) {
    is ScheduleItem.TransitTo -> item.legs
    is ScheduleItem.TransitHome -> item.legs
    else -> null
}?.takeIf { it.isNotEmpty() }

internal fun formatDuration(millis: Long): String {
    val mins = (millis + 30_000L) / 60_000L
    return when {
        mins < 60 -> "$mins min"
        mins % 60 == 0L -> "${mins / 60} h"
        else -> "${mins / 60} h ${mins % 60}"
    }
}

private const val DAY_MS = 86_400_000L

/** Where a moment sits on the 24-hour ring: degrees clockwise from the top (midnight). */
internal fun ringAngle(millis: Long, dayMidnight: Long): Float =
    (millis - dayMidnight).coerceIn(0L, DAY_MS).toFloat() / DAY_MS * 360f

/** The ring's countdown: "14m", "1h 5m". */
internal fun ringMinutes(millis: Long): String {
    val mins = (millis + 59_999L) / 60_000L
    return if (mins < 60) "${mins}m" else "${mins / 60}h ${mins % 60}m"
}

/**
 * Adds the day ring, the next trip and the phase sections to a LazyColumn.
 * [expanded] remembers the user's open/closed choice per phase; a phase with nothing left starts closed.
 */
internal fun LazyListScope.phaseTimeline(
    items: List<ScheduleItem>,
    now: Long,
    dayMidnight: Long,
    expanded: SnapshotStateMap<DayPhase, Boolean>,
    onItemClick: (String) -> Unit
) {
    val isToday = now in dayMidnight until dayMidnight + DAY_MS
    val current = if (isToday) items.firstOrNull { now in it.startTime until it.endTime } else null
    val next = if (isToday) items.firstOrNull { it.startTime >= (current?.endTime ?: now) && it !== current } else null
    item(key = "day_ring") { DayRing(items, now.takeIf { isToday }, dayMidnight, current, next, onItemClick) }
    listOfNotNull(current, next).firstOrNull { tripLegs(it) != null }?.let { trip ->
        item(key = "trip_card") { TripCard(trip, onItemClick) }
    }
    items.groupBy { phaseOf(it.startTime, dayMidnight) }.toSortedMap().forEach { (phase, phaseItems) ->
        val done = phaseItems.all { it.endTime <= now }
        val open = expanded[phase] ?: !done
        item(key = "phase_${phase.name}") {
            PhaseHeader(phase, phaseItems, done, open, Modifier.animateItem()) { expanded[phase] = !open }
        }
        if (open) {
            items(phaseItems, key = { it.id }) { item -> PhaseRow(item, now, Modifier.animateItem()) { onItemClick(item.id) } }
        }
    }
}

/**
 * The whole day as one ring: each block is an arc in its colour, suggestions are faint, the moon marks now.
 * The centre says what matters next. Tap an arc to open that block, or the middle to open what's next.
 */
@Composable
private fun DayRing(
    items: List<ScheduleItem>,
    now: Long?,
    dayMidnight: Long,
    current: ScheduleItem?,
    next: ScheduleItem?,
    onItemClick: (String) -> Unit
) {
    val context = LocalContext.current
    val timeFormat = remember(context) { android.text.format.DateFormat.getTimeFormat(context) }
    fun t(ms: Long) = timeFormat.format(Date(ms))
    val focus = current ?: next
    val nextIsTrip = next != null && tripLegs(next) != null || next is ScheduleItem.TransitTo || next is ScheduleItem.TransitHome
    val ride = next?.let(::tripLegs)?.firstOrNull { it.transportationType != "Walk" }
    val (eyebrow, big, sub) = when {
        now == null && items.isEmpty() -> Triple("Nothing planned", "Free", SimpleDateFormat("EEEE", Locale.getDefault()).format(Date(dayMidnight)))
        now == null -> Triple("Planned", "${items.count { !styleOf(it).suggested }}", "${t(items.first().startTime)} – ${t(items.last().endTime)}")
        next != null && nextIsTrip -> Triple("Leave in", ringMinutes(next.startTime - now), listOfNotNull(t(next.startTime), ride?.let(::lineLabel)).joinToString(" · "))
        current != null -> Triple("Now", ringMinutes(current.endTime - now), "${current.title} · left")
        next != null -> Triple("Up next", ringMinutes(next.startTime - now), "${next.title} · ${t(next.startTime)}")
        else -> Triple("All clear", "Done", "Nothing left today")
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(288.dp)
                .semantics(mergeDescendants = true) { contentDescription = "$eyebrow $big. $sub" }
                .pointerInput(items, focus) {
                    detectTapGestures { pos ->
                        val c = size.width / 2f
                        val dx = pos.x - c
                        val dy = pos.y - c
                        val r = hypot(dx, dy)
                        val ringR = c - 30.dp.toPx()
                        // Angle clockwise from the top, as on the ring
                        val deg = (Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat() + 450f) % 360f
                        val hit = if (kotlin.math.abs(r - ringR) < 22.dp.toPx())
                            items.firstOrNull { deg >= ringAngle(it.startTime, dayMidnight) && deg < ringAngle(it.endTime, dayMidnight) } else null
                        (hit ?: focus)?.let { onItemClick(it.id) }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                val stroke = 16.dp.toPx()
                val inset = stroke / 2 + 6.dp.toPx()
                val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
                val topLeft = Offset(inset, inset)
                drawArc(OrbitPanel, 0f, 360f, false, topLeft, arcSize, style = Stroke(stroke + 4.dp.toPx()))
                val gap = 1.2f
                items.forEach { item ->
                    val style = styleOf(item)
                    val start = ringAngle(item.startTime, dayMidnight)
                    val sweep = (ringAngle(item.endTime, dayMidnight) - start - gap).coerceAtLeast(1f)
                    val base = if (item is ScheduleItem.Sleep) OrbitTrack else style.color
                    val alpha = when {
                        style.suggested && item !is ScheduleItem.Sleep -> 0.45f
                        now != null && item.endTime <= now -> 0.55f
                        else -> 1f
                    }
                    drawArc(base.copy(alpha = alpha), start - 90f, sweep, false, topLeft, arcSize, style = Stroke(stroke))
                }
                if (now != null) {
                    val a = Math.toRadians((ringAngle(now, dayMidnight) - 90f).toDouble())
                    val r = arcSize.width / 2
                    val centre = Offset(size.width / 2 + r * cos(a).toFloat(), size.height / 2 + r * sin(a).toFloat())
                    drawCircle(OrbitSpace, 13.dp.toPx(), centre)
                    drawCircle(OrbitMoon, 10.dp.toPx(), centre)
                }
            }
            // Hour marks outside the ring
            Text("0", Modifier.align(Alignment.TopCenter), style = MaterialTheme.typography.labelSmall, color = OrbitMuted)
            Text("6", Modifier.align(Alignment.CenterEnd), style = MaterialTheme.typography.labelSmall, color = OrbitMuted)
            Text("12", Modifier.align(Alignment.BottomCenter), style = MaterialTheme.typography.labelSmall, color = OrbitMuted)
            Text("18", Modifier.align(Alignment.CenterStart), style = MaterialTheme.typography.labelSmall, color = OrbitMuted)
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(168.dp)) {
                KairoEyebrow(eyebrow)
                Text(
                    big,
                    fontFamily = DisplayFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = if (big.length > 5) 40.sp else 52.sp,
                    lineHeight = 56.sp,
                    letterSpacing = (-1).sp,
                    color = OrbitStarlight
                )
                Text(sub, style = MaterialTheme.typography.bodySmall, color = OrbitMuted, textAlign = TextAlign.Center, maxLines = 2)
            }
        }
    }
}

/** The trip you're on or about to take: a round line badge, the legs, when you'll arrive. */
@Composable
private fun TripCard(trip: ScheduleItem, onItemClick: (String) -> Unit) {
    val context = LocalContext.current
    val timeFormat = remember(context) { android.text.format.DateFormat.getTimeFormat(context) }
    val legs = tripLegs(trip) ?: return
    val ride = legs.firstOrNull { it.transportationType != "Walk" }
    val badge = transitModeColor(ride?.transportationType ?: "Walk")
    val onBadge = if (badge.luminance() > 0.179f) OrbitSpace else Color.White
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .kairoPress(interaction)
            .kairoPanel(KairoCardShape)
            .clickable(interactionSource = interaction, indication = LocalIndication.current, role = Role.Button) { onItemClick(trip.id) }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(Modifier.size(48.dp).clip(CircleShape).background(badge), contentAlignment = Alignment.Center) {
            if (ride != null) {
                Text(lineLabel(ride), fontFamily = DisplayFontFamily, fontWeight = FontWeight.Bold, fontSize = if (lineLabel(ride).length > 3) 12.sp else 15.sp, color = onBadge, maxLines = 1)
            } else {
                Icon(painterResource(KairoIcons.Walk), contentDescription = null, tint = onBadge, modifier = Modifier.size(22.dp))
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(trip.title, style = MaterialTheme.typography.titleMedium, color = OrbitStarlight)
            TripSummaryStrip(legs)
            Text("Arrive ${timeFormat.format(Date(trip.endTime))}", style = MaterialTheme.typography.bodySmall, color = OrbitMuted)
        }
    }
}

@Composable
private fun PhaseHeader(phase: DayPhase, items: List<ScheduleItem>, done: Boolean, open: Boolean, modifier: Modifier = Modifier, onToggle: () -> Unit) {
    val context = LocalContext.current
    val timeFormat = remember(context) { android.text.format.DateFormat.getTimeFormat(context) }
    val summary = if (done) "All done" else
        "${items.size} items · ${timeFormat.format(Date(items.first().startTime))} – ${timeFormat.format(Date(items.last().endTime))}"
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(KairoPillShape)
            .clickable(onClickLabel = if (open) "Collapse ${phase.label}" else "Expand ${phase.label}") { onToggle() }
            .padding(start = 4.dp, end = 2.dp, top = 10.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        KairoSectionTitle(phase.label)
        Spacer(Modifier.width(8.dp))
        Text(phase.kanji, fontFamily = NotoSansJPFontFamily, fontSize = 14.sp, color = OrbitMuted)
        Spacer(Modifier.width(10.dp))
        Text(summary, style = MaterialTheme.typography.bodySmall, color = OrbitMuted, modifier = Modifier.weight(1f))
        Box(Modifier.size(32.dp).clip(CircleShape).background(OrbitPanel), contentAlignment = Alignment.Center) {
            Icon(painterResource(if (open) KairoIcons.ChevronUp else KairoIcons.ChevronDown), contentDescription = null, tint = OrbitMuted, modifier = Modifier.size(18.dp))
        }
    }
}

/** One block as an Orbit pill: colour dot icon, title, when, and the start time in Space Grotesk. */
@Composable
private fun PhaseRow(item: ScheduleItem, now: Long, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val context = LocalContext.current
    val timeFormat = remember(context) { android.text.format.DateFormat.getTimeFormat(context) }
    val style = styleOf(item)
    val active = now in item.startTime until item.endTime
    val shape = RoundedCornerShape(28.dp)
    val interaction = remember { MutableInteractionSource() }
    val duration = formatDuration(item.endTime - item.startTime)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .kairoPress(interaction)
            .alpha(if (item.endTime <= now) 0.5f else 1f)
            // Your commitments are solid panels; Kairo's suggestions are only outlined; "now" is ringed in its colour.
            .kairoPanel(shape, outline = style.color.takeIf { active }, filled = !style.suggested || active)
            .clickable(interactionSource = interaction, indication = LocalIndication.current, onClick = onClick)
            .padding(start = 10.dp, end = 18.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(if (style.suggested) Color.Transparent else style.color.copy(alpha = 0.16f))
                .then(if (style.suggested) Modifier.border(1.5.dp, style.color.copy(alpha = 0.6f), CircleShape) else Modifier),
            contentAlignment = Alignment.Center
        ) {
            Icon(painterResource(style.icon), contentDescription = null, tint = style.color, modifier = Modifier.size(18.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(item.title, style = MaterialTheme.typography.titleMedium, color = OrbitStarlight)
            Text(
                if (style.suggested) "Suggested · $duration" else duration,
                style = MaterialTheme.typography.bodySmall,
                color = OrbitMuted
            )
            tripLegs(item)?.let { TripSummaryStrip(it, Modifier.padding(top = 6.dp)) }
        }
        Text(
            if (active) "Now" else timeFormat.format(Date(item.startTime)),
            fontFamily = DisplayFontFamily,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            fontSize = 14.sp,
            color = if (active) style.color else OrbitMuted
        )
    }
}
