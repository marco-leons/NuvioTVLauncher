package com.nuvio.tv.core.setupshare

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class SetupCodeTest {
    private val setup = SharedSetup(
        settings = mapOf(
            "theme_settings/selected_theme" to JsonPrimitive("OCEAN"),
            "layout_settings/poster_card_width_dp" to JsonPrimitive(126),
            "launcher_menu_logo/shown" to JsonPrimitive(false)
        ),
        rows = listOf(
            SharedRow(SharedRowKind.KEY, "com.linvo.cinemeta_movie_top", "Popular", addon = "Cinemeta"),
            SharedRow(SharedRowKind.LIVE, "channels", "Favorites", data = "__fav__", off = true)
        )
    )

    @Test fun `a code gives the same setup back, also with text and line breaks around it`() {
        val code = SetupCode.encode(setup)
        assertEquals(setup, SetupCode.decode(code))
        assertEquals(setup, SetupCode.decode("Here you go:\n" + code.chunked(40).joinToString("\n")))
    }

    @Test fun `a cut or changed code is refused`() {
        val code = SetupCode.encode(setup)
        assertNull(SetupCode.decode(code.dropLast(6)))
        assertNull(SetupCode.decode("NUVIO1."))
        assertNull(SetupCode.decode("hello"))
    }

    @Test fun `private things never come through`() {
        val collections = Json.parseToJsonElement(
            """[{"id":"c1","title":"Mine","secretKey":"SECRET","backdropImageUrl":"https://me:SECRET@example.com/a.jpg","folders":[
              {"id":"f1","title":"F","coverImageUrl":"https://example.com/a.jpg?token=SECRET","heroBackdropUrl":"https://image.tmdb.org/a.jpg",
               "sources":[{"provider":"tmdb","tmdbSourceType":"LIST","tmdbId":5,"apiKey":"SECRET"},
                          {"provider":"addon","addonId":"https://SECRET.example.com","type":"movie","catalogId":"x"}]}]}]"""
        ) as JsonArray
        val dirty = setup.copy(
            settings = setup.settings + mapOf(
                "layout_settings/custom_poster_url_pattern" to JsonPrimitive("https://posters.example.com/SECRET/{id}"),
                "launcher_weather/city" to JsonPrimitive("SECRET"),
                "layout_settings/poster_card_height_dp" to JsonPrimitive(90_000)
            ),
            rows = setup.rows + listOf(
                SharedRow(SharedRowKind.KEY, "https://SECRET.example.com/manifest.json_movie_top"),
                SharedRow(SharedRowKind.KEY, "addon.0a1b2c3d-1111-2222-3333-444455556666_movie_SECRET"),
                SharedRow(SharedRowKind.LIVE, "channels", data = "SECRET::Sports"),
                SharedRow(SharedRowKind.LIVE, "ondemand", data = "group:movie:SECRET:1")
            ),
            collections = collections
        )
        val clean = SetupShareFilter.clean(dirty)
        assertFalse(clean.toString().contains("SECRET"))
        assertEquals(setup.settings, clean.settings)
        assertEquals(setup.rows, clean.rows)
        assertEquals(1, clean.collections.size)
    }

    @Test fun `only public picture addresses are kept`() {
        assertNotNull(SetupShareFilter.publicUrl("https://image.tmdb.org/t/p/w780/abc.jpg"))
        listOf("http://image.tmdb.org/a.jpg", "https://192.168.1.4/a.jpg", "https://nas.local/a.jpg", "https://nas/a.jpg", "file:///sdcard/a.jpg", "https://a.com/a.jpg?key=1")
            .forEach { assertNull(it, SetupShareFilter.publicUrl(it)) }
    }
}
