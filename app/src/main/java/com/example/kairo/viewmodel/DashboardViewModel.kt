package com.example.kairo.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.kairo.data.PreferencesManager
import com.example.kairo.data.DayMaker
import com.example.kairo.data.Extras
import com.example.kairo.data.Milestones
import com.example.kairo.data.Road
import com.example.kairo.domain.model.byCar
import com.example.kairo.domain.planner.Tweaks
import kotlinx.coroutines.flow.drop
import com.example.kairo.data.remote.RetrofitClient
import com.example.kairo.data.repository.CommuteRepositoryImpl
import com.example.kairo.domain.model.CalendarEvent
import com.example.kairo.domain.model.ScheduleItem
import com.example.kairo.domain.repository.CommuteRepository
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class DashboardUiState(
    val isLoading: Boolean = false,
    val scheduleItems: List<ScheduleItem> = emptyList(),
    /** Places no trip could be planned to. */
    val missed: List<String> = emptyList(),
    val error: String? = null
)

@OptIn(FlowPreview::class)
class DashboardViewModel(
    application: Application,
    private val preferencesManager: PreferencesManager,
    private val commuteRepository: CommuteRepository
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(DashboardUiState())
    val uiState: StateFlow<DashboardUiState> = _uiState

    private var loadJob: Job? = null
    private val extras = Extras(application)

    private val _drivesToday = MutableStateFlow(extras.drivesToday)
    val drivesToday: StateFlow<Boolean> = _drivesToday.asStateFlow()

    private val _selectedDateMillis = MutableStateFlow(System.currentTimeMillis())
    val selectedDateMillis: StateFlow<Long> = _selectedDateMillis.asStateFlow()

    private val _isAddingEvent = MutableStateFlow(false)
    val isAddingEvent: StateFlow<Boolean> = _isAddingEvent.asStateFlow()

    private val _addEventError = MutableStateFlow<String?>(null)
    val addEventError: StateFlow<String?> = _addEventError.asStateFlow()

    private val _locationSuggestions = MutableStateFlow<List<String>>(emptyList())
    val locationSuggestions: StateFlow<List<String>> = _locationSuggestions.asStateFlow()

    private val _quickMealActive = MutableStateFlow(false)
    val quickMealActive: StateFlow<Boolean> = _quickMealActive.asStateFlow()

    private val _runningLateMins = MutableStateFlow(0)
    val runningLateMins: StateFlow<Int> = _runningLateMins.asStateFlow()

    private var searchJob: Job? = null

    private fun decodeManualEvents(json: String): List<CalendarEvent> =
        runCatching { kotlinx.serialization.json.Json.decodeFromString<List<CalendarEvent>>(json) }.getOrDefault(emptyList())

    /** Ids of events added in-app, so the detail popup can offer Delete for them only. */
    val manualEventIds: StateFlow<Set<Long>> = preferencesManager.manualEventsFlow
        .map { json -> decodeManualEvents(json).map { it.id }.toSet() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    fun deleteManualEvent(eventId: Long) {
        viewModelScope.launch {
            val current = decodeManualEvents(preferencesManager.manualEventsFlow.firstOrNull() ?: "")
            preferencesManager.saveManualEvents(kotlinx.serialization.json.Json.encodeToString(current.filter { it.id != eventId }))
            loadSchedule()
        }
    }

    init {
        viewModelScope.launch {
            // Milestone steps, driving, theme and other extras.
            Extras.changes.drop(1).debounce(300).collectLatest { loadSchedule() }
        }
        viewModelScope.launch {
            preferencesManager.quickMealModeFlow.collectLatest {
                _quickMealActive.value = it
            }
        }
        viewModelScope.launch {
            preferencesManager.runningLateMinsFlow.collectLatest {
                _runningLateMins.value = it
            }
        }
        viewModelScope.launch {
            preferencesManager.preferencesFlow
                .debounce(300)
                .collectLatest {
                    loadSchedule()
                }
        }
    }

    fun clearAddEventError() {
        _addEventError.value = null
    }

    fun fetchSuggestions(query: String) {
        searchJob?.cancel()
        if (query.isBlank()) {
            _locationSuggestions.value = emptyList()
            return
        }
        searchJob = viewModelScope.launch {
            delay(300)
            _locationSuggestions.value = commuteRepository.getLocationSuggestions(query)
        }
    }

    fun clearSuggestions() {
        _locationSuggestions.value = emptyList()
    }
    
    fun setSelectedDate(timeInMillis: Long) {
        _selectedDateMillis.value = timeInMillis
        loadSchedule()
    }

    fun resetToCurrentWeek() {
        _selectedDateMillis.value = System.currentTimeMillis()
        loadSchedule()
    }

    fun toggleQuickMealMode() {
        viewModelScope.launch {
            val newMode = !_quickMealActive.value
            _quickMealActive.value = newMode
            preferencesManager.toggleQuickMealMode(newMode)
            loadSchedule()
        }
    }

    fun addRunningLate15Mins() = addLate(15)

    fun addLate(mins: Int) {
        viewModelScope.launch {
            val newMins = _runningLateMins.value + mins
            _runningLateMins.value = newMins
            preferencesManager.setRunningLateMins(newMins)
            tweak { it.copy(lateAt = System.currentTimeMillis()) }
        }
    }

    fun resetRunningLate() {
        viewModelScope.launch {
            _runningLateMins.value = 0
            preferencesManager.setRunningLateMins(0)
            loadSchedule()
        }
    }

    // ---- what you change as the day goes along ----
    private fun tweak(change: (Tweaks) -> Tweaks) {
        extras.tweaks = change(extras.tweaks)
        loadSchedule()
    }

    private fun say(text: String) = android.widget.Toast.makeText(getApplication(), text, android.widget.Toast.LENGTH_SHORT).show()

    /** Driving today, or not. */
    fun toggleCar() {
        val on = !extras.drivesToday
        forgetToldDelays()
        tweak { it.copy(car = on.takeIf { v -> v != extras.drives }, carAt = System.currentTimeMillis()) }
    }

    fun finish(item: ScheduleItem) { say("Nice. On to the next thing"); tweak { it.copy(done = it.done + System.currentTimeMillis()) } }

    fun skip(item: ScheduleItem) {
        val now = System.currentTimeMillis()
        val from = if (now in item.startTime until item.endTime) now else item.startTime
        tweak { it.copy(skipped = it.skipped + Tweaks.Span(from, item.endTime)) }
    }

    fun unskip(item: ScheduleItem) = tweak { t -> t.copy(skipped = t.skipped.filterNot { it.start < item.endTime && item.startTime < it.end }) }

    /** Missed this trip, or want a later one: ask again, leaving after it. */
    fun missed(item: ScheduleItem) {
        if (item !is ScheduleItem.TransitTo && item !is ScheduleItem.TransitHome) return
        val later = if (item.byCar) 10 * 60_000L else 60_000L
        forgetToldDelays()
        tweak { it.copy(later = it.later + (item.id to maxOf(System.currentTimeMillis(), item.startTime + later))) }
    }

    fun stepDone(item: ScheduleItem.DeepStudy) {
        val goal = item.goalId ?: return
        viewModelScope.launch {
            val steps = extras.work[goal]?.steps.orEmpty().map { if (it.id == item.stepId) it.copy(done = true) else it }
            if (Milestones.setSteps(getApplication(), goal, steps)) say("Milestone done!")
            val now = System.currentTimeMillis()
            tweak { it.copy(asked = it.asked + askKey(item), done = if (now < item.endTime) it.done + now else it.done) }
        }
    }

    fun answered(item: ScheduleItem.DeepStudy) = tweak { it.copy(asked = it.asked + askKey(item)) }

    private fun askKey(i: ScheduleItem) = "${i.id}@${i.startTime}"

    /** A study block that ended in the last few hours with a step still unticked. */
    fun toAsk(items: List<ScheduleItem>, now: Long): ScheduleItem.DeepStudy? {
        val asked = extras.tweaks.asked
        val work = extras.work
        return items.filterIsInstance<ScheduleItem.DeepStudy>().lastOrNull { s ->
            s.stepId != null && s.endTime <= now && s.endTime > now - 3 * 3_600_000L && askKey(s) !in asked &&
                work[s.goalId]?.steps?.any { it.id == s.stepId && !it.done } == true
        }
    }

    private fun forgetToldDelays() = com.example.kairo.notifications.LeaveReminder.forget(getApplication())

    fun loadSchedule() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)
            _drivesToday.value = extras.drivesToday
            try {
                val day = _selectedDateMillis.value
                val plan = DayMaker.make(getApplication(), day, commuteRepository as CommuteRepositoryImpl)
                _uiState.value = _uiState.value.copy(isLoading = false, scheduleItems = plan.items, missed = plan.missed)
                // Today's plan drives the "leave now" reminder for the next trip.
                if (android.text.format.DateUtils.isToday(day)) {
                    com.example.kairo.notifications.LeaveReminder.schedule(getApplication(), plan.items)
                    com.example.kairo.widget.KairoWidget.show(getApplication(), plan.items)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                e.printStackTrace()
                _uiState.value = _uiState.value.copy(isLoading = false, error = e.localizedMessage ?: "Unknown error occurred")
            }
        }
    }

    fun addManualEvent(
        title: String, 
        location: String, 
        description: String, 
        startTime: Long, 
        endTime: Long,
        onSuccess: () -> Unit
    ) {
        viewModelScope.launch {
            _isAddingEvent.value = true
            _addEventError.value = null

            val trimmedLoc = location.trim()
            val isTeamsMeeting = trimmedLoc.contains("Microsoft Teams Meeting", ignoreCase = true) ||
                                 trimmedLoc.contains("Teams Meeting", ignoreCase = true) ||
                                 trimmedLoc.equals("Teams", ignoreCase = true)

            val homeLoc = preferencesManager.homeLocationFlow.firstOrNull()?.takeIf { it.isNotBlank() } ?: "Home"
            val finalLocation = if (isTeamsMeeting) homeLoc else trimmedLoc
            // "Home"/"Work"/"College"/"Campus" are kept as words and resolved to your saved places when the schedule loads.
            val isSavedPlaceAlias = listOf("Home", "Work", "College", "Campus").any { finalLocation.equals(it, ignoreCase = true) }

            if (!isTeamsMeeting && finalLocation.isNotBlank() && !isSavedPlaceAlias) {
                val isValid = if (extras.drives) Road(getApplication()).knows(finalLocation) else commuteRepository.validateLocation(finalLocation)
                if (!isValid) {
                    _addEventError.value = if (extras.drives) "Error: That place couldn't be found." else "Error: Invalid Location according to TfNSW."
                    _isAddingEvent.value = false
                    return@launch
                }
            }

            val currentJson = preferencesManager.manualEventsFlow.firstOrNull() ?: ""
            val currentList = decodeManualEvents(currentJson)
            
            val newEvent = CalendarEvent(
                id = System.currentTimeMillis(),
                title = title,
                startTime = startTime,
                endTime = endTime,
                location = finalLocation.ifBlank { null },
                description = description.ifBlank { null }
            )
            val newList = currentList + newEvent
            preferencesManager.saveManualEvents(kotlinx.serialization.json.Json.encodeToString(newList))

            _isAddingEvent.value = false
            onSuccess()
            loadSchedule()
        }
    }

    companion object {
        fun provideFactory(application: Application): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                val preferencesManager = com.example.kairo.data.PreferencesManager(application)
                val commuteRepo = CommuteRepositoryImpl(RetrofitClient.tfNSWApiService)
                return DashboardViewModel(application, preferencesManager, commuteRepo) as T
            }
        }
    }
}
