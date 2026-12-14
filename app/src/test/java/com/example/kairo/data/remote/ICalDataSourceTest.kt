package com.example.kairo.data.remote

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.TimeZone

class ICalDataSourceTest {
    private val parser = ICalDataSource()
    private val originalTz = TimeZone.getDefault()

    @Before fun setTz() = TimeZone.setDefault(TimeZone.getTimeZone("Australia/Sydney"))
    @After fun restoreTz() = TimeZone.setDefault(originalTz)

    private fun cal(vevent: String) = parser.parseICal("BEGIN:VCALENDAR\n$vevent\nEND:VCALENDAR")

    @Test
    fun `fortnightly multi-day class honours BYDAY, INTERVAL, COUNT and EXDATE`() {
        val events = cal("""BEGIN:VEVENT
SUMMARY:Lecture
DTSTART;TZID=Australia/Sydney:20261207T090000
DTEND;TZID=Australia/Sydney:20261207T110000
RRULE:FREQ=WEEKLY;INTERVAL=2;BYDAY=MO,WE;COUNT=6
EXDATE;TZID=Australia/Sydney:20261209T090000
END:VEVENT""")
        // 6 generated (Dec 7, 9, 21, 23, Jan 4, 6) minus the cancelled Dec 9
        assertEquals(5, events.size)
        assertTrue(events.all { it.endTime - it.startTime == 2 * 3600_000L })
    }

    @Test
    fun `all-day events are skipped`() {
        assertTrue(cal("BEGIN:VEVENT\nSUMMARY:Birthday\nDTSTART;VALUE=DATE:20261212\nDTEND;VALUE=DATE:20261213\nEND:VEVENT").isEmpty())
    }

    @Test
    fun `open-ended series that started years ago still reaches this week`() {
        val events = cal("BEGIN:VEVENT\nSUMMARY:Shift\nDTSTART:20230102T220000Z\nDTEND:20230103T040000Z\nRRULE:FREQ=WEEKLY\nEND:VEVENT")
        val now = System.currentTimeMillis()
        assertTrue(events.any { it.startTime in now..(now + 8 * 86_400_000L) })
    }

    @Test
    fun `date-only UNTIL is inclusive`() {
        assertEquals(3, cal("BEGIN:VEVENT\nSUMMARY:Daily\nDTSTART:20261210T090000\nDTEND:20261210T100000\nRRULE:FREQ=DAILY;UNTIL=20261212\nEND:VEVENT").size)
    }

    @Test
    fun `fetches subscription links over https`() {
        assertEquals("https://example.com/a.ics", ICalDataSource.httpsUrl(" webcal://example.com/a.ics "))
        assertEquals("https://example.com/a.ics", ICalDataSource.httpsUrl("WEBCAL://example.com/a.ics"))
        assertEquals("https://example.com/a.ics", ICalDataSource.httpsUrl("http://example.com/a.ics"))
        assertEquals("https://example.com/a.ics", ICalDataSource.httpsUrl("https://example.com/a.ics"))
    }
}
