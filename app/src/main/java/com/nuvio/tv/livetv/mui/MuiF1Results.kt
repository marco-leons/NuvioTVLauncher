package com.nuvio.tv.livetv.mui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nuvio.tv.R
import com.nuvio.tv.livetv.sports.F1Race
import com.nuvio.tv.livetv.sports.F1Results
import com.nuvio.tv.livetv.sports.F1_RESULTS
import com.nuvio.tv.livetv.sports.GameState
import com.nuvio.tv.livetv.sports.SportsEvent
import com.nuvio.tv.mobile.rememberIsMobileView
import java.util.Locale

/** The results of a Formula 1 weekend that is over, once they are there; empty for any other game and while the switch is off. */
@Composable
internal fun rememberF1Races(ev: SportsEvent, hideScores: Boolean): List<F1Race> {
    val context = LocalContext.current
    val on by F1_RESULTS.on(context).collectAsState()
    val wanted = on && !hideScores && ev.leagueId == "racing/f1" && ev.state == GameState.POST
    var races by remember(ev.id) { mutableStateOf(emptyList<F1Race>()) }
    LaunchedEffect(ev.id, wanted) { if (wanted) races = F1Results.of(context, ev).orEmpty() }
    return if (wanted) races else emptyList()
}

/** Who finished where, with their grid place, stops and tyres, the fastest laps and the fastest stops. */
internal fun LazyListScope.f1Tab(races: List<F1Race>) = races.forEach { race ->
    // In blocks of a few lines, so Up and Down go through the list.
    race.finishes.chunked(FINISHES_IN_BLOCK).forEachIndexed { i, finishes ->
        item(key = "f1:${race.name}:$i") {
            val narrow = rememberIsMobileView()
            ReadBlock {
                if (i == 0) {
                    SectionHead(race.name)
                    Cells("", stringResource(R.string.f1_driver), stringResource(R.string.f1_time), stringResource(R.string.f1_grid), stringResource(R.string.f1_stops), stringResource(R.string.f1_tyres), narrow, head = true)
                }
                finishes.forEach { one ->
                    val name = if (narrow || one.team.isBlank()) one.driver else "${one.driver} · ${one.team}"
                    Cells(one.position?.toString() ?: "–", name, one.time, one.grid?.toString() ?: "–", one.stops.toString(), one.tyres.joinToString(" "), narrow)
                }
            }
        }
    }
    if (race.laps.isNotEmpty()) item(key = "f1:${race.name}:laps") {
        ReadBlock {
            SectionHead(stringResource(R.string.f1_fastest_laps))
            race.laps.forEach { Fast(it.driver, it.lap, F1Results.lapTime(it.seconds)) }
        }
    }
    if (race.stops.isNotEmpty()) item(key = "f1:${race.name}:stops") {
        ReadBlock {
            SectionHead(stringResource(R.string.f1_fastest_stops))
            race.stops.forEach { Fast(it.driver, it.lap, stringResource(R.string.f1_seconds, String.format(Locale.getDefault(), "%.1f", it.seconds))) }
        }
    }
}

@Composable
private fun Cells(position: String, driver: String, time: String, grid: String, stops: String, tyres: String, narrow: Boolean, head: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        val color = if (head) Mui.Dim else Mui.Text
        val size = if (head) 13 else 16
        val cell: @Composable (String, Dp) -> Unit = { text, width -> MuiText(text, size = size, color = color, modifier = Modifier.width(width)) }
        cell(position, 34.dp)
        MuiText(driver, size = size, color = color, modifier = Modifier.weight(1f))
        cell(time, 100.dp)
        if (!narrow) {
            cell(grid, 60.dp)
            cell(stops, 60.dp)
            cell(tyres, 90.dp)
        }
    }
}

@Composable
private fun Fast(driver: String, lap: Int, time: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        MuiText(driver, size = 16, modifier = Modifier.weight(1f))
        MuiText(stringResource(R.string.f1_lap, lap), size = 16, color = Mui.Dim, modifier = Modifier.width(100.dp))
        MuiText(time, size = 16, modifier = Modifier.width(100.dp))
    }
}

private const val FINISHES_IN_BLOCK = 5
