package com.github.stm7128.hycohyco.util

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SafeLogSanitizeTest {

    @Test
    fun `Cookieキー付きと生のuser_sessionダミー値をマスクする`() {
        val dummy = "user_session_999999_dummySecretToken"
        val maskedNamed = sanitizeLogText("Cookie: user_session=$dummy; other=1")
        val maskedRaw = sanitizeLogText("failed with token $dummy in header")

        assertFalse(maskedNamed.contains(dummy))
        assertTrue(maskedNamed.contains("[REDACTED]"))
        assertFalse(maskedRaw.contains(dummy))
        assertTrue(maskedRaw.contains("user_session_[REDACTED]"))
    }

    @Test
    fun `Releaseでは例外全文を出さずDebugでもダミー値をマスクする`() {
        val dummy = "user_session_123456_dummySecretValue"
        val causeDummy = "user_session_654321_dummyCauseSecret"
        val cause = IllegalArgumentException("cause $causeDummy")
        val error = IllegalStateException("bad session user_session=$dummy and $dummy", cause)

        val releaseSummary = formatSafeLogSummary("認証失敗", error, debugBuild = false)
        assertFalse(releaseSummary.contains(dummy))
        assertFalse(releaseSummary.contains(causeDummy))
        assertFalse(releaseSummary.contains("bad session"))
        assertTrue(releaseSummary.contains("IllegalStateException"))

        val debugSummary = formatSafeLogSummary("認証失敗", error, debugBuild = true)
        assertFalse(debugSummary.contains(dummy))
        assertFalse(debugSummary.contains(causeDummy))
        assertTrue(debugSummary.contains("IllegalArgumentException"))
        assertTrue(debugSummary.contains("[REDACTED]"))
    }
}
