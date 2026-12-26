package com.nuvio.tv.ui.screens.today

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DirectionsBoat
import androidx.compose.material.icons.filled.DirectionsBus
import androidx.compose.material.icons.filled.DirectionsTransit
import androidx.compose.material.icons.filled.Subway
import androidx.compose.material.icons.filled.Train
import androidx.compose.material.icons.filled.Tram
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDecoration
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import com.nuvio.tv.R
import com.nuvio.tv.core.today.Departure
import com.nuvio.tv.core.today.Drive
import com.nuvio.tv.core.today.Spot
import com.nuvio.tv.core.today.TravelChoices
import com.nuvio.tv.core.today.Vehicle
import com.nuvio.tv.mobile.rememberIsMobileView
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.components.NUVIO_TAB_LIFT_ROOM
import com.nuvio.tv.ui.components.NuvioMessage
import com.nuvio.tv.ui.theme.NuvioTheme

/** The next trains and buses from the stops, and how long the drives are. */
@Composable
internal fun TravelTab(state: TodayState, onAddStop: () -> Unit) {
    val travel = state.travel
    val gap = NuvioTheme.spacing.md
    if (travel.stops.isEmpty() && !travel.hasDrives) return NuvioMessage(
        stringResource(R.string.today_travel_empty), stringResource(R.string.today_travel_empty_sub), Modifier.fillMaxSize().padding(horizontal = NuvioTheme.spacing.xl),
        action = stringResource(R.string.today_travel_add_stop), onAction = onAddStop
    )
    if (rememberIsMobileView()) Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = gap, bottom = NuvioTheme.spacing.xxxl), verticalArrangement = Arrangement.spacedBy(gap)
    ) {
        travel.stops.forEach { StopPanel(it, state.departures[it.id], Modifier.fillMaxWidth()) }
        if (travel.hasDrives) DrivesPanel(travel, Modifier.fillMaxWidth())
        Credit(stringResource(R.string.today_travel_credit))
    } else Column(Modifier.fillMaxSize().padding(horizontal = NUVIO_TAB_LIFT_ROOM, vertical = gap), verticalArrangement = Arrangement.spacedBy(gap)) {
        Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(gap)) {
            travel.stops.forEach { StopPanel(it, state.departures[it.id], Modifier.weight(1f)) }
            if (travel.hasDrives) DrivesPanel(travel, Modifier.weight(1f))
        }
        Credit(stringResource(R.string.today_travel_credit))
    }
}

private val TravelChoices.hasDrives get() = home != null && places.isNotEmpty()

@Composable
private fun StopPanel(stop: Spot, looked: Looked<List<Departure>>?, modifier: Modifier) = TodayPanel(stop.name, modifier) {
    val departures = looked?.value
    when {
        departures == null && looked?.failed == true -> SmallLine(stringResource(R.string.today_failed))
        departures == null -> LoadingIndicator(size = NuvioTheme.spacing.xl)
        departures.isEmpty() -> SmallLine(stringResource(R.string.today_departures_none))
        else -> departures.forEach { DepartureRow(it) }
    }
}

/** "14:05 +3 · 12 to Central", and the platform. */
@Composable
internal fun DepartureRow(departure: Departure) = Row(
    Modifier.fillMaxWidth().padding(vertical = NuvioTheme.spacing.xxs), verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
) {
    Icon(vehicleIcon(departure.vehicle), contentDescription = null, tint = NuvioTheme.colors.TextSecondary, modifier = Modifier.size(NuvioTheme.spacing.lg))
    val style = MaterialTheme.typography.bodyMedium
    Line(clock(departure.at), style = if (departure.cancelled) style.copy(textDecoration = TextDecoration.LineThrough) else style)
    if (departure.late > 0 && !departure.cancelled) Line(stringResource(R.string.today_departure_late, departure.late), color = NuvioTheme.colors.Error)
    Line(if (departure.line.isBlank()) departure.to else stringResource(R.string.today_departure_line, departure.line, departure.to), Modifier.weight(1f))
    if (departure.cancelled) Line(stringResource(R.string.today_departure_cancelled), color = NuvioTheme.colors.Error, style = MaterialTheme.typography.bodySmall)
    else departure.platform?.let { SmallLine(stringResource(R.string.today_departure_platform, it)) }
}

@Composable
private fun DrivesPanel(travel: TravelChoices, modifier: Modifier) = TodayPanel(stringResource(R.string.today_from_home), modifier) {
    travel.places.forEach { DriveRow(it, travel.drive(it), distance = true) }
    SmallLine(stringResource(R.string.today_drive_sub), Modifier.padding(top = NuvioTheme.spacing.xs))
}

@Composable
internal fun DriveRow(place: Spot, drive: Drive?, distance: Boolean) =
    Row(Modifier.fillMaxWidth().padding(vertical = NuvioTheme.spacing.xxs), horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm), verticalAlignment = Alignment.CenterVertically) {
        Line(place.name, Modifier.weight(1f))
        if (drive != null) {
            Line(if (drive.minutes < HOUR) stringResource(R.string.today_minutes, drive.minutes) else stringResource(R.string.today_hours, drive.minutes / HOUR, drive.minutes % HOUR))
            if (distance) SmallLine(stringResource(R.string.today_km, drive.km))
        }
    }

private fun vehicleIcon(vehicle: Vehicle): ImageVector = when (vehicle) {
    Vehicle.TRAIN -> Icons.Filled.Train
    Vehicle.METRO -> Icons.Filled.Subway
    Vehicle.TRAM -> Icons.Filled.Tram
    Vehicle.BUS -> Icons.Filled.DirectionsBus
    Vehicle.FERRY -> Icons.Filled.DirectionsBoat
    Vehicle.OTHER -> Icons.Filled.DirectionsTransit
}

private const val HOUR = 60
