package com.nuvio.tv.core.gaming

import android.content.Context
import android.os.Build
import android.os.Process
import com.limelight.nvstream.jni.MoonlightNative
import com.nuvio.tv.core.build.AppFeaturePolicy
import com.nuvio.tv.launcher.PinnedDownload
import com.swordfish.libretrodroid.LibretroNative
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

private const val ARM64 = "arm64-v8a"
private const val ARM32 = "armeabi-v7a"

/**
 * What runs one or more old consoles: a libretro core, a file of its own that the retro engine opens. They come from
 * Lemuroid's collection (github.com/Swordfish90/LemuroidCores), pinned to one commit.
 */
enum class RetroCore(private val id: String, private val size64: Long, private val sha64: String, private val size32: Long, private val sha32: String) {
    NES("fceumm", 2_894_928, "dd8d04bbd203abde4559d53e878c9937a8a9d862eb95dd0d67d9719dca509666", 1_542_236, "7f0f3c8f5b0f3f2b6ba6721b768d29c0abc758b6c295ac269a88862a371add37"),
    SNES("snes9x", 3_089_840, "59a0f4c1c5067467e6ef132a6764da2758f7687e05ee3c2d386cfbade99951c5", 1_829_956, "362152298679157f322348e9cbea37f87a0c313a2d59cf787d30e531c3be99a5"),
    GAMEBOY("gambatte", 3_376_568, "d10b923679f6d117370a7369204fe80d749c8d857b03b30565178d8fcaca8fcc", 1_757_208, "ad00ae623da46a7165b8a156e34609f2899daf0ef0c3fa2e415ced880132948a"),
    GBA("mgba", 2_472_272, "a1ff030b245016dea59a8cb56d56d7810491af07bc11a1b20ac4dce2908194be", 1_585_532, "8d82c88a50f8708dccb9e7e4c22884b9600b462bbd8251435118c2820f90e461"),
    N64("mupen64plus_next_gles3", 6_203_512, "41e3733bab6c5cda6e6d883c7599635f2e05285572d6a7e68d8b3f95c5df2815", 6_070_624, "5f2044855627838da6b6dec229dc2e8bf3b6ce16412df39be1fe33ab19b9fd74"),
    SEGA("genesis_plus_gx", 11_071_592, "20723c106d23177dc38f69b1415021ed7acec0ac54927dca3cbb0e20937692e1", 6_099_380, "9c26ef5a81681aa24234c430af647129b79b6930bbaf3380e83240740feac7b1"),
    PLAYSTATION("pcsx_rearmed", 1_578_408, "11deb4c83666569535bcf26e5eb0946e9deaa9bfa38e18cc892ecc64c9b7a73e", 1_233_652, "8da617303d3a2821c86f7c5884ad5cc6ed63aac691badc5654d1b95b69adc86e"),
    PCE("mednafen_pce_fast", 3_214_440, "1e6c2bd185203b652eca55f4b34178ab97f43213532d810efaae2155f37be52b", 1_678_920, "0be11e5aea3e1c650fb54919e947948022a5b3fa040a1ddbf10c7c4e284f62f4"),
    ATARI2600("stella", 6_869_896, "298e08a2694c930e3991607edcc371429e2432cef3771fefa5e8c9100f17cd14", 3_366_548, "5b5d91245a1b7a5d41b54d890f1644313a3255faa6c16b69d32a66d35d341574"),
    ATARI7800("prosystem", 176_632, "87335c02fdfb0c45d2a386b5f8d2ee6c220115f69ba9a0b7a9949aa7fb85bf55", 132_248, "8b5eeecad6ab2f5c84d7a4908cc3ada5e907bcfddd93aab6e196f067716a6364"),
    LYNX("handy", 739_976, "7b61e69b97499b04f0c8a06dff4352282e2cd2075050897f21044e00ce863af3", 410_720, "b6e6c34c30484c1e351ec843560a3b0dcbf68a98cb993549d1925fb87b1210d1"),
    NGP("mednafen_ngp", 516_568, "f00e0c5b4915d1d3c0e671aeacfc400dfc4cae018968b50de7212e379421aa47", 303_560, "5c94edba61e19bfe0f1419ebbb1bb93bc86ca4eababbb008fbab16cd4408fc7f"),
    WSWAN("mednafen_wswan", 1_142_792, "ffa49f8984a9afc72af507cab13a50a34fd1c22f035e2f35b4120747a69a29b7", 643_320, "434948831287bb274b8eca4e9c85ed8308b04c18de220d2e4f91fd15ade5d395");

    internal fun download(abi: String) = PinnedDownload(
        "lib${id}_libretro_android.so", "$CORES/lemuroid_core_$id/src/main/jniLibs/$abi/lib${id}_libretro_android.so",
        if (abi == ARM64) size64 else size32, if (abi == ARM64) sha64 else sha32
    )

    private companion object {
        const val CORES = "https://raw.githubusercontent.com/Swordfish90/LemuroidCores/88369275e5dd705603cbe3df29cb659fe966ebb2"
    }
}

/**
 * The parts of Gaming that are too big for the APK. Each is downloaded once, when it is first set up, from its own
 * makers' files. The Java that talks to the first two is in the modules moonlight/ and libretrodroid/, and must stay on
 * the same versions as here.
 */
object GamingParts {
    private const val MOONLIGHT_APK = "https://github.com/moonlight-stream/moonlight-android/releases/download/v12.2/app-nonRoot-release.apk"
    private const val RETRO_AAR = "https://jitpack.io/com/github/Swordfish90/LibretroDroid/0.14.0/LibretroDroid-0.14.0.aar"

    /** Goes up when any file here changes, so an update downloads the new ones and drops the old. */
    private const val VERSION = "1"

    private val moonlightFiles = mapOf(
        ARM64 to PinnedDownload("libmoonlight-core.so", MOONLIGHT_APK, 5_110_536, "4b909610097d8dd0263d6d23d39f526697c551ec7c819381a1befde35dfb26c6", 1_363_757, 2_320_512),
        ARM32 to PinnedDownload("libmoonlight-core.so", MOONLIGHT_APK, 3_319_808, "9878ba55463e20dbd373331c81fcb931b8565b328b495a177a65078bca55ba58", 3_684_335, 1_596_388)
    )
    private val retroFiles = mapOf(
        ARM64 to PinnedDownload("liblibretrodroid.so", RETRO_AAR, 1_482_224, "f49335917c7e2a4f42964298026bee1fe558796a9fa6d7716d93325043cbabe2", 67_617, 461_030),
        ARM32 to PinnedDownload("liblibretrodroid.so", RETRO_AAR, 1_147_088, "45922b85b1080c2894ae37cc8234ddd7001db9f963f508e16b4fbda4155e457d", 528_760, 406_464)
    )

    /** What this process runs as, not what the chip could: a 32-bit app can't open 64-bit files. */
    private val abi: String? = runCatching { // The side menu reads this, also in tests that have no Android
        (if (Process.is64Bit()) Build.SUPPORTED_64_BIT_ABIS else Build.SUPPORTED_32_BIT_ABIS).firstOrNull { it == ARM64 || it == ARM32 }
    }.getOrNull()

    /** A build for the Play Store may not download code, and only ARM devices have these files. */
    val supported: Boolean get() = AppFeaturePolicy.inAppUpdatesEnabled && abi != null

    private val downloads = MutableStateFlow<Map<String, Float>>(emptyMap())
    private val changes = MutableStateFlow(0)

    /** How far each file that is downloading now has got, 0 to 1, by [key]. */
    val progress: StateFlow<Map<String, Float>> = downloads.asStateFlow()

    /** Goes up when a part was downloaded or removed. */
    val changed: StateFlow<Int> = changes.asStateFlow()

    const val MOONLIGHT = "moonlight"
    const val RETRO = "retro"
    fun key(core: RetroCore) = core.name

    private fun root(context: Context) = File(context.filesDir, "gaming/parts")
    private fun folder(context: Context, abi: String) = File(root(context), "$VERSION/$abi")
    private fun files(key: String): Map<String, PinnedDownload> = when (key) {
        MOONLIGHT -> moonlightFiles
        RETRO -> retroFiles
        else -> RetroCore.valueOf(key).let { core -> mapOf(ARM64 to core.download(ARM64), ARM32 to core.download(ARM32)) }
    }

    fun has(context: Context, key: String): Boolean = abi?.let { files(key).getValue(it).isIn(folder(context, it)) } == true

    /** How big [key] is on the TV, for "3 MB". */
    fun size(key: String): Long = files(key).getValue(abi ?: ARM64).size

    /** How much is on the TV now. Reads the disk. */
    fun used(context: Context): Long = root(context).walkTopDown().filter { it.isFile }.sumOf { it.length() }

    /** Downloads [key] unless it is here. Null when it worked, otherwise a short reason. */
    suspend fun download(context: Context, key: String): String? = withContext(Dispatchers.IO) {
        val abi = abi ?: return@withContext "no version for this device"
        val file = files(key).getValue(abi)
        val folder = folder(context, abi)
        // Files of an older version of the launcher.
        root(context).listFiles()?.filter { it.name != VERSION }?.forEach { it.deleteRecursively() }
        if (file.isIn(folder)) return@withContext null
        val job = coroutineContext
        try {
            downloads.value += key to 0f
            file.fetch(folder) { done ->
                job.ensureActive()
                downloads.value += key to done.toFloat() / file.size
            }.also { changes.value++ }
        } catch (stopped: CancellationException) {
            throw stopped
        } finally {
            downloads.value -= key
        }
    }

    /** Deletes every downloaded part. Saved games and computers stay. Those already in use keep working until the app closes. */
    fun delete(context: Context) {
        root(context).deleteRecursively()
        changes.value++
    }

    /** Before the first use of Moonlight's code. */
    fun readyMoonlight(context: Context) { MoonlightNative.library = path(context, MOONLIGHT) }

    /** Before the first use of the retro engine's code. */
    fun readyRetro(context: Context) { LibretroNative.library = path(context, RETRO) }

    fun path(context: Context, key: String): String {
        val abi = checkNotNull(abi)
        return File(folder(context, abi), files(key).getValue(abi).name).absolutePath
    }
}
