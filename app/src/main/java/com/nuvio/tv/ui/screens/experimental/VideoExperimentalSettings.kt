package com.nuvio.tv.ui.screens.experimental

import com.nuvio.tv.R
import com.nuvio.tv.livetv.publictv.FREE_CHANNELS
import com.nuvio.tv.livetv.publictv.PUBLIC_TV
import com.nuvio.tv.livetv.sports.F1_RESULTS
import com.nuvio.tv.ui.screens.discover.TRAILER_FEED
import com.nuvio.tv.youtube.sites.VideoSite

/** Experimental › Settings: more places to watch from. */
val VIDEO_EXPERIMENTS = ExperimentalSection(
    R.string.experimental_section_video,
    listOf(TRAILER_FEED) + VideoSite.entries.map { it.switch } + listOf(PUBLIC_TV, FREE_CHANNELS, F1_RESULTS)
)
