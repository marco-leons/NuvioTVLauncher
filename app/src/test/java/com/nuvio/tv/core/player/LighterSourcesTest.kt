package com.nuvio.tv.core.player

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.nuvio.tv.core.ownfiles.isOwnFile
import com.nuvio.tv.domain.model.DebridStreamPreferences
import com.nuvio.tv.domain.model.DebridStreamResolution
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.domain.model.StreamBehaviorHints
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class LighterSourcesTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    @Before
    fun slowLine() {
        StreamThroughputStore.init(context)
        LighterSources.init(context)
        StreamThroughputStore.saveBaseline(40.0)
        LIGHTER_SOURCES.set(context, true)
    }

    @After fun off() = LIGHTER_SOURCES.set(context, false)

    private fun stream(name: String, gb: Double?) = Stream(
        name = "Addon", title = name, description = null, url = "https://example.com/$name", ytId = null, infoHash = null, fileIdx = null, externalUrl = null,
        behaviorHints = StreamBehaviorHints(null, null, null, null, filename = name, videoSize = gb?.let { (it * 1_000_000_000).toLong() }),
        addonName = "Addon", addonLogo = null
    )

    private val remux = stream("Movie.2024.2160p.BluRay.REMUX.HEVC-FLUX.mkv", 70.0)
    private val web = stream("Movie.2024.2160p.WEB-DL.HEVC-FLUX.mkv", 18.0)
    private val unknown = stream("Movie.2024.1080p.WEB-DL.H.264-FLUX.mkv", null)

    @Test
    fun `what the line can't keep up with goes last, the rest stays in place`() {
        assertEquals(listOf(web, unknown, remux), listOf(remux, web, unknown).lighterFirst())
        assertEquals(remux, StreamQualityRank.rank(listOf(remux, web, unknown)).last())
        LIGHTER_SOURCES.set(context, false)
        assertEquals(listOf(remux, web, unknown), listOf(remux, web, unknown).lighterFirst())
    }

    @Test
    fun `your own file stays first, however big it is`() {
        val mine = remux.copy(behaviorHints = remux.behaviorHints?.copy(bingeGroup = "nuvio-own-files"), addonName = "My Files")
        assertTrue(mine.isOwnFile)
        assertEquals(listOf(mine, web, remux), listOf(mine, remux, web).lighterFirst())
        assertEquals(mine, StreamQualityRank.rank(listOf(remux, mine)).first())
    }

    @Test
    fun `your own file is first with Best Quality, whatever the rules and the other links are`() {
        LIGHTER_SOURCES.set(context, false)
        val mine = stream("Movie.2024.480p.DVDRip.XviD.avi", 0.7).let { it.copy(behaviorHints = it.behaviorHints?.copy(bingeGroup = "nuvio-own-files")) }
        val no480 = DebridStreamPreferences(excludedResolutions = listOf(DebridStreamResolution.P480))
        for (rules in listOf(null, no480)) {
            assertEquals(mine, StreamQualityRank.rank(listOf(web, mine, unknown), rules).first())
            assertEquals(mine, StreamListOrder.of(listOf(web, mine, unknown), rules, LowQualityGroups.PUSH_DOWN) { it.url.orEmpty() }.apply(listOf(web, mine, unknown)).first())
        }
        assertEquals(3, StreamQualityRank.rank(listOf(web, mine, unknown), no480).size)
    }

    @Test
    fun `the length decides how heavy a file is`() {
        val episode = stream("Show.S01E02.1080p.WEB-DL.mkv", 14.0)
        assertTrue(LighterSources.isTooHeavy(episode)) // 14 GB in 45 minutes
        assertFalse(LighterSources.isTooHeavy(episode, minutes = 90))
        assertFalse(LighterSources.tooHeavy(18_000_000_000, 110, 40.0))
        assertTrue(LighterSources.tooHeavy(30_000_000_000, 110, 40.0))
    }
}
