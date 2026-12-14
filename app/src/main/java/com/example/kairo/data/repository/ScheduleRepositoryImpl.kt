package com.example.kairo.data.repository

import com.example.kairo.data.local.CalendarProviderDataSource
import com.example.kairo.data.remote.ICalDataSource
import com.example.kairo.data.PreferencesManager
import com.example.kairo.domain.model.CalendarEvent
import com.example.kairo.domain.model.isAssignmentOrDeadline
import com.example.kairo.domain.repository.ScheduleRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.firstOrNull

class ScheduleRepositoryImpl(
    private val calendarProviderDataSource: CalendarProviderDataSource,
    private val iCalDataSource: ICalDataSource,
    private val preferencesManager: PreferencesManager
) : ScheduleRepository {
    override suspend fun getEvents(startTimeMillis: Long, endTimeMillis: Long): List<CalendarEvent> {
        val localEvents = calendarProviderDataSource.getEvents(startTimeMillis, endTimeMillis)
        
        val workUrl = preferencesManager.workCalendarUrlFlow.firstOrNull() ?: ""
        val collegeUrl = preferencesManager.collegeCalendarUrlFlow.firstOrNull() ?: ""
        val personalUrl = preferencesManager.personalCalendarUrlFlow.firstOrNull() ?: ""
        
        val homeLocation = preferencesManager.homeLocationFlow.firstOrNull() ?: ""
        val workLocation = preferencesManager.workLocationFlow.firstOrNull() ?: ""
        val collegeLocation = preferencesManager.collegeLocationFlow.firstOrNull() ?: ""
        
        val workTitle = Regex("""\b(work|shift|roster)\b""", RegexOption.IGNORE_CASE)
        val collegeTitle = Regex("""\b(lecture|lec|tutorial|tute|lab|seminar)\b""", RegexOption.IGNORE_CASE)

        /**
         * [savedOverride]: a saved location that wins over whatever the event says, e.g. a roster's
         * "12345 - Suburb" store code isn't something TfNSW can route to.
         */
        fun resolveEventLocation(rawLoc: String?, defaultLocSetting: String, savedOverride: String = ""): String? {
            val trimmed = rawLoc?.trim()
            if (trimmed.isNullOrBlank()) return savedOverride.ifBlank { defaultLocSetting }.ifBlank { null }
            if (trimmed.contains("Microsoft Teams Meeting", ignoreCase = true) ||
                trimmed.contains("Teams Meeting", ignoreCase = true) ||
                trimmed.equals("Teams", ignoreCase = true)) {
                return homeLocation.ifBlank { "Home" }
            }
            if (trimmed.equals("Home", ignoreCase = true)) return homeLocation.ifBlank { trimmed }
            if (trimmed.equals("Work", ignoreCase = true)) return workLocation.ifBlank { trimmed }
            if (trimmed.equals("College", ignoreCase = true) || trimmed.equals("Campus", ignoreCase = true)) return collegeLocation.ifBlank { trimmed }
            if (savedOverride.isNotBlank()) return savedOverride

            // Keep the specific original address if present
            return trimmed
        }

        // Events from your own calendars: use saved Work/College when the title says it's a shift or class.
        fun keywordOverride(title: String): String = when {
            workTitle.containsMatchIn(title) -> workLocation
            collegeTitle.containsMatchIn(title) -> collegeLocation
            else -> ""
        }

        // The three feeds are independent: fetch them at the same time, not one after another.
        val (rawWorkEvents, rawCollegeEvents, rawPersonalEvents) = coroutineScope {
            listOf(workUrl, collegeUrl, personalUrl)
                .map { url -> async { if (url.isNotBlank()) iCalDataSource.fetchEvents(url) else emptyList() } }
                .awaitAll()
        }
        
        val workEvents = rawWorkEvents.map { 
            it.copy(location = resolveEventLocation(it.location, workLocation, savedOverride = workLocation))
        }
        val collegeEvents = rawCollegeEvents.map {
            it.copy(location = resolveEventLocation(it.location, collegeLocation, savedOverride = collegeLocation))
        }
        val personalEvents = rawPersonalEvents.map {
            it.copy(location = resolveEventLocation(it.location, homeLocation, keywordOverride(it.title)))
        }
        val mappedLocalEvents = localEvents.map {
            it.copy(location = resolveEventLocation(it.location, homeLocation, keywordOverride(it.title)))
        }

        // Manual events go through the same resolution, so "Work"/"Home" typed there follow your saved places.
        val manualJson = preferencesManager.manualEventsFlow.firstOrNull() ?: ""
        val manualEvents = runCatching { kotlinx.serialization.json.Json.decodeFromString<List<CalendarEvent>>(manualJson) }
            .getOrDefault(emptyList())
            .map { it.copy(location = resolveEventLocation(it.location, "")) }

        val allEvents = (mappedLocalEvents + workEvents + collegeEvents + personalEvents).filter {
            !it.isAssignmentOrDeadline()
        } + manualEvents
        val inRange = allEvents.filter { it.endTime > startTimeMillis && it.startTime < endTimeMillis }

        // Deduplicate events that have matching titles and start/end times
        val deduplicatedEvents = mutableListOf<CalendarEvent>()
        for (event in inRange.sortedBy { it.startTime }) {
            val duplicateIndex = deduplicatedEvents.indexOfFirst { existing ->
                existing.title.trim().equals(event.title.trim(), ignoreCase = true) &&
                kotlin.math.abs(existing.startTime - event.startTime) < 5 * 60 * 1000L &&
                kotlin.math.abs(existing.endTime - event.endTime) < 5 * 60 * 1000L
            }

            if (duplicateIndex == -1) {
                deduplicatedEvents.add(event)
            } else {
                val existing = deduplicatedEvents[duplicateIndex]
                val existingLoc = existing.location ?: ""
                val newLoc = event.location ?: ""
                
                if (newLoc.isNotBlank() && (newLoc == workLocation || newLoc == collegeLocation || newLoc == homeLocation)) {
                    deduplicatedEvents[duplicateIndex] = event
                } else if (existingLoc.isBlank() && newLoc.isNotBlank()) {
                    deduplicatedEvents[duplicateIndex] = event
                }
            }
        }
        
        return deduplicatedEvents.sortedBy { it.startTime }
    }
}
