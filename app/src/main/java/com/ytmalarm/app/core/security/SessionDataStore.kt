package com.ytmalarm.app.core.security

import javax.inject.Qualifier

/** DataStore de preferencias que contiene únicamente el blob cifrado de la sesión de YouTube Music. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class SessionDataStore
