package com.nuvio.tv.radio

import androidx.tv.material3.MaterialTheme
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.music.MusicPalette
import com.nuvio.tv.music.MusicTextField

/**
 * Picks the country for the Radio tab and Home's popular radio row: a tile per country Radio Browser
 * has stations for (flag, code, how many stations): the one in use first, then ones picked before, then the biggest.
 * Typing a name filters the tiles.
 */
@Composable
internal fun RadioCountryPicker(
    countries: List<RadioCategory>,
    current: String,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var filter by remember { mutableStateOf("") }
    val picked by RadioLibrary.pickedCountries.collectAsState()
    val sorted = remember(countries, current, picked) {
        fun rank(code: String) = when (code) {
            current -> -1
            in picked -> picked.indexOf(code)
            else -> Int.MAX_VALUE
        }
        countries.distinctBy { it.key }.sortedWith(compareBy<RadioCategory> { rank(it.key) }.thenByDescending { it.stationCount })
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
            Text(stringResource(R.string.radio_country_pick_title), color = MusicPalette.text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            MusicTextField(
                label = stringResource(R.string.radio_country_filter_label),
                value = filter,
                placeholder = stringResource(R.string.radio_country_filter_placeholder),
                onValueChange = { filter = it },
                modifier = Modifier.width(420.dp)
            )
            LazyVerticalGrid(
                columns = GridCells.Fixed(6),
                modifier = Modifier.fillMaxWidth().height(420.dp),
                contentPadding = PaddingValues(vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                itemsIndexed(shown, key = { _, c -> c.key }) { index, country ->
                    CountryTile(
                        country = country,
                        selected = country.key == current,
                        onClick = { onPick(country.key) },
                        modifier = if (index == 0) Modifier.focusRequester(first) else Modifier
                    )
                }
            }
        }
    }
}

/** A country as a tile: its flag, its three-letter code and how many stations it has. */
@Composable
private fun CountryTile(country: RadioCategory, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.08f else 1f, tween(140), label = "countryTileScale") // theme-check: ok: animation label, not shown
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(
                when {
                    selected -> MusicPalette.accentSoft
                    focused -> MusicPalette.surfaceFocused
                    else -> MusicPalette.surface
                }
            )
            .border(
                2.dp,
                when {
                    focused -> MusicPalette.text
                    selected -> MusicPalette.accent
                    else -> Color.Transparent
                },
                shape
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(flag(country.key), style = MaterialTheme.typography.headlineLarge)
        Text(code3(country.key), color = MusicPalette.text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text("${country.stationCount}", color = MusicPalette.textMuted, style = MaterialTheme.typography.bodySmall)
    }
}

/** The three-letter ISO code ("NLD"), or the two-letter one when Java doesn't know it. */
private fun code3(code: String): String =
    runCatching { java.util.Locale("", code).isO3Country }.getOrNull()?.takeIf { it.isNotBlank() } ?: code.uppercase()

/** The flag emoji for a two-letter country code, or nothing for anything else. */
internal fun flag(code: String): String {
    if (code.length != 2 || !code.all { it.isLetter() }) return ""
    return code.uppercase().map { String(Character.toChars(0x1F1E6 + (it - 'A'))) }.joinToString("")
}
