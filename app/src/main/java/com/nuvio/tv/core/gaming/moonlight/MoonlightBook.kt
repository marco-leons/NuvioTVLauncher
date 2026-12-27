package com.nuvio.tv.core.gaming.moonlight

import android.content.Context
import android.util.Base64
import com.limelight.nvstream.http.ComputerDetails.AddressTuple
import com.limelight.nvstream.http.LimelightCryptoProvider
import com.nuvio.tv.core.phonelink.PhoneLinkIdentity
import java.io.ByteArrayInputStream
import java.io.File
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** A PC that runs Sunshine (or an old GeForce Experience). [certificate] is the one it showed when it was paired: nothing else is trusted as that PC afterwards. */
@Serializable
data class GamingPc(
    val id: String,
    val name: String,
    val host: String,
    val port: Int,
    val securePort: Int = 0,
    val mac: String? = null,
    val certificate: String? = null
) {
    val paired: Boolean get() = certificate != null
    internal val address get() = AddressTuple(host, port)
    internal fun trusted(): X509Certificate? = certificate?.let {
        runCatching { CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(Base64.decode(it, Base64.NO_WRAP))) as X509Certificate }.getOrNull()
    }
}

/** The PCs added on this TV. They stay on it: another TV has to be paired itself. */
object MoonlightBook {
    private const val PREFS = "gaming_moonlight"
    private const val PCS = "pcs"
    private val json = Json { ignoreUnknownKeys = true }
    private val list = ListSerializer(GamingPc.serializer())
    @Volatile private var flow: MutableStateFlow<List<GamingPc>>? = null

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Synchronized
    private fun state(context: Context): MutableStateFlow<List<GamingPc>> = flow ?: MutableStateFlow(
        prefs(context).getString(PCS, null)?.let { runCatching { json.decodeFromString(list, it) }.getOrNull() }.orEmpty()
    ).also { flow = it }

    fun pcs(context: Context): StateFlow<List<GamingPc>> = state(context)

    /** Adds [pc], or puts it in the place of the one it was. */
    @Synchronized
    fun save(context: Context, pc: GamingPc) = write(context) { all -> if (all.any { it.id == pc.id }) all.map { if (it.id == pc.id) pc else it } else all + pc }

    @Synchronized
    fun remove(context: Context, pc: GamingPc) = write(context) { all -> all.filter { it.id != pc.id } }

    private fun write(context: Context, change: (List<GamingPc>) -> List<GamingPc>) {
        val state = state(context)
        state.value = change(state.value)
        prefs(context).edit().putString(PCS, json.encodeToString(list, state.value)).apply()
    }
}

/** This TV's own key and certificate, which a PC remembers when it is paired. */
internal class MoonlightIdentity(folder: File) : LimelightCryptoProvider {
    private val identity by lazy { folder.mkdirs(); PhoneLinkIdentity.load(folder) }

    override fun getClientCertificate(): X509Certificate = identity.certificate
    override fun getClientPrivateKey() = identity.key
    override fun getPemEncodedClientCertificate(): ByteArray = pem(identity.certificate)
    override fun encodeBase64String(data: ByteArray): String = Base64.encodeToString(data, Base64.NO_WRAP)

    companion object {
        fun of(context: Context) = MoonlightIdentity(File(context.filesDir, "gaming/moonlight"))

        /** The PC compares this text, so its lines must be 64 long and end the way OpenSSL ends them. */
        internal fun pem(certificate: X509Certificate): ByteArray =
            (listOf("-----BEGIN CERTIFICATE-----") + Base64.encodeToString(certificate.encoded, Base64.NO_WRAP).chunked(64) + "-----END CERTIFICATE-----")
                .joinToString("") { it + "\n" }.toByteArray(Charsets.US_ASCII)
    }
}
