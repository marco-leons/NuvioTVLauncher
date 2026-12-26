package com.nuvio.tv.core.aerial

import androidx.annotation.StringRes
import com.nuvio.tv.R
import com.nuvio.tv.core.performance.PerformanceMode
import com.nuvio.tv.ui.screens.settings.MemoryBudget

/** A film from the air. Its maker and licence have to be named wherever it plays ([credit]). */
class AerialVideo(@param:StringRes val title: Int, private val maker: String, private val licence: String, val url: String) {
    val credit: String get() = "$maker  •  $licence  •  Wikimedia Commons"
}

/**
 * The aerial videos, streamed from Wikimedia Commons: every one may be used and shown freely as long as its maker is named.
 * Apple's and Amazon's, which other apps play, may not. All are the 1080p VP9 copy Commons keeps beside the original.
 */
object AerialVideos {
    private const val COMMONS = "https://upload.wikimedia.org/wikipedia/commons/transcoded/"
    private const val BY = "CC BY 3.0"
    private const val BY_SA = "CC BY-SA 4.0"

    private fun video(@StringRes title: Int, maker: String, licence: String, folder: String, file: String) =
        AerialVideo(title, maker, licence, "$COMMONS$folder/$file/$file.1080p.vp9.webm")

    /** All of them, in another order each time the app starts. */
    val all: List<AerialVideo> by lazy { listed.shuffled() }

    internal val listed = listOf(
        video(R.string.aerial_sand_beach, "Nature video, HD - 4K", BY, "c/c6", "Aerial_view_of_sand_beach._Top_view_sea_waves._Drone_footage.webm"),
        video(R.string.aerial_san_antonio, "Daniel Peckham", BY, "e/ed", "Mount_San_Antonio_in_California%2C_USA_as_viewed_from_a_FPV_drone.webm"),
        video(R.string.aerial_fjords, "anotherview", BY, "8/80", "Aerial_imagery_of_fjords_and_rivers_in_Arctic_Norway.webm"),
        video(R.string.aerial_sommaroy, "anotherview", BY, "5/50", "Aerial_imagery_of_Sommar%C3%B8y_and_surrounding_islands%2C_Norway.webm"),
        video(R.string.aerial_belarus, "Vladislav Sanikovich", BY, "1/1c", "Aerial_views_of_a_forest_in_Belarus.webm"),
        video(R.string.aerial_north_shore, "Jeep Marshall", BY, "b/b9", "North_Shore_Hawaii_filmed_with_a_drone.webm"),
        video(R.string.aerial_seals, "Giles Laurent", BY_SA, "d/d6", "005_Seals_observed_in_their_natural_environment_at_Rau%C3%B0isandur_in_Iceland_with_a_drone_Video_by_Giles_Laurent.webm"),
        video(R.string.aerial_tinzenhorn, "Capricorn4049", BY_SA, "e/e7", "Tinzenhorn%2C_aerial_video.webm")
    )

    /** Whether this box can play a video behind Home: not a small one, nor one that Performance Mode spares. */
    fun playable(performanceMode: Boolean = PerformanceMode.active.value): Boolean =
        !(performanceMode || PerformanceMode.smallBox || MemoryBudget.isLowRamTier)
}
