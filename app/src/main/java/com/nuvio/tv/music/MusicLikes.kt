package com.nuvio.tv.music

import com.music.bitchord.data.model.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

object MusicLikes {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Adds [song] to Liked Songs or takes it out, in the library and on the account or server it comes from. */
    fun toggle(song: Song) {
        val likedNow = MusicLibrary.toggleLike(song)
        when {
            song.videoId.startsWith("navidrome:") -> scope.launch { MusicNavidrome.setStarred(song, likedNow) }
            song.localUri.isNullOrBlank() -> MusicAccountRepository.syncLike(song, likedNow)
        }
    }
}
