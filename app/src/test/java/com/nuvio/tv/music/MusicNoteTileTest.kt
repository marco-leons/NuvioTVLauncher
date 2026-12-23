package com.nuvio.tv.music

import android.app.Application
import coil3.ImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import com.nuvio.tv.core.image.CustomPosterFallbackInterceptor
import com.nuvio.tv.ui.screens.home.cardImageMemoryCacheKey
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class MusicNoteTileTest {
    private val context = RuntimeEnvironment.getApplication()
    private val loader = ImageLoader.Builder(context).components { add(CustomPosterFallbackInterceptor()) }.build()
    private val broken = "file:///no/such/logo.png"

    private fun load(fallback: String?) = runBlocking {
        loader.execute(
            ImageRequest.Builder(context).data(broken).size(64)
                .memoryCacheKey(cardImageMemoryCacheKey(broken, 64, 64, fallback)).build()
        )
    }

    @Test
    fun `a Home card whose logo doesn't load shows the note tile`() {
        listOf("Night Jazz FM", "ERR Raadio 2", "").forEach { name ->
            val result = load(MusicNoteTile.uri(context, name))
            assertTrue("$name: $result", result is SuccessResult)
        }
    }

    @Test
    fun `without a tile it stays an error`() = assertTrue(load(null) !is SuccessResult)
}
