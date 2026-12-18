package com.ytmalarm.app.core.security

import kotlinx.coroutines.flow.Flow

/** Datos públicos de la cuenta de YouTube Music vinculada (nombre/avatar para la UI). */
data class AccountProfile(
    val name: String,
    val email: String? = null,
    val avatarUrl: String? = null,
) {
    // Nombre y correo son datos personales: nunca se vuelcan a logs.
    override fun toString(): String = "AccountProfile(<redacted>)"
}

/**
 * Sesión de YouTube Music. [cookie] contiene el header `Cookie` completo (SAPISID, SID, ...) y
 * es un secreto: `toString()` está redactado y jamás debe imprimirse ni escribirse a disco sin cifrar.
 */
data class YtmSession(
    val cookie: String,
    val profile: AccountProfile? = null,
    val savedAtEpochMs: Long = 0L,
) {
    override fun toString(): String = "YtmSession(<redacted>)"
}

/** Falla al cifrar/persistir la sesión (p. ej. Android Keystore no disponible). Sin datos sensibles. */
class SessionStoreException(message: String) : Exception(message)

/** Almacén de la sesión de YouTube Music. Las implementaciones deben cifrar todo en reposo. */
interface SessionStore {

    /** Emite la sesión actual (o `null` si no hay / no se puede descifrar). */
    fun observe(): Flow<YtmSession?>

    suspend fun load(): YtmSession?

    /** @throws SessionStoreException si no se pudo cifrar o escribir. */
    suspend fun save(session: YtmSession)

    /** Actualiza solo el perfil de la sesión vigente; no hace nada si no hay sesión. */
    suspend fun updateProfile(profile: AccountProfile?)

    suspend fun clear()
}
