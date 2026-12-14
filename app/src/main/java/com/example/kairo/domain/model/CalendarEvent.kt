package com.example.kairo.domain.model

import kotlinx.serialization.Serializable

// @Serializable: manual events are stored as JSON in preferences and synced to Supabase.
@Serializable
data class CalendarEvent(
    val id: Long,
    val title: String,
    val startTime: Long,
    val endTime: Long,
    val location: String?,
    val description: String? = null
)

private val deadlineCode = Regex("""\b(a[1-9]|m[1-9]|p[1-9])\b""")

/** Assignments/deadlines are milestones, not blocks of time to travel to. */
fun CalendarEvent.isAssignmentOrDeadline(): Boolean {
    val t = title.lowercase()
    val d = description?.lowercase() ?: ""
    return t.contains("assignment") || t.contains("submission") ||
           t.contains("due") || t.contains("prototype") ||
           t.contains("quiz") || t.contains("deadline") ||
           d.contains("due date") || d.contains("submission") ||
           deadlineCode.containsMatchIn(t)
}
