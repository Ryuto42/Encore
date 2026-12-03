package com.ryuto.encore.data.spotify

import android.content.Context
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

private val Context.spotifyDataStore by preferencesDataStore(
    name = "spotify",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

/** Client ID は平文、Client Secret とアクセストークンは [SecretCipher] で暗号化して保存する。 */
class SpotifyStore(context: Context) {
    private val dataStore = context.applicationContext.spotifyDataStore

    private object Keys {
        val clientId = stringPreferencesKey("client_id")
        val clientSecret = stringPreferencesKey("client_secret")
        val appAccessToken = stringPreferencesKey("app_access_token")
        val appExpiresAt = longPreferencesKey("app_expires_at")
        val apiBlockedUntil = longPreferencesKey("api_blocked_until")

        val legacy = listOf(
            "access_token", "refresh_token", "expires_at", "display_name",
            "pkce_verifier", "pkce_state", "recent_cursor", "recent_synced_at",
        )
    }

    val clientId: Flow<String?> = dataStore.data.map { it[Keys.clientId] }

    val hasClientSecret: Flow<Boolean> = dataStore.data.map { !it[Keys.clientSecret].isNullOrBlank() }

    val catalogReady: Flow<Boolean> = dataStore.data.map { it.hasCredentials() }

    val apiBlockedUntil: Flow<Long?> = dataStore.data.map { it[Keys.apiBlockedUntil] }

    suspend fun apiBlockedUntil(): Long = dataStore.data.first()[Keys.apiBlockedUntil] ?: 0L

    suspend fun setApiBlockedUntil(epochMs: Long) = dataStore.edit { it[Keys.apiBlockedUntil] = epochMs }

    suspend fun clientId(): String? = dataStore.data.first()[Keys.clientId]

    suspend fun clientSecret(): String? = readSecret(Keys.clientSecret)

    suspend fun catalogReady(): Boolean = dataStore.data.first().hasCredentials()

    private fun Preferences.hasCredentials(): Boolean =
        !this[Keys.clientId].isNullOrBlank() && !this[Keys.clientSecret].isNullOrBlank()

    suspend fun setClientId(value: String) = dataStore.edit {
        it[Keys.clientId] = value
        it.clearAppToken()
    }

    suspend fun setClientSecret(value: String) {
        val sealed = if (value.isBlank()) null else seal(value)
        dataStore.edit {
            if (sealed == null) it.remove(Keys.clientSecret) else it[Keys.clientSecret] = sealed
            it.clearAppToken()
        }
    }

    suspend fun appToken(): Pair<String, Long>? {
        val token = readSecret(Keys.appAccessToken) ?: return null
        return token to (dataStore.data.first()[Keys.appExpiresAt] ?: 0L)
    }

    suspend fun saveAppToken(token: String, expiresAt: Long) {
        val sealed = seal(token)
        dataStore.edit {
            it[Keys.appAccessToken] = sealed
            it[Keys.appExpiresAt] = expiresAt
        }
    }

    suspend fun clearAppToken() = dataStore.edit { it.clearAppToken() }

    suspend fun cleanUp() {
        dataStore.edit { prefs ->
            Keys.legacy.forEach { name ->
                prefs.remove(stringPreferencesKey(name))
                prefs.remove(longPreferencesKey(name))
            }
        }
        readSecret(Keys.clientSecret)
        readSecret(Keys.appAccessToken)
    }

    private suspend fun readSecret(key: Preferences.Key<String>): String? {
        val stored = dataStore.data.first()[key] ?: return null
        if (!SecretCipher.isEncrypted(stored)) {
            val sealed = seal(stored)
            dataStore.edit { if (it[key] == stored) it[key] = sealed }
            return stored
        }
        val plain = withContext(Dispatchers.IO) { SecretCipher.decrypt(stored) }
        if (plain == null) {
            dataStore.edit {
                if (it[key] == stored) it.remove(key)
                it.clearAppToken()
            }
        }
        return plain
    }

    private suspend fun seal(value: String): String = withContext(Dispatchers.IO) { SecretCipher.encrypt(value) }

    private fun MutablePreferences.clearAppToken() {
        remove(Keys.appAccessToken)
        remove(Keys.appExpiresAt)
    }
}
