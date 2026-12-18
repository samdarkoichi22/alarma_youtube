package com.ytmalarm.app.core.security

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.crypto.tink.Aead
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.GeneralSecurityException

@OptIn(ExperimentalCoroutinesApi::class)
class EncryptedSessionStoreTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val cookie = "SID=abc; SAPISID=super-secret-sapisid; __Secure-3PAPISID=super-secret-3p"

    private fun TestScope.createStore(
        aead: Aead = ReversibleFakeAead(),
        file: File = File(temporaryFolder.root, "session.preferences_pb"),
    ): Pair<EncryptedSessionStore, DataStore<Preferences>> {
        val dataStore = PreferenceDataStoreFactory.create(
            scope = backgroundScope,
            produceFile = { file },
        )
        return EncryptedSessionStore(dataStore, aead, UnconfinedTestDispatcher(testScheduler)) to dataStore
    }

    @Test
    fun saveThenLoad_roundTripsCookieAndProfile() = runTest {
        val (store, _) = createStore()
        val session = YtmSession(
            cookie = cookie,
            profile = AccountProfile("Samuel", "samuel@example.com", "https://example.com/a.jpg"),
            savedAtEpochMs = 1234L,
        )

        store.save(session)

        assertEquals(session, store.load())
        assertEquals(session, store.observe().first())
    }

    @Test
    fun storedBlob_neverContainsPlaintextSecrets() = runTest {
        val (store, dataStore) = createStore()

        store.save(YtmSession(cookie = cookie, profile = AccountProfile("Samuel", "samuel@example.com")))

        val raw = dataStore.data.first().asMap().values.joinToString { it.toString() }
        assertFalse(raw.contains("super-secret-sapisid"))
        assertFalse(raw.contains("samuel@example.com"))
    }

    @Test
    fun sessionToString_isRedacted() {
        val session = YtmSession(cookie = cookie, profile = AccountProfile("Samuel", "samuel@example.com"))

        assertFalse(session.toString().contains("super-secret-sapisid"))
        assertFalse(session.profile.toString().contains("Samuel"))
    }

    @Test
    fun load_withoutSession_returnsNull() = runTest {
        val (store, _) = createStore()

        assertNull(store.load())
    }

    @Test
    fun load_withCorruptedBlob_returnsNullAndClearsIt() = runTest {
        val (store, dataStore) = createStore()
        dataStore.edit { it[stringPreferencesKey("ytm_session_blob_v1")] = "not-a-valid-blob" }

        assertNull(store.load())
        assertNull(dataStore.data.first()[stringPreferencesKey("ytm_session_blob_v1")])
    }

    @Test
    fun load_whenKeyCannotDecrypt_returnsNull() = runTest {
        val (writer, dataStore) = createStore()
        writer.save(YtmSession(cookie = cookie))
        val reader = EncryptedSessionStore(dataStore, RejectingAead, UnconfinedTestDispatcher(testScheduler))

        assertNull(reader.observe().first())
    }

    @Test
    fun updateProfile_keepsCookieAndReplacesProfile() = runTest {
        val (store, _) = createStore()
        store.save(YtmSession(cookie = cookie, savedAtEpochMs = 7L))

        store.updateProfile(AccountProfile("Ana", null, null))

        val loaded = store.load()!!
        assertEquals(cookie, loaded.cookie)
        assertEquals("Ana", loaded.profile?.name)
        assertEquals(7L, loaded.savedAtEpochMs)
    }

    @Test
    fun updateProfile_withoutSession_doesNothing() = runTest {
        val (store, _) = createStore()

        store.updateProfile(AccountProfile("Ana"))

        assertNull(store.load())
    }

    @Test
    fun clear_removesSession() = runTest {
        val (store, _) = createStore()
        store.save(YtmSession(cookie = cookie))

        store.clear()

        assertNull(store.load())
    }

    @Test
    fun save_withBlankCookie_isRejected() = runTest {
        val (store, _) = createStore()

        val error = runCatching { store.save(YtmSession(cookie = "  ")) }.exceptionOrNull()

        assertTrue(error is IllegalArgumentException)
    }

    @Test
    fun save_whenEncryptionFails_throwsSanitizedException() = runTest {
        val (store, _) = createStore(aead = RejectingAead)

        val error = runCatching { store.save(YtmSession(cookie = cookie)) }.exceptionOrNull()

        assertNotNull(error as? SessionStoreException)
        assertNull(error?.cause)
        assertFalse(error?.message.orEmpty().contains("super-secret"))
    }

    /** XOR reversible con verificación de `associatedData`: suficiente para probar el flujo sin Keystore. */
    private class ReversibleFakeAead : Aead {
        override fun encrypt(plaintext: ByteArray, associatedData: ByteArray): ByteArray =
            ByteArray(plaintext.size) { (plaintext[it].toInt() xor MASK).toByte() } +
                associatedData.size.toByte()

        override fun decrypt(ciphertext: ByteArray, associatedData: ByteArray): ByteArray {
            if (ciphertext.isEmpty() || ciphertext.last().toInt() != associatedData.size) {
                throw GeneralSecurityException("decryption failed")
            }
            return ByteArray(ciphertext.size - 1) { (ciphertext[it].toInt() xor MASK).toByte() }
        }

        private companion object {
            const val MASK = 0x5A
        }
    }

    private object RejectingAead : Aead {
        override fun encrypt(plaintext: ByteArray, associatedData: ByteArray): ByteArray =
            throw GeneralSecurityException("keystore unavailable")

        override fun decrypt(ciphertext: ByteArray, associatedData: ByteArray): ByteArray =
            throw GeneralSecurityException("keystore unavailable")
    }
}
