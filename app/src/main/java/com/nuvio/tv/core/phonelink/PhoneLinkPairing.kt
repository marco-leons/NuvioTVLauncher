package com.nuvio.tv.core.phonelink

import java.math.BigInteger
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.bouncycastle.crypto.CryptoException
import org.bouncycastle.crypto.agreement.jpake.JPAKEParticipant
import org.bouncycastle.crypto.agreement.jpake.JPAKEPrimeOrderGroups
import org.bouncycastle.crypto.agreement.jpake.JPAKERound1Payload
import org.bouncycastle.crypto.agreement.jpake.JPAKERound2Payload
import org.bouncycastle.crypto.digests.SHA256Digest

/**
 * One try at pairing, at one end. Both ends know the six digits on the TV and prove it to each other with J-PAKE,
 * without sending them: a device in between learns nothing it could try the other codes on. The [proof] also covers
 * both certificates, so that device can't pass its own off as the TV's or the phone's.
 */
internal class PhoneLinkPairing(private val isTv: Boolean, code: String, private val tvId: String, private val phoneId: String) {
    private val participant = JPAKEParticipant(
        if (isTv) TV else PHONE, code.toCharArray(), JPAKEPrimeOrderGroups.NIST_3072, SHA256Digest(), SecureRandom()
    )
    private var key: ByteArray? = null

    fun round1(): JsonObject = participant.createRound1PayloadToSend().let {
        buildJsonObject {
            put("gx1", it.gx1.hex())
            put("gx2", it.gx2.hex())
            put("proof1", it.knowledgeProofForX1.hex())
            put("proof2", it.knowledgeProofForX2.hex())
        }
    }

    fun takeRound1(body: JsonObject) = checking {
        participant.validateRound1PayloadReceived(
            JPAKERound1Payload(other(), body.number("gx1"), body.number("gx2"), body.numbers("proof1"), body.numbers("proof2"))
        )
    }

    fun round2(): JsonObject = participant.createRound2PayloadToSend().let {
        buildJsonObject {
            put("a", it.a.hex())
            put("proof", it.knowledgeProofForX2s.hex())
        }
    }

    fun takeRound2(body: JsonObject) = checking {
        participant.validateRound2PayloadReceived(JPAKERound2Payload(other(), body.number("a"), body.numbers("proof")))
        key = MessageDigest.getInstance("SHA-256").digest(participant.calculateKeyingMaterial().toByteArray())
    }

    /** What this end shows to prove it had the same code and sees the same two certificates. */
    fun proof(): String = proofOf(isTv)

    /** Throws [PhoneLinkException.WRONG_CODE] unless [proof] is what the other end should have. */
    fun takeProof(proof: String?) {
        val right = proofOf(!isTv).encodeToByteArray()
        if (!MessageDigest.isEqual(right, proof.orEmpty().encodeToByteArray())) throw PhoneLinkException(PhoneLinkException.WRONG_CODE)
    }

    private fun proofOf(tv: Boolean): String = Mac.getInstance("HmacSHA256").run {
        init(SecretKeySpec(checkNotNull(key), "HmacSHA256"))
        doFinal("nuvio phone link|${if (tv) TV else PHONE}|$tvId|$phoneId".encodeToByteArray()).toHex()
    }

    private fun other() = if (isTv) PHONE else TV

    private inline fun checking(work: () -> Unit) = try {
        work()
    } catch (e: CryptoException) {
        throw PhoneLinkException(PhoneLinkException.WRONG_CODE)
    } catch (e: IllegalArgumentException) {
        throw PhoneLinkException(PhoneLinkException.FAILED)
    } catch (e: NullPointerException) {
        throw PhoneLinkException(PhoneLinkException.FAILED)
    } catch (e: IllegalStateException) {
        throw PhoneLinkException(PhoneLinkException.FAILED)
    }

    companion object {
        const val CODE_LENGTH = 6
        private const val TV = "tv"
        private const val PHONE = "phone"

        fun newCode(): String = SecureRandom().let { random -> (1..CODE_LENGTH).joinToString("") { random.nextInt(10).toString() } }
    }
}

private fun BigInteger.hex() = JsonPrimitive(toString(16))
private fun Array<BigInteger>.hex() = JsonArray(map { it.hex() })

/** Far more digits than the group has are refused before any sum is made with them. */
private fun String.number(): BigInteger = require(length in 1..MOST_DIGITS).let { BigInteger(this, 16) }
private fun JsonObject.number(key: String): BigInteger = requireNotNull(text(key)).number()
private fun JsonObject.numbers(key: String): Array<BigInteger> =
    requireNotNull(this[key] as? JsonArray).map { requireNotNull(it.jsonPrimitive.contentOrNull).number() }.toTypedArray().also { require(it.size == 2) }
private const val MOST_DIGITS = 800
