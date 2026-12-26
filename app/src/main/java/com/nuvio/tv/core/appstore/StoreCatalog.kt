package com.nuvio.tv.core.appstore

/**
 * The App Store's list, put together from three places: the TV apps built into Nuvio (assets/app_store/apps.tsv, made by
 * scripts/gen_app_store.py), F-Droid and IzzyOnDroid. An app that is in several of them is one entry.
 */
internal object StoreCatalog {
    private const val PLAY = 'p'
    /** Set up by hand with its place on GitHub, for apps F-Droid doesn't have or has under another name. */
    private const val PICKED = 'g'

    /** One line of the built-in list: packages, name, kind, colour, flags, GitHub, picture. */
    fun builtIn(line: String): StoreApp? {
        val f = line.split('\t')
        if (f.size < 7 || f[0].isEmpty()) return null
        return StoreApp(
            packages = f[0].split(','), name = f[1], kind = StoreKind.of(f[2]), tv = true, play = PLAY in f[4],
            repo = f[5].ifEmpty { null }.takeIf { PICKED in f[4] }, color = f[3].toIntOrNull(16),
            icon = "file:///android_asset/app_store/icons/${f[0].substringBefore(',')}.webp".takeIf { f[6].isNotEmpty() }
        )
    }

    /** [builtIn] in its own order (the most used first), then what only the lists of [listed] have, A to Z. */
    fun merge(builtIn: List<StoreApp>, listed: List<StoreApp>): List<StoreApp> {
        val merged = builtIn.toMutableList()
        val byPackage = HashMap<String, Int>()
        val byRepo = HashMap<String, Int>()
        merged.forEachIndexed { at, app ->
            app.packages.forEach { byPackage.putIfAbsent(it, at) }
            app.repo?.let { byRepo.putIfAbsent(it.lowercase(), at) }
        }
        val more = LinkedHashMap<String, StoreApp>()
        val keyOf = HashMap<String, String>()
        for (app in listed) {
            val at = byPackage[app.id] ?: app.repo?.let { byRepo[it.lowercase()] }
            if (at != null) {
                merged[at] = merged[at].plus(app)
                continue
            }
            // By package, or by GitHub page and name: Obtainium and its F-Droid edition are the same app.
            val name = app.repo?.let { "${it.lowercase()}|${app.name.lowercase()}" }
            val key = keyOf[app.id] ?: name?.let { keyOf[it] } ?: app.id
            keyOf[app.id] = key
            if (name != null) keyOf.putIfAbsent(name, key)
            more[key] = more[key]?.plus(app) ?: app
        }
        return merged.filter { it.play || it.open } + more.values.sortedBy { it.name.lowercase() }
    }

    private fun StoreApp.plus(other: StoreApp) = copy(
        packages = (packages + other.packages).distinct(),
        summary = summary.ifEmpty { other.summary },
        tv = tv || other.tv,
        repo = repo ?: other.repo,
        icon = icon ?: other.icon,
        files = files + other.files
    )
}
