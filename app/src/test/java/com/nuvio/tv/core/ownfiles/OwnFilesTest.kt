package com.nuvio.tv.core.ownfiles

import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.domain.model.AddonStreams
import com.nuvio.tv.livetv.data.TitleMatchFixes
import com.nuvio.tv.livetv.record.NetworkFolderConfig
import com.nuvio.tv.livetv.record.SmbFolder
import java.io.File
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class OwnFilesTest {
    @get:Rule val temporary = TemporaryFolder()

    private fun name(path: String, alone: Boolean = false) = OwnName.of(path, alone)

    @Test
    fun `films are read from their file, or from their folder when that says more`() {
        assertEquals(OwnName("The Matrix", 1999), name("The.Matrix.1999.1080p.BluRay.x264-GRP.mkv"))
        assertEquals(OwnName("Inception", 2010), name("Movies/Inception (2010)/inception.mkv", alone = true))
        assertEquals(OwnName("Inception", 2010), name("Inception.2010.2160p.WEB-DL/a8f3b2.mkv", alone = true))
        // Two films in one folder: its name is neither's.
        assertEquals("Up", name("Pixar (2009)/Up.mkv").title)
        assertEquals("Home video", name("Home_video.mp4").title)
    }

    @Test
    fun `episodes are read from their file and their season's folder`() {
        assertEquals(OwnName("Breaking Bad", null, 1, 2), name("Breaking.Bad.S01E02.720p.mkv"))
        assertEquals(OwnName("Breaking Bad", null, 1, 2), name("Breaking Bad 1x02.mkv"))
        assertEquals(OwnName("The Office", 2005, 2, 3), name("The Office (2005)/Season 2/The Office S02E03.mkv"))
        assertEquals(OwnName("The Office", 2005, 2, 3), name("The Office (2005)/Season 2/03 - The Dundies.mkv"))
        assertEquals(OwnName("The Office", 2005, 0, 1), name("The Office (2005)/Specials/S00E01.mkv"))
        assertFalse(name("Ocean.1920x1080.2018.mkv").series)
    }

    private fun entries(vararg files: String): (String) -> List<SmbFolder.Entry> = { path ->
        files.map { it.removePrefix(if (path.isEmpty()) "" else "$path/").takeIf { rest -> path.isEmpty() || rest != it } }.filterNotNull()
            .map { it.substringBefore('/') to ('/' in it) }.distinct().map { (name, folder) -> SmbFolder.Entry(name, folder, 5) }
    }

    @Test
    fun `a folder gives its videos with their subtitles, without extras`() {
        val found = readFolder("a", entries(
            "Up (2009)/Up.mkv", "Up (2009)/Up.en.srt", "Up (2009)/Sample/up-sample.mkv", "Up (2009)/Up-trailer.mkv", "Up (2009)/poster.jpg",
            "Show/Season 1/Show S01E01.mkv", "Show/Season 1/Show S01E01.nl.srt", "Show/Season 1/Show S01E02.mkv", ".hidden.mkv"
        ))
        assertEquals(listOf("Show/Season 1/Show S01E01.mkv", "Show/Season 1/Show S01E02.mkv", "Up (2009)/Up.mkv"), found.map { it.path })
        assertEquals(listOf("Show/Season 1/Show S01E01.nl.srt"), found[0].subtitles)
        assertTrue(found[1].subtitles.isEmpty())
        assertEquals(listOf("Up (2009)/Up.en.srt"), found[2].subtitles)
        assertEquals(OwnName("Up", 2009), found[2].name)
        assertThrows(IOException::class.java) { readFolder("a") { throw IOException() } }
    }

    @Test
    fun `a drive's folder is read, and a file in it opens where it should`() {
        val film = File(temporary.newFolder("Up (2009)"), "Up.mkv").apply { writeText("0123456789") }
        val place = DrivePlace(temporary.root)
        val file = readFolder("d", place::list).single()
        assertEquals("Up (2009)/Up.mkv", file.path)
        assertEquals(10L, file.size)
        assertTrue(place.has(file.path))
        assertEquals(film, place.file(file.path))
        place.open(file.path).use { assertEquals("456789", it.stream(4, 6).readBytes().decodeToString()) }
    }

    private fun candidate(name: String, year: Int?, series: Boolean = false, id: Int = name.hashCode()) =
        TitleMatchFixes.Candidate(id, series, name, year, null, null, null, emptyList(), 0)

    @Test
    fun `a title is only matched with one that is clearly it`() {
        val up = OwnName("Up", 2009)
        assertEquals(2009, bestMatch(up, listOf(candidate("Up in the Air", 2009), candidate("Up", 2009)))?.year)
        assertNull(bestMatch(up, listOf(candidate("Up", 1984), candidate("Up", 2009, series = true))))
        assertEquals("The Office US", bestMatch(OwnName("The Office", null, 1, 1), listOf(candidate("The Office US", 2005, series = true)))?.name)
        assertEquals("Amélie", bestMatch(OwnName("Le Fabuleux Destin", 2001), listOf(candidate("Amélie", 2001)))?.name)
        assertNull(bestMatch(OwnName("Holiday 2"), listOf(candidate("Up", 2009))))
    }

    private fun file(path: String) = OwnFile("a", path, 1, OwnName.of(path, false))

    @Test
    fun `two spellings of one film are one poster, and a title finds its own files`() {
        val show = file("Show S01E02.mkv")
        val index = OwnIndex(
            listOf(file("Alien.1979.mkv"), file("Alien Directors Cut 1979.mkv"), show, file("Unknown thing.mkv")),
            mapOf(
                file("Alien.1979.mkv").name.key to OwnMatch(OwnTitle(348, false, "Alien", 1979, "tt0078748")),
                file("Alien Directors Cut 1979.mkv").name.key to OwnMatch(OwnTitle(348, false, "Alien", 1979, "tt0078748")),
                show.name.key to OwnMatch(OwnTitle(7, true, "Show"))
            )
        )
        assertEquals(listOf(2, 1, 1), index.items().map { it.files.size })
        assertEquals("tt0078748", index.items().first().toPreview().id)
        assertEquals(2, index.filesOf("tt0078748").size)
        assertEquals(2, index.filesOf("tmdb:348").size)
        assertEquals(listOf(show), index.filesOf("tmdb:7", 1, 2))
        assertTrue(index.filesOf("tmdb:7", 1, 3).isEmpty())
        assertTrue(index.has("tmdb:7"))
        assertFalse(index.has("tt1"))
    }

    @Test
    fun `folders are kept as they were set up`() {
        val nas = OwnFolder.of(NetworkFolderConfig(host = "nas", share = "media", path = "Films", username = "me", password = "p\"w"))
        val folders = listOf(nas, OwnFolder("folder:primary/Movies"))
        assertEquals(folders, OwnFolders.decode(OwnFolders.encode(folders)))
        assertTrue(OwnFolders.decode("broken").isEmpty())
    }

    @Test
    fun `your files come first, and are there when nothing else is`() {
        val mine = AddonStreams("My Files", null, emptyList())
        val other = AddonStreams("Other", null, emptyList())
        assertEquals(listOf(mine, other), (OwnFileStreams.withMine(NetworkResult.Success(listOf(other)), mine) as NetworkResult.Success).data)
        assertEquals(listOf(mine), (OwnFileStreams.withMine(NetworkResult.Error("no"), mine) as NetworkResult.Success).data)
    }

    @Test
    fun `a subtitle file says its language`() {
        assertEquals("en", OwnFileStreams.languageOf("Up.2009.en.srt"))
        assertEquals("nld", OwnFileStreams.languageOf("Up.nld.forced.srt"))
        assertEquals("und", OwnFileStreams.languageOf("Up.srt"))
    }
}
