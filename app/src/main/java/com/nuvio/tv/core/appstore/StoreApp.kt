package com.nuvio.tv.core.appstore

/** Where an app can come from, best first: the maker's own files on GitHub, then the two F-Droid lists. */
enum class StoreSource { GITHUB, IZZY, FDROID }

/** What an app is for: the App Store's filters. [key] is what the built-in list (assets/app_store/apps.tsv) has. */
enum class StoreKind(val key: String) {
    VIDEO("video"), MUSIC("music"), SPORT("sport"), NEWS("news"), GAME("game"), VPN("vpn"), TOOL("tool"), OTHER("other");

    companion object {
        fun of(key: String): StoreKind = entries.firstOrNull { it.key == key } ?: OTHER
    }
}

/** One file of an app that this TV can install. */
data class StoreFile(
    val source: StoreSource,
    val versionName: String,
    /** Unknown for a file on GitHub until it is here. */
    val versionCode: Long?,
    val url: String,
    /** The SHA-256 the file must have; null when GitHub gives none (older uploads). */
    val sha256: String?,
    val size: Long,
    /** The SHA-256 of each certificate it is signed with; empty while that isn't known. */
    val signers: Set<String>
)

/** One app in the App Store, however many places have it. */
data class StoreApp(
    /** Every package name it goes by, the one to install first. */
    val packages: List<String>,
    val name: String,
    val summary: String = "",
    val kind: StoreKind = StoreKind.OTHER,
    /** Made for a TV. The others are phone apps, which may need a mouse or a touch screen. */
    val tv: Boolean = false,
    /** Has a page in Google Play. */
    val play: Boolean = false,
    /** "owner/name" on GitHub. */
    val repo: String? = null,
    /** An address, or a file of ours in the assets. */
    val icon: String? = null,
    /** The colour behind its initial when it has no picture, as 0xRRGGBB. */
    val color: Int? = null,
    /** What F-Droid and IzzyOnDroid have for this TV, one for each signature. */
    val files: List<StoreFile> = emptyList()
) {
    val id: String get() = packages.first()

    /** Can be installed from here, without Google Play. */
    val open: Boolean get() = repo != null || files.isNotEmpty()

    /** Whether [query] (lower case) finds it: 0 is the best match, null none. */
    fun match(query: String): Int? {
        val title = name.lowercase()
        return when {
            title == query -> 0
            title.startsWith(query) -> 1
            title.split(' ').any { it.startsWith(query) } -> 2
            query in title -> 3
            packages.any { query in it.lowercase() } -> 4
            query in summary.lowercase() -> 5
            else -> null
        }
    }
}

/** The apps [query] finds, the best matches first and TV apps before phone apps. */
internal fun List<StoreApp>.search(query: String): List<StoreApp> {
    val wanted = query.trim().lowercase()
    if (wanted.isEmpty()) return emptyList()
    return mapNotNull { app -> app.match(wanted)?.let { app to it } }
        .sortedWith(compareBy({ (_, match) -> match / 4 }, { (app, _) -> !app.tv }, { (_, match) -> match }))
        .map { it.first }
}
