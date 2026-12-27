package com.nuvio.tv.launcher

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import java.io.File

/**
 * Audio sync's speech engine (ONNX Runtime and sherpa-onnx's JNI library, about 10 MB for one chip type)
 * is downloaded with the speech model instead of shipping in every APK (about 20 MB for the two ARM types). Nothing
 * is hosted by us: the two files are read straight out of sherpa-onnx's own v1.13.8 release (the same AAR the build
 * used to bundle), each with one byte-range request at a fixed position, and checked by size and SHA-256 before
 * use. AsrModel downloads, reports and deletes them together with the model (one Download button in Settings).
 */
object SherpaRuntime {
    private const val VERSION = "1.13.8"
    private const val SOURCE = "https://github.com/k2-fsa/sherpa-onnx/releases/download/v$VERSION/sherpa-onnx-$VERSION.aar"

    /** One library inside the release AAR: where its deflated bytes start, how long they are, and what they unpack to. */
    private fun part(name: String, offset: Long, stored: Long, size: Long, sha256: String) = PinnedDownload(name, SOURCE, size, sha256, offset, stored)

    // Loaded in this order: the JNI library needs ONNX Runtime already in memory.
    private val parts = mapOf(
        "arm64-v8a" to listOf(
            part("libonnxruntime.so", 222_616, 7_960_089, 22_249_560, "33847ad43bffe204699fd4a27f7f3603452a8cdaf2f9a44983a0bc31ffcf2da1"),
            part("libsherpa-onnx-jni.so", 10_213_278, 1_966_038, 4_771_760, "3c6492ea91ea68fd3b72b9495efdde6dd913f6b58c387e3b07389cf335f4d26f")
        ),
        "armeabi-v7a" to listOf(
            part("libonnxruntime.so", 12_179_427, 7_229_435, 15_359_592, "7a8f17a707e52e0ac3a026be319272876d9eae61f4bb19585292772d785f7744"),
            part("libsherpa-onnx-jni.so", 21_305_837, 1_873_041, 3_428_780, "3d6b6daf6d23162dceb1df91ac075a42a09b60fafb5f9400cba22562f10a1dc0")
        )
    )

    @SuppressLint("StaticFieldLeak") // the application context
    @Volatile private var appContext: Context? = null
    @Volatile private var loaded = false

    private val abi: String? get() = Build.SUPPORTED_ABIS.firstOrNull { it in parts }

    private fun directory(context: Context, abi: String) = File(context.filesDir, "audiosync/runtime/$VERSION/$abi")

    /** Whether this TV can run it at all (an ARM chip type the release has). */
    fun supported(): Boolean = abi != null

    /** Both libraries are downloaded and the right size (their SHA-256 was checked when they were saved). */
    fun isReady(context: Context): Boolean {
        appContext = context.applicationContext
        val abi = abi ?: return false
        val dir = directory(context, abi)
        return parts.getValue(abi).all { it.isIn(dir) }
    }

    /** Bytes still to download, for the progress bar. */
    fun missingBytes(context: Context): Long {
        val abi = abi ?: return 0
        val dir = directory(context, abi)
        return parts.getValue(abi).filter { !it.isIn(dir) }.sumOf { it.size }
    }

    /** Downloads what is missing. Blocking. Returns null on success, otherwise a short reason. */
    fun download(context: Context, onBytes: (Long) -> Unit): String? {
        val abi = abi ?: return "speech engine not available for this TV"
        val dir = directory(context, abi)
        var done = 0L
        for (part in parts.getValue(abi)) {
            if (!part.isIn(dir)) part.fetch(dir) { onBytes(done + it) }?.let { return it }
            done += part.size
        }
        return null
    }

    fun delete(context: Context) {
        File(context.filesDir, "audiosync/runtime").deleteRecursively()
    }

    /** Called by the sherpa-onnx classes before their first native call. Only reached once [isReady]. */
    @Synchronized
    fun load() {
        if (loaded) return
        val context = checkNotNull(appContext) { "speech engine not downloaded" }
        val abi = checkNotNull(abi) { "speech engine not available for this TV" }
        val dir = directory(context, abi)
        parts.getValue(abi).forEach { System.load(File(dir, it.name).absolutePath) }
        loaded = true
    }
}
