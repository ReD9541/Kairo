package com.example.kairo.data.local

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.database.Cursor
import android.provider.CalendarContract
import com.example.kairo.domain.model.CalendarEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class CalendarProviderDataSource(private val context: Context) {

    suspend fun getEvents(startTime: Long, endTime: Long): List<CalendarEvent> = withContext(Dispatchers.IO) {
        val events = mutableListOf<CalendarEvent>()
        // Instances (not Events) expands repeating events and gives real per-occurrence end times.
        val projection = arrayOf(
            CalendarContract.Instances._ID,
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.EVENT_LOCATION,
            CalendarContract.Instances.DESCRIPTION
        )

        // All-day items (birthdays, holidays) would otherwise block out the whole day.
        val selection = "${CalendarContract.Instances.ALL_DAY} = 0"
        val selectionArgs: Array<String>? = null

        val contentResolver: ContentResolver = context.contentResolver
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, startTime)
            ContentUris.appendId(it, endTime)
        }.build()

        try {
            val cursor: Cursor? = contentResolver.query(
                uri,
                projection,
                selection,
                selectionArgs,
                "${CalendarContract.Instances.BEGIN} ASC"
            )

            cursor?.use {
                val idIndex = it.getColumnIndexOrThrow(CalendarContract.Instances._ID)
                val titleIndex = it.getColumnIndexOrThrow(CalendarContract.Instances.TITLE)
                val startIndex = it.getColumnIndexOrThrow(CalendarContract.Instances.BEGIN)
                val endIndex = it.getColumnIndexOrThrow(CalendarContract.Instances.END)
                val locationIndex = it.getColumnIndexOrThrow(CalendarContract.Instances.EVENT_LOCATION)
                val descIndex = it.getColumnIndexOrThrow(CalendarContract.Instances.DESCRIPTION)

                while (it.moveToNext()) {
                    val id = it.getLong(idIndex)
                    val title = it.getString(titleIndex) ?: "No Title"
                    val eventStart = it.getLong(startIndex)
                    val eventEnd = it.getLong(endIndex)
                    val location = it.getString(locationIndex)
                    val description = it.getString(descIndex)

                    events.add(CalendarEvent(id, title, eventStart, eventEnd, location, description))
                }
            }
        } catch (e: SecurityException) {
            e.printStackTrace()
            // Permissions should be handled at the UI layer
        }

        events
    }
}
