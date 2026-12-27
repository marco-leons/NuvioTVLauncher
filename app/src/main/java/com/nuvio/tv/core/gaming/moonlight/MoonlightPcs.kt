package com.nuvio.tv.core.gaming.moonlight

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.util.Base64
import com.limelight.nvstream.http.ComputerDetails
import com.limelight.nvstream.http.ComputerDetails.AddressTuple
import com.limelight.nvstream.http.LimelightCryptoProvider
import com.limelight.nvstream.http.NvApp
import com.limelight.nvstream.http.NvHTTP
import com.limelight.nvstream.http.PairingManager
import com.limelight.nvstream.http.PairingManager.PairState
import com.limelight.nvstream.wol.WakeOnLanSender
import java.io.File
import java.io.IOException
import java.net.Inet4Address
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.runInterruptible

/** A game or program the PC offers. */
data class PcGame(val id: Int, val name: String, val hdr: Boolean)

/** How a PC answers now. [running] is the id of the game that is on, or 0. */
data class PcState(val pc: GamingPc, val paired: Boolean, val running: Int)

enum class PairResult { PAIRED, WRONG_PIN, BUSY, FAILED }

/** Asks gaming PCs on the home network. The PC does all the work; nothing goes over the internet. */
class MoonlightPcs(context: Context, private val identity: LimelightCryptoProvider = MoonlightIdentity.of(context)) {
    private val covers = File(context.cacheDir, "gaming_covers")
    private val nsd = context.getSystemService(Context.NSD_SERVICE) as? NsdManager

    private fun ask(pc: GamingPc) = NvHTTP(pc.address, pc.securePort, null, pc.trusted(), identity)

    /** The PC at [host] ("192.168.1.20", or with ":47989" behind it). Throws when nothing answers there. */
    suspend fun at(host: String): GamingPc = work {
        val address = address(host) ?: throw IOException("Not an address")
        known(NvHTTP(address, 0, null, null, identity).getComputerDetails(true), address)
    }

    /** Whether [pc] is on, and what it runs. Null when it doesn't answer. */
    suspend fun look(pc: GamingPc): PcState? = quiet {
        val details = ask(pc).getComputerDetails(true)
        // Another PC can have this one's address by now.
        if (details.uuid != pc.id) null
        else PcState(pc.copy(name = details.name ?: pc.name, securePort = details.httpsPort, mac = realMac(details.macAddress) ?: pc.mac), details.pairState == PairState.PAIRED, details.runningGameId)
    }

    /** Pairs while [pin] is typed on the PC: it answers once that is done. The PC comes back with its certificate. */
    suspend fun pair(pc: GamingPc, pin: String): Pair<PairResult, GamingPc> = work {
        val http = ask(pc)
        val info = http.getServerInfo(true)
        if (http.getPairState(info) == PairState.PAIRED) return@work PairResult.PAIRED to pc
        val pairing = http.pairingManager
        when (pairing.pair(info, pin)) {
            PairState.PAIRED -> PairResult.PAIRED to pc.copy(certificate = Base64.encodeToString(pairing.pairedCert.encoded, Base64.NO_WRAP), securePort = http.getHttpsPort(info))
            PairState.PIN_WRONG -> PairResult.WRONG_PIN to pc
            PairState.ALREADY_IN_PROGRESS -> PairResult.BUSY to pc
            else -> PairResult.FAILED to pc
        }
    }

    suspend fun games(pc: GamingPc): List<PcGame> = work {
        ask(pc).appList.map { PcGame(it.appId, it.appName, it.isHdrSupported) }.sortedBy { it.name.lowercase() }
    }

    /** [game]'s cover, kept on the TV after the first time. */
    suspend fun cover(pc: GamingPc, game: PcGame): File? = quiet {
        val file = File(covers, "${pc.id.filter { it.isLetterOrDigit() }}-${game.id}")
        if (file.length() == 0L) {
            covers.mkdirs()
            val next = File.createTempFile("cover", null, covers)
            ask(pc).getBoxArt(NvApp(game.name, game.id, game.hdr)).use { input -> next.outputStream().use { input.copyTo(it) } }
            if (next.length() == 0L || !next.renameTo(file)) next.delete()
        }
        file.takeIf { it.length() > 0 }
    }

    /** Closes the game that is on. False when the PC refuses, which it does for a game another device started. */
    suspend fun quit(pc: GamingPc): Boolean = quiet { ask(pc).quitApp() } ?: false

    /** Switches a sleeping PC on, when it allows that. */
    suspend fun wake(pc: GamingPc) {
        val mac = pc.mac ?: return
        quiet { WakeOnLanSender.sendWolPacket(ComputerDetails().apply { macAddress = mac; manualAddress = pc.address }) }
    }

    /** The PCs that say on the home network that they stream games, while this is collected. */
    fun nearby(): Flow<GamingPc> = callbackFlow {
        val manager = nsd ?: run { close(); return@callbackFlow }
        val queue = ArrayDeque<NsdServiceInfo>()
        var busy = false
        // Android looks up one address at a time and refuses the next while it is busy.
        @Suppress("DEPRECATION") // Its replacement needs Android 14
        fun next() {
            synchronized(queue) {
                if (busy) return
                val info = queue.removeFirstOrNull() ?: return
                busy = true
                runCatching {
                    manager.resolveService(info, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(info: NsdServiceInfo, error: Int) = done()
                        override fun onServiceResolved(info: NsdServiceInfo) {
                            val host = (info.host as? Inet4Address)?.hostAddress
                            if (host != null && info.port > 0) trySend(GamingPc(id = "", name = info.serviceName, host = host, port = info.port))
                            done()
                        }
                        private fun done() { synchronized(queue) { busy = false }; next() }
                    })
                }.onFailure { busy = false }
            }
        }
        val listener = object : NsdManager.DiscoveryListener {
            override fun onServiceFound(info: NsdServiceInfo) { synchronized(queue) { queue.addLast(info) }; next() }
            override fun onServiceLost(info: NsdServiceInfo) = Unit
            override fun onDiscoveryStarted(type: String) = Unit
            override fun onDiscoveryStopped(type: String) = Unit
            override fun onStartDiscoveryFailed(type: String, error: Int) { close() }
            override fun onStopDiscoveryFailed(type: String, error: Int) = Unit
        }
        runCatching { manager.discoverServices("_nvstream._tcp", NsdManager.PROTOCOL_DNS_SD, listener) }.onFailure { close() }
        awaitClose { runCatching { manager.stopServiceDiscovery(listener) } }
    }

    private fun known(details: ComputerDetails, address: AddressTuple) = GamingPc(
        id = details.uuid ?: throw IOException("Not a gaming PC"), name = details.name ?: address.address,
        host = address.address, port = address.port, securePort = details.httpsPort, mac = realMac(details.macAddress)
    )

    private suspend fun <T> work(ask: () -> T): T = runInterruptible(Dispatchers.IO) { ask() }

    private suspend fun <T> quiet(ask: () -> T): T? =
        try { work(ask) } catch (stopped: CancellationException) { throw stopped } catch (_: Exception) { null }

    companion object {
        fun pin(): String = PairingManager.generatePinString()

        /** Sunshine sends zeros until a device is paired. */
        private fun realMac(mac: String?) = mac?.takeIf { it.isNotBlank() && it != "00:00:00:00:00:00" }

        /** Reads "192.168.1.20", "gaming-pc.local" and "192.168.1.20:47989". Null for anything else. */
        internal fun address(typed: String): AddressTuple? {
            val text = typed.trim().substringAfter("://").trimEnd('/')
            val port = if (text.count { it == ':' } == 1) text.substringAfter(':').toIntOrNull()?.takeIf { it in 1..65535 } ?: return null else NvHTTP.DEFAULT_HTTP_PORT
            val host = if (text.count { it == ':' } == 1) text.substringBefore(':') else text
            return if (host.isEmpty() || host.any { it.isWhitespace() || it == '/' }) null else AddressTuple(host, port)
        }
    }
}
