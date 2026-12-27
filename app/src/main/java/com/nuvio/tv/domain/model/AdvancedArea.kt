package com.nuvio.tv.domain.model

/**
 * A part of Settings whose advanced settings can be turned on by themselves in Essential, without switching all of
 * Settings to Advanced. The names are saved (ExperienceModeDataStore), so don't rename them.
 */
enum class AdvancedArea {
    POSTERS,
    TITLE_PAGES,
    PLAYBACK,
    SIDE_MENU,
    LAUNCHER,
    LIVE_TV,
    NUTUBE,
    MUSIC
}
