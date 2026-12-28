package com.example.kairo.ui

import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.Canvas
import androidx.compose.ui.res.painterResource
import com.example.kairo.ui.theme.*
import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.kairo.viewmodel.Milestone
import com.example.kairo.viewmodel.MilestoneViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MilestoneScreen() {
    val context = LocalContext.current
    val application = context.applicationContext as Application
    val viewModel: MilestoneViewModel = viewModel(
        factory = MilestoneViewModel.provideFactory(application)
    )

    val milestones by viewModel.milestones.collectAsState()
    var newMilestoneTitle by remember { mutableStateOf("") }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom
            ) {
                KairoTextField(
                    value = newMilestoneTitle,
                    onValueChange = { newMilestoneTitle = it },
                    label = "Add custom milestone",
                    modifier = Modifier.weight(1f),
                    singleLine = true
                )
                Spacer(modifier = Modifier.width(8.dp))
                KairoButton(
                    text = "Add",
                    primary = true,
                    onClick = {
                        if (newMilestoneTitle.isNotBlank()) {
                            viewModel.addCustomMilestone(newMilestoneTitle)
                            newMilestoneTitle = ""
                        }
                    }
                )
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val starred = milestones.filter { it.isMainGoal && !it.isCompleted }
                val open = milestones.filter { !it.isMainGoal && !it.isCompleted }
                val done = milestones.filter { it.isCompleted }
                if (milestones.isEmpty()) {
                    item(key = "empty") {
                        KairoEmptyState(
                            title = "No milestones yet",
                            body = "Add one above, or connect your college calendar in Settings to pull in assignments."
                        )
                    }
                }
                listOf("Starred" to starred, "Coming up" to open, "Done" to done).forEach { (label, group) ->
                    if (group.isNotEmpty()) {
                        item(key = "section_$label") {
                            KairoSectionTitle(label, modifier = Modifier.padding(start = 4.dp, top = 12.dp, bottom = 4.dp))
                        }
                        items(group, key = { it.id }) { milestone -> MilestoneListItem(milestone, viewModel) }
                    }
                }
            }
            Spacer(modifier = Modifier.height(100.dp))
        }
    }
}

@Composable
fun MilestoneCardItem(
    milestone: Milestone,
    viewModel: MilestoneViewModel
) {
    var editing by remember { mutableStateOf(false) }
    if (editing) MilestoneDialog(milestone.id) { editing = false }
    val work by viewModel.work.collectAsState()
    KairoCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = "Priority and steps") { editing = true }
            .alpha(if (milestone.isCompleted) 0.5f else 1.0f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OrbitCheck(milestone.isCompleted, milestone.title) { viewModel.toggleMilestone(milestone.id) }
            Spacer(modifier = Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = milestone.title,
                    style = MaterialTheme.typography.titleMedium
                )
                val steps = work[milestone.id]?.steps.orEmpty()
                val detail = listOfNotNull(milestone.dateStr.ifBlank { null }, if (steps.isEmpty()) null else "${steps.count { it.done }} of ${steps.size} steps").joinToString(" · ")
                if (detail.isNotEmpty()) {
                    Text(
                        text = detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                    )
                }
            }
            IconButton(
                onClick = { viewModel.toggleMainGoal(milestone.id) },
                enabled = !milestone.isCompleted
            ) {
                Icon(
                    painter = painterResource(if (milestone.isMainGoal && !milestone.isCompleted) KairoIcons.StarFilled else KairoIcons.Star),
                    contentDescription = "Main Goal",
                    tint = if (milestone.isMainGoal && !milestone.isCompleted) KairoStudy else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f)
                )
            }
        }
    }
}

/** Orbit's round check: an empty track ring, or a filled halo with a tick when done. */
@Composable
private fun OrbitCheck(checked: Boolean, label: String, onToggle: () -> Unit) {
    val halo = MaterialTheme.colorScheme.primary
    val ink = MaterialTheme.colorScheme.onPrimary
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = { onToggle() })
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.size(28.dp)) {
            if (checked) {
                drawCircle(halo)
                val w = size.width
                val tick = Path().apply { moveTo(w * 0.28f, w * 0.52f); lineTo(w * 0.44f, w * 0.68f); lineTo(w * 0.73f, w * 0.36f) }
                drawPath(tick, ink, style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            } else {
                drawCircle(com.example.kairo.ui.theme.OrbitTrack, radius = size.minDimension / 2 - 1.dp.toPx(), style = Stroke(2.dp.toPx()))
            }
        }
    }
}

/** One milestone row; your own milestones can be swiped away. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MilestoneListItem(milestone: Milestone, viewModel: MilestoneViewModel) {
                    val canSwipeToDelete = milestone.isCustom

                    if (canSwipeToDelete) {
                        val dismissState = rememberSwipeToDismissBoxState(
                            confirmValueChange = { dismissValue ->
                                if (dismissValue == SwipeToDismissBoxValue.EndToStart || dismissValue == SwipeToDismissBoxValue.StartToEnd) {
                                    viewModel.deleteCustomMilestone(milestone.id)
                                    true
                                } else false
                            }
                        )

                        SwipeToDismissBox(
                            state = dismissState,
                            enableDismissFromStartToEnd = true,
                            enableDismissFromEndToStart = true,
                            backgroundContent = {
                                val isSwiping = dismissState.targetValue != SwipeToDismissBoxValue.Settled || dismissState.progress > 0f
                                val isActivelySwiping = isSwiping && (dismissState.dismissDirection == SwipeToDismissBoxValue.EndToStart || dismissState.dismissDirection == SwipeToDismissBoxValue.StartToEnd)
                                val color = if (isActivelySwiping) MaterialTheme.colorScheme.error.copy(alpha = 0.85f) else Color.Transparent
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(color, shape = KairoCardShape)
                                        .padding(horizontal = 20.dp),
                                    contentAlignment = if (dismissState.dismissDirection == SwipeToDismissBoxValue.StartToEnd) Alignment.CenterStart else Alignment.CenterEnd
                                ) {
                                    if (isActivelySwiping) {
                                        Icon(
                                            painter = painterResource(KairoIcons.Delete),
                                            contentDescription = "Delete Milestone",
                                            tint = Color.White
                                        )
                                    }
                                }
                            }
                        ) {
                            MilestoneCardItem(milestone = milestone, viewModel = viewModel)
                        }
                    } else {
                        MilestoneCardItem(milestone = milestone, viewModel = viewModel)
                    }
}
