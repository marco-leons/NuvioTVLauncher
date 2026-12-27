package com.nuvio.tv.core.server.computer

import java.security.MessageDigest
import java.security.SecureRandom
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Lets in only who typed the code on the TV. After [TRIES] wrong ones the TV shows another code, and after [CODES]
 * codes nobody new gets in until the pop-up is opened again: trying them all doesn't work.
 */
internal class ComputerLock {
    private val random = SecureRandom()
    private val shown = MutableStateFlow<String?>(newCode())
    private val keys = HashSet<String>()
    private val mutableEntered = MutableStateFlow(false)
    private var wrong = 0

    /** Six digits, for on the TV; null after too many wrong ones. */
    val code: StateFlow<String?> = shown.asStateFlow()
    /** Someone typed the code. */
    val entered: StateFlow<Boolean> = mutableEntered.asStateFlow()

    /** The key a browser gets for the right [typed] code, or null. */
    @Synchronized
    fun enter(typed: String): String? {
        val right = shown.value ?: return null
        if (MessageDigest.isEqual(typed.filterNot(Char::isWhitespace).toByteArray(), right.toByteArray())) {
            mutableEntered.value = true
            return ByteArray(24).also(random::nextBytes).joinToString("") { "%02x".format(it) }.also(keys::add)
        }
        wrong++
        if (wrong % TRIES == 0) shown.value = if (wrong < TRIES * CODES) newCode() else null
        return null
    }

    @Synchronized
    fun lets(key: String?): Boolean = key != null && key in keys

    // Digits a keyboard can type, whatever the TV's language.
    private fun newCode() = "%06d".format(java.util.Locale.ROOT, random.nextInt(1_000_000))

    companion object {
        const val TRIES = 5
        const val CODES = 5
    }
}
