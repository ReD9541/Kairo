package com.example.kairo.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.kairo.domain.model.TransitLeg
import com.example.kairo.domain.model.parseTfnswTime
import com.example.kairo.ui.theme.DisplayFontFamily
import com.example.kairo.ui.theme.KairoIcons
import com.example.kairo.ui.theme.KairoRest
import com.example.kairo.ui.theme.KairoSheetColor
import com.example.kairo.ui.theme.transitModeColor
import java.util.Date

// Trips the way Google Maps and Opal Travel show them: line badges, a summary strip, and a stop-by-stop itinerary.

internal fun modeIcon(type: String): Int = when (type) {
    "Train" -> KairoIcons.Train
    "Metro" -> KairoIcons.Metro
    "Light Rail" -> KairoIcons.Lightrail
    "Bus", "Coach", "School Bus" -> KairoIcons.Bus
    "Ferry" -> KairoIcons.Ferry
    "Walk" -> KairoIcons.Walk
    "Car" -> KairoIcons.Car
    else -> KairoIcons.Trip
}

private fun isWalk(leg: TransitLeg) = leg.transportationType == "Walk"

/** The short line name riders know ("T1", "M1", "L2", "610X"); the mode name when TfNSW gives none. */
internal fun lineLabel(leg: TransitLeg): String =
    leg.lineCode?.trim()?.takeIf { it.isNotEmpty() && it.length <= 6 } ?: leg.transportationType

private fun minutesOf(ms: Long) = (ms + 30_000L) / 60_000L

/** Mode-coloured badge with the line name; walks show the walking figure and minutes. */
@Composable
fun LineBadge(leg: TransitLeg, modifier: Modifier = Modifier) {
    if (isWalk(leg)) {
        Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            Icon(painterResource(KairoIcons.Walk), contentDescription = "Walk", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
            Text("${minutesOf(leg.durationMillis)}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    } else {
        val background = transitModeColor(leg.transportationType)
        // Dark text on the bright mode colours (Sydney Trains orange, bus blue), white on the deep ones.
        val content = if (background.luminance() > 0.179f) com.example.kairo.ui.theme.OrbitSpace else Color.White
        Row(
            modifier = modifier
                .clip(RoundedCornerShape(50))
                .background(background)
                .padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(painterResource(modeIcon(leg.transportationType)), contentDescription = null, tint = content, modifier = Modifier.size(14.dp))
            Text(lineLabel(leg), style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = content)
        }
    }
}

/** One-line trip summary: walk 6 › T1 › walk 4. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TripSummaryStrip(legs: List<TransitLeg>, modifier: Modifier = Modifier) {
    FlowRow(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        legs.forEachIndexed { i, leg ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (i > 0) {
                    Icon(
                        painterResource(KairoIcons.ChevronRight),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.size(14.dp).padding(end = 2.dp)
                    )
                }
                LineBadge(leg)
            }
        }
    }
}

/**
 * Stop-by-stop itinerary: times on the left, a rail in the middle (dotted while walking,
 * solid in the line colour on board), stop names and boarding details on the right.
 */
@Composable
fun TripItinerary(legs: List<TransitLeg>, startTime: Long, endTime: Long, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val timeFormat = remember(context) { android.text.format.DateFormat.getTimeFormat(context) }
    // TfNSW's (live) leg times where given, otherwise stacked from the trip start.
    val starts = remember(legs, startTime) {
        var t = startTime
        legs.map { leg -> (parseTfnswTime(leg.departureTime) ?: t).also { t = it + leg.durationMillis } }
    }
    val leave = starts.firstOrNull() ?: startTime
    val arrive = legs.lastOrNull()?.arrivalTime?.let(::parseTfnswTime) ?: endTime

    LazyColumn(modifier = modifier) {
        item {
            Column(modifier = Modifier.padding(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "${timeFormat.format(Date(leave))} – ${timeFormat.format(Date(arrive))}",
                    fontFamily = DisplayFontFamily, fontWeight = FontWeight.Bold, fontSize = 30.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    "${formatDuration(arrive - leave)} door to door",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (legs.isNotEmpty()) TripSummaryStrip(legs)
            }
        }
        itemsIndexed(legs) { i, leg -> LegBlock(leg, timeFormat.format(Date(starts[i]))) }
        legs.lastOrNull()?.let { last ->
            item {
                StopRow(
                    time = timeFormat.format(Date(arrive)),
                    name = last.destination,
                    platform = last.destinationPlatform.takeUnless { isWalk(last) },
                    color = if (isWalk(last)) KairoRest else transitModeColor(last.transportationType)
                )
            }
        }
    }
}

@Composable
private fun LegBlock(leg: TransitLeg, time: String) {
    val walk = isWalk(leg)
    val color = if (walk) KairoRest else transitModeColor(leg.transportationType)
    Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        Text(
            time,
            modifier = Modifier.width(64.dp).padding(top = 1.dp),
            fontFamily = DisplayFontFamily, fontWeight = FontWeight.Bold, fontSize = 17.sp,
            color = MaterialTheme.colorScheme.onSurface
        )
        Canvas(modifier = Modifier.width(24.dp).fillMaxHeight()) {
            val x = size.width / 2
            val r = 6.dp.toPx()
            val cy = 4.dp.toPx() + r
            drawLine(
                color = color,
                start = Offset(x, cy + r),
                end = Offset(x, size.height),
                strokeWidth = if (walk) 3.dp.toPx() else 5.dp.toPx(),
                cap = StrokeCap.Round,
                // Zero-length dashes with round caps draw as dots: the walking line.
                pathEffect = if (walk) PathEffect.dashPathEffect(floatArrayOf(0.1f, 7.dp.toPx())) else null
            )
            drawCircle(KairoSheetColor, r, Offset(x, cy))
            drawCircle(color, r, Offset(x, cy), style = Stroke(2.5.dp.toPx()))
        }
        Column(
            modifier = Modifier.weight(1f).padding(start = 8.dp, bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(leg.origin, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            if (!walk && !leg.originPlatform.isNullOrBlank()) PlatformChip(leg.originPlatform, color)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LineBadge(leg)
                Text(
                    if (walk) "Walk" else leg.towards?.let { "towards $it" } ?: leg.transportationName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2
                )
            }
            Text(formatDuration(leg.durationMillis), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun StopRow(time: String, name: String, platform: String?, color: Color) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Text(
            time,
            modifier = Modifier.width(64.dp).padding(top = 1.dp),
            fontFamily = DisplayFontFamily, fontWeight = FontWeight.Bold, fontSize = 17.sp,
            color = MaterialTheme.colorScheme.onSurface
        )
        Canvas(modifier = Modifier.width(24.dp).height(24.dp)) {
            val r = 7.dp.toPx()
            drawCircle(color, r, Offset(size.width / 2, 4.dp.toPx() + r))
        }
        Column(modifier = Modifier.weight(1f).padding(start = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(name, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            if (!platform.isNullOrBlank()) PlatformChip(platform, color)
            Text("Arrive", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun PlatformChip(text: String, color: Color) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = color,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.16f))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    )
}
