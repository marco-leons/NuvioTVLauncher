package com.nuvio.tv.ui.components

import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PosterShape
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Locale

class PosterRatingTest {
    private fun title(rating: Float?, poster: String? = "https://image.tmdb.org/p.jpg", raw: String? = null) = MetaPreview(
        id = "tt1", type = ContentType.MOVIE, name = "x", poster = poster, posterShape = PosterShape.POSTER, background = null, logo = null,
        description = null, releaseInfo = null, imdbRating = rating, genres = emptyList(), rawPosterUrl = raw
    )

    @Test
    fun `a rating as the viewer's country writes it`() {
        assertEquals("7.9", title(7.86f).posterRating(Locale.US))
        assertEquals("7,9", title(7.86f).posterRating(Locale.GERMANY))
    }

    @Test
    fun `none without a rating, or on a poster that can have its own`() {
        assertNull(title(null).posterRating(Locale.US))
        assertNull(title(0f).posterRating(Locale.US))
        assertNull(title(86f).posterRating(Locale.US))
        assertNull(title(8f, poster = "https://custom.example/tt1.jpg", raw = "https://image.tmdb.org/p.jpg").posterRating(Locale.US))
        assertNull(title(8f, poster = "https://api.ratingposterdb.com/k/imdb/poster-default/tt1.jpg").posterRating(Locale.US))
    }
}
