package com.nuvio.tv.ui.screens.ambient

import android.content.Context
import androidx.annotation.StringRes
import com.nuvio.tv.R
import com.nuvio.tv.launcher.ExperimentalChoice

/** What the screensaver shows. The names are saved, so they must never change. */
enum class ScreensaverScene(@param:StringRes val label: Int) {
    /** What Settings › Ambient Mode says: artwork of titles, or the viewer's own photos. */
    TITLES(R.string.screensaver_scene_titles),
    AERIAL(R.string.screensaver_scene_aerial),
    ART(R.string.screensaver_scene_art),
    SKY(R.string.screensaver_scene_sky),
    CLOCK(R.string.screensaver_scene_clock)
}

val SCREENSAVER_SCENE = ExperimentalChoice("screensaver_scene", R.string.screensaver_scene, R.string.screensaver_scene_sub, ScreensaverScene.entries)

/** Without use for this many minutes the TV goes to standby; 0 is never. */
val SCREENSAVER_OFF_AFTER = ExperimentalChoice("screensaver_off_after", R.string.screensaver_off_after, R.string.screensaver_off_after_sub, listOf(0, 15, 30, 60, 120))

/** Turning the TV off is done by the accessibility service. */
internal fun screensaverNeedsService(context: Context): Boolean = SCREENSAVER_OFF_AFTER.get(context) > 0
