package com.nuvio.tv.core.ownfiles

import android.content.Context
import com.nuvio.tv.R
import com.nuvio.tv.core.profile.ProtectedProfilePreferences
import com.nuvio.tv.core.util.withAppLocale
import com.nuvio.tv.livetv.ondemand.ServedFile
import com.nuvio.tv.livetv.ondemand.VodNetworkStorage
import com.nuvio.tv.livetv.record.DriveFolders
import com.nuvio.tv.livetv.record.NetworkFolderConfig
import com.nuvio.tv.livetv.record.NetworkFolderStore
import com.nuvio.tv.livetv.record.SmbFolder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile

/** A folder your own films and shows are in: on another computer ([network]), or on a drive. */
data class OwnFolder(val id: String, val network: NetworkFolderConfig? = null) {
    /** How it's shown. */
    fun label(context: Context): String {
        if (network != null) return network.label
        val saved = DriveFolders.parse(id) ?: return id
        val drive = DriveFolders.drives(context).firstOrNull { it.id == saved.drive }
        val name = when {
            saved.drive == DriveFolders.PRIMARY -> context.withAppLocale().getString(R.string.iptv_drive_folder_shared_storage)
            else -> drive?.label ?: saved.drive
        }
        return if (saved.path.isEmpty()) name else "$name › ${saved.path}"
    }

    companion object {
        fun of(network: NetworkFolderConfig) = OwnFolder("smb:" + network.label.lowercase(), network)
    }
}

/**
 * The folders your own films and shows are in, for every profile. They hold passwords, so they are kept encrypted on
 * this TV only: never synced, shared or backed up.
 */
object OwnFolders {
    private var state: MutableStateFlow<List<OwnFolder>>? = null
    private val shares = HashMap<NetworkFolderConfig, SmbFolder>()

    private fun secure(context: Context) = ProtectedProfilePreferences(context.applicationContext, "launcher_own_folders", "launcher_own_folders_key")

    @Synchronized
    private fun state(context: Context) = state ?: MutableStateFlow(
        runCatching { secure(context).read(0) }.getOrNull()?.let(::decode).orEmpty()
    ).also { state = it }

    /** The folders set up. The first call reads the disk. */
    fun all(context: Context): StateFlow<List<OwnFolder>> = state(context).asStateFlow()

    /** The ones on other computers, which a VPN has to let through. */
    fun network(context: Context): List<NetworkFolderConfig> = all(context).value.mapNotNull { it.network }

    fun add(context: Context, folder: OwnFolder): Boolean = save(context) { list -> list.filterNot { it.id == folder.id } + folder }

    fun remove(context: Context, folder: OwnFolder): Boolean = save(context) { list -> list.filterNot { it.id == folder.id } }

    @Synchronized
    private fun save(context: Context, change: (List<OwnFolder>) -> List<OwnFolder>): Boolean {
        val new = change(state(context).value)
        if (runCatching { secure(context).write(0, encode(new)) }.isFailure) return false
        state(context).value = new
        val left = new.mapNotNull { it.network }
        shares.keys.filter { it !in left }.forEach { config -> shares.remove(config)?.let { runCatching { it.close() } } }
        NetworkFolderStore.restoreVpn(context)
        return true
    }

    /** One connection for each shared folder, kept open between films. */
    @Synchronized
    private fun share(config: NetworkFolderConfig): SmbFolder = shares.getOrPut(config) { SmbFolder(config) }

    /** What is in [folder], ready to read. Null when it's on a drive that isn't plugged in, or that the app may not read. */
    internal fun open(context: Context, folder: OwnFolder): OwnPlace? {
        if (folder.network != null) return SharePlace(share(folder.network))
        if (!DriveFolders.hasAccess(context)) return null
        return DriveFolders.parse(folder.id)?.let { DriveFolders.dirOf(context, it) }?.takeIf { it.isDirectory }?.let(::DrivePlace)
    }

    internal fun encode(folders: List<OwnFolder>): String = JSONArray(
        folders.map { JSONObject().put("id", it.id).put("network", it.network?.let { config -> NetworkFolderStore.toJson(config) }) }
    ).toString()

    internal fun decode(text: String): List<OwnFolder> = runCatching {
        val list = JSONArray(text)
        (0 until list.length()).map { list.getJSONObject(it) }.map { o ->
            OwnFolder(o.getString("id"), o.optString("network").takeIf { it.isNotEmpty() }?.let { NetworkFolderStore.fromJson(it) })
        }
    }.getOrDefault(emptyList())
}

/** The files in an [OwnFolder]. Paths have / between their parts, and start inside the folder. Every call blocks. */
internal interface OwnPlace {
    fun list(path: String): List<SmbFolder.Entry>
    fun has(path: String): Boolean
    fun open(path: String): ServedFile
    /** Where the player can read the file itself, without a link through the app. */
    fun file(path: String): File? = null
}

private class SharePlace(private val share: SmbFolder) : OwnPlace {
    override fun list(path: String) = share.list(path)
    override fun has(path: String) = share.fileExists(path)
    override fun open(path: String) = VodNetworkStorage.Reader(share.openForRead(path))
}

internal class DrivePlace(private val dir: File) : OwnPlace {
    override fun list(path: String) = (File(dir, path).listFiles() ?: if (path.isNotEmpty() && dir.canRead()) emptyArray() else throw IOException("The folder can't be read"))
        .map { SmbFolder.Entry(it.name, it.isDirectory, it.length()) }
    override fun has(path: String) = File(dir, path).isFile
    override fun file(path: String) = File(dir, path)
    override fun open(path: String): ServedFile = object : ServedFile {
        private val file = RandomAccessFile(File(dir, path), "r")
        override val size = file.length()
        override fun stream(start: Long, length: Long): InputStream = java.nio.channels.Channels.newInputStream(file.channel.position(start))
        override fun close() = file.close()
    }
}
