package com.nuvio.tv.ui.screens.home

import androidx.lifecycle.viewModelScope
import com.nuvio.tv.core.ratinglimit.RatedTitle
import com.nuvio.tv.core.ratinglimit.ratingLimitGateOrNull
import com.nuvio.tv.core.ratinglimit.withinAgeLimit
import com.nuvio.tv.domain.model.WatchProgress
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/** Continue Watching and Next Up without what the profile's age limit leaves out. */
internal suspend fun HomeViewModel.progressWithinAgeLimit(items: List<WatchProgress>): List<WatchProgress> =
    items.withinAgeLimit(appContext) { it.ageLimitTitle() }

/** A show's episodes are looked up once, as the show. nuTube's videos aren't films or series. */
private fun WatchProgress.ageLimitTitle(): RatedTitle? =
    if (contentType == "youtube") null else RatedTitle(contentId, contentType)

/** The age limit in use, for the key Home's loaded rows are kept under: other limit, other rows. */
internal fun HomeViewModel.ageLimitCode(): String = ratingLimitGateOrNull(appContext)?.activeLimit()?.code.orEmpty()

/** Another age limit for the profile in use: Home's rows and Continue Watching are read again. */
internal fun HomeViewModel.observeAgeLimitPipeline() {
    val gate = ratingLimitGateOrNull(appContext) ?: return
    viewModelScope.launch {
        gate.activeLimitFlow().drop(1).collect {
            cwPipelineRefreshTrigger.value++
            loadAllCatalogsPipeline(addonsCache)
        }
    }
}
