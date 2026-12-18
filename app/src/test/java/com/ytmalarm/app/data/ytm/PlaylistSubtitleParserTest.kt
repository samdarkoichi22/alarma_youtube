package com.ytmalarm.app.data.ytm

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaylistSubtitleParserTest {

    @Test
    fun parsesEnglishSubtitle() {
        assertEquals(45, PlaylistSubtitleParser.parseTrackCount("Playlist • 45 songs"))
    }

    @Test
    fun parsesSpanishSubtitleWithAuthor() {
        assertEquals(120, PlaylistSubtitleParser.parseTrackCount("Playlist • Samuel • 120 canciones"))
    }

    @Test
    fun parsesThousandsSeparators() {
        assertEquals(1234, PlaylistSubtitleParser.parseTrackCount("Playlist • 1,234 songs"))
        assertEquals(1234, PlaylistSubtitleParser.parseTrackCount("Lista • 1.234 canciones"))
    }

    @Test
    fun takesLastNumberWhenSubtitleHasYear() {
        assertEquals(10, PlaylistSubtitleParser.parseTrackCount("Playlist • 2023 • 10 songs"))
    }

    @Test
    fun returnsZeroWhenThereIsNoNumber() {
        assertEquals(0, PlaylistSubtitleParser.parseTrackCount(null))
        assertEquals(0, PlaylistSubtitleParser.parseTrackCount(""))
        assertEquals(0, PlaylistSubtitleParser.parseTrackCount("Auto playlist"))
    }
}
