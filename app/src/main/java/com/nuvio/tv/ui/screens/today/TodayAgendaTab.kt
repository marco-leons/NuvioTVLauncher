package com.nuvio.tv.ui.screens.today

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import com.nuvio.tv.R
import com.nuvio.tv.core.today.AgendaEvent
import com.nuvio.tv.ui.components.NUVIO_TAB_LIFT_ROOM
import com.nuvio.tv.ui.components.NuvioActionButton
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.components.NuvioMessage
import com.nuvio.tv.ui.components.NuvioRowCard
import com.nuvio.tv.ui.components.NuvioSectionHeading
import com.nuvio.tv.ui.screens.collection.requestFocusWhenReady
import com.nuvio.tv.ui.theme.NuvioTheme
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** What the calendar has for the next two weeks, day by day. */
@Composable
internal fun AgendaTab(looked: Looked<List<AgendaEvent>>, today: LocalDate, onAgain: () -> Unit) = LookedPage(looked, onAgain) { events ->
    var open by remember { mutableStateOf<AgendaEvent?>(null) }
    val days = remember(events, today) { agendaDays(events, today) }
    if (days.isEmpty()) NuvioMessage(stringResource(R.string.today_agenda_none_weeks), null, Modifier.fillMaxSize())
    else LazyColumn(
        Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm),
        contentPadding = PaddingValues(start = NUVIO_TAB_LIFT_ROOM, end = NUVIO_TAB_LIFT_ROOM, top = NuvioTheme.spacing.sm, bottom = NuvioTheme.spacing.xxxl)
    ) {
        days.forEach { (day, onDay) ->
            item(key = day.toString()) { NuvioSectionHeading(dayName(day, today), Modifier.padding(top = NuvioTheme.spacing.sm), small = true) }
            items(onDay) { event ->
                NuvioRowCard({ open = event }, Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth().padding(NuvioTheme.spacing.md), verticalAlignment = Alignment.CenterVertically) {
                        Line(eventStart(event, day), Modifier.width(TIME_WIDTH), color = NuvioTheme.colors.TextSecondary)
                        Column(Modifier.weight(1f)) {
                            Line(eventTitle(event), style = MaterialTheme.typography.titleMedium)
                            event.place?.let { SmallLine(it) }
                        }
                    }
                }
            }
        }
    }
    open?.let { EventDialog(it, today) { open = null } }
}

/** The days that have something, with what is on. An event of several days is on each of them. */
internal fun agendaDays(events: List<AgendaEvent>, today: LocalDate): List<Pair<LocalDate, List<AgendaEvent>>> =
    (0 until AGENDA_DAYS).map { today.plusDays(it) }.map { day -> day to events.filter { it.isOn(day) } }.filter { it.second.isNotEmpty() }

@Composable
private fun EventDialog(event: AgendaEvent, today: LocalDate, onDismiss: () -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { requestFocusWhenReady(first) }
    val from = event.start.toLocalDate()
    // A whole day ends as the next one starts.
    val to = (if (event.allDay) event.end.minusDays(1) else event.end).toLocalDate()
    val days = if (ChronoUnit.DAYS.between(from, to) < 1) dayName(from, today) else stringResource(R.string.today_from_to, dayName(from, today), dayName(to, today))
    val times = if (event.allDay) stringResource(R.string.today_all_day) else stringResource(R.string.today_from_to, clock(event.start), clock(event.end))
    NuvioDialog(onDismiss, eventTitle(event), "$days · $times") {
        event.place?.let { Line(it, lines = 4) }
        NuvioActionButton(stringResource(R.string.action_close), onDismiss, Modifier.focusRequester(first))
    }
}

@Composable
internal fun eventTitle(event: AgendaEvent): String = event.title.ifBlank { stringResource(R.string.today_no_title) }

/** When [event] starts on [day]. One that began before goes on all day. */
@Composable
internal fun eventStart(event: AgendaEvent, day: LocalDate): String =
    if (event.allDay || event.start.toLocalDate() < day) stringResource(R.string.today_all_day) else clock(event.start)

private const val AGENDA_DAYS = 14L
private val TIME_WIDTH = 88.dp
