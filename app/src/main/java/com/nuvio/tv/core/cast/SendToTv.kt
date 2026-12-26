package com.nuvio.tv.core.cast

import com.nuvio.tv.core.phonelink.PhoneLinkException
import com.nuvio.tv.core.phonelink.TvLink
import javax.inject.Inject
import javax.inject.Singleton

/** What came of [SendToTv.open]. */
sealed interface SendResult {
    /** The TV has opened its page; the picture may still be on its way. */
    data object Opened : SendResult
    /** No TV is paired, or it doesn't answer. */
    data object Unreachable : SendResult
    /** The TV answered but can't open it; [messageRes] says why, for the viewer. */
    data class Refused(@androidx.annotation.StringRes val messageRes: Int) : SendResult
}

/** Opens something on the TV used last, from anywhere on the phone: no page or Cast button is needed (a notification). */
@Singleton
class SendToTv @Inject constructor(private val link: TvLink) {
    suspend fun open(target: PlayTarget): SendResult = try {
        link.request("play.start", PlayMessages.start(target))
        SendResult.Opened
    } catch (e: PhoneLinkException) {
        when (e.code) {
            PhoneLinkException.UNREACHABLE, PhoneLinkException.TIMEOUT, PhoneLinkException.NOT_PAIRED -> SendResult.Unreachable
            else -> SendResult.Refused(NuvioTvRoute.messageFor(e.code))
        }
    }
}
