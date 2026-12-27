package com.nuvio.tv.core.gaming.retro

import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.zip.ZipFile

/** One game file. [inside] is the game's name in it when [file] is a zip. */
data class RetroGame(val file: File, val system: RetroSystem, val inside: String? = null) {
    /** "Tetris (World) (Rev 1)" is Tetris. */
    val name: String = file.nameWithoutExtension.replace(Regex("""\s*[(\[][^)\]]*[)\]]"""), "").replace('_', ' ').trim().ifEmpty { file.nameWithoutExtension }

    /** Names its saves. By file name and console, not by path: a drive can come back at another place. */
    val id: String = system.name.lowercase() + "-" + MessageDigest.getInstance("SHA-256").digest(file.name.toByteArray())
        .take(8).joinToString("") { "%02x".format(java.util.Locale.ROOT, it) }
}

/** Finds games in a folder and gets one ready to start. */
object RetroLibrary {
    private const val DEPTH = 5
    private const val MOST = 5_000
    /** The biggest cartridge was 64 MB. More than this in a zip is not one of these games. */
    private const val MOST_BYTES = 128L * 1024 * 1024

    /** Every game in [folder] and the folders in it, by console and name. Reads the disk. */
    fun scan(folder: File): List<RetroGame> {
        val files = folder.walkTopDown().maxDepth(DEPTH).onEnter { !it.name.startsWith(".") }
            .filter { it.isFile && !it.name.startsWith(".") }.take(MOST).toList()
        // A disc's cue or playlist names its other files: those aren't games of their own.
        val listed = files.filter { it.extension.lowercase() == "m3u" }.flatMap { list -> listedIn(list) }.toSet()
        return files.mapNotNull { if (it in listed) null else gameOf(it) }
            .distinctBy { it.id }.sortedWith(compareBy({ it.system.ordinal }, { it.name.lowercase() }))
    }

    private fun listedIn(playlist: File): List<File> = runCatching {
        playlist.readLines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.map { File(playlist.parentFile, it) }
    }.getOrDefault(emptyList())

    internal fun gameOf(file: File): RetroGame? {
        val folder = file.parentFile?.name.orEmpty()
        if (file.extension.lowercase() != "zip") return RetroSystem.of(file.name, folder)?.let { RetroGame(file, it) }
        // Discs are too big to unpack for each start, so a zip only counts with a cartridge in it.
        return runCatching {
            ZipFile(file).use { zip ->
                zip.entries().asSequence().filter { !it.isDirectory && it.size in 1..MOST_BYTES }.firstNotNullOfOrNull { entry ->
                    RetroSystem.of(entry.name, folder)?.takeIf { it != RetroSystem.PLAYSTATION }?.let { RetroGame(file, it, entry.name) }
                }
            }
        }.getOrNull()
    }

    /** The file to open for [game]: a zipped one is unpacked into [cache] first, in place of the one before it. */
    fun ready(game: RetroGame, cache: File): File {
        val inside = game.inside ?: return game.file
        cache.deleteRecursively()
        cache.mkdirs()
        val target = File(cache, game.id + "." + inside.substringAfterLast('.').lowercase())
        ZipFile(game.file).use { zip ->
            val entry = zip.getEntry(inside) ?: throw IOException("Not in the zip")
            zip.getInputStream(entry).use { input ->
                target.outputStream().use { out ->
                    val buffer = ByteArray(64 * 1024)
                    var left = MOST_BYTES
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        left -= n
                        if (left < 0) throw IOException("Too large") // whatever the zip says its size is
                        out.write(buffer, 0, n)
                    }
                }
            }
        }
        return target
    }

    /** A PlayStation starts some games only with its own startup file (scph….bin). One beside the games is copied to where the core looks. */
    fun copyStartupFiles(folder: File, system: File) {
        folder.listFiles()?.filter { it.isFile && it.name.lowercase().let { name -> name.startsWith("scph") && name.endsWith(".bin") } && it.length() <= 1024 * 1024 }
            ?.forEach { file -> File(system, file.name.lowercase()).let { if (it.length() != file.length()) runCatching { file.copyTo(it, overwrite = true) } } }
    }
}

/** A game's saves in [folder]: what the game itself saved, the place you left it, and the one you saved yourself. */
class RetroSaves(folder: File, game: RetroGame) {
    /** The cartridge's or memory card's own save. */
    val own = Save(File(folder, game.id + ".srm"))
    /** Where the game was left the last time. */
    val left = Save(File(folder, game.id + LEFT))
    /** Save Place in the game's menu. */
    val kept = Save(File(folder, game.id + ".state"))

    fun delete() = listOf(own, left, kept).forEach { it.delete() }

    companion object { const val LEFT = ".auto" }

    class Save(private val file: File) {
        val exists: Boolean get() = file.length() > 0
        fun read(): ByteArray? = runCatching { file.takeIf { exists }?.readBytes() }.getOrNull()

        /** Through a second file, so a TV that is switched off halfway keeps the save it had. */
        fun write(bytes: ByteArray): Boolean = runCatching {
            if (bytes.isEmpty()) return false
            file.parentFile?.mkdirs()
            val next = File(file.path + ".new")
            next.writeBytes(bytes)
            next.renameTo(file) || run { file.delete(); next.renameTo(file) }
        }.getOrDefault(false)

        fun delete() { file.delete() }
    }
}
