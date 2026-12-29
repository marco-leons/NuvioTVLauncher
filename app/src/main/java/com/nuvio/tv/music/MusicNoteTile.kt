package com.nuvio.tv.music

import android.content.Context
import com.nuvio.tv.R

/**
 * The picture for a song or radio station that has none, or whose picture doesn't load: a white music
 * note on a gradient. The gradient follows the name, so something keeps its colour everywhere.
 */
internal object MusicNoteTile {
    /** One for each of [musicAuroraColors]' pairs, in the same order. */
    private val tiles = listOf(
        R.drawable.music_note_tile_1,
        R.drawable.music_note_tile_2,
        R.drawable.music_note_tile_3,
        R.drawable.music_note_tile_4,
        R.drawable.music_note_tile_5,
        R.drawable.music_note_tile_6
    )

    fun drawable(name: String?): Int = tiles[musicAuroraIndex(name)]

    /**
     * The tile as an image link, for cards that are drawn from one. By number, the only kind Coil 3 loads. Numbers
     * change between builds, so where a link may have been saved, check [isTile] and take the tile afresh.
     */
    fun uri(context: Context, name: String?): String =
        "android.resource://${context.packageName}/${drawable(name)}" // theme-check: ok: an image URI

    fun isTile(url: String?): Boolean = url?.startsWith("android.resource:") == true
}
