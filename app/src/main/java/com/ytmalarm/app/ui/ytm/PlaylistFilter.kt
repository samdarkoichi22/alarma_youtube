package com.ytmalarm.app.ui.ytm

import com.ytmalarm.app.core.database.entity.CachedPlaylistEntity
import java.text.Normalizer

/** Filtro local (sin red) por nombre: ignora mayúsculas y acentos. */
object PlaylistFilter {

    fun filter(playlists: List<CachedPlaylistEntity>, query: String): List<CachedPlaylistEntity> {
        val needle = normalize(query)
        if (needle.isEmpty()) return playlists
        return playlists.filter { normalize(it.title).contains(needle) }
    }

    private val COMBINING_MARKS = Regex("\\p{Mn}+")

    private fun normalize(text: String): String =
        Normalizer.normalize(text.trim(), Normalizer.Form.NFD)
            .replace(COMBINING_MARKS, "")
            .lowercase()
}
