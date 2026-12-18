package com.ytmalarm.app.data.ytm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YtmCookiesTest {

    @Test
    fun parse_splitsNamesAndValues_includingEqualsInsideValue() {
        val cookies = YtmCookies.parse("SID=abc; SAPISID=x=y; empty=; =novalue; junk")

        assertEquals("abc", cookies["SID"])
        assertEquals("x=y", cookies["SAPISID"])
        assertEquals("", cookies["empty"])
        assertEquals(3, cookies.size)
    }

    @Test
    fun parse_nullOrBlank_returnsEmpty() {
        assertTrue(YtmCookies.parse(null).isEmpty())
        assertTrue(YtmCookies.parse("   ").isEmpty())
    }

    @Test
    fun hasAuthCookie_acceptsSapisid() {
        assertTrue(YtmCookies.hasAuthCookie("VISITOR_INFO1_LIVE=1; SAPISID=abc"))
    }

    @Test
    fun hasAuthCookie_acceptsSecure3Papisid() {
        assertTrue(YtmCookies.hasAuthCookie("__Secure-3PAPISID=abc; PREF=x"))
    }

    @Test
    fun hasAuthCookie_rejectsAnonymousAndEmptyValues() {
        assertFalse(YtmCookies.hasAuthCookie(null))
        assertFalse(YtmCookies.hasAuthCookie("VISITOR_INFO1_LIVE=1; PREF=f6=40000000"))
        assertFalse(YtmCookies.hasAuthCookie("SAPISID=; __Secure-3PAPISID="))
    }

    @Test
    fun hasAuthCookie_isCaseSensitiveOnNames() {
        assertFalse(YtmCookies.hasAuthCookie("sapisid=abc"))
    }
}
