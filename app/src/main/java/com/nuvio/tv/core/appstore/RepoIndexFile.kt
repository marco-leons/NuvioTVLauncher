package com.nuvio.tv.core.appstore

import java.io.BufferedReader
import java.io.Writer

/**
 * A list as it is kept on this TV: a line for each app, so opening the App Store reads 2 MB instead of 80. A tab is
 * between the parts of a line, and the description is the last one.
 */
internal object RepoIndexFile {
    /** Changes with what a line holds: a list kept by an older version is fetched again. */
    private const val FORMAT = "1"
    private const val BETWEEN_FILES = "\u0002"
    private const val IN_FILE = "\u0001"
    private const val NEW_LINE = "\u0003"

    /** What the list was made of, in its first line: [stamp] is the repository's own time. */
    data class Head(val stamp: Long, val madeFor: String)

    fun writeHead(to: Writer, head: Head) = to.write("$FORMAT\t${head.stamp}\t${head.madeFor}\n")

    fun readHead(from: BufferedReader): Head? = from.readLine()?.split('\t')
        ?.takeIf { it.size == 3 && it[0] == FORMAT }?.let { Head(it[1].toLongOrNull() ?: return null, it[2]) }

    fun writeApp(to: Writer, app: RepoApp) {
        val files = app.files.joinToString(BETWEEN_FILES) {
            listOf(it.versionName.clean(), it.versionCode, it.url.clean(), it.sha256, it.size, it.signers.joinToString(",")).joinToString(IN_FILE)
        }
        listOf(app.packageName, app.name.clean(), app.summary.clean(), app.icon.orEmpty().clean(), app.repo.orEmpty(), if (app.tv) "1" else "", files, app.description.clean())
            .joinTo(to, "\t", postfix = "\n")
    }

    /** The app in [line], without its description. */
    fun readApp(line: String, source: StoreSource, address: String): StoreApp? {
        val f = line.split('\t', limit = 8)
        if (f.size < 8) return null
        val files = f[6].split(BETWEEN_FILES).mapNotNull { text ->
            val p = text.split(IN_FILE)
            if (p.size < 6) null
            else StoreFile(source, p[0], p[1].toLongOrNull(), p[2], p[3], p[4].toLongOrNull() ?: 0, p[5].split(',').toSet())
        }
        return StoreApp(listOf(f[0]), f[1], f[2], tv = f[5].isNotEmpty(), repo = f[4].ifEmpty { null }, icon = f[3].ifEmpty { null }?.let { address + it }, files = files)
    }

    /** The description of the first app of [packages] that has one. */
    fun description(lines: Sequence<String>, packages: List<String>): String? = lines
        .firstOrNull { line -> packages.any { line.startsWith("$it\t") } }
        ?.split('\t', limit = 8)?.getOrNull(7)?.replace(NEW_LINE, "\n")?.ifEmpty { null }

    private fun String.clean() = replace("\n", NEW_LINE).filter { it >= ' ' || it == NEW_LINE[0] }
}
