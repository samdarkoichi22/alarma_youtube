package com.ytmalarm.app.core.security

import android.content.Context
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.integration.android.AndroidKeysetManager

/**
 * Crea un [Aead] AES-256-GCM cuyo keyset de Tink está envuelto por una llave maestra de
 * Android Keystore (`android-keystore://`). La llave maestra nunca sale del hardware/TEE.
 */
object KeystoreAead {

    private const val KEYSET_NAME = "ytm_session_keyset"
    private const val KEYSET_PREFS_FILE = "ytm_session_keyset_prefs"
    private const val MASTER_KEY_URI = "android-keystore://ytm_session_master_key"

    fun create(context: Context): Aead {
        AeadConfig.register()
        val keysetHandle = AndroidKeysetManager.Builder()
            .withSharedPref(context.applicationContext, KEYSET_NAME, KEYSET_PREFS_FILE)
            .withKeyTemplate(KeyTemplates.get("AES256_GCM"))
            .withMasterKeyUri(MASTER_KEY_URI)
            .build()
            .keysetHandle
        return keysetHandle.getPrimitive(RegistryConfiguration.get(), Aead::class.java)
    }
}

/**
 * Inicializa el [Aead] de Keystore de forma perezosa (la primera vez que se cifra o descifra),
 * para no bloquear el hilo principal durante la inyección de dependencias.
 */
class LazyAead(factory: () -> Aead) : Aead {
    private val delegate: Aead by lazy(factory)

    override fun encrypt(plaintext: ByteArray, associatedData: ByteArray): ByteArray =
        delegate.encrypt(plaintext, associatedData)

    override fun decrypt(ciphertext: ByteArray, associatedData: ByteArray): ByteArray =
        delegate.decrypt(ciphertext, associatedData)
}
