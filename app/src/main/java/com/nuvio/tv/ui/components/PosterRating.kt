package com.nuvio.tv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.launcher.ExperimentalSwitch
import com.nuvio.tv.ui.theme.NuvioTheme
import java.util.Locale

/** A title's rating in the corner of its poster, from what the app already knows about it. */
val POSTER_RATINGS = ExperimentalSwitch("poster_ratings", R.string.poster_ratings, R.string.poster_ratings_sub)

/** Services whose posters have ratings drawn on them. */
private val RATED_POSTERS = listOf("ratingposterdb.com", "aioratings.com", "top-posters.com")

/** The rating to draw over the title's own poster: none on a poster from a custom source, which may have its own. */
internal fun MetaPreview.posterRating(locale: Locale): String? {
    val rating = imdbRating?.takeIf { it > 0f && it <= 10f } ?: return null
    val custom = !rawPosterUrl.isNullOrBlank() && rawPosterUrl != poster
    if (custom || RATED_POSTERS.any { poster.orEmpty().contains(it, ignoreCase = true) }) return null
    return String.format(locale, "%.1f", rating)
}

/** [item]'s rating in the corner of its card, when [POSTER_RATINGS] is on. The markers for watched and saved have the other corner. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun BoxScope.PosterRating(item: MetaPreview?) {
    val context = LocalContext.current
    if (item == null || !remember { POSTER_RATINGS.on(context).value }) return
    val locale = LocalLocale.current.platformLocale
    val rating = remember(item.imdbRating, item.poster, item.rawPosterUrl, locale) { item.posterRating(locale) } ?: return
    Row(
        Modifier
            .align(Alignment.TopStart)
            .padding(start = NuvioTheme.spacing.sm, top = NuvioTheme.spacing.sm)
            .zIndex(2f)
            .background(Color.Black.copy(alpha = 0.72f), RoundedCornerShape(NuvioTheme.radii.xs)) // theme-check: ok: on the poster itself, which has colours of its own
            .padding(horizontal = NuvioTheme.spacing.xs, vertical = NuvioTheme.spacing.xxs),
        horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xxs),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Default.Star, contentDescription = null, tint = NuvioTheme.colors.Rating, modifier = Modifier.size(12.dp))
        Text(rating, style = MaterialTheme.typography.labelMedium, color = Color.White, maxLines = 1) // theme-check: ok: on the dark chip above
    }
}
