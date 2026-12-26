package com.nuvio.tv.core.phonelink

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.util.Log
import java.net.Inet4Address
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/** Announces a TV on the home network and, on a phone, lists the TVs that do (Android's own network discovery). */
internal object TvNetworkName {
    const val TYPE = "_nuviolauncher._tcp"
    const val ID = "id"
}

/** The announcement of this TV; [close] takes it back. */
internal class TvAnnouncement(context: Context, name: String, id: String, port: Int) : AutoCloseable {
    private val nsd = context.getSystemService(Context.NSD_SERVICE) as? NsdManager
    private val listener = object : NsdManager.RegistrationListener {
        override fun onServiceRegistered(info: NsdServiceInfo) = Unit
        override fun onServiceUnregistered(info: NsdServiceInfo) = Unit
        override fun onRegistrationFailed(info: NsdServiceInfo, error: Int) { Log.w(TAG, "Not announced: $error") }
        override fun onUnregistrationFailed(info: NsdServiceInfo, error: Int) = Unit
    }

    init {
        val info = NsdServiceInfo().apply {
            serviceName = name
            serviceType = TvNetworkName.TYPE
            setPort(port)
            setAttribute(TvNetworkName.ID, id)
        }
        runCatching { nsd?.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener) }.onFailure { Log.w(TAG, "Not announced", it) }
    }

    override fun close() { runCatching { nsd?.unregisterService(listener) } }
}

/** Lists the TVs on the network while at least one part of the app wants it ([search]). */
internal class TvFinder(context: Context) {
    private val nsd = context.getSystemService(Context.NSD_SERVICE) as? NsdManager
    private val foundTvs = MutableStateFlow<List<PairedDevice>>(emptyList())
    val found: StateFlow<List<PairedDevice>> = foundTvs

    private var searches = 0
    private var listener: Search? = null

    @Synchronized
    fun search(): AutoCloseable {
        if (searches++ == 0) listener = Search().also { search ->
            runCatching { nsd?.discoverServices(TvNetworkName.TYPE, NsdManager.PROTOCOL_DNS_SD, search) }.onFailure { Log.w(TAG, "Can't search", it) }
        }
        var ended = false
        return AutoCloseable {
            synchronized(this) {
                if (ended) return@synchronized
                ended = true
                if (--searches == 0) listener?.let { search ->
                    listener = null
                    search.over = true
                    foundTvs.value = emptyList()
                    runCatching { nsd?.stopServiceDiscovery(search) }
                }
            }
        }
    }

    private inner class Search : NsdManager.DiscoveryListener {
        @Volatile var over = false
        /** Android looks up one address at a time and refuses the next while it is busy. */
        private val queue = ArrayDeque<NsdServiceInfo>()
        private var resolving = false
        private val names = HashMap<String, String>()

        override fun onServiceFound(info: NsdServiceInfo) = synchronized(queue) { queue.addLast(info); next() }

        override fun onServiceLost(info: NsdServiceInfo) {
            val id = synchronized(queue) { names.remove(info.serviceName) } ?: return
            foundTvs.update { list -> list.filter { it.id != id } }
        }

        @Suppress("DEPRECATION") // Its replacement needs Android 14
        private fun next() {
            if (resolving || over) return
            val info = queue.removeFirstOrNull() ?: return
            resolving = true
            runCatching {
                nsd?.resolveService(info, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(info: NsdServiceInfo, error: Int) = done()
                    override fun onServiceResolved(info: NsdServiceInfo) { add(info); done() }
                })
            }.onFailure { done() }
        }

        private fun done() = synchronized(queue) { resolving = false; next() }

        @Suppress("DEPRECATION")
        private fun add(info: NsdServiceInfo) {
            val id = info.attributes[TvNetworkName.ID]?.decodeToString() ?: return
            val host = (info.host as? Inet4Address)?.hostAddress ?: return
            // Two TVs of the same name are told apart with a number on the end: not part of the TV's own name
            val name = info.serviceName.replace(Regex(" \\(\\d+\\)$"), "").cleanName() ?: return
            synchronized(queue) { names[info.serviceName] = id }
            if (!over) foundTvs.update { list -> (list.filter { it.id != id } + PairedDevice(id, name, host, info.port)).sortedBy { it.name } }
        }

        override fun onDiscoveryStarted(type: String) = Unit
        override fun onDiscoveryStopped(type: String) = Unit
        override fun onStartDiscoveryFailed(type: String, error: Int) { Log.w(TAG, "Can't search: $error") }
        override fun onStopDiscoveryFailed(type: String, error: Int) = Unit
    }
}

private const val TAG = "PhoneLink"
