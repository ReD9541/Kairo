package com.example.kairo.ui

import androidx.compose.ui.res.painterResource
import com.example.kairo.ui.theme.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.kairo.domain.model.ScheduleItem
import com.example.kairo.domain.model.TransitLeg
import com.example.kairo.ui.theme.KairoTheme
import com.example.kairo.viewmodel.DashboardViewModel
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun EventDetailPopup(
    itemId: String,
    viewModel: DashboardViewModel,
    onDismiss: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()
    val item = uiState.scheduleItems.find { it.id == itemId }
    val manualEventIds by viewModel.manualEventIds.collectAsState()
    var confirmDelete by remember { mutableStateOf(false) }

    val formatter = remember { SimpleDateFormat("hh:mm a, EEE, d MMM yyyy", Locale.getDefault()) }
    val timeFormatter = remember { SimpleDateFormat("hh:mm a", Locale.getDefault()) }

    val isTransit = item is ScheduleItem.TransitTo || item is ScheduleItem.TransitHome
    val transitLegs: List<TransitLeg> = when (item) {
        is ScheduleItem.TransitTo -> item.legs
        is ScheduleItem.TransitHome -> item.legs
        else -> emptyList()
    }
    val transitDurationMillis: Long = when (item) {
        is ScheduleItem.TransitTo -> item.durationMillis
        is ScheduleItem.TransitHome -> item.durationMillis
        else -> 0L
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        KairoTheme {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 24.dp),
                contentAlignment = if (isTransit) Alignment.Center else Alignment.BottomCenter
            ) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth(0.92f)
                        .then(
                            if (isTransit) Modifier.fillMaxHeight(0.85f) else Modifier.wrapContentHeight()
                        ),
                    shape = KairoCardShape,
                    colors = CardDefaults.cardColors(containerColor = KairoSheetColor)
                ) {
                    Box(modifier = Modifier.padding(20.dp).wrapContentHeight()) {
                        if (item == null) {
                            Text(
                                text = "Item not found.",
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.align(Alignment.Center)
                            )
                        } else {
                            Column(modifier = Modifier.wrapContentHeight()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = item.title,
                                        style = MaterialTheme.typography.titleLarge,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f)
                                    )
                                    com.example.kairo.ui.theme.KairoRoundButton(KairoIcons.Close, "Close", onDismiss, container = com.example.kairo.ui.theme.OrbitPanelDeep)
                                }

                                Spacer(modifier = Modifier.height(12.dp))

                                if (isTransit) {
                                    TripItinerary(
                                        legs = transitLegs,
                                        startTime = item.startTime,
                                        endTime = item.endTime,
                                        modifier = Modifier.weight(1f)
                                    )
                                } else {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .verticalScroll(rememberScrollState()),
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(painterResource(KairoIcons.Clock), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Text(
                                                text = "${timeFormatter.format(Date(item.startTime))} - ${timeFormatter.format(Date(item.endTime))}",
                                                style = MaterialTheme.typography.bodyLarge,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }

                                        when (item) {
                                            is ScheduleItem.Event -> {
                                                item.location?.let { loc ->
                                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                                        Icon(painterResource(KairoIcons.Pin), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                                                        Spacer(modifier = Modifier.width(12.dp))
                                                        Text(text = loc, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                    }
                                                }
                                                if (!item.description.isNullOrBlank()) {
                                                    Spacer(modifier = Modifier.height(4.dp))
                                                    Text(text = "Description:", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                                                    Text(text = item.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                                if (item.eventId in manualEventIds) {
                                                    TextButton(onClick = { confirmDelete = true }) {
                                                        Icon(painterResource(KairoIcons.Delete), contentDescription = null, tint = MaterialTheme.colorScheme.error)
                                                        Spacer(modifier = Modifier.width(8.dp))
                                                        Text("Delete event", color = MaterialTheme.colorScheme.error)
                                                    }
                                                }
                                                if (confirmDelete) {
                                                    AlertDialog(
                                                        onDismissRequest = { confirmDelete = false },
                                                        title = { Text("Delete \"${item.title}\"?") },
                                                        text = { Text("This removes the event you added in Kairo. It can't be undone.") },
                                                        confirmButton = {
                                                            TextButton(onClick = {
                                                                confirmDelete = false
                                                                viewModel.deleteManualEvent(item.eventId)
                                                                onDismiss()
                                                            }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                                                        },
                                                        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } }
                                                    )
                                                }
                                            }
                                            is ScheduleItem.Decompression -> {
                                                Text(text = item.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                            is ScheduleItem.MorningRoutine -> {
                                                Text(text = "Activities: ${item.activities.joinToString(", ")}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                            is ScheduleItem.MealPrepAndEat -> {
                                                Text(text = "Type: ${item.mealType}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                            is ScheduleItem.StudySetup -> {
                                                Text(text = item.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                            is ScheduleItem.DeepStudy -> {
                                                Text(text = "Task: ${item.taskName}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                            is ScheduleItem.MicroBreak -> {
                                                Text(text = item.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                            is ScheduleItem.Sleep -> {
                                                Text(text = item.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                            is ScheduleItem.FocusBlock -> {
                                                val mins = (item.endTime - item.startTime) / 60000
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Icon(painterResource(KairoIcons.Clock), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                                                    Spacer(modifier = Modifier.width(12.dp))
                                                    Text(text = "$mins minutes block", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                                if (item.suggestedActivities.isNotEmpty()) {
                                                    Spacer(modifier = Modifier.height(4.dp))
                                                    Text(text = "Suggested Activities:", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                                                    item.suggestedActivities.forEach { act ->
                                                        Text(text = "• $act", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                    }
                                                }
                                            }
                                            else -> {}
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
