package com.nuvio.tv.radio

import java.text.Normalizer

/**
 * Orders a country's stations the way a listener expects: stations of one brand together ("Sky
 * Radio", "Sky Radio 80s Hits", "Sky Radio Lovesongs"), the biggest brands first, and in each
 * brand the main station before its spin-offs. Radio Browser doesn't say which stations are
 * official, so "big" is read from what it does have: likes, plays, a website, a logo and a decent
 * bitrate, which the national stations have and one-person streams mostly don't.
 */
internal object RadioOrder {
    /** Words that don't name a brand: "Radio 538" is the 538 brand, not "Radio". */
    private val GENERIC = setOf("radio", "the", "de", "het", "la", "le", "el", "die", "der", "das", "fm", "am", "web", "net")

    fun grouped(stations: List<RadioStation>): List<RadioStation> {
        val byBrand = stations.groupBy { brand(it.name) }
        return byBrand.values
            .map { group -> group.sortedWith(compareByDescending<RadioStation> { score(it) }.thenBy { it.name.length }) }
            .sortedByDescending { group -> score(group.first()) }
            .flatten()
    }

    /** The first word that names the station, past generic ones: "Radio 538" and "538 Dance" are both "538". */
    internal fun brand(name: String): String {
        val words = Normalizer.normalize(name.lowercase(), Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .split(Regex("[^a-z0-9]+"))
            .filter { it.isNotBlank() }
        return words.firstOrNull { it !in GENERIC } ?: words.joinToString(" ").ifBlank { name.lowercase() }
    }

    internal fun score(station: RadioStation): Int {
        var score = station.votes * 2 + station.clicks
        if (station.homepage.isNotBlank()) score += 20
        if (station.logoUrl != null) score += 20
        if (station.bitrate >= 128) score += 10
        return score
    }
}
