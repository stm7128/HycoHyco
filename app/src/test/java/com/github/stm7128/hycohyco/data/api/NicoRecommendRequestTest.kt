package com.github.stm7128.hycohyco.data.api

import io.ktor.client.request.HttpRequestBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * [NicoRecommendApiClient] の関連動画リクエスト構築単体テスト
 */
class NicoRecommendRequestTest {

    @Test
    fun `未ログイン時はCookieを付与せず必須パラメータとRefererのみ設定する`() {
        val client = NicoRecommendApiClient()
        val builder = HttpRequestBuilder()

        client.configureWatchRecommendRequest(builder, videoId = "sm9", userSessionCookie = "")

        assertNull(builder.headers["Cookie"])
        assertEquals("https://www.nicovideo.jp/watch/sm9", builder.headers["Referer"])
        assertEquals(NicoApiConstants.FRONTEND_ID, builder.headers["X-Frontend-Id"])
        assertEquals("video_watch_recommendation", builder.url.parameters["recipeId"])
        assertEquals("sm9", builder.url.parameters["videoId"])
        assertEquals("nicovideo", builder.url.parameters["site"])
    }

    @Test
    fun `セッショントークン指定時はuser_session形式のCookieヘッダーを設定する`() {
        val client = NicoRecommendApiClient()
        val bareBuilder = HttpRequestBuilder()
        val prefixedBuilder = HttpRequestBuilder()

        client.configureWatchRecommendRequest(
            bareBuilder,
            videoId = "sm9",
            userSessionCookie = "12345_sample_token"
        )
        client.configureWatchRecommendRequest(
            prefixedBuilder,
            videoId = "sm9",
            userSessionCookie = "user_session=12345_sample_token"
        )

        assertEquals("user_session=12345_sample_token", bareBuilder.headers["Cookie"])
        assertEquals("user_session=12345_sample_token", prefixedBuilder.headers["Cookie"])
    }
}
