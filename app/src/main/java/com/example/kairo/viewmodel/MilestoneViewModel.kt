package com.example.kairo.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.kairo.data.PreferencesManager
import com.example.kairo.data.Extras
import com.example.kairo.data.Milestones
import com.example.kairo.domain.model.Priority
import com.example.kairo.domain.model.Step
import com.example.kairo.domain.model.Work
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kotlinx.serialization.Serializable

@Serializable
data class Milestone(
    val id: String,
    val title: String,
    val dateStr: String = "",
    val isCompleted: Boolean = false,
    val isCustom: Boolean = false,
    val isMainGoal: Boolean = false
)

class MilestoneViewModel(application: Application) : AndroidViewModel(application) {
    private val preferencesManager = PreferencesManager(application)
    private val extras = Extras(application)

    private val _milestones = MutableStateFlow<List<Milestone>>(emptyList())
    val milestones: StateFlow<List<Milestone>> = _milestones.asStateFlow()

    /** Priorities and steps, by milestone. */
    val work: StateFlow<Map<String, Work>> = Extras.changes.map { extras.work }.stateIn(viewModelScope, SharingStarted.Eagerly, extras.work)

    init {
        viewModelScope.launch {
            combine(
                preferencesManager.customMilestonesFlow,
                preferencesManager.completedMilestonesFlow,
                preferencesManager.mainGoalMilestonesFlow
            ) { _, _, _ -> }.collectLatest { _milestones.value = Milestones.all(getApplication()) }
        }
    }

    fun toggleMilestone(id: String) = viewModelScope.launch {
        val done = Milestones.completed(preferencesManager)
        Milestones.setCompleted(preferencesManager, if (id in done) done - id else done + id)
    }

    fun toggleMainGoal(id: String) = viewModelScope.launch {
        val starred = id in Milestones.starred(preferencesManager)
        Milestones.setPriority(getApplication(), id, if (starred) Priority.NORMAL else Priority.HIGH)
    }

    fun setPriority(id: String, priority: Priority) = viewModelScope.launch { Milestones.setPriority(getApplication(), id, priority) }

    /** Saves a milestone's steps; finishing the last one ticks it off. */
    fun setSteps(id: String, steps: List<Step>) = viewModelScope.launch { Milestones.setSteps(getApplication(), id, steps) }

    fun setDue(id: String, millis: Long?) = viewModelScope.launch {
        val text = millis?.let { Milestones.format(it) } ?: ""
        val custom = Milestones.custom(preferencesManager).map { if (it.id == id) it.copy(dateStr = text) else it }
        preferencesManager.saveCustomMilestones(Json.encodeToString(custom))
    }

    fun addCustomMilestone(title: String) = viewModelScope.launch {
        val new = Milestone(id = "custom_${System.currentTimeMillis()}", title = title, isCustom = true)
        preferencesManager.saveCustomMilestones(Json.encodeToString(Milestones.custom(preferencesManager) + new))
    }

    fun deleteCustomMilestone(id: String) = viewModelScope.launch {
        preferencesManager.saveCustomMilestones(Json.encodeToString(Milestones.custom(preferencesManager).filter { it.id != id }))
        Milestones.setCompleted(preferencesManager, Milestones.completed(preferencesManager) - id)
        preferencesManager.saveMainGoalMilestones(Json.encodeToString((Milestones.starred(preferencesManager) - id).toList()))
        if (id in extras.work) extras.work = extras.work - id
    }

    companion object {
        fun provideFactory(application: Application): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                    if (modelClass.isAssignableFrom(MilestoneViewModel::class.java)) return MilestoneViewModel(application) as T
                    throw IllegalArgumentException("Unknown ViewModel class")
                }
            }
    }
}
