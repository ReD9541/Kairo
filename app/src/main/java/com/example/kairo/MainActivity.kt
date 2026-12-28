package com.example.kairo

import androidx.compose.foundation.layout.width
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.clip
import android.os.Bundle
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.Text
import androidx.compose.material3.Surface
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.background
import com.example.kairo.ui.theme.DarkBackgroundStart
import com.example.kairo.ui.theme.DarkBackgroundEnd
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.Image
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.kairo.ui.*
import com.example.kairo.ui.theme.*

class MainActivity : ComponentActivity() {
    /** Keeps the cloud copy current on the way in and on the way out. Does nothing signed out. */
    private fun sync() {
        val auth = com.example.kairo.data.repository.AuthRepository(com.example.kairo.data.PreferencesManager(applicationContext))
        kotlinx.coroutines.MainScope().launch {
            // The saved sign-in takes a moment to load after a cold start.
            runCatching { kotlinx.coroutines.withTimeoutOrNull(5_000) { auth.sessionStatus.first { it !is io.github.jan.supabase.auth.status.SessionStatus.Initializing } } }
            auth.currentUser?.id?.let { auth.syncRemoteToLocalOrPush(it) }
        }
    }

    override fun onStart() { super.onStart(); sync() }
    override fun onStop() { super.onStop(); sync() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            KairoTheme {
                val backStack = remember { mutableStateListOf<Any>(SplashRoute) }
                
                val application = applicationContext as android.app.Application
                val dashboardViewModel: com.example.kairo.viewmodel.DashboardViewModel = androidx.lifecycle.viewmodel.compose.viewModel(
                    factory = com.example.kairo.viewmodel.DashboardViewModel.provideFactory(application)
                )

                var showAddEventPopup by remember { mutableStateOf(false) }
                var selectedEventId by remember { mutableStateOf<String?>(null) }
                val currentRoute = backStack.lastOrNull() ?: SplashRoute

                val selectedDateMillis by dashboardViewModel.selectedDateMillis.collectAsState()
                val (headerTitle, headerSubtitle) = when (currentRoute) {
                    is MilestoneRoute -> "Milestones" to "Assignments and goals"
                    is UserRoute -> "Profile" to "Your routine and account"
                    is SettingsRoute -> "Settings" to "How Kairo plans your day"
                    else -> {
                        val viewing = java.util.Calendar.getInstance().apply { timeInMillis = selectedDateMillis }
                        val today = java.util.Calendar.getInstance()
                        val isToday = viewing.get(java.util.Calendar.YEAR) == today.get(java.util.Calendar.YEAR) &&
                            viewing.get(java.util.Calendar.DAY_OF_YEAR) == today.get(java.util.Calendar.DAY_OF_YEAR)
                        val locale = java.util.Locale.getDefault()
                        (if (isToday) "Today" else java.text.SimpleDateFormat("EEEE", locale).format(viewing.time)) to
                            java.text.SimpleDateFormat("EEEE d MMMM", locale).format(viewing.time)
                    }
                }

                AnimatedStarsBackground {
                    @OptIn(ExperimentalMaterial3Api::class)
                    Scaffold(
                        topBar = {
                            if (currentRoute !is SplashRoute) {
                                TopAppBar(
                                    title = { KairoPageHeader(title = headerTitle, subtitle = headerSubtitle) },
                                    colors = TopAppBarDefaults.topAppBarColors(
                                        containerColor = Color.Transparent
                                    )
                                )
                            }
                        },
                        bottomBar = {
                            if (currentRoute !is SplashRoute && currentRoute !is EventDetailRoute) {
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 20.dp),
                                    shape = RoundedCornerShape(percent = 50),
                                    color = com.example.kairo.ui.theme.OrbitPanel
                                ) {
                                    Row(
                                        modifier = Modifier.padding(6.dp).fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        CustomNavBarItem(
                                            selected = currentRoute is DashboardRoute,
                                            onClick = { 
                                                if (currentRoute !is DashboardRoute) {
                                                    backStack.clear()
                                                    backStack.add(DashboardRoute)
                                                }
                                                dashboardViewModel.loadSchedule()
                                            },
                                            icon = KairoIcons.Home,
                                            label = "Today",
                                            modifier = Modifier.weight(if (currentRoute is DashboardRoute) 2.4f else 1f)
                                        )
                                        
                                        CustomNavBarItem(
                                            selected = currentRoute is MilestoneRoute,
                                            onClick = { 
                                                if (currentRoute !is MilestoneRoute) {
                                                    backStack.clear()
                                                    backStack.add(MilestoneRoute)
                                                }
                                            },
                                            icon = KairoIcons.Milestones,
                                            label = "Milestones",
                                            modifier = Modifier.weight(if (currentRoute is MilestoneRoute) 2.4f else 1f)
                                        )
                                        
                                        // Add: the halo-coloured circle at the centre of the bar
                                        Box(
                                            modifier = Modifier
                                                .size(52.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.primary)
                                                .clickable(onClickLabel = "Add event", role = Role.Button) { showAddEventPopup = true },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(painterResource(KairoIcons.Add), "Add event", tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(26.dp))
                                        }

                                        CustomNavBarItem(
                                            selected = currentRoute is UserRoute,
                                            onClick = { 
                                                if (currentRoute !is UserRoute) {
                                                    backStack.clear()
                                                    backStack.add(UserRoute)
                                                }
                                            },
                                            icon = KairoIcons.Profile,
                                            label = "Profile",
                                            modifier = Modifier.weight(if (currentRoute is UserRoute) 2.4f else 1f)
                                        )
                                        
                                        CustomNavBarItem(
                                            selected = currentRoute is SettingsRoute,
                                            onClick = { 
                                                if (currentRoute !is SettingsRoute) {
                                                    backStack.clear()
                                                    backStack.add(SettingsRoute)
                                                }
                                            },
                                            icon = KairoIcons.Settings,
                                            label = "Settings",
                                            modifier = Modifier.weight(if (currentRoute is SettingsRoute) 2.4f else 1f)
                                        )
                                    }
                                }
                            }
                        },
                        containerColor = Color.Transparent
                    ) { innerPadding ->
                        Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                            AnimatedContent(
                                targetState = currentRoute,
                                transitionSpec = {
                                    slideIntoContainer(towards = AnimatedContentTransitionScope.SlideDirection.Left, animationSpec = tween(300)) togetherWith
                                    slideOutOfContainer(towards = AnimatedContentTransitionScope.SlideDirection.Left, animationSpec = tween(300))
                                },
                                label = "ScreenTransition"
                            ) { route ->
                                when (route) {
                                    is SplashRoute -> SplashScreen(
                                        onSplashFinished = {
                                            backStack.clear()
                                            backStack.add(DashboardRoute)
                                        }
                                    )
                                    is DashboardRoute -> DashboardScreen(
                                        viewModel = dashboardViewModel,
                                        onEventClick = { itemId -> selectedEventId = itemId }
                                    )
                                    is MilestoneRoute -> MilestoneScreen()
                                    is UserRoute -> UserScreen()
                                    is SettingsRoute -> SettingsScreen()
                                    else -> Text("Unknown Route")
                                }
                            }
                        }
                    }

                    if (selectedEventId != null) {
                        EventDetailPopup(
                            itemId = selectedEventId!!,
                            viewModel = dashboardViewModel,
                            onDismiss = { selectedEventId = null }
                        )
                    }

                    if (showAddEventPopup) {
                        AddEventPopup(
                            onDismiss = { showAddEventPopup = false },
                            viewModel = dashboardViewModel
                        )
                    }
                }
            }
        }
    }
}

/** Orbit tab: the open tab is a filled pill with its name; the others are round icons. */
@Composable
fun CustomNavBarItem(
    selected: Boolean,
    onClick: () -> Unit,
    icon: Int,
    label: String,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.height(52.dp), contentAlignment = Alignment.Center) {
        Row(
            modifier = Modifier
                .then(if (selected) Modifier.fillMaxWidth() else Modifier.size(52.dp))
                .height(52.dp)
                .clip(RoundedCornerShape(percent = 50))
                .background(if (selected) com.example.kairo.ui.theme.OrbitStarlight else Color.Transparent)
                .selectable(selected = selected, role = Role.Tab, onClick = onClick)
                .semantics { contentDescription = label }
                .padding(horizontal = if (selected) 12.dp else 0.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painter = painterResource(icon),
                contentDescription = null,
                tint = if (selected) com.example.kairo.ui.theme.OrbitSpace else com.example.kairo.ui.theme.OrbitMuted,
                modifier = Modifier.size(22.dp)
            )
            if (selected) {
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    color = com.example.kairo.ui.theme.OrbitSpace,
                    maxLines = 1
                )
            }
        }
    }
}
