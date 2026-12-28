package com.example.kairo.domain.planner

import kotlinx.serialization.Serializable

/** What you changed as today went along. */
@Serializable
data class Tweaks(
    /** Suggestions you skipped: that time is left free. */
    val skipped: List<Span> = emptyList(),
    /** Moments you finished a suggestion early, so the next one starts then. */
    val done: List<Long> = emptyList(),
    /** Trips you missed or put off, with the time to leave after. */
    val later: Map<String, Long> = emptyMap(),
    /** When you said you were running late. */
    val lateAt: Long = 0,
    /** Study blocks you've already answered "did you finish?" for. */
    val asked: List<String> = emptyList(),
    /** When today's plan was first made. Kairo doesn't pretend you followed a plan before that. */
    val seen: Long = 0,
    /** Driving today, or not, when that differs from usual, and since when: trips before that stay as they were. */
    val car: Boolean? = null,
    val carAt: Long? = null
) {
    @Serializable data class Span(val start: Long, val end: Long)
}
