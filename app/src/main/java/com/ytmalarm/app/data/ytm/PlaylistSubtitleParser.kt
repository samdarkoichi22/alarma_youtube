package com.ytmalarm.app.data.ytm

/**
 * InnerTube no expone el número de pistas de una playlist de la biblioteca; solo viene dentro
 * del subtítulo localizado (p. ej. "Playlist • 45 songs" / "Lista • 45 canciones").
 */
object PlaylistSubtitleParser {

    private val NUMBER = Regex("""\d[\d.,\u00A0\u202F ]*""")

    /** Devuelve el último número del subtítulo (el conteo suele ir al final) o `0` si no hay. */
    fun parseTrackCount(subtitle: String?): Int {
        if (subtitle.isNullOrBlank()) return 0
        val last = NUMBER.findAll(subtitle).lastOrNull()?.value ?: return 0
        val digits = last.filter { it.isDigit() }
        return digits.toIntOrNull() ?: 0
    }
}
