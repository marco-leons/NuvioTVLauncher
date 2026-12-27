package com.nuvio.tv.ui.screens.experimental

import com.nuvio.tv.R
import com.nuvio.tv.core.anime.ANIME_DETAILS
import com.nuvio.tv.core.anime.ANIME_ROWS
import com.nuvio.tv.core.homerows.COMBINED_ROWS
import com.nuvio.tv.core.homerows.SHUFFLED_ROWS
import com.nuvio.tv.core.letterboxd.LETTERBOXD
import com.nuvio.tv.data.repository.TMDB_INFO
import com.nuvio.tv.ui.components.POSTER_RATINGS
import com.nuvio.tv.ui.screens.addrow.MORE_ROW_FILTERS

/** Experimental › Settings: what Home's rows can be made of, and what is shown about a title. */
val HOME_ROW_EXPERIMENTS = ExperimentalSection(R.string.experimental_section_home_rows, listOf(MORE_ROW_FILTERS, SHUFFLED_ROWS, COMBINED_ROWS, POSTER_RATINGS, ANIME_ROWS, ANIME_DETAILS, LETTERBOXD, TMDB_INFO))
