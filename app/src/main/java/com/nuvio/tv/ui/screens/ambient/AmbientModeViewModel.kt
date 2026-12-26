package com.nuvio.tv.ui.screens.ambient

import android.content.Context
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.data.local.AmbientModeDataStore
import com.nuvio.tv.domain.model.AmbientModeSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val PRELOAD_DELAY_MS = 20_000L
private const val REFRESH_INTERVAL_MS = 30L * 60_000L

/** What the slides are made from: new slides are needed when it changes. */
private data class AmbientSource(val scene: ScreensaverScene, val catalogKeys: List<String>, val usePhotos: Boolean, val photoAlbumId: String?)

private fun AmbientModeSettings.source(scene: ScreensaverScene) = AmbientSource(scene, catalogKeys, usePhotos, photoAlbumId)

@HiltViewModel
class AmbientModeViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    dataStore: AmbientModeDataStore,
    private val loader: AmbientSlideLoader,
    private val photos: AmbientPhotos
) : ViewModel() {

    val settings: StateFlow<AmbientModeSettings> = dataStore.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, AmbientModeSettings())

    private val _slides = MutableStateFlow<List<AmbientSlide>>(emptyList())
    val slides: StateFlow<List<AmbientSlide>> = _slides.asStateFlow()

    private var loadJob: Job? = null
    private var loadingSource: AmbientSource? = null
    private var loadedSource: AmbientSource? = null
    private var loadedAt = 0L

    init {
        viewModelScope.launch {
            combine(settings.filter { it.enabled }, SCREENSAVER_SCENE.saved(context)) { it, scene -> it.source(SCREENSAVER_SCENE.of(scene)) }
                .distinctUntilChanged()
                .collectLatest { source ->
                    delay(PRELOAD_DELAY_MS)
                    refresh(source)
                }
        }
    }

    fun onShown() {
        val source = settings.value.source(SCREENSAVER_SCENE.get(context))
        val stale = SystemClock.elapsedRealtime() - loadedAt > REFRESH_INTERVAL_MS
        // Photos are re-read every time: it is quick, and a USB drive may have come or gone.
        if (source != loadedSource || source.usePhotos || stale || _slides.value.isEmpty()) {
            refresh(source)
        } else {
            _slides.value = _slides.value.shuffled()
        }
    }

    private fun refresh(source: AmbientSource) {
        if (loadJob?.isActive == true && loadingSource == source) return
        loadJob?.cancel()
        loadingSource = source
        loadJob = viewModelScope.launch {
            val slides = try {
                load(source)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emptyList()
            }
            if (slides.isNotEmpty() || source != loadedSource) {
                _slides.value = slides
            }
            loadedSource = source
            loadedAt = SystemClock.elapsedRealtime()
        }
    }

    /** Without any photos to show (none found, drive unplugged, permission taken away) the catalogs fill in. */
    private suspend fun load(source: AmbientSource): List<AmbientSlide> {
        when (source.scene) {
            ScreensaverScene.TITLES -> Unit
            ScreensaverScene.ART -> return AmbientArt.slides()
            else -> return emptyList() // These draw themselves.
        }
        val photoSlides = if (source.usePhotos) photos.slides(source.photoAlbumId) else emptyList()
        return photoSlides.ifEmpty { loader.load(source.catalogKeys) }
    }
}
