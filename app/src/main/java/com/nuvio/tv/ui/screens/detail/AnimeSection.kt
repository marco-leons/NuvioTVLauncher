package com.nuvio.tv.ui.screens.detail

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.core.anime.ANIME_DETAILS
import com.nuvio.tv.core.anime.AnimeFacts
import com.nuvio.tv.core.anime.AnimeTitles
import com.nuvio.tv.domain.model.Meta
import com.nuvio.tv.mobile.mobileDp
import com.nuvio.tv.ui.components.NuvioGroupHeading
import com.nuvio.tv.ui.theme.NuvioTheme
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CancellationException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface AnimeTitlesEntryPoint {
    fun animeTitles(): AnimeTitles
}

/** What AniList knows about [meta], in its [season]: null while [ANIME_DETAILS] is off, for what isn't an anime, and until it is known. */
@Composable
internal fun rememberAnimeFacts(meta: Meta, series: Boolean, season: Int): AnimeFacts? {
    val context = LocalContext.current
    val on by remember { ANIME_DETAILS.on(context) }.collectAsState()
    if (!on) return null
    val facts by produceState<AnimeFacts?>(null, meta.id, series, season) {
        value = try {
            EntryPointAccessors.fromApplication(context.applicationContext, AnimeTitlesEntryPoint::class.java).animeTitles()
                .facts(meta.id, meta.imdbId, series, season.takeIf { series })
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }
    return facts
}

/** The facts side by side, each under its name. There is nothing to press, so the remote passes it by. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AnimeSection(facts: AnimeFacts, name: String) {
    val lines = facts.lines(name)
    if (lines.isEmpty()) return
    Column(Modifier.fillMaxWidth().padding(horizontal = mobileDp(NuvioTheme.spacing.xxxl, 16.dp)).padding(top = NuvioTheme.spacing.lg, bottom = NuvioTheme.spacing.sm)) {
        NuvioGroupHeading(stringResource(R.string.anime_heading), hint = "AniList") // theme-check: ok: a name
        FlowRow(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xl), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
            lines.forEach { (label, value) ->
                Column(Modifier.semantics(mergeDescendants = true) {}) {
                    Text(stringResource(label), style = MaterialTheme.typography.labelMedium, color = NuvioTheme.colors.TextTertiary)
                    Text(value, style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextPrimary)
                }
            }
        }
    }
}

@Composable
private fun AnimeFacts.lines(name: String): List<Pair<Int, String>> {
    val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    val next = nextEpisodeAt?.let {
        remember(it, locale) { DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withLocale(locale).withZone(ZoneId.systemDefault()).format(Instant.ofEpochSecond(it)) }
    }
    return listOfNotNull(
        next?.let { R.string.anime_next_episode to it },
        nativeTitle?.takeIf { it != name }?.let { R.string.anime_native_title to it },
        year?.let { of -> seasonLabel(season)?.let { R.string.anime_season to stringResource(it, of) } },
        studio?.let { R.string.anime_studio to it },
        sourceLabel(source)?.let { R.string.anime_based_on to stringResource(it) },
        score?.let { R.string.anime_score to "$it%" }
    )
}

@StringRes
private fun seasonLabel(season: String?): Int? = when (season) {
    "WINTER" -> R.string.anime_winter
    "SPRING" -> R.string.anime_spring
    "SUMMER" -> R.string.anime_summer
    "FALL" -> R.string.anime_fall
    else -> null
}

/** The kinds of story AniList tells apart that say something; the rest are left out. */
@StringRes
private fun sourceLabel(source: String?): Int? = when (source) {
    "ORIGINAL" -> R.string.anime_source_original
    "MANGA" -> R.string.anime_source_manga
    "LIGHT_NOVEL" -> R.string.anime_source_light_novel
    "NOVEL" -> R.string.anime_source_novel
    "WEB_NOVEL" -> R.string.anime_source_web_novel
    "VISUAL_NOVEL" -> R.string.anime_source_visual_novel
    "VIDEO_GAME", "GAME" -> R.string.anime_source_game
    "COMIC" -> R.string.anime_source_comic
    else -> null
}
