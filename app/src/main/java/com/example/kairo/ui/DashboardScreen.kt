package com.example.kairo.ui

import com.example.kairo.ui.theme.KairoIcons
import androidx.compose.ui.res.painterResource
import android.Manifest
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import com.example.kairo.ui.theme.DisplayFontFamily
import com.example.kairo.ui.theme.KairoEmptyState
import com.example.kairo.ui.theme.KairoHairline
import com.example.kairo.ui.theme.kairoPanel
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.FilterChipDefaults
import com.example.kairo.ui.theme.KairoPillShape
import com.example.kairo.ui.theme.KairoRoundButton
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.DirectionsTransit
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.FreeBreakfast
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.SelfImprovement
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.kairo.domain.model.ScheduleItem
import com.example.kairo.viewmodel.DashboardViewModel
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.rememberPermissionState
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalPermissionsApi::class, ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    viewModel: DashboardViewModel,
    onEventClick: (String) -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()
    val quickMealActive by viewModel.quickMealActive.collectAsState()
    val runningLateMins by viewModel.runningLateMins.collectAsState()

    val calendarPermissionState = rememberPermissionState(
        Manifest.permission.READ_CALENDAR
    )

    LaunchedEffect(calendarPermissionState.status) {
        if (!calendarPermissionState.status.isGranted) {
            calendarPermissionState.launchPermissionRequest()
        }
    }

    // Leave-now reminders need notification access (Android 13+). Asked after calendar so the prompts don't stack.
    if (android.os.Build.VERSION.SDK_INT >= 33) {
        val notificationPermissionState = rememberPermissionState(Manifest.permission.POST_NOTIFICATIONS)
        LaunchedEffect(calendarPermissionState.status.isGranted) {
            if (calendarPermissionState.status.isGranted && !notificationPermissionState.status.isGranted) {
                notificationPermissionState.launchPermissionRequest()
            }
        }
    }

    Box(
        modifier = Modifier.fillMaxSize()
    ) {
        if (!calendarPermissionState.status.isGranted) {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("Calendar permission is required to view your schedule.")
                Spacer(modifier = Modifier.height(16.dp))
                Button(onClick = { calendarPermissionState.launchPermissionRequest() }) {
                    Text("Grant Permission")
                }
            }
        } else if (uiState.isLoading && uiState.scheduleItems.isEmpty()) { // later reloads keep the timeline on screen
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                CircularProgressIndicator()
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = "Loading your schedule...",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else if (uiState.error != null && uiState.scheduleItems.isEmpty()) {
            Column(
                modifier = Modifier.align(Alignment.Center).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Couldn't build your schedule: ${uiState.error}",
                    color = MaterialTheme.colorScheme.error
                )
                Spacer(modifier = Modifier.height(16.dp))
                Button(onClick = { viewModel.loadSchedule() }) { Text("Try again") }
                TextButton(onClick = { viewModel.resetToCurrentWeek() }) { Text("Back to today") }
            }
        } else if (uiState.scheduleItems.isEmpty()) {
            KairoEmptyState(
                title = "Nothing planned",
                body = "Add an event with the + button, or connect a calendar in Settings.",
                modifier = Modifier.align(Alignment.Center)
            )
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                // Ticks so the clock, "now" highlight and past/active cards stay current.
                val now by produceState(System.currentTimeMillis()) {
                    while (true) {
                        kotlinx.coroutines.delay(30_000)
                        value = System.currentTimeMillis()
                    }
                }

                val dateFormatter = remember { SimpleDateFormat("EEEE, d MMMM yyyy", Locale.getDefault()) }
                val timeFormatter = remember { SimpleDateFormat("hh:mm a", Locale.getDefault()) }
                
                val selectedDateMillis by viewModel.selectedDateMillis.collectAsState()
                val context = LocalContext.current

                val selectedCal = remember(selectedDateMillis) {
                    Calendar.getInstance().apply { timeInMillis = selectedDateMillis }
                }

                val mondayCal = remember(selectedDateMillis) {
                    Calendar.getInstance().apply {
                        firstDayOfWeek = Calendar.MONDAY
                        timeInMillis = selectedDateMillis
                        set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
                        set(Calendar.HOUR_OF_DAY, 0)
                        set(Calendar.MINUTE, 0)
                        set(Calendar.SECOND, 0)
                        set(Calendar.MILLISECOND, 0)
                    }
                }

                val sundayCal = remember(mondayCal) {
                    (mondayCal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, 6) }
                }

                val weekDays = remember(mondayCal) {
                    (0..6).map { dayOffset ->
                        (mondayCal.clone() as Calendar).apply {
                            add(Calendar.DAY_OF_YEAR, dayOffset)
                        }
                    }
                }

                fun isSameDay(c1: Calendar, c2: Calendar): Boolean {
                    return c1.get(Calendar.YEAR) == c2.get(Calendar.YEAR) &&
                           c1.get(Calendar.DAY_OF_YEAR) == c2.get(Calendar.DAY_OF_YEAR)
                }

                val rangeFormatter = remember { SimpleDateFormat("d MMM", Locale.getDefault()) }
                val weekRangeText = "${rangeFormatter.format(mondayCal.time)} – ${rangeFormatter.format(sundayCal.time)}"

                var showDatePicker by remember { mutableStateOf(false) }
                val weekdayFormatter = remember { SimpleDateFormat("EEE", Locale.getDefault()) }
                fun shiftWeek(weeks: Int) = viewModel.setSelectedDate(
                    (selectedCal.clone() as Calendar).apply { add(Calendar.WEEK_OF_YEAR, weeks) }.timeInMillis
                )

                // Week header: ‹ range ›, a Today shortcut when you've wandered off, and the full calendar
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 8.dp, end = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    KairoRoundButton(KairoIcons.ChevronLeft, "Previous week", { shiftWeek(-1) }, container = Color.Transparent)
                    Text(weekRangeText, fontFamily = DisplayFontFamily, fontWeight = FontWeight.Medium, fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurface)
                    KairoRoundButton(KairoIcons.ChevronRight, "Next week", { shiftWeek(1) }, container = Color.Transparent)
                    Spacer(modifier = Modifier.weight(1f))
                    if (!isSameDay(selectedCal, Calendar.getInstance())) {
                        TextButton(onClick = { viewModel.resetToCurrentWeek() }) { Text("Today") }
                    }
                    KairoRoundButton(KairoIcons.Event, "Pick a date", { showDatePicker = true })
                }

                // Seven equal day cells; swipe sideways to change week
                var dragTotal by remember { mutableStateOf(0f) }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .pointerInput(selectedDateMillis) {
                            detectHorizontalDragGestures(
                                onDragEnd = {
                                    if (kotlin.math.abs(dragTotal) > 80.dp.toPx()) shiftWeek(if (dragTotal < 0) 1 else -1)
                                    dragTotal = 0f
                                },
                                onDragCancel = { dragTotal = 0f }
                            ) { _, amount -> dragTotal += amount }
                        },
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    weekDays.forEach { dayCal ->
                        val isSelected = isSameDay(dayCal, selectedCal)
                        val isToday = isSameDay(dayCal, Calendar.getInstance())
                        val cellShape = RoundedCornerShape(percent = 50)
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 64.dp)
                                .then(
                                    if (isSelected) Modifier.clip(cellShape).background(MaterialTheme.colorScheme.primary)
                                    else Modifier.kairoPanel(cellShape, outline = MaterialTheme.colorScheme.primary.takeIf { isToday })
                                )
                                .clickable(onClickLabel = "Show ${dateFormatter.format(dayCal.time)}") {
                                    viewModel.setSelectedDate(dayCal.timeInMillis)
                                }
                                .padding(vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                weekdayFormatter.format(dayCal.time).uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                dayCal.get(Calendar.DAY_OF_MONTH).toString(),
                                fontFamily = DisplayFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 20.sp,
                                color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                if (showDatePicker) {
                    KairoDatePickerDialog(
                        initialMillis = selectedDateMillis,
                        onPick = { viewModel.setSelectedDate(it) },
                        onDismiss = { showDatePicker = false }
                    )
                }

                // Quick Action Bar for Human Schedule Adjustments
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = quickMealActive,
                        onClick = { viewModel.toggleQuickMealMode() },
                        label = { Text("Quick meal", fontSize = 12.sp) },
                        shape = KairoPillShape,
                        colors = orbitChipColors(),
                        border = null,
                        leadingIcon = { Icon(painterResource(KairoIcons.MealQuick), contentDescription = null, modifier = Modifier.size(14.dp)) }
                    )

                    FilterChip(
                        selected = runningLateMins > 0,
                        onClick = {
                            if (runningLateMins > 0) viewModel.resetRunningLate() else viewModel.addRunningLate15Mins()
                        },
                        label = {
                            Text(if (runningLateMins > 0) "Running late · +$runningLateMins min" else "Running late", fontSize = 12.sp)
                        },
                        shape = KairoPillShape,
                        colors = orbitChipColors(),
                        border = null,
                        leadingIcon = { Icon(painterResource(KairoIcons.Clock), contentDescription = null, modifier = Modifier.size(14.dp)) }
                    )
                }

                val listState = rememberLazyListState()
                val dayMidnight = remember(selectedDateMillis) {
                    Calendar.getInstance().apply {
                        timeInMillis = selectedDateMillis
                        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
                    }.timeInMillis
                }
                // Open/closed choice per phase, reset when you switch day.
                val expandedPhases = remember(selectedDateMillis) { mutableStateMapOf<DayPhase, Boolean>() }

                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .navigationBarsPadding(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    phaseTimeline(uiState.scheduleItems, now, dayMidnight, expandedPhases, onEventClick)
                }
            }
        }
    }
}

/** Orbit chips: panel pills that fill with the halo when on. */
@Composable
private fun orbitChipColors() = FilterChipDefaults.filterChipColors(
    containerColor = com.example.kairo.ui.theme.OrbitPanel,
    labelColor = com.example.kairo.ui.theme.OrbitStarlight,
    iconColor = com.example.kairo.ui.theme.OrbitMuted,
    selectedContainerColor = MaterialTheme.colorScheme.primary,
    selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
    selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary
)
