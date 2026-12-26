package com.nuvio.tv.core.today

import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.Period
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/** Something in the calendar, once: a weekly meeting is one of these for every week. [end] is when it is over. */
data class AgendaEvent(val title: String, val start: LocalDateTime, val end: LocalDateTime, val allDay: Boolean, val place: String? = null) {
    /** Whether it is on during [day]. */
    fun isOn(day: LocalDate): Boolean = start < day.plusDays(1).atStartOfDay() && (end > day.atStartOfDay() || start.toLocalDate() == day)
}

/** Reads a calendar's .ics file (RFC 5545), as Google, Apple and Outlook give it: single events and ones that repeat. */
internal object CalendarFile {
    private class Line(val name: String, val params: Map<String, String>, val value: String)
    /** A moment of an event. [zone] null: at that time of day wherever you are, and for a whole day. */
    private class Moment(val at: LocalDateTime, val zone: ZoneId?, val wholeDay: Boolean) {
        fun here(zone: ZoneId): LocalDateTime = this.zone?.let { at.atZone(it).withZoneSameInstant(zone).toLocalDateTime() } ?: at
    }

    /** What is on from the start of [from] up to the end of [to], in the time of [zone], in order. */
    fun read(text: String, from: LocalDate, to: LocalDate, zone: ZoneId): List<AgendaEvent> {
        val events = events(text)
        // One time of a repeating event that was moved or changed is an event of its own, in the place of the usual one.
        val changed = events.mapNotNull { event -> event.moment("RECURRENCE-ID", zone)?.let { event.text("UID") to it.here(zone) } }.toSet()
        return events.filter { it.text("STATUS") != "CANCELLED" }.flatMap { event ->
            runCatching {
                val start = event.moment("DTSTART", zone) ?: return@runCatching emptyList()
                val length = event.length(start, zone)
                val single = event.line("RECURRENCE-ID") != null
                val rule = event.text("RRULE").takeUnless { single }
                val skipped = event.filter { it.name == "EXDATE" }.flatMap { moments(it, zone) }.map { it.here(zone) }.toSet()
                val more = event.filter { it.name == "RDATE" }.flatMap { moments(it, zone) }.map { it.at }
                val earliest = from.minusDays(length.toDays() + 2)
                val starts = (if (rule == null) listOf(start.at) else repeats(rule, start, earliest, to.plusDays(2), zone)) + more
                starts.distinct().map { Moment(it, start.zone, start.wholeDay) }
                    .filter { single || it.here(zone).let { at -> at !in skipped && (event.text("UID") to at) !in changed } }
                    .map {
                        val at = it.here(zone)
                        // By the clock for whole days; by the length for the rest, also over a change to summer time.
                        val end = if (it.zone == null) it.at + length else it.at.atZone(it.zone).plus(length).withZoneSameInstant(zone).toLocalDateTime()
                        AgendaEvent(event.text("SUMMARY")?.let(::plain).orEmpty(), at, end, start.wholeDay, event.text("LOCATION")?.let(::plain)?.ifBlank { null })
                    }
            }.getOrDefault(emptyList())
        }.filter { it.start < to.plusDays(1).atStartOfDay() && (it.end > from.atStartOfDay() || it.start >= from.atStartOfDay()) }
            .distinct().sortedWith(compareBy({ it.start.toLocalDate() }, { !it.allDay }, { it.start }, { it.title }))
    }

    fun isCalendar(text: String): Boolean = text.trimStart('\uFEFF', ' ', '\r', '\n').startsWith("BEGIN:VCALENDAR", ignoreCase = true)

    private fun events(text: String): List<List<Line>> {
        val all = ArrayList<List<Line>>()
        var event: ArrayList<Line>? = null
        var inside = 0 // An event's own alarms
        for (line in text.replace(Regex("\r?\n[ \t]"), "").lineSequence().mapNotNull(::line)) when {
            line.name == "BEGIN" && line.value.equals("VEVENT", true) -> { event = ArrayList(); inside = 0 }
            event == null -> Unit
            line.name == "END" && line.value.equals("VEVENT", true) -> { all += event; event = null }
            line.name == "BEGIN" -> inside++
            line.name == "END" -> inside--
            inside == 0 -> event += line
        }
        return all
    }

    /** NAME;PARAM=value;PARAM="a:b":value */
    private fun line(raw: String): Line? {
        var quoted = false
        val colon = raw.indices.firstOrNull { i -> if (raw[i] == '"') quoted = !quoted; raw[i] == ':' && !quoted } ?: return null
        val head = raw.take(colon).split(';')
        return Line(head[0].uppercase(), head.drop(1).associate { it.substringBefore('=').uppercase() to it.substringAfter('=').trim('"') }, raw.substring(colon + 1).trim())
    }

    private fun List<Line>.line(name: String) = firstOrNull { it.name == name }
    private fun List<Line>.text(name: String) = line(name)?.value
    private fun List<Line>.moment(name: String, zone: ZoneId) = line(name)?.let { moments(it, zone).firstOrNull() }

    private fun moments(line: Line, here: ZoneId): List<Moment> = line.value.split(',').mapNotNull { runCatching { moment(it.trim(), line.params["TZID"], here) }.getOrNull() }

    private fun moment(value: String, zone: String?, here: ZoneId): Moment {
        val day = LocalDate.parse(value.take(8), DateTimeFormatter.BASIC_ISO_DATE)
        if (value.length == 8) return Moment(day.atStartOfDay(), null, wholeDay = true)
        val time = value.substring(9, 15).chunked(2).map { it.toInt() }.let { (h, m, s) -> LocalTime.of(h, m, minOf(s, 59)) }
        return Moment(day.atTime(time), if (value.endsWith("Z")) ZoneOffset.UTC else zone?.let { zoneOf(it) ?: here }, wholeDay = false)
    }

    /** Outlook writes Windows' names for time zones; the ones people in Europe and America meet most. */
    private fun zoneOf(name: String): ZoneId? = runCatching { ZoneId.of(name) }.getOrNull() ?: runCatching {
        ZoneId.of(
            when (name) {
                "W. Europe Standard Time" -> "Europe/Amsterdam"
                "Romance Standard Time" -> "Europe/Paris"
                "Central Europe Standard Time" -> "Europe/Budapest"
                "Central European Standard Time" -> "Europe/Warsaw"
                "GMT Standard Time" -> "Europe/London"
                "E. Europe Standard Time", "GTB Standard Time" -> "Europe/Bucharest"
                "FLE Standard Time" -> "Europe/Helsinki"
                "Turkey Standard Time" -> "Europe/Istanbul"
                "Eastern Standard Time" -> "America/New_York"
                "Central Standard Time" -> "America/Chicago"
                "Mountain Standard Time" -> "America/Denver"
                "Pacific Standard Time" -> "America/Los_Angeles"
                else -> name.substringAfter("/", "") // "/citadel.org/20210210_1/Europe/Berlin"
                    .split('/').takeLast(2).joinToString("/")
            }
        )
    }.getOrNull()

    private fun List<Line>.length(start: Moment, here: ZoneId): Duration {
        val end = moment("DTEND", here)
        if (end != null) return (if (start.zone == null || end.zone == null) Duration.between(start.at, end.at) else Duration.between(start.at.atZone(start.zone), end.at.atZone(end.zone)))
            .takeIf { !it.isNegative } ?: Duration.ZERO
        val written = text("DURATION") ?: return if (start.wholeDay) Duration.ofDays(1) else Duration.ZERO
        // "P1W", "P1DT2H": days for the calendar, the rest by the clock.
        return if (written.endsWith("W")) Duration.ofDays(Period.parse(written).days.toLong()) else Duration.parse(written)
    }

    private fun plain(text: String) = text.replace("\\n", " ", ignoreCase = true).replace(Regex("""\\([,;\\])"""), "$1").trim()

    // ---- Repeating (RRULE) ----

    private fun repeats(rule: String, start: Moment, from: LocalDate, to: LocalDate, here: ZoneId): List<LocalDateTime> {
        val parts = rule.split(';').associate { it.substringBefore('=').uppercase() to it.substringAfter('=').uppercase() }
        val every = parts["INTERVAL"]?.toLongOrNull()?.coerceAtLeast(1) ?: 1
        val count = parts["COUNT"]?.toIntOrNull()
        val until = parts["UNTIL"]?.let { moment(it, null, here) }?.let { end ->
            if (end.wholeDay) end.at.plusDays(1).minusSeconds(1) else if (end.zone != null && start.zone != null) end.at.atZone(end.zone).withZoneSameInstant(start.zone).toLocalDateTime() else end.at
        }
        val first = start.at.toLocalDate()
        val unit = when (parts["FREQ"]) {
            "DAILY" -> ChronoUnit.DAYS
            "WEEKLY" -> ChronoUnit.WEEKS
            "MONTHLY" -> ChronoUnit.MONTHS
            "YEARLY" -> ChronoUnit.YEARS
            else -> return listOf(start.at)
        }
        val weekStart = parts["WKST"]?.let(DAYS::get) ?: DayOfWeek.MONDAY
        val base = when (unit) {
            ChronoUnit.WEEKS -> first.with(TemporalAdjusters.previousOrSame(weekStart))
            ChronoUnit.MONTHS -> first.withDayOfMonth(1)
            ChronoUnit.YEARS -> first.withDayOfYear(1)
            else -> first
        }
        val found = ArrayList<LocalDateTime>()
        var made = 0
        // Straight to the days asked for, unless the times have to be counted from the first one.
        var step = if (count != null) 0 else (unit.between(base, from) / every - 1).coerceAtLeast(0)
        while (true) {
            val period = base.plus(step++ * every, unit)
            if (period > to) return found
            for (day in days(unit, period, first, parts)) {
                val at = day.atTime(start.at.toLocalTime())
                if (day < first) continue
                if (day > to || until != null && at > until || count != null && made >= count) return found
                made++
                if (day >= from) found += at
            }
        }
    }

    /** The days in one [period] (a day, or the first day of a week, month or year) that the rule picks, in order. */
    private fun days(unit: ChronoUnit, period: LocalDate, first: LocalDate, parts: Map<String, String>): List<LocalDate> {
        val months = parts["BYMONTH"].numbers()
        val dates = parts["BYMONTHDAY"].numbers()
        val weekdays = parts["BYDAY"]?.split(',')?.mapNotNull { day -> DAYS[day.takeLast(2)]?.let { (day.dropLast(2).toIntOrNull() ?: 0) to it } }.orEmpty()
        fun fits(day: LocalDate) = (months.isEmpty() || day.monthValue in months) &&
            (dates.isEmpty() || day.dayOfMonth in dates || day.dayOfMonth - day.lengthOfMonth() - 1 in dates)
        val all = when (unit) {
            ChronoUnit.DAYS -> listOf(period).filter { day -> fits(day) && (weekdays.isEmpty() || weekdays.any { it.second == day.dayOfWeek }) }
            ChronoUnit.WEEKS -> (0L..6L).map(period::plusDays).filter { day ->
                fits(day) && if (weekdays.isEmpty()) day.dayOfWeek == first.dayOfWeek else weekdays.any { it.second == day.dayOfWeek }
            }
            ChronoUnit.MONTHS -> inMonth(YearMonth.from(period), weekdays, dates, first).filter(::fits)
            else -> if (months.isEmpty() && dates.isEmpty() && weekdays.isNotEmpty()) (1..12).flatMap { inMonth(YearMonth.of(period.year, it), weekdays, dates, first) }
            else months.ifEmpty { listOf(first.monthValue) }.sorted().flatMap { inMonth(YearMonth.of(period.year, it), weekdays, dates, first) }.filter(::fits)
        }
        val places = parts["BYSETPOS"].numbers()
        return if (places.isEmpty()) all else places.mapNotNull { all.getOrNull(if (it > 0) it - 1 else all.size + it) }.sorted()
    }

    private fun inMonth(month: YearMonth, weekdays: List<Pair<Int, DayOfWeek>>, dates: List<Int>, first: LocalDate): List<LocalDate> {
        val all = (1..month.lengthOfMonth()).map(month::atDay)
        return when {
            weekdays.isNotEmpty() -> weekdays.flatMap { (nth, weekday) ->
                val those = all.filter { it.dayOfWeek == weekday }
                if (nth == 0) those else listOfNotNull(those.getOrNull(if (nth > 0) nth - 1 else those.size + nth))
            }.distinct().sorted()
            dates.isNotEmpty() -> all
            else -> all.filter { it.dayOfMonth == first.dayOfMonth } // None in a month too short for it
        }
    }

    private fun String?.numbers(): List<Int> = this?.split(',')?.mapNotNull { it.toIntOrNull() }.orEmpty()

    private val DAYS = DayOfWeek.entries.associateBy { it.name.take(2) }
}
