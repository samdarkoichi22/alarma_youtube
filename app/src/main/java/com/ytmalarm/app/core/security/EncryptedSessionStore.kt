package com.ytmalarm.app.core.security

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.crypto.tink.Aead
import com.ytmalarm.app.service.di.IoDispatcher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.IOException
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Persiste la sesión de YouTube Music como un único blob cifrado con AES-256-GCM (Tink [Aead]
 * respaldado por una llave maestra en Android Keystore) dentro de un DataStore de preferencias.
 *
 * Reglas de seguridad:
 * - Ni el texto plano ni el cifrado se imprimen jamás en Logcat (esta clase no registra nada).
 * - Si el blob no se puede descifrar (llave invalidada, datos corruptos) se trata como "sin sesión".
 */
@Singleton
class EncryptedSessionStore @Inject constructor(
    @SessionDataStore private val dataStore: DataStore<Preferences>,
    private val aead: Aead,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : SessionStore {

    override fun observe(): Flow<YtmSession?> = dataStore.data
        .catch { error ->
            if (error is IOException) emit(emptyPreferences()) else throw error
        }
        .map { preferences -> preferences[SESSION_BLOB_KEY]?.let(::decodeOrNull) }
        .distinctUntilChanged()
        .flowOn(ioDispatcher)

    override suspend fun load(): YtmSession? = withContext(ioDispatcher) {
        val blob = dataStore.data
            .catch { error ->
                if (error is IOException) emit(emptyPreferences()) else throw error
            }
            .first()[SESSION_BLOB_KEY] ?: return@withContext null
        decodeOrNull(blob) ?: run {
            // Blob ilegible: descártalo para no reintentar indefinidamente.
            clear()
            null
        }
    }

    override suspend fun save(session: YtmSession) {
        require(session.cookie.isNotBlank()) { "Session cookie must not be blank" }
        val blob = try {
            withContext(ioDispatcher) { encode(session) }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            // Sin `cause`: los mensajes de excepciones criptográficas no deben filtrar datos.
            throw SessionStoreException("No se pudo cifrar la sesión de YouTube Music")
        }
        try {
            dataStore.edit { it[SESSION_BLOB_KEY] = blob }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            throw SessionStoreException("No se pudo guardar la sesión de YouTube Music")
        }
    }

    override suspend fun updateProfile(profile: AccountProfile?) {
        val current = load() ?: return
        if (current.profile == profile) return
        save(current.copy(profile = profile))
    }

    override suspend fun clear() {
        dataStore.edit { it.remove(SESSION_BLOB_KEY) }
    }

    private fun encode(session: YtmSession): String {
        val payload = PersistedSession(
            cookie = session.cookie,
            accountName = session.profile?.name,
            accountEmail = session.profile?.email,
            avatarUrl = session.profile?.avatarUrl,
            savedAtEpochMs = session.savedAtEpochMs,
        )
        val plaintext = json.encodeToString(PersistedSession.serializer(), payload).toByteArray(Charsets.UTF_8)
        val ciphertext = aead.encrypt(plaintext, ASSOCIATED_DATA)
        return Base64.getEncoder().encodeToString(ciphertext)
    }

    private fun decodeOrNull(blob: String): YtmSession? = try {
        val ciphertext = Base64.getDecoder().decode(blob)
        val plaintext = aead.decrypt(ciphertext, ASSOCIATED_DATA)
        val payload = json.decodeFromString(PersistedSession.serializer(), plaintext.toString(Charsets.UTF_8))
        YtmSession(
            cookie = payload.cookie,
            profile = payload.accountName?.let {
                AccountProfile(name = it, email = payload.accountEmail, avatarUrl = payload.avatarUrl)
            },
            savedAtEpochMs = payload.savedAtEpochMs,
        )
    } catch (_: Exception) {
        // Llave invalidada, blob corrupto o JSON inválido: se trata como "sin sesión".
        null
    }

    @Serializable
    private class PersistedSession(
        val cookie: String,
        val accountName: String? = null,
        val accountEmail: String? = null,
        val avatarUrl: String? = null,
        val savedAtEpochMs: Long = 0L,
    )

    private companion object {
        val SESSION_BLOB_KEY = stringPreferencesKey("ytm_session_blob_v1")
        val ASSOCIATED_DATA = "com.ytmalarm.app.ytm_session.v1".toByteArray(Charsets.UTF_8)
        val json = Json { ignoreUnknownKeys = true }
    }
}
