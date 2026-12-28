package com.example.kairo.data

import android.content.Context
import com.example.kairo.domain.model.Priority
import com.example.kairo.domain.model.Work
import com.example.kairo.domain.planner.Tweaks
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*

/** How the drive is planned. */
data class CarSettings(val parking: Int = 5, val avoid: List<String> = emptyList(), val traffic: Int = 25)

/**
 * What the first Kairo didn't have. Kept beside [PreferencesManager], with its own change time, because the
 * cloud keeps it in its own table (`user_more`, shared with the iPhone). The names are the iPhone's.
 */
class Extras(context: Context) {
    private val p = context.applicationContext.getSharedPreferences("kairo_extras", Context.MODE_PRIVATE)

    private fun put(block: android.content.SharedPreferences.Editor.() -> Unit) {
        p.edit().apply(block).apply()
        changes.value++
    }

    var look: String get() = p.getString("look", "contract")!!; set(v) = put { putString("look", v) }
    /** 0 like the phone, 1 day, 2 night. */
    var tone: Int get() = p.getInt("tone", 0); set(v) = put { putInt("tone", v) }

    var drives: Boolean
        get() = p.getBoolean("drives", false)
        set(v) { put { putBoolean("drives", v) }; tweaks = tweaks.copy(car = null, carAt = null) }
    var parking: Int get() = p.getInt("parking_mins", 5); set(v) = put { putInt("parking_mins", v) }
    /** Percent added to drive times. The free directions service knows nothing about traffic. Android only. */
    var traffic: Int get() = p.getInt("traffic_percent", 25); set(v) = put { putInt("traffic_percent", v) }
    var avoid: List<String>
        get() = AVOID.filter { it in p.getStringSet("avoid", emptySet()).orEmpty() }
        set(v) = put { putStringSet("avoid", v.toSet()) }
    var blocks: Int get() = p.getInt("study_blocks", 3); set(v) = put { putInt("study_blocks", v) }
    val car get() = CarSettings(parking, avoid, traffic)

    /** Priorities and steps, by milestone. */
    var work: Map<String, Work>
        get() = runCatching { json.decodeFromString<Map<String, Work>>(p.getString("milestone_work", "{}")!!) }.getOrDefault(emptyMap())
        set(v) = put { putString("milestone_work", json.encodeToString(v)) }

    /** Today's skips, early finishes and missed trips. Gone at midnight. */
    var tweaks: Tweaks
        get() = if (p.getString("tweaks_day", "") == today()) runCatching { json.decodeFromString<Tweaks>(p.getString("tweaks", "")!!) }.getOrDefault(Tweaks()) else Tweaks()
        set(v) = put { putString("tweaks_day", today()); putString("tweaks", json.encodeToString(v)) }

    val drivesToday: Boolean get() = tweaks.car ?: drives

    // ---- cloud ----
    /** Only what has been set, so a new phone never overwrites the other phone's choices with usual values. */
    fun more(): JsonObject = buildJsonObject {
        if (p.contains("milestone_work")) put("milestone_work", json.parseToJsonElement(p.getString("milestone_work", "{}")!!))
        for (k in listOf("study_blocks", "parking_mins")) if (p.contains(k)) put(k, p.getInt(k, 0))
        if (p.contains("drives")) put("drives", drives)
        if (p.contains("map_app")) put("map_app", p.getString("map_app", "")!!)   // the iPhone's choice, passed through
        if (p.contains("avoid")) putJsonArray("avoid") { avoid.forEach { add(it) } }
    }

    /** Takes the cloud's copy. Anything that isn't the expected shape is left alone. */
    fun takeMore(data: JsonObject, at: Long) {
        val e = p.edit()
        data["milestone_work"]?.let { w -> runCatching { json.decodeFromString<Map<String, Work>>(w.toString()) }.onSuccess { e.putString("milestone_work", json.encodeToString(it)) } }
        for (k in listOf("study_blocks", "parking_mins")) (data[k] as? JsonPrimitive)?.intOrNull?.let { e.putInt(k, it) }
        (data["drives"] as? JsonPrimitive)?.booleanOrNull?.let { e.putBoolean("drives", it) }
        (data["map_app"] as? JsonPrimitive)?.takeIf { it.isString }?.let { e.putString("map_app", it.content) }
        (data["avoid"] as? JsonArray)?.let { a -> e.putStringSet("avoid", a.mapNotNull { (it as? JsonPrimitive)?.content }.toSet()) }
        e.commit()
        p.edit().putString("more_seen", canonical(more())).putLong("more_at", at).apply()
        changes.value++
    }

    /** When any of the synced extras last changed here; 0 if never. */
    fun moreChangedAt(): Long {
        val now = canonical(more())
        if (now != p.getString("more_seen", "{}")) p.edit().putString("more_seen", now).putLong("more_at", System.currentTimeMillis()).apply()
        return p.getLong("more_at", 0)
    }

    private fun canonical(e: JsonElement): String = when (e) {
        is JsonObject -> e.entries.sortedBy { it.key }.joinToString(",", "{", "}") { "${it.key}:${canonical(it.value)}" }
        is JsonArray -> e.joinToString(",", "[", "]") { canonical(it) }
        else -> e.toString()
    }

    private fun today() = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(java.util.Date())

    fun priority(id: String, starred: Set<String>): Priority {
        val own = work[id]?.level ?: Priority.NORMAL
        return if (id in starred) Priority.HIGH else if (own == Priority.HIGH) Priority.NORMAL else own
    }

    companion object {
        val AVOID = listOf("tolls", "highways", "ferries")
        /** Bumped on every change, so screens can reload. */
        val changes = MutableStateFlow(0)
        // Every field is written out: the iPhone won't read a milestone with one missing.
        val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
    }
}
