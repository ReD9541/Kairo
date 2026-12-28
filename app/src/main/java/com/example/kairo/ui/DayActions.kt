package com.example.kairo.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.example.kairo.data.Extras
import com.example.kairo.domain.model.*
import com.example.kairo.notifications.LeaveReminder
import com.example.kairo.ui.theme.*
import com.example.kairo.viewmodel.DashboardViewModel
import com.example.kairo.viewmodel.Milestone
import com.example.kairo.viewmodel.MilestoneViewModel

/** What you can do with a block: the trip's buttons, or finishing, skipping and ticking off a suggestion. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ItemActions(item: ScheduleItem, viewModel: DashboardViewModel, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val now = System.currentTimeMillis()
    val active = now in item.startTime until item.endTime
    val today = android.text.format.DateUtils.isToday(item.startTime)
    var going by remember { mutableStateOf(LeaveReminder.going(context) == item.id) }
    var milestone by remember { mutableStateOf<String?>(null) }
    fun act(run: () -> Unit) { run(); onDismiss() }

    FlowRow(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (item.tripLegs != null) {
            val destination = (item as? ScheduleItem.TransitTo)?.destination ?: (item as ScheduleItem.TransitHome).destination
            if (today && item.endTime > now) {
                if (going) KairoButton("End trip", { LeaveReminder.end(context); going = false }, primary = true)
                else KairoButton("Start trip", { LeaveReminder.start(context, item); going = true }, primary = true)
            }
            KairoButton("Directions", {
                runCatching { context.startActivity(LeaveReminder.mapsIntent(context, destination, item.byCar)) }
            })
            if (today && item.endTime > now && !going) KairoButton(if (item.byCar) "Leave later" else "Take a later one", { act { viewModel.missed(item) } })
        }
        if (item is ScheduleItem.DeepStudy && item.stepId != null) KairoButton("Step done", { act { viewModel.stepDone(item) } }, primary = true)
        if (item is ScheduleItem.DeepStudy && item.goalId != null) KairoButton("Priority and steps", { milestone = item.goalId })
        if (today && item.canSkip && item.endTime > now) {
            if (active) KairoButton(if ((item as? ScheduleItem.DeepStudy)?.stepId != null) "Stop for now" else "Done early", { act { viewModel.finish(item) } })
            KairoButton("Skip", { act { viewModel.skip(item) } })
        }
        if (item.wasSkipped && item.endTime > now) KairoButton("Put it back", { act { viewModel.unskip(item) } })
    }
    milestone?.let { MilestoneDialog(it) { milestone = null } }
}

/** How one milestone fits into your days: how much it matters, when it's due, and the steps to get there. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MilestoneDialog(id: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val model: MilestoneViewModel = androidx.lifecycle.viewmodel.compose.viewModel(
        factory = MilestoneViewModel.provideFactory(context.applicationContext as android.app.Application))
    val all by model.milestones.collectAsState()
    val work by model.work.collectAsState()
    val milestone: Milestone = all.firstOrNull { it.id == id } ?: return
    val steps = work[id]?.steps.orEmpty()
    val priority = if (milestone.isMainGoal) Priority.HIGH else (work[id]?.level?.takeIf { it != Priority.HIGH } ?: Priority.NORMAL)
    var new by remember { mutableStateOf("") }
    var picking by remember { mutableStateOf(false) }
    fun add() { if (new.isNotBlank()) { model.setSteps(id, steps + Step(title = new.trim())); new = "" } }

    AlertDialog(
        onDismissRequest = { add(); onDismiss() },
        confirmButton = { TextButton(onClick = { add(); onDismiss() }) { Text("Done") } },
        containerColor = KairoSheetColor,
        title = { Text(milestone.title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Priority.entries.forEach { p -> FilterChip(selected = p == priority, onClick = { model.setPriority(id, p) }, label = { Text(p.label) }) }
                }
                Text(when (priority) {
                    Priority.OFF -> "Kairo leaves it out of your days until you raise this."
                    Priority.LOW -> "Gets a study block when there's room."
                    Priority.NORMAL -> "Takes turns with your other milestones."
                    Priority.HIGH -> "Gets a block first and most often, even on busy days."
                }, style = MaterialTheme.typography.bodySmall)
                if (milestone.isCustom) Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { picking = true }) { Text(if (milestone.dateStr.isBlank()) "Add a due date" else "Due ${milestone.dateStr}") }
                    if (milestone.dateStr.isNotBlank()) TextButton(onClick = { model.setDue(id, null) }) { Text("Clear") }
                } else if (milestone.dateStr.isNotBlank()) Text("Due ${milestone.dateStr}")

                KairoSectionTitle("Steps")
                steps.forEach { step ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Row(
                            Modifier.weight(1f).heightIn(min = 48.dp).toggleable(step.done, role = Role.Checkbox) { done -> model.setSteps(id, steps.map { if (it.id == step.id) it.copy(done = done) else it }) },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(step.done, onCheckedChange = null)
                            Spacer(Modifier.width(8.dp))
                            Text(step.title, textDecoration = if (step.done) TextDecoration.LineThrough else null)
                        }
                        KairoRoundButton(KairoIcons.Close, "Remove ${step.title}", { model.setSteps(id, steps - step) }, container = androidx.compose.ui.graphics.Color.Transparent)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    KairoTextField(value = new, onValueChange = { new = it }, label = "Add a step", modifier = Modifier.weight(1f), singleLine = true)
                    TextButton(onClick = { add() }) { Text("Add") }
                }
                if (steps.none { it.done }) {
                    Text(if (steps.isEmpty()) "Split it up for me" else "Split it differently", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("Small" to 2, "Medium" to 4, "Large" to 8).forEach { (name, n) ->
                            AssistChip(onClick = { model.setSteps(id, Work.split(n)) }, label = { Text("$name · $n") })
                        }
                    }
                }
                Text(stepsNote(context, milestone, steps), style = MaterialTheme.typography.bodySmall)
            }
        }
    )
    if (picking) KairoDatePickerDialog(
        initialMillis = com.example.kairo.data.Milestones.parse(milestone.dateStr) ?: (System.currentTimeMillis() + 7 * 86_400_000L),
        onPick = { model.setDue(id, it) },
        onDismiss = { picking = false }
    )
}

private fun stepsNote(context: android.content.Context, milestone: Milestone, steps: List<Step>): String {
    if (steps.isEmpty()) return "Each step is about one study block. Without steps, blocks just carry the milestone's name until you tick it off."
    val due = com.example.kairo.data.Milestones.parse(milestone.dateStr)?.let { it + 86_400_000L }
    val goal = Goal(milestone.id, "", steps = steps, due = due)
    val left = goal.left.size
    if (left == 0) return "All steps are done."
    if (due == null) return "$left to go, about one study block each."
    val pace = goal.pace(System.currentTimeMillis() / 86_400_000L * 86_400_000L)
    val blocks = Extras(context).blocks
    return if (pace > blocks) "$left to go. That's $pace a day to finish in time, more than your $blocks study blocks. Move the date, or cut a step."
    else "$left to go. $pace a day gets you there in time."
}

/** Questions and warnings above the day. */
@Composable
internal fun DayNotes(viewModel: DashboardViewModel, items: List<ScheduleItem>, missed: List<String>, now: Long) {
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        viewModel.toAsk(items, now)?.let { s ->
            KairoCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("Did you finish this step?", style = MaterialTheme.typography.labelLarge)
                    Text(s.title)
                    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        KairoButton("Yes, done", { viewModel.stepDone(s) }, primary = true)
                        KairoButton("Not yet", { viewModel.answered(s) })
                    }
                }
            }
        }
        if (missed.isNotEmpty()) Text(
            "Couldn't plan a trip to ${missed.joinToString(", ") { it.substringBefore(',') }}. Check the address or your connection.",
            style = MaterialTheme.typography.bodySmall, color = OrbitMoon
        )
        val context = LocalContext.current
        var onTime by remember { mutableStateOf(true) }
        // Checked again on coming back from the setting.
        LifecycleResumeEffect(Unit) { onTime = LeaveReminder.onTime(context); onPauseOrDispose {} }
        if (!onTime && items.any { it.startTime > now && (it is ScheduleItem.TransitTo || it is ScheduleItem.TransitHome) }) Column {
            Text("Leave reminders can come several minutes off, because \"Alarms & reminders\" is off for Kairo.", style = MaterialTheme.typography.bodySmall, color = OrbitMoon)
            TextButton({
                runCatching { context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.fromParts("package", context.packageName, null))) }
            }) { Text("Turn it on") }
        }
    }
}

/** The settings the first Kairo didn't have. They save as you change them. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ExtrasSettings() {
    val context = LocalContext.current
    val extras = remember { Extras(context) }
    val changed by Extras.changes.collectAsState()
    var drives by remember(changed) { mutableStateOf(extras.drives) }

    KairoCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            KairoSectionTitle("Travel by")
            Choice(listOf("Public transport", "Car"), if (drives) 1 else 0) { drives = it == 1; extras.drives = drives; LeaveReminder.forget(context) }
            if (drives) {
                val avoid = remember(changed) { extras.avoid }
                listOf("tolls" to "Avoid tolls", "highways" to "Avoid freeways", "ferries" to "Avoid ferries").forEach { (key, label) ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(key in avoid, role = Role.Switch) { on ->
                            extras.avoid = if (on) avoid + key else avoid - key
                            LeaveReminder.forget(context)
                        },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(label, Modifier.weight(1f))
                        Switch(key in avoid, onCheckedChange = null)
                    }
                }
                Text("Park and walk in")
                val minutes = listOf(0, 5, 10, 15)
                Choice(minutes.map { "$it min" }, remember(changed) { minutes.indexOf(extras.parking) }) { extras.parking = minutes[it] }
                Text("Allow extra for traffic")
                val extra = listOf(0, 10, 25, 50)
                Choice(extra.map { "$it%" }, remember(changed) { extra.indexOf(extras.traffic) }) { extras.traffic = extra[it] }
                Text("Drive times come from OpenStreetMap and don't include live traffic. The two ends of each drive are sent to its free server.", style = MaterialTheme.typography.bodySmall, color = OrbitMuted)
            }
        }
    }
    KairoCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            KairoSectionTitle("Study blocks a day")
            val counts = listOf(1, 2, 3, 4, 5, 6)
            Choice(counts.map { "$it" }, remember(changed) { counts.indexOf(extras.blocks) }) { extras.blocks = counts[it] }
            KairoSectionTitle("Look")
            val looks = Palettes.names
            Choice(looks.map { it.second }, remember(changed) { looks.indexOfFirst { it.first == extras.look } }) { extras.look = looks[it].first }
            Choice(listOf("Like the phone", "Day", "Night"), remember(changed) { extras.tone }) { extras.tone = it }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Choice(options: List<String>, selected: Int, pick: (Int) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEachIndexed { i, text -> FilterChip(selected = i == selected, onClick = { pick(i) }, label = { Text(text) }) }
    }
}
