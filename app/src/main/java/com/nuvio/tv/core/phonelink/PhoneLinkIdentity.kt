package com.nuvio.tv.core.phonelink

import java.io.ByteArrayInputStream
import java.io.File
import java.math.BigInteger
import java.net.InetSocketAddress
import java.net.Socket
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Principal
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.CertificateException
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Date
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509ExtendedKeyManager
import javax.net.ssl.X509TrustManager
import org.bouncycastle.asn1.ASN1EncodableVector
import org.bouncycastle.asn1.ASN1Integer
import org.bouncycastle.asn1.DERBitString
import org.bouncycastle.asn1.DERNull
import org.bouncycastle.asn1.DERSequence
import org.bouncycastle.asn1.pkcs.PKCSObjectIdentifiers
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.asn1.x509.AlgorithmIdentifier
import org.bouncycastle.asn1.x509.SubjectPublicKeyInfo
import org.bouncycastle.asn1.x509.Time
import org.bouncycastle.asn1.x509.V3TBSCertificateGenerator

/**
 * This device's own key and certificate, made once. Nobody signs it: the other device remembers its [id] when the two
 * are paired and accepts nothing else after that.
 */
class PhoneLinkIdentity(val key: PrivateKey, val certificate: X509Certificate) {

    val id: String = fingerprint(certificate)

    /** Encrypted sockets that show this device's certificate, and ask [accepts] about the other one's. */
    fun sockets(accepts: (X509Certificate) -> Boolean): SSLContext = SSLContext.getInstance("TLS").apply {
        init(arrayOf(OwnKey(key, certificate)), arrayOf(PairedOnly(accepts)), SecureRandom())
    }

    companion object {
        /** The one kept in [folder], made the first time. Slow then (a new key): call it on a background thread. */
        fun load(folder: File): PhoneLinkIdentity = synchronized(this) {
            val keyFile = File(folder, "phone_link.key")
            val certificateFile = File(folder, "phone_link.crt")
            runCatching {
                PhoneLinkIdentity(
                    KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(keyFile.readBytes())),
                    parse(certificateFile.readBytes())
                )
            }.getOrElse {
                create().also {
                    keyFile.writeBytes(it.key.encoded)
                    certificateFile.writeBytes(it.certificate.encoded)
                }
            }
        }

        internal fun create(): PhoneLinkIdentity {
            // RSA, because Google's TV remote works its pairing code out from an RSA key (core/tvremote).
            val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
            val name = X500Name("CN=Nuvio Launcher")
            val algorithm = AlgorithmIdentifier(PKCSObjectIdentifiers.sha256WithRSAEncryption, DERNull.INSTANCE)
            val now = System.currentTimeMillis()
            val content = V3TBSCertificateGenerator().apply {
                setSerialNumber(ASN1Integer(BigInteger(64, SecureRandom()).add(BigInteger.ONE)))
                setIssuer(name)
                setSubject(name)
                // From well before today: a TV's clock can be far behind when it has just started.
                setStartDate(Time(Date(now - 3650 * DAY_MS)))
                setEndDate(Time(Date(now + 10950 * DAY_MS)))
                setSignature(algorithm)
                setSubjectPublicKeyInfo(SubjectPublicKeyInfo.getInstance(pair.public.encoded))
            }.generateTBSCertificate()
            val signature = Signature.getInstance("SHA256withRSA").run {
                initSign(pair.private)
                update(content.encoded)
                sign()
            }
            val signed = DERSequence(ASN1EncodableVector().apply {
                add(content)
                add(algorithm)
                add(DERBitString(signature))
            })
            return PhoneLinkIdentity(pair.private, parse(signed.encoded))
        }

        fun fingerprint(certificate: X509Certificate): String =
            MessageDigest.getInstance("SHA-256").digest(certificate.encoded).toHex()

        private fun parse(bytes: ByteArray) =
            CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(bytes)) as X509Certificate

        private const val DAY_MS = 24 * 60 * 60 * 1000L
    }
}

/** Opens an encrypted connection to [host]; blocking. */
internal fun SSLContext.open(host: String, port: Int, timeoutMs: Int): SSLSocket {
    val plain = Socket()
    try {
        plain.connect(InetSocketAddress(host, port), timeoutMs)
        plain.soTimeout = timeoutMs
        return (socketFactory.createSocket(plain, host, port, true) as SSLSocket).also { it.startHandshake() }
    } catch (e: Exception) {
        runCatching { plain.close() }
        throw e
    }
}

/** The certificate the other end showed. */
internal fun SSLSocket.peerCertificate(): X509Certificate = session.peerCertificates.first() as X509Certificate

internal fun ByteArray.toHex(): String = joinToString("") { "%02x".format(java.util.Locale.ROOT, it) }

/** Always answers with the one certificate, whatever names the other end says it knows. */
private class OwnKey(private val key: PrivateKey, private val certificate: X509Certificate) : X509ExtendedKeyManager() {
    override fun getClientAliases(keyType: String?, issuers: Array<out Principal>?) = arrayOf(ALIAS)
    override fun getServerAliases(keyType: String?, issuers: Array<out Principal>?) = arrayOf(ALIAS)
    override fun chooseClientAlias(keyTypes: Array<out String>?, issuers: Array<out Principal>?, socket: Socket?): String? =
        ALIAS.takeIf { keyTypes == null || keyTypes.any(::isRsa) }
    override fun chooseServerAlias(keyType: String?, issuers: Array<out Principal>?, socket: Socket?): String? =
        ALIAS.takeIf { keyType == null || isRsa(keyType) }
    override fun chooseEngineClientAlias(keyTypes: Array<out String>?, issuers: Array<out Principal>?, engine: SSLEngine?) = chooseClientAlias(keyTypes, issuers, null)
    override fun chooseEngineServerAlias(keyType: String?, issuers: Array<out Principal>?, engine: SSLEngine?) = chooseServerAlias(keyType, issuers, null)
    override fun getCertificateChain(alias: String?) = arrayOf(certificate)
    override fun getPrivateKey(alias: String?) = key

    private fun isRsa(type: String) = type.startsWith("RSA") || type.endsWith("RSA")

    private companion object { const val ALIAS = "nuvio" }
}

/** No certificate authority is involved: a certificate counts when it is the one remembered from pairing. */
private class PairedOnly(private val accepts: (X509Certificate) -> Boolean) : X509TrustManager {
    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = check(chain)
    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = check(chain)
    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()

    private fun check(chain: Array<out X509Certificate>?) {
        val certificate = chain?.firstOrNull() ?: throw CertificateException("No certificate")
        if (!accepts(certificate)) throw CertificateException("Not a paired device")
    }
}
