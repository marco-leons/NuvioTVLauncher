package com.nuvio.tv.core.apps

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Folders of apps and their locks: what is saved, moved, shared and undone. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class AppFoldersTest {
    private val video = AppFolder("folder:1", "Video", listOf("a", "b"))
    private val games = AppFolder("folder:2", "Games", listOf("c"))
    private val both = listOf(video, games)

    @Test fun `folders are read back as they were saved`() = assertEquals(both, AppFolders.decode(AppFolders.encode(both)))

    @Test
    fun `an app is in one folder at most, and damaged folders are left out`() {
        assertEquals(listOf(video), AppFolders.decode(AppFolders.encode(listOf(video, games.copy(apps = listOf("a"))))))
        assertEquals(listOf(games), AppFolders.decode(AppFolders.encode(listOf(video.copy(id = "a"), games))))
        assertTrue(AppFolders.decode("nonsense").isEmpty())
        assertTrue(AppFolders.decode(null).isEmpty())
    }

    @Test
    fun `moving an app takes it out of the folder it was in`() {
        assertEquals(listOf(video.copy(apps = listOf("b")), games.copy(apps = listOf("c", "a"))), AppFolders.put(both, "a", games.id))
        assertEquals("the last one out removes the folder", listOf(video.copy(apps = listOf("a", "b", "c"))), AppFolders.put(both, "c", video.id))
        assertNull(AppFolders.put(both, "a", "folder:gone"))
        assertNull("no folders in folders", AppFolders.put(both, games.id, video.id))
    }

    @Test
    fun `a new order keeps what isn't shown`() {
        assertEquals(listOf("b", "a"), AppFolders.reorder(both, video.id, listOf("b")).first().apps)
        assertEquals(listOf("3", "hidden", "1", "2"), AppFolders.mergeOrder(listOf("1", "hidden", "2", "3"), listOf("3", "1", "2", "not here")))
    }

    @Test
    fun `a locked folder locks its apps`() {
        assertEquals(setOf(video.id, "a", "b"), AppLocks.withFolders(setOf(video.id), both))
        assertEquals(setOf("c"), AppLocks.withFolders(setOf("c"), both))
    }

    @Test
    fun `the PIN counts for one app until another is opened`() {
        val pass = AppPass()
        assertFalse(pass.allows("a", 0))
        pass.grant("a", 0)
        assertTrue(pass.allows("a", 10_000))
        assertFalse(pass.allows("b", 10_000))
        pass.front("a")
        assertTrue("as long as it is watched", pass.allows("a", 10_000_000))
        pass.front(null)
        assertFalse("back on Home", pass.allows("a", 10_000_000))
        pass.grant("a", 0)
        assertFalse("never opened", pass.allows("a", AppPass.GRACE_MS))
    }

    private fun tile(id: String, folder: AppFolder? = null, inFolder: String? = null, hidden: Boolean = false) =
        InstalledApp(id, id, isTvApp = true, hidden = hidden, folder = folder, inFolder = inFolder)

    @Test
    fun `hidden and locked apps are never shared`() {
        val all = listOf(
            tile("a", inFolder = video.id), tile("b", inFolder = video.id, hidden = true), tile("c", inFolder = games.id),
            tile(video.id, folder = video), tile(games.id, folder = games), tile("d"), tile("secret"), tile("e", hidden = true)
        )
        val locked = AppLocks.withFolders(setOf(games.id, "secret"), both)
        assertEquals(AppsArrangement(listOf("a", video.id, "d"), listOf(video.copy(apps = listOf("a")))), AppsArrangement.toShare(all, locked::contains))
        val folderHidden = all.map { if (it.packageName == video.id) it.copy(hidden = true) else it }
        assertEquals(AppsArrangement(listOf("d"), emptyList()), AppsArrangement.toShare(folderHidden, locked::contains))
    }

    @Test
    fun `a shared arrangement joins the one here`() {
        val here = AppsArrangement(listOf("a", "b", "d", games.id, "c"), listOf(games))
        val shared = AppsArrangement(listOf("d", video.id, "folder:3", "not here"), listOf(video, AppFolder("folder:3", "Same Games", listOf("c", "not here"))))
        val after = here.plus(shared, setOf("a", "b", "c", "d")) { "folder:new" }
        assertEquals(listOf("d", "folder:new", "a", "b", games.id, "c"), after.order)
        assertEquals("an app in a folder here stays there", listOf(games, video.copy(id = "folder:new")), after.folders)
    }

    @Test
    fun `undoing never opens a locked folder`() {
        val before = AppsArrangement(listOf("a", "b", "c", video.id), listOf(video))
        val now = AppsArrangement(listOf(games.id, "c", "a", "b"), listOf(games.copy(apps = listOf("c", "a"))))
        assertEquals(listOf(video), before.over(now) { false }.folders)
        val after = before.over(now) { it == games.id }
        assertEquals(listOf(games.copy(apps = listOf("c", "a")), video.copy(apps = listOf("b"))), after.folders)
        assertTrue(games.id in after.order)
    }
}
