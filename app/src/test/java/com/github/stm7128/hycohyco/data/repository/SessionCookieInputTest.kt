package com.github.stm7128.hycohyco.data.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SessionCookieInputTest {
    @Test
    fun acceptsRawValueAndNamedCookie() {
        assertEquals("user_session=user_session_valid", normalizeSessionCookie(" user_session_valid "))
        assertEquals("user_session=user_session_valid", normalizeSessionCookie("user_session=user_session_valid"))
    }

    @Test
    fun rejectsExtraCookiesAndHeaderCharacters() {
        listOf(
            "",
            "   ",
            "deleted",
            "DELETED",
            "user_session=deleted",
            "user_session=DELETED",
            "user_session=",
            "other=value",
            "user_session=a; other=b",
            "user_session=\"abc\"",
            "user_session=a,b",
            "user_session=a\\b",
            "user_session=日本語",
            "a b",
            "a\r\nb",
        ).forEach { assertNull(it, normalizeSessionCookie(it)) }
    }
}
