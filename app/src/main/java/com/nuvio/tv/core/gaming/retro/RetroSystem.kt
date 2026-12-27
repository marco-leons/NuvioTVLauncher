package com.nuvio.tv.core.gaming.retro

import com.nuvio.tv.core.gaming.RetroCore

/**
 * An old console the retro games part can play. [title] is its own name, the same in every language. [extensions] say
 * which files are its games; [folders] are words in a folder's name that settle it for a file several consoles use.
 */
enum class RetroSystem(
    val title: String,
    val core: RetroCore,
    val extensions: List<String>,
    /** Core settings that differ from the core's own defaults, as Lemuroid has them. */
    val variables: Map<String, String> = emptyMap(),
    /** The controller had a stick of its own. Without one, the stick steers like the D-pad. */
    val stick: Boolean = false,
    val folders: List<String> = emptyList()
) {
    NES("NES", RetroCore.NES, listOf("nes", "fds"), mapOf("fceumm_overscan_h" to "enabled", "fceumm_overscan_v" to "enabled")),
    SNES("Super Nintendo", RetroCore.SNES, listOf("sfc", "smc"), mapOf("snes9x_overscan" to "auto")),
    N64("Nintendo 64", RetroCore.N64, listOf("n64", "z64", "v64"), mapOf("mupen64plus-43screensize" to "320x240", "mupen64plus-EnableFragmentDepthWrite" to "True"), stick = true),
    GAME_BOY("Game Boy", RetroCore.GAMEBOY, listOf("gb"), mapOf("gambatte_gb_colorization" to "internal", "gambatte_gb_internal_palette" to "GB - Pocket")),
    GAME_BOY_COLOR("Game Boy Color", RetroCore.GAMEBOY, listOf("gbc"), mapOf("gambatte_gbc_color_correction" to "disabled")),
    GAME_BOY_ADVANCE("Game Boy Advance", RetroCore.GBA, listOf("gba")),
    MEGA_DRIVE("Mega Drive", RetroCore.SEGA, listOf("md", "gen", "smd"), folders = listOf("mega drive", "megadrive", "genesis")),
    MASTER_SYSTEM("Master System", RetroCore.SEGA, listOf("sms")),
    GAME_GEAR("Game Gear", RetroCore.SEGA, listOf("gg")),
    PLAYSTATION("PlayStation", RetroCore.PLAYSTATION, listOf("chd", "cue", "pbp", "m3u"), mapOf("pcsx_rearmed_drc" to "disabled")),
    PC_ENGINE("PC Engine", RetroCore.PCE, listOf("pce"), folders = listOf("pc engine", "pcengine", "turbografx")),
    ATARI_2600("Atari 2600", RetroCore.ATARI2600, listOf("a26"), mapOf("stella_crop_hoverscan" to "enabled"), folders = listOf("2600")),
    ATARI_7800("Atari 7800", RetroCore.ATARI7800, listOf("a78"), folders = listOf("7800")),
    LYNX("Atari Lynx", RetroCore.LYNX, listOf("lnx"), mapOf("handy_rot" to "None", "handy_refresh_rate" to "60")),
    NEO_GEO_POCKET("Neo Geo Pocket", RetroCore.NGP, listOf("ngp", "ngc")),
    WONDERSWAN("WonderSwan", RetroCore.WSWAN, listOf("ws", "wsc"), mapOf("wswan_rotate_display" to "landscape", "wswan_mono_palette" to "wonderswan"));

    companion object {
        private val byExtension = entries.flatMap { system -> system.extensions.map { it to system } }.toMap()

        /** Which console [name] is for, or null when it isn't a game. [folder] is the folder it is in, for a ".bin", which several use. */
        fun of(name: String, folder: String = ""): RetroSystem? {
            val extension = name.substringAfterLast('.', "").lowercase()
            if (extension == "bin") return entries.firstOrNull { system -> system.folders.any { it in folder.lowercase() } }
            return byExtension[extension]
        }
    }
}
