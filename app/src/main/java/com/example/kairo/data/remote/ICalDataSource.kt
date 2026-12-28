package com.example.kairo.data.remote

import com.example.kairo.domain.model.CalendarEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

class ICalDataSource(private val client: OkHttpClient = OkHttpClient()) {

    companion object {
        /** Feeds change rarely; reuse a download for this long instead of re-fetching on every day you tap. */
        private const val FRESH_MILLIS = 10 * 60 * 1000L
        // Shared by every ICalDataSource (Home, Milestones, repository), keyed by feed URL.
        private val cache = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, List<CalendarEvent>>>()

        /** Subscription links are often webcal://, which OkHttp rejects, and Android blocks plain http://. */
        internal fun httpsUrl(url: String): String = url.trim().replaceFirst(Regex("^(webcal|http)://", RegexOption.IGNORE_CASE), "https://")
    }

    /** A calendar couldn't be downloaded and there was no earlier copy, so its events are missing. */
    @Volatile var failed = false
        private set

    suspend fun fetchEvents(url: String): List<CalendarEvent> {
        val cached = cache[url]
        if (cached != null && System.currentTimeMillis() - cached.first < FRESH_MILLIS) return cached.second
        return withContext(Dispatchers.IO) {
            try {
                client.newCall(Request.Builder().url(httpsUrl(url)).build()).execute().use { response ->
                    val body = response.body?.string()
                    if (!response.isSuccessful || body == null) return@withContext cached?.second ?: missing()
                    parseICal(body).also { cache[url] = System.currentTimeMillis() to it }
                }
            } catch (e: Exception) {
                e.printStackTrace()
                cached?.second ?: missing() // offline: keep showing the last good copy
            }
        }
    }

    private fun missing(): List<CalendarEvent> { failed = true; return emptyList() }

    fun parseICal(icalString: String): List<CalendarEvent> {
        val events = mutableListOf<CalendarEvent>()
        
        // Unfold folded lines (RFC 5545 line folding)
        val unfoldedLines = mutableListOf<String>()
        for (line in icalString.lines()) {
            if ((line.startsWith(" ") || line.startsWith("\t")) && unfoldedLines.isNotEmpty()) {
                val last = unfoldedLines.removeAt(unfoldedLines.size - 1)
                unfoldedLines.add(last + line.substring(1))
            } else {
                unfoldedLines.add(line)
            }
        }

        var inEvent = false
        var title = ""
        var startTime = 0L
        var endTime = 0L
        var location: String? = null
        var description: String? = null
        var rrule: String? = null
        var allDay = false
        val exDates = mutableSetOf<Long>()

        for (line in unfoldedLines) {
            val cleanLine = line.trim()
            if (cleanLine.equals("BEGIN:VEVENT", ignoreCase = true)) {
                inEvent = true
                title = "Event"
                startTime = 0L
                endTime = 0L
                location = null
                description = null
                rrule = null
                allDay = false
                exDates.clear()
                continue
            }

            if (cleanLine.equals("END:VEVENT", ignoreCase = true)) {
                // All-day items would block the whole day; skip them like the local calendar does.
                if (inEvent && startTime > 0 && !allDay) {
                    if (endTime == 0L || endTime < startTime) {
                        endTime = startTime + (60 * 60 * 1000L) // Default 1 hour
                    }

                    if (rrule != null) {
                        // Expand recurring event instances for up to 1 year
                        val instances = expandRRule(title, startTime, endTime, location, description, rrule)
                        events.addAll(instances.filter { it.startTime !in exDates })
                    } else {
                        val deterministicId = kotlin.math.abs((title + startTime).hashCode().toLong())
                        events.add(CalendarEvent(deterministicId, title, startTime, endTime, location, description))
                    }
                }
                inEvent = false
                continue
            }

            if (!inEvent) continue

            val colonIdx = cleanLine.indexOf(':')
            if (colonIdx == -1) continue

            val keyPart = cleanLine.substring(0, colonIdx).uppercase()
            val valuePart = cleanLine.substring(colonIdx + 1).trim()

            when {
                keyPart == "SUMMARY" || keyPart.startsWith("SUMMARY;") -> title = valuePart
                keyPart == "DTSTART" || keyPart.startsWith("DTSTART;") -> {
                    startTime = parseICalDate(valuePart)
                    allDay = keyPart.contains("VALUE=DATE") && !keyPart.contains("VALUE=DATE-TIME") || valuePart.length == 8
                }
                keyPart == "DTEND" || keyPart.startsWith("DTEND;") -> endTime = parseICalDate(valuePart)
                keyPart == "LOCATION" || keyPart.startsWith("LOCATION;") -> location = valuePart
                keyPart == "DESCRIPTION" || keyPart.startsWith("DESCRIPTION;") -> description = valuePart
                keyPart == "RRULE" || keyPart.startsWith("RRULE;") -> rrule = valuePart
                keyPart == "EXDATE" || keyPart.startsWith("EXDATE;") -> valuePart.split(",").forEach { exDates.add(parseICalDate(it)) }
            }
        }

        return events
    }

    private fun expandRRule(
        title: String,
        startTime: Long,
        endTime: Long,
        location: String?,
        description: String?,
        rrule: String
    ): List<CalendarEvent> {
        val instances = mutableListOf<CalendarEvent>()
        val duration = endTime - startTime

        // Parse RRULE parameters
        val ruleMap = rrule.split(";").mapNotNull {
            val parts = it.split("=")
            if (parts.size == 2) parts[0].uppercase() to parts[1].uppercase() else null
        }.toMap()

        val freq = ruleMap["FREQ"] ?: "WEEKLY"
        val untilStr = ruleMap["UNTIL"]
        val dayMillis = 24 * 60 * 60 * 1000L
        // A date-only UNTIL includes that whole day. Without UNTIL, expand to a year past *now*,
        // so long-running series that started over a year ago still show up.
        val untilTime = when {
            untilStr == null -> System.currentTimeMillis() + 365L * dayMillis
            untilStr.length == 8 -> parseICalDate(untilStr) + dayMillis - 1
            else -> parseICalDate(untilStr)
        }
        val count = ruleMap["COUNT"]?.toIntOrNull() ?: Int.MAX_VALUE
        val interval = ruleMap["INTERVAL"]?.toIntOrNull()?.coerceAtLeast(1) ?: 1
        val dayCodes = listOf("MO", "TU", "WE", "TH", "FR", "SA", "SU")
        val byDays = ruleMap["BYDAY"]?.split(",")?.map { dayCodes.indexOf(it.takeLast(2)) }?.filter { it >= 0 }?.sorted().orEmpty()

        if (freq == "WEEKLY" && byDays.isNotEmpty()) {
            // e.g. a class every Mon/Wed: step week by week from the Monday of DTSTART's week.
            val week = Calendar.getInstance().apply {
                timeInMillis = startTime
                add(Calendar.DAY_OF_YEAR, -((get(Calendar.DAY_OF_WEEK) + 5) % 7))
            }
            var generated = 0
            while (week.timeInMillis <= untilTime && generated < count) {
                for (offset in byDays) {
                    val s = (week.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, offset) }.timeInMillis
                    if (s < startTime || s > untilTime || generated >= count) continue
                    instances.add(CalendarEvent(kotlin.math.abs((title + s).hashCode().toLong()), title, s, s + duration, location, description))
                    generated++
                }
                week.add(Calendar.WEEK_OF_YEAR, interval)
            }
            return instances
        }

        val cal = Calendar.getInstance().apply { timeInMillis = startTime }
        var generatedCount = 0

        while (cal.timeInMillis <= untilTime && generatedCount < count) {
            val currStart = cal.timeInMillis
            val currEnd = currStart + duration
            val deterministicId = kotlin.math.abs((title + currStart).hashCode().toLong())

            instances.add(CalendarEvent(deterministicId, title, currStart, currEnd, location, description))
            generatedCount++

            when (freq) {
                "DAILY" -> cal.add(Calendar.DAY_OF_YEAR, interval)
                "WEEKLY" -> cal.add(Calendar.WEEK_OF_YEAR, interval)
                "MONTHLY" -> cal.add(Calendar.MONTH, interval)
                "YEARLY" -> cal.add(Calendar.YEAR, interval)
                else -> cal.add(Calendar.WEEK_OF_YEAR, interval)
            }
        }

        return instances
    }

    private fun parseICalDate(dateStr: String): Long {
        val cleanStr = dateStr.trim()
        val formats = arrayOf(
            SimpleDateFormat("yyyyMMdd'T'HHmmss'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") },
            SimpleDateFormat("yyyyMMdd'T'HHmmss", Locale.US).apply { timeZone = TimeZone.getDefault() },
            SimpleDateFormat("yyyyMMdd", Locale.US).apply { timeZone = TimeZone.getDefault() }
        )

        for (format in formats) {
            try {
                val date = format.parse(cleanStr)
                if (date != null) return date.time
            } catch (e: Exception) {
                // Try next format
            }
        }
        return 0L
    }
}
