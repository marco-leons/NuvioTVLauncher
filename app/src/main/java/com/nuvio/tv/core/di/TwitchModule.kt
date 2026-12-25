package com.nuvio.tv.core.di

import android.content.Context
import com.nuvio.tv.core.profile.ProfileScopedCredentialStore
import com.nuvio.tv.core.profile.ProtectedProfilePreferences
import com.nuvio.tv.youtube.twitch.OkHttpTwitchHttp
import com.nuvio.tv.youtube.twitch.TwitchAccountStorage
import com.nuvio.tv.youtube.twitch.TwitchAuth
import com.nuvio.tv.youtube.twitch.TwitchRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Singleton
import okhttp3.OkHttpClient

/** nuTube's Twitch tab: the sign-in and the lists. */
@Module
@InstallIn(SingletonComponent::class)
object TwitchModule {
    @Provides
    @Singleton
    fun auth(@ApplicationContext context: Context, client: OkHttpClient): TwitchAuth {
        val preferences = ProtectedProfilePreferences(context, "twitch_accounts", "nuvio.twitch.accounts")
        return TwitchAuth(OkHttpTwitchHttp(client), object : TwitchAccountStorage {
            override fun read(profileId: Int) = preferences.read(profileId)
            override fun write(profileId: Int, value: String?) = preferences.write(profileId, value)
            override fun clear() = preferences.clear()
        })
    }

    @Provides
    @Singleton
    fun repository(client: OkHttpClient, auth: TwitchAuth) = TwitchRepository(OkHttpTwitchHttp(client), auth)

    @Provides
    @IntoSet
    fun credentialStore(auth: TwitchAuth): ProfileScopedCredentialStore = auth
}
