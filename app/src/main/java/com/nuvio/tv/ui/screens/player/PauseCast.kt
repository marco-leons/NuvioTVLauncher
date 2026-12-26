package com.nuvio.tv.ui.screens.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.R
import com.nuvio.tv.core.tmdb.EPISODE_CAST
import com.nuvio.tv.core.tmdb.fetchEpisodeCast
import com.nuvio.tv.domain.model.MetaCastMember
import com.nuvio.tv.launcher.ExperimentalSwitch
import com.nuvio.tv.mobile.mobileRowScroll
import com.nuvio.tv.mobile.mobileTap
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

val CAST_WITH_PHOTOS = ExperimentalSwitch("cast_with_photos", R.string.cast_with_photos, R.string.cast_with_photos_sub)

/** The [people] in one episode. */
data class EpisodeCast(val season: Int, val episode: Int, val people: List<MetaCastMember>)

/** The cast the pause screen shows: the episode's own when it is known, else the title's. */
internal val PlayerUiState.pauseCast: List<MetaCastMember>
    get() = episodeCast?.takeIf { it.season == currentSeason && it.episode == currentEpisode && it.people.isNotEmpty() }?.people ?: castMembers

/** Looks up who is in the episode, once for each episode that is paused. */
internal fun PlayerRuntimeController.loadEpisodeCast() {
    if (!CAST_WITH_PHOTOS.on(context).value) return
    val id = contentId ?: return
    val type = contentType?.takeIf { it.lowercase() in listOf("series", "tv") } ?: return
    val season = currentSeason ?: return
    val episode = currentEpisode ?: return
    if (_uiState.value.episodeCast?.let { it.season == season && it.episode == episode } == true) return
    scope.launch {
        val tmdbId = runCatching { tmdbService.ensureTmdbId(id, type) }.getOrNull() ?: return@launch
        val people = tmdbMetadataService.fetchEpisodeCast(tmdbId, season, episode, tmdbSettingsDataStore.settings.first().language)
        _uiState.update { it.copy(episodeCast = EpisodeCast(season, episode, people)) }
    }
}

/** The cast side by side, each with a photo, a name and the character. */
@Composable
internal fun PauseCastPhotos(people: List<MetaCastMember>, onSelected: (MetaCastMember) -> Unit) {
    Row(Modifier.mobileRowScroll(), horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
        people.take(EPISODE_CAST).forEach { person ->
            Column(
                Modifier.width(PERSON_WIDTH).mobileTap(onClick = { onSelected(person) }),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(Modifier.size(PHOTO_SIZE).clip(CircleShape).background(Color.White.copy(alpha = 0.1f)), contentAlignment = Alignment.Center) { // theme-check: ok: over the paused video
                    Icon(Icons.Default.Person, contentDescription = null, tint = Color.White.copy(alpha = 0.6f), modifier = Modifier.size(PHOTO_SIZE / 2)) // theme-check: ok: over the paused video
                    if (!person.photo.isNullOrBlank()) AsyncImage(person.photo, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                }
                Text(
                    person.name,
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White, // theme-check: ok: over the paused video
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = NuvioTheme.spacing.sm)
                )
                person.character?.takeIf { it.isNotBlank() }?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.labelMedium,
                        color = NuvioTheme.colors.TextSecondary,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

private val PHOTO_SIZE = 64.dp
private val PERSON_WIDTH = 124.dp
