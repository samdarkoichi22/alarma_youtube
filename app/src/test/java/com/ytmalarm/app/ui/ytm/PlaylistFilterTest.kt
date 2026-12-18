package com.ytmalarm.app.ui.ytm

import com.ytmalarm.app.core.database.entity.CachedPlaylistEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaylistFilterTest {

    private val playlists = listOf(
        playlist("LM", "Música que me gusta"),
        playlist("PL1", "Mañanas Chill"),
        playlist("PL2", "Gym — Energía"),
    )

    @Test
    fun blankQuery_returnsEverything() {
        assertEquals(playlists, PlaylistFilter.filter(playlists, "   "))
    }

    @Test
    fun matchIgnoresCaseAndAccents() {
        assertEquals(listOf("LM"), ids(PlaylistFilter.filter(playlists, "MUSICA")))
        assertEquals(listOf("PL2"), ids(PlaylistFilter.filter(playlists, "energia")))
    }

    @Test
    fun matchesSubstrings() {
        assertEquals(listOf("PL1"), ids(PlaylistFilter.filter(playlists, "chi")))
    }

    @Test
    fun noMatch_returnsEmpty() {
        assertEquals(emptyList<String>(), ids(PlaylistFilter.filter(playlists, "jazz")))
    }

    private fun ids(list: List<CachedPlaylistEntity>) = list.map { it.playlistId }

    private fun playlist(id: String, title: String) = CachedPlaylistEntity(
        playlistId = id,
        title = title,
        trackCount = 1,
        thumbnailUrl = null,
        lastSyncedEpochMs = 0L,
    )
}
