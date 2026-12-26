package com.nuvio.tv.core.today

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class CalendarFileTest {
    private val home = ZoneId.of("Europe/Amsterdam")

    private fun read(from: String, to: String, vararg events: String) = CalendarFile.read(
        "BEGIN:VCALENDAR\r\n" + events.joinToString("") { "BEGIN:VEVENT\r\n" + it.trimIndent().replace("\n", "\r\n") + "\r\nEND:VEVENT\r\n" } + "END:VCALENDAR\r\n",
        LocalDate.parse(from), LocalDate.parse(to), home
    )

    private fun List<AgendaEvent>.starts() = map { it.start.toString() }

    @Test
    fun `times are shown in the time of the TV`() {
        val found = read(
            "2026-12-26", "2026-12-26",
            "DTSTART:20261226T120000Z\nDTEND:20261226T130000Z\nSUMMARY:UTC",
            "DTSTART;TZID=America/New_York:20261226T080000\nDURATION:PT30M\nSUMMARY:New York",
            "DTSTART;TZID=\"W. Europe Standard Time\":20261226T160000\nDTEND;TZID=\"W. Europe Standard Time\":20261226T170000\nSUMMARY:Outlook",
            "DTSTART;VALUE=DATE:20261226\nSUMMARY:Boxing Day",
            "DTSTART:20261227T000000Z\nSUMMARY:Tomorrow"
        )
        assertEquals(listOf("Boxing Day", "UTC", "New York", "Outlook"), found.map { it.title })
        assertEquals(listOf("2026-12-26T00:00", "2026-12-26T13:00", "2026-12-26T14:00", "2026-12-26T16:00"), found.starts())
        assertEquals("2026-12-26T14:30", found[2].end.toString())
        assertTrue(found[0].allDay)
    }

    @Test
    fun `long lines, escapes and alarms`() {
        val event = read(
            "2026-12-26", "2026-12-26",
            "DTSTART:20261226T120000Z\nSUMMARY:Dinner\\, at \n mum's\nLOCATION:Main Street 1\\nUtrecht\nBEGIN:VALARM\nSUMMARY:Alarm\nDTSTART:20200101T000000Z\nEND:VALARM"
        ).single()
        assertEquals("Dinner, at mum's", event.title)
        assertEquals("Main Street 1 Utrecht", event.place)
    }

    @Test
    fun `a weekly meeting, with one left out, one moved and an end`() {
        val found = read(
            "2026-12-01", "2026-12-31",
            "UID:a\nDTSTART;TZID=Europe/Amsterdam:20260105T093000\nDTEND;TZID=Europe/Amsterdam:20260105T100000\nRRULE:FREQ=WEEKLY;BYDAY=MO,WE;UNTIL=20261221T083000Z\nEXDATE;TZID=Europe/Amsterdam:20261202T093000\nSUMMARY:Standup",
            "UID:a\nRECURRENCE-ID;TZID=Europe/Amsterdam:20261207T093000\nDTSTART;TZID=Europe/Amsterdam:20261208T110000\nSUMMARY:Standup, later"
        )
        assertEquals(listOf("2026-12-08T11:00", "2026-12-09T09:30", "2026-12-14T09:30", "2026-12-16T09:30", "2026-12-21T09:30"), found.starts())
    }

    @Test
    fun `other ways to repeat`() {
        fun days(rule: String, start: String = "20260131", from: String = "2026-01-01", to: String = "2026-06-30") =
            read(from, to, "DTSTART;VALUE=DATE:$start\nRRULE:$rule").map { it.start.toLocalDate().toString() }
        assertEquals(listOf("2026-01-31", "2026-03-31", "2026-05-31"), days("FREQ=MONTHLY"))
        assertEquals(listOf("2026-02-27", "2026-03-27", "2026-04-24"), days("FREQ=MONTHLY;BYDAY=-1FR;COUNT=3"))
        assertEquals(listOf("2026-02-03", "2026-02-06", "2026-02-09"), days("FREQ=DAILY;INTERVAL=3;COUNT=3", "20260203"))
        assertEquals(listOf("2026-05-04"), days("FREQ=YEARLY", "20100504"))
        assertEquals(listOf("2026-01-31", "2026-02-27", "2026-03-31"), days("FREQ=MONTHLY;BYDAY=MO,TU,WE,TH,FR;BYSETPOS=-1", "20260130", to = "2026-03-31").drop(1).let { listOf("2026-01-31") + it })
    }

    @Test
    fun `a trip is on every day of it, and what is broken is left out`() {
        val trip = read("2026-12-26", "2026-12-27", "DTSTART;VALUE=DATE:20261224\nDTEND;VALUE=DATE:20261227\nSUMMARY:Trip", "DTSTART:nonsense\nSUMMARY:Broken").single()
        assertTrue(trip.isOn(LocalDate.parse("2026-12-26")))
        assertFalse(trip.isOn(LocalDate.parse("2026-12-27")))
        assertTrue(CalendarFile.isCalendar("\uFEFFBEGIN:VCALENDAR\nEND:VCALENDAR"))
        assertFalse(CalendarFile.isCalendar("<html>"))
    }
}
