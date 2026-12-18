package com.ytmalarm.app.data.ytm

/** Utilidades puras para el header `Cookie` capturado del WebView. Nunca registra su contenido. */
object YtmCookies {

    const val MUSIC_URL = "https://music.youtube.com"

    /** Cookies cuya presencia indica una sesión de Google/YouTube iniciada. */
    private val AUTH_COOKIE_NAMES = setOf("SAPISID", "__Secure-3PAPISID")

    /** Convierte `a=1; b=2` en un mapa nombre → valor (ignora fragmentos mal formados). */
    fun parse(cookieHeader: String?): Map<String, String> {
        if (cookieHeader.isNullOrBlank()) return emptyMap()
        return cookieHeader.split(';')
            .mapNotNull { part ->
                val separator = part.indexOf('=')
                if (separator <= 0) return@mapNotNull null
                val name = part.substring(0, separator).trim()
                val value = part.substring(separator + 1).trim()
                if (name.isEmpty()) null else name to value
            }
            .toMap()
    }

    fun hasAuthCookie(cookieHeader: String?): Boolean {
        val cookies = parse(cookieHeader)
        return AUTH_COOKIE_NAMES.any { name -> !cookies[name].isNullOrBlank() }
    }
}
