package com.nuvio.tv.radio

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.music.MusicPalette
import com.nuvio.tv.music.MusicPill
import com.nuvio.tv.music.MusicTextField

/**
 * Picks the country for the Radio tab's "Popular in" row and Home's popular radio row: every country
 * Radio Browser has stations for, with a flag and how many stations, the one in use first and then
 * the biggest. Typing filters the list.
 */
@Composable
internal fun RadioCountryPicker(
    countries: List<RadioCategory>,
    current: String,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var filter by remember { mutableStateOf("") }
    val sorted = remember(countries, current) {
        countries.distinctBy { it.key }.sortedWith(compareBy<RadioCategory> { it.key != current }.thenByDescending { it.stationCount })
    }
    val shown = remember(sorted, filter) {
        val f = filter.trim()
        if (f.isEmpty()) sorted
        else sorted.filter { RadioLibrary.countryName(it.key).contains(f, ignoreCase = true) || it.name.contains(f, ignoreCase = true) }
    }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .width(860.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(MusicPalette.surfaceRaised)
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(stringResource(R.string.radio_country_pick_title), color = MusicPalette.text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            MusicTextField(
                label = stringResource(R.string.radio_country_filter_label),
                value = filter,
                placeholder = stringResource(R.string.radio_country_filter_placeholder),
                onValueChange = { filter = it },
                modifier = Modifier.width(420.dp)
            )
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier.fillMaxWidth().height(420.dp),
                contentPadding = PaddingValues(vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                itemsIndexed(shown, key = { _, c -> c.key }) { index, country ->
                    MusicPill(
                        label = "${flag(country.key)}  ${RadioLibrary.countryName(country.key)}  \u00b7  ${country.stationCount}",
                        selected = country.key == current,
                        compact = true,
                        onClick = { onPick(country.key) },
                        modifier = if (index == 0) Modifier.focusRequester(first) else Modifier
                    )
                }
            }
        }
    }
}

/** The flag emoji for a two-letter country code, or nothing for anything else. */
internal fun flag(code: String): String {
    if (code.length != 2 || !code.all { it.isLetter() }) return ""
    return code.uppercase().map { String(Character.toChars(0x1F1E6 + (it - 'A'))) }.joinToString("")
}
