package com.github.stm7128.hycohyco.ui.settings

import com.github.stm7128.hycohyco.data.api.NicoApiException
import com.github.stm7128.hycohyco.util.WebLoginCookieClearResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LoginSheetErrorMessageTest {

    @Test
    fun `例外メッセージに含まれるダミーCookieを画面表示文言へ出さない`() {
        val dummy = "user_session_123456_dummySecret"
        val cases = listOf(
            IllegalArgumentException("invalid $dummy"),
            NicoApiException(401, "unauthorized $dummy"),
            NicoApiException(403, "forbidden $dummy"),
            NicoApiException(429, "rate limited $dummy"),
            NicoApiException(500, "server error $dummy"),
            RuntimeException("raw failure $dummy"),
        )

        for (error in cases) {
            val message = resolveLoginErrorMessage(error)
            assertFalse("漏えい検出: $message", message.contains(dummy))
            assertFalse("null文言検出: $message", message.contains("null"))
        }

        assertEquals(
            "Cookie が無効または期限切れです（HTTP 401）",
            resolveLoginErrorMessage(NicoApiException(401, "unauthorized")),
        )
    }

    @Test
    fun `Cookie消去結果のエラー文言は成功時nullで失敗時は再試行を案内する`() {
        assertNull(resolveCookieClearFailureMessage(WebLoginCookieClearResult.CLEARED))
        assertTrue(
            resolveCookieClearFailureMessage(WebLoginCookieClearResult.START_FAILED)
                ?.contains("再試行") == true,
        )
        assertTrue(
            resolveCookieClearFailureMessage(WebLoginCookieClearResult.COOKIES_REMAIN)
                ?.contains("再試行") == true,
        )
    }
}
