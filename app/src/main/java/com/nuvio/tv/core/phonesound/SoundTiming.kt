package com.nuvio.tv.core.phonesound

import kotlin.math.abs
import kotlin.math.roundToInt

/** How far the TV's clock is ahead of this phone's, from the question that came back fastest: the least of it was waiting. */
internal class TvClock {
    private class Answer(val aheadUs: Long, val tripUs: Long)
    private val answers = ArrayDeque<Answer>()

    /** Null until the TV answered. */
    @Volatile var aheadUs: Long? = null
        private set

    fun take(askedUs: Long, answeredUs: Long, tvUs: Long) {
        answers.addLast(Answer(tvUs - (askedUs + answeredUs) / 2, answeredUs - askedUs))
        if (answers.size > KEPT) answers.removeFirst()
        aheadUs = answers.minBy { it.tripUs }.aheadUs
    }

    private companion object {
        const val KEPT = 12
    }
}

/**
 * Keeps the sound with the picture. Before each piece of sound it says what to do for that: small errors are left for a
 * few pieces, because what the phone says about its own sound jumps about, and a correction can be heard.
 */
internal class SoundAligner {
    private var settled = false
    private var sum = 0L
    private var count = 0

    fun restart() {
        settled = false
        forget()
    }

    private fun forget() {
        sum = 0
        count = 0
    }

    /**
     * [earlyUs]: how much too early the next piece would be heard, less than zero when it is late. The answer is how many
     * frames of silence to put before it, less than zero for how many of its frames to leave out.
     */
    fun correction(earlyUs: Long, rate: Int): Int {
        if (settled && abs(earlyUs) < LOST_US) {
            sum += earlyUs
            if (++count < LOOK_AT) return 0
            val average = sum / count
            forget()
            return if (abs(average) < ALLOWED_US) 0 else frames(average, rate)
        }
        settled = abs(earlyUs) < LOST_US
        forget()
        return frames(earlyUs, rate)
    }

    private fun frames(us: Long, rate: Int): Int = (us * rate / 1_000_000.0).roundToInt()

    companion object {
        /** Further off than this isn't a wobble. */
        const val LOST_US = 120_000L
        const val ALLOWED_US = 20_000L
        const val LOOK_AT = 12
    }
}
