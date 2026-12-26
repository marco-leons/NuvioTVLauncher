package com.nuvio.tv.core.phonelink

import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.Multibinds
import kotlinx.serialization.json.JsonObject

/**
 * Something that talks over the connection between the phone app and the TV (see README.md). It owns every message
 * whose type starts with [prefix] and a dot: "remote" gets "remote.key". Added with Hilt's `@Binds @IntoSet`.
 */
interface PhoneLinkFeature {
    val prefix: String

    /**
     * A message from [from], on a background thread and whether or not a page is open. The result is the answer, null
     * for an empty one; a [PhoneLinkException] answers with its code. One feature's messages come one at a time, in
     * order: start long work somewhere else and answer at once.
     */
    suspend fun onMessage(type: String, body: JsonObject, from: PhoneLinkPeer): JsonObject?
}

/** The paired device at the other end. */
data class PhoneLinkPeer(val id: String, val name: String)

/** Why a message got no answer: one of the codes below, or a feature's own. */
class PhoneLinkException(val code: String, message: String = code) : Exception(message) {
    companion object {
        /** The TV can't be reached. */
        const val UNREACHABLE = "unreachable"
        const val TIMEOUT = "timeout"
        /** The TV's version of the app doesn't know this message. */
        const val UNKNOWN_TYPE = "unknown_type"
        const val FAILED = "failed"
        const val NOT_PAIRED = "not_paired"
        const val WRONG_CODE = "wrong_code"
        /** Nuvio isn't on the TV's screen, so it can't show a code. */
        const val NOT_ON_SCREEN = "not_on_screen"
        /** Too many tries at pairing; it opens again by itself. */
        const val TOO_MANY_TRIES = "too_many_tries"
    }
}

@Module
@InstallIn(SingletonComponent::class)
interface PhoneLinkModule {
    @Multibinds
    fun features(): Set<PhoneLinkFeature>
}
