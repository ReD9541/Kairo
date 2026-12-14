package com.example.kairo.ui

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.example.kairo.ui.theme.KairoCardShape
import com.example.kairo.ui.theme.KairoHairline
import com.example.kairo.ui.theme.KairoSheetColor
import java.util.Calendar
import java.util.TimeZone

// Themed date and time pickers (the platform dialogs ignore the app theme and render light).

/** Material's DatePicker works in UTC midnights; Kairo keeps local times. These convert a calendar day between the two. */
internal fun localDayToUtcMidnight(localMillis: Long): Long {
    val local = Calendar.getInstance().apply { timeInMillis = localMillis }
    return Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
        clear()
        set(local.get(Calendar.YEAR), local.get(Calendar.MONTH), local.get(Calendar.DAY_OF_MONTH))
    }.timeInMillis
}

/** Noon, not midnight, so a DST change can't push the day backwards. */
internal fun utcMidnightToLocalNoon(utcMillis: Long): Long {
    val utc = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = utcMillis }
    return Calendar.getInstance().apply {
        clear()
        set(utc.get(Calendar.YEAR), utc.get(Calendar.MONTH), utc.get(Calendar.DAY_OF_MONTH), 12, 0)
    }.timeInMillis
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KairoDatePickerDialog(initialMillis: Long, onPick: (Long) -> Unit, onDismiss: () -> Unit) {
    val state = rememberDatePickerState(initialSelectedDateMillis = localDayToUtcMidnight(initialMillis))
    val scheme = MaterialTheme.colorScheme
    val colors = DatePickerDefaults.colors(
        containerColor = KairoSheetColor,
        titleContentColor = scheme.onSurfaceVariant,
        headlineContentColor = scheme.onSurface,
        weekdayContentColor = scheme.onSurfaceVariant,
        subheadContentColor = scheme.onSurfaceVariant,
        navigationContentColor = scheme.onSurface,
        yearContentColor = scheme.onSurface,
        currentYearContentColor = scheme.primary,
        selectedYearContainerColor = scheme.primary,
        selectedYearContentColor = scheme.onPrimary,
        dayContentColor = scheme.onSurface,
        selectedDayContainerColor = scheme.primary,
        selectedDayContentColor = scheme.onPrimary,
        todayContentColor = scheme.primary,
        todayDateBorderColor = scheme.primary,
        dividerColor = KairoHairline
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    state.selectedDateMillis?.let { onPick(utcMidnightToLocalNoon(it)) }
                    onDismiss()
                },
                enabled = state.selectedDateMillis != null
            ) { Text("Done") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        shape = KairoCardShape,
        colors = colors
    ) {
        DatePicker(state = state, colors = colors)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KairoTimePickerDialog(title: String, hour: Int, minute: Int, onPick: (Int, Int) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val state = rememberTimePickerState(hour, minute, is24Hour = android.text.format.DateFormat.is24HourFormat(context))
    val scheme = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = KairoSheetColor,
        shape = KairoCardShape,
        title = { Text(title, style = MaterialTheme.typography.titleMedium) },
        text = {
            TimePicker(
                state = state,
                colors = TimePickerDefaults.colors(
                    containerColor = KairoSheetColor,
                    clockDialColor = com.example.kairo.ui.theme.OrbitPanelDeep,
                    clockDialSelectedContentColor = scheme.onPrimary,
                    clockDialUnselectedContentColor = scheme.onSurface,
                    selectorColor = scheme.primary,
                    periodSelectorBorderColor = KairoHairline,
                    periodSelectorSelectedContainerColor = scheme.primary.copy(alpha = 0.2f),
                    periodSelectorUnselectedContainerColor = Color.Transparent,
                    periodSelectorSelectedContentColor = scheme.primary,
                    periodSelectorUnselectedContentColor = scheme.onSurfaceVariant,
                    timeSelectorSelectedContainerColor = scheme.primary.copy(alpha = 0.2f),
                    timeSelectorUnselectedContainerColor = com.example.kairo.ui.theme.OrbitPanelDeep,
                    timeSelectorSelectedContentColor = scheme.primary,
                    timeSelectorUnselectedContentColor = scheme.onSurface
                )
            )
        },
        confirmButton = {
            TextButton(onClick = {
                onPick(state.hour, state.minute)
                onDismiss()
            }) { Text("Set") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
