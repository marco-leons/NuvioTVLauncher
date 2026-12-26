package com.nuvio.tv.youtube.twitch

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** A channel that is live now. */
data class TwitchStream(
    /** The stream's own id: a channel gets a new one each time it goes live. */
    val id: String,
    val login: String,
    val displayName: String,
    val title: String,
    val category: String,
    val thumbnail: String,
    val viewers: Int,
    /** When it went live, as Twitch writes it (2026-12-25T20:00:00Z). */
    val startedAt: String
)

/** A game or topic streams are sorted under. */
data class TwitchCategory(val id: String, val name: String, val picture: String)

/** The code to type at [link] while a sign-in is waiting. */
data class TwitchCode(
    val deviceCode: String,
    val userCode: String,
    /** Opens Twitch's page with the code filled in. */
    val link: String,
    val intervalSeconds: Int,
    val expiresInSeconds: Int
)

/** Nobody is signed in to Twitch on this profile. */
class TwitchSignedOutException : Exception("Not signed in to Twitch")

/** One profile's sign-in, as it is saved. */
@Serializable
internal data class TwitchAccount(
    val accessToken: String,
    val refreshToken: String,
    val userId: String,
    val login: String,
    val expiresAtMs: Long,
    val checkedAtMs: Long
)

@Serializable
internal data class DeviceCodeReply(
    @SerialName("device_code") val deviceCode: String,
    @SerialName("user_code") val userCode: String,
    @SerialName("verification_uri") val verificationUri: String,
    @SerialName("expires_in") val expiresIn: Int = 1800,
    val interval: Int = 5
)

@Serializable
internal data class TokenReply(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String,
    @SerialName("expires_in") val expiresIn: Long = 0
)

@Serializable
internal data class ValidateReply(
    val login: String,
    @SerialName("user_id") val userId: String,
    @SerialName("expires_in") val expiresIn: Long = 0
)

@Serializable
internal data class ErrorReply(val message: String = "")

@Serializable
internal data class PageReply<T>(val data: List<T> = emptyList(), val pagination: Cursor = Cursor()) {
    @Serializable
    data class Cursor(val cursor: String? = null)
}

@Serializable
internal data class StreamReply(
    val id: String,
    @SerialName("user_id") val userId: String = "",
    @SerialName("user_login") val login: String,
    @SerialName("user_name") val name: String = "",
    val title: String = "",
    @SerialName("game_name") val category: String = "",
    @SerialName("thumbnail_url") val thumbnail: String = "",
    @SerialName("viewer_count") val viewers: Int = 0,
    @SerialName("started_at") val startedAt: String = ""
)

@Serializable
internal data class FoundChannelReply(val id: String)

@Serializable
internal data class CategoryReply(
    val id: String,
    val name: String,
    @SerialName("box_art_url") val picture: String = ""
)
