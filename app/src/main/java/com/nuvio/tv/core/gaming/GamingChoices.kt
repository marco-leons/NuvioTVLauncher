package com.nuvio.tv.core.gaming

import androidx.annotation.StringRes
import com.nuvio.tv.R
import com.nuvio.tv.launcher.ExperimentalChoice
import com.nuvio.tv.launcher.ExperimentalSwitch

/** What a PC is asked to send. [mbps] is what Moonlight itself picks for that size. */
enum class PcPicture(val width: Int, val height: Int, val fps: Int, val mbps: Int, val label: String) {
    FULL_HD(1920, 1080, 60, 20, "1080p, 60 fps"),
    ULTRA_HD(3840, 2160, 60, 80, "4K, 60 fps"),
    QUAD_HD(2560, 1440, 60, 40, "1440p, 60 fps"),
    HD(1280, 720, 60, 10, "720p, 60 fps"),
    FULL_HD_FAST(1920, 1080, 120, 28, "1080p, 120 fps"),
    ULTRA_HD_FAST(3840, 2160, 120, 113, "4K, 120 fps")
}

/** How an old game's picture is made bigger. */
enum class RetroPicture(@param:StringRes val label: Int) {
    SHARP(R.string.gaming_picture_sharp), SMOOTH(R.string.gaming_picture_smooth), OLD_TV(R.string.gaming_picture_old_tv), HANDHELD(R.string.gaming_picture_handheld)
}

/** How hard the chess puzzles are. [key] is Lichess' own word for it. */
enum class PuzzleLevel(val key: String, @param:StringRes val label: Int) {
    NORMAL("normal", R.string.gaming_chess_level_normal), EASIEST("easiest", R.string.gaming_chess_level_easiest), EASIER("easier", R.string.gaming_chess_level_easier),
    HARDER("harder", R.string.gaming_chess_level_harder), HARDEST("hardest", R.string.gaming_chess_level_hardest)
}

/** Gaming's settings in Experimental › Settings. */
object GamingChoices {
    val picture = ExperimentalChoice("gaming_pc_picture", R.string.gaming_pc_picture, R.string.gaming_pc_picture_sub, PcPicture.entries)
    /** In Mbps; 0 follows [picture]. */
    val speed = ExperimentalChoice("gaming_pc_speed", R.string.gaming_pc_speed, R.string.gaming_pc_speed_sub, listOf(0, 5, 10, 20, 40, 80, 150))
    val hdr = ExperimentalSwitch("gaming_pc_hdr", R.string.gaming_pc_hdr, R.string.gaming_pc_hdr_sub)
    val surround = ExperimentalSwitch("gaming_pc_surround", R.string.gaming_pc_surround, R.string.gaming_pc_surround_sub)
    val retro = ExperimentalChoice("gaming_retro_picture", R.string.gaming_retro_picture, R.string.gaming_retro_picture_sub, RetroPicture.entries)
    val puzzles = ExperimentalChoice("gaming_chess_puzzles", R.string.gaming_chess_puzzles, R.string.gaming_chess_puzzles_sub, PuzzleLevel.entries)
}
