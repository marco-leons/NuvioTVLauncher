package com.nuvio.tv.core.appstore

import com.nuvio.tv.data.remote.dto.GitHubAssetDto
import com.squareup.moshi.JsonReader
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.StringWriter
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** The App Store's lists, what it finds in them, and which file it installs. */
class AppStoreTest {
    private val device = RepoDevice(sdk = 30, abis = listOf("armeabi-v7a"), languages = listOf("nl", "en-US"))

    private fun version(code: Long, signer: String, more: String = "", sdk: Int = 21) = """
        {"file":{"name":"/a_$code.apk","sha256":"AB$code","size":5}, "added":1,
         "manifest":{"versionName":"$code.0","versionCode":$code,"usesSdk":{"minSdkVersion":$sdk},"signer":{"sha256":["$signer"]}$more}}"""

    private fun read(packages: String): List<RepoApp> = mutableListOf<RepoApp>().also { all ->
        RepoIndex(JsonReader.of(Buffer().writeUtf8("""{"repo":{"name":{"en-US":"x"}},"packages":{$packages}}""")), StoreSource.FDROID, "https://list", device).read(all::add)
    }

    @Test
    fun `a list gives the newest file of each signature that runs here`() {
        val app = read(
            """"org.app":{"metadata":{"name":{"de":"Dinge","en-US":"Things","nl":"Dingen"},"summary":{"en-US":"A &amp; <b>B</b>"},
              "sourceCode":"https://github.com/Some/App.git","icon":{"en-US":{"name":"/icon.png","size":3}}},
              "versions":{"a":${version(1, "one")},"b":${version(3, "one")},"c":${version(2, "TWO")},
                "d":${version(9, "one", sdk = 33)},"e":${version(8, "one", ""","nativecode":["x86"]""")},
                "f":${version(7, "one").trim().replaceFirst("{", """{"releaseChannels":["Beta"],""")}}},
              "org.new":{"metadata":{},"versions":{"a":${version(1, "one", sdk = 34)}}}"""
        ).single()
        assertEquals("Dingen", app.name)
        assertEquals("A & B", app.summary)
        assertEquals("Some/App", app.repo)
        assertEquals("/icon.png", app.icon)
        assertEquals(listOf(3L to setOf("one"), 2L to setOf("two")), app.files.map { it.versionCode to it.signers })
        assertEquals("https://list/a_3.apk", app.files.first().url)
        assertEquals("ab3", app.files.first().sha256)
    }

    @Test
    fun `an app is the same after it was kept`() {
        val app = RepoApp("org.app", "Na\tme", "Sum", "Line one\n\nLine two", "/i.png", "a/b", true, listOf(file(StoreSource.IZZY, 4, "one")))
        val line = StringWriter().also { RepoIndexFile.writeApp(it, app) }.toString().trimEnd('\n')
        val back = RepoIndexFile.readApp(line, StoreSource.IZZY, "https://list")!!
        assertEquals(StoreApp(listOf("org.app"), "Name", "Sum", tv = true, repo = "a/b", icon = "https://list/i.png", files = app.files), back)
        assertEquals("Line one\n\nLine two", RepoIndexFile.description(sequenceOf("org.other\t", line), listOf("org.app")))
    }

    private fun file(source: StoreSource, code: Long?, signer: String, name: String = "$code") = StoreFile(source, name, code, "https://f/$name", "aa", 5, setOf(signer))

    @Test
    fun `an app that is in several places is one entry`() {
        val picked = StoreCatalog.builtIn("org.tube,app.tube\tTube\tvideo\tff0000\tg\tMaker/Tube\t")!!
        val play = StoreCatalog.builtIn("com.play\tPlay App\tmusic\t00ff00\tp\t\tx")!!
        val gone = StoreCatalog.builtIn("org.gone\tGone\tvideo\t\t\t\t")!!
        assertEquals("file:///android_asset/app_store/icons/com.play.webp", play.icon)
        fun listed(name: String, source: StoreSource, repo: String?, title: String = name) = StoreApp(listOf(name), title, repo = repo, files = listOf(file(source, 1, "x")))
        val merged = StoreCatalog.merge(
            listOf(picked, play, gone),
            listOf(
                listed("tube.fdroid", StoreSource.FDROID, "maker/tube"), listed("com.play", StoreSource.IZZY, "a/play"),
                listed("z.obt", StoreSource.IZZY, "o/Obt", "Obt"), listed("z.obt.fdroid", StoreSource.FDROID, "O/obt", "obt")
            )
        )
        assertEquals(listOf("org.tube", "com.play", "z.obt"), merged.map { it.id })
        assertTrue(merged[1].play && merged[1].open && merged[1].tv)
        assertEquals("a/play", merged[1].repo)
        assertEquals(listOf("z.obt", "z.obt.fdroid"), merged[2].packages)
        assertFalse(merged[2].tv)
    }

    @Test
    fun `every app built in can be read, and has its picture`() {
        val folder = listOf("src/main/assets/app_store", "app/src/main/assets/app_store").map(::File).first { it.exists() }
        val lines = File(folder, "apps.tsv").readLines()
        val apps = lines.mapNotNull(StoreCatalog::builtIn)
        assertEquals(lines.size, apps.size)
        assertEquals(apps.size, apps.flatMap { it.packages }.toSet().size - apps.sumOf { it.packages.size - 1 })
        assertTrue(apps.all { it.icon == null || File(folder, "icons/${it.id}.webp").exists() })
    }

    @Test
    fun `the best match comes first, and TV apps before phone apps`() {
        fun app(name: String, tv: Boolean, summary: String = "") = StoreApp(listOf("p.${name.hashCode()}"), name, summary, tv = tv)
        val apps = listOf(app("My Kodi Remote", false), app("Player", true, "Plays what kodi has"), app("Kodi", true), app("Kodi", false).copy(packages = listOf("k")), app("Other", true))
        assertEquals(listOf("Kodi" to true, "Kodi" to false, "My Kodi Remote" to false, "Player" to true), apps.search(" KODI ").map { it.name to it.tv })
        assertTrue(apps.search("  ").isEmpty())
    }

    private fun picked(vararg names: String, abis: List<String> = listOf("arm64-v8a", "armeabi-v7a")) =
        GitHubApps.pick(names.map { GitHubAssetDto(it, "https://f/$it") }, abis)?.name

    @Test
    fun `a release's APK for this TV`() {
        assertEquals("App-arm64-v8a.apk", picked("App-universal.apk", "App-armeabi-v7a.apk", "App-arm64-v8a.apk", "App-x86.apk", "notes.txt"))
        assertEquals("App-armeabi-v7a.apk", picked("App-arm64-v8a.apk", "App-armeabi-v7a.apk", abis = listOf("armeabi-v7a")))
        assertEquals("app-tv.apk", picked("app-mobile.apk", "app-tv.apk", "app-wear.apk"))
        assertEquals("app.apk", picked("app.apk", "app-debug.apk"))
        assertNull(picked("app-x86_64.apk", "app.zip"))
    }

    private fun here(version: String, code: Long, signer: String, play: Boolean = false) = InstalledPackage("p", version, code, setOf(signer), play)

    @Test
    fun `an update is newer and from the same maker, and GitHub's goes first`() {
        val git = file(StoreSource.GITHUB, null, "a", "v1.10")
        val listed = listOf(file(StoreSource.FDROID, 12, "b"), file(StoreSource.IZZY, 11, "a"))
        assertEquals(git, StoreUpdates.toUpdate(here("1.9", 9, "a"), git, listed, null))
        assertNull(StoreUpdates.toUpdate(here("1.10", 9, "a"), git, listed, null))
        // Installed from F-Droid, which signs it itself: only F-Droid can update it.
        assertEquals(12L, StoreUpdates.toUpdate(here("1.9", 9, "b"), git, listed, null)?.versionCode)
        assertNull(StoreUpdates.toUpdate(here("1.9", 12, "b"), git, listed, null))
        assertNull(StoreUpdates.toUpdate(here("1.9", 9, "c"), git, listed, null))
        assertNull(StoreUpdates.toUpdate(here("1.9", 9, "a", play = true), git, listed, null))
        // Its own version says something else than the release it came from.
        assertNull(StoreUpdates.toUpdate(here("0.1", 9, "a"), git, listed, "v1.10"))
        assertEquals(git, StoreUpdates.toUpdate(here("0.1", 9, "a"), git, listed, "v1.9"))
        assertNull(StoreUpdates.toUpdate(here("0.1", 9, "a"), git, listed, "v1.11"))
    }

    @Test
    fun `GitHub, then IzzyOnDroid, then F-Droid is installed`() {
        val listed = listOf(file(StoreSource.FDROID, 12, "b"), file(StoreSource.IZZY, 11, "a"))
        assertEquals(StoreSource.GITHUB, StoreUpdates.toInstall(file(StoreSource.GITHUB, null, "a"), listed)?.source)
        assertEquals(StoreSource.IZZY, StoreUpdates.toInstall(null, listed)?.source)
        assertNull(StoreUpdates.toInstall(null, emptyList()))
    }

    @Test
    fun `a list counts only when it is signed with its own key`() {
        val jar = File(javaClass.getResource("/appstore/izzy-entry.jar")!!.toURI())
        assertTrue("index" in RepoLists.signedEntry(jar, RepoSite.IZZY.certificate))
        assertThrows(SecurityException::class.java) { RepoLists.signedEntry(jar, RepoSite.FDROID.certificate) }
    }

    @Test
    fun `who signed an APK is read from its end`() {
        val certificate = "certificate".encodeToByteArray()
        fun sized(vararg parts: ByteArray) = parts.sumOf { it.size }.let { size -> ByteBuffer.allocate(size + 4).order(ByteOrder.LITTLE_ENDIAN).putInt(size).apply { parts.forEach(::put) }.array() }
        val signers = sized(sized(sized(sized("digests".encodeToByteArray()), sized(sized(certificate)))))
        val pair = ByteBuffer.allocate(12 + signers.size).order(ByteOrder.LITTLE_ENDIAN).putLong(4L + signers.size).putInt(0x7109871a).put(signers).array()
        val length = pair.size + 24L
        val files = ByteArray(50)
        val start = files.size + 8 + length
        val apk = ByteBuffer.allocate((start + 22 + 3).toInt()).order(ByteOrder.LITTLE_ENDIAN)
            .put(files).putLong(length).put(pair).putLong(length).put("APK Sig Block 42".encodeToByteArray())
            .putInt(0x06054b50).putLong(0).putInt(0).putInt(start.toInt()).putShort(3).put("end".encodeToByteArray()).array()
        assertEquals(setOf(certificate.sha256()), ApkSigners.read(apk.size.toLong()) { from, count -> apk.copyOfRange(from.toInt(), from.toInt() + count) })
        assertTrue(ApkSigners.read(60) { _, count -> ByteArray(count) }.isEmpty())
    }
}
