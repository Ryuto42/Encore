package com.ryuto.encore.data.spotify

import kotlinx.coroutines.Dispatchers
import com.ryuto.encore.i18n.tr
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import com.ryuto.encore.data.network.stringWithLimit
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.Credentials
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

object SpotifyConfig {
    const val TOKEN_URL = "https://accounts.spotify.com/api/token"
    const val API_BASE = "https://api.spotify.com/v1"
    const val DASHBOARD_URL = "https://developer.spotify.com/dashboard"
}

class SpotifyAuth(
    private val store: SpotifyStore,
    private val http: OkHttpClient,
    private val json: Json,
) {
    private val mutex = Mutex()

    suspend fun accessToken(): String? = appAccessToken(force = false)

    suspend fun refreshNow(): String? = appAccessToken(force = true)

    suspend fun verifyClientCredentials() {
        store.clearAppToken()
        appAccessToken(force = true, throwOnError = true)
    }

    private suspend fun appAccessToken(force: Boolean, throwOnError: Boolean = false): String? = mutex.withLock {
        if (!force) {
            store.appToken()?.let { (token, expiresAt) ->
                if (expiresAt - EXPIRY_MARGIN_MS > System.currentTimeMillis()) return token
            }
        }
        val clientId = store.clientId()?.takeIf { it.isNotBlank() } ?: return null
        val secret = store.clientSecret()?.takeIf { it.isNotBlank() } ?: return null
        val request = Request.Builder()
            .url(SpotifyConfig.TOKEN_URL)
            .header("Authorization", Credentials.basic(clientId, secret))
            .post(FormBody.Builder().add("grant_type", "client_credentials").build())
            .build()
        val token = withContext(Dispatchers.IO) {
            http.newCall(request).execute().use { response ->
                when {
                    response.isSuccessful -> try {
                        json.decodeFromString(TokenResponse.serializer(), response.body.stringWithLimit())
                    } catch (_: SerializationException) {
                        throw IOException(tr("Spotify の応答を読み取れませんでした", "Couldn't read Spotify's response"))
                    }
                    response.code in 400..401 -> {
                        if (throwOnError) throw IOException(tr("Client ID または Client Secret が正しくありません", "Client ID or Client Secret is incorrect"))
                        null
                    }
                    else -> throw IOException(tr("Spotify のサーバーエラー (${response.code})", "Spotify server error (${response.code})"))
                }
            }
        } ?: return null
        val lifetimeMs = token.expiresIn.coerceIn(0L, MAX_LIFETIME_SEC) * 1000
        store.saveAppToken(token.accessToken, System.currentTimeMillis() + lifetimeMs)
        token.accessToken
    }

    private companion object {
        const val EXPIRY_MARGIN_MS = 60_000L
        const val MAX_LIFETIME_SEC = 24 * 60 * 60L
    }
}
