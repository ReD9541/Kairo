package com.example.kairo.domain.model

import kotlinx.serialization.Serializable

/** A piece of a milestone, about one study block long. */
@Serializable
data class Step(val id: String = java.util.UUID.randomUUID().toString(), val title: String, val done: Boolean = false)

enum class Priority(val label: String, val weight: Double) { OFF("Not now", 0.0), LOW("Low", 1.0), NORMAL("Normal", 2.0), HIGH("High", 4.0) }

/** How a milestone fits into your days: how much it matters, and the steps it's split into. */
@Serializable
data class Work(val priority: Int = Priority.NORMAL.ordinal, val steps: List<Step> = emptyList()) {
    val level get() = Priority.entries.getOrElse(priority) { Priority.NORMAL }

    companion object {
        /** A plain split to start from: plan, do, finish. */
        fun split(n: Int): List<Step> {
            val middle = maxOf(0, n - 2)
            return listOf(Step(title = "Plan it out")) +
                (0 until middle).map { Step(title = if (middle == 1) "Do the main part" else "Main part, ${it + 1} of $middle") } +
                (if (n > 1) listOf(Step(title = "Check and finish")) else emptyList())
        }
    }
}

private const val DAY = 86_400_000L

/** A milestone as the planner sees it. [due] is the end of the day it's due. */
data class Goal(val id: String, val title: String, val priority: Priority = Priority.NORMAL, val steps: List<Step> = emptyList(), val due: Long? = null) {
    val left get() = steps.filter { !it.done }
    private fun days(day: Long): Double? = due?.let { maxOf(1.0, kotlin.math.ceil((it - day).toDouble() / DAY)) }
    /** Steps a day it takes to be done in time. */
    fun pace(day: Long): Int { val d = days(day); return if (d == null || left.isEmpty()) 0 else kotlin.math.ceil(left.size / d).toInt() }

    /** Who gets the next block: priority first, sooner dates and falling behind push up, every block given pushes down. */
    fun pull(given: Int, day: Long): Double {
        val near = days(day)?.let { if (it <= 2) 3.0 else if (it <= 7) 1.5 else 1.0 } ?: 1.0
        return priority.weight * near * (if (given < pace(day)) 2 else 1) / (given + 1)
    }
}

/** What a study block is for. */
@Serializable
data class Pick(val title: String, val goal: String? = null, val step: String? = null)

/** Shares out a day's study blocks. Without milestones every block is simply "Study". */
class Sharing(all: List<Goal>, private val day: Long, private val begun: Map<Long, Pick>, private val now: Long) {
    private val goals = all.filter { it.priority != Priority.OFF }
    private val given = mutableMapOf<String, Int>()
    private val taken = mutableSetOf<String>()

    /** What a block starting at [t] is for, or null when there's nothing left to work on. */
    fun next(t: Long): Pick? {
        begun[t]?.let { return it }
        if (goals.isEmpty()) return Pick("Study")
        val open = goals.filter { g -> g.left.isEmpty() || g.left.any { it.id !in taken } }
        // maxWith keeps the first of equals, so the list's own order breaks ties.
        val g = open.maxWithOrNull { a, b ->
            val ga = given[a.id] ?: 0
            val gb = given[b.id] ?: 0
            val byPull = a.pull(ga, day).compareTo(b.pull(gb, day))
            if (byPull != 0) byPull else gb.compareTo(ga)
        } ?: return null
        val step = g.left.firstOrNull { it.id !in taken }
        return Pick(step?.let { "${g.title} · ${it.title}" } ?: g.title, g.id, step?.id)
    }

    /** Counts a block as used. A step worked on but not finished stays open, so it comes round again. */
    fun use(p: Pick, until: Long) {
        p.goal?.let { given[it] = (given[it] ?: 0) + 1 }
        if (p.step != null && until > now) taken.add(p.step)
    }
}
