package com.github.stm7128.hycohyco.data.api

import com.github.stm7128.hycohyco.data.model.DomandAccessRightResponseDto
import com.github.stm7128.hycohyco.data.model.StoryboardManifestDto
import com.github.stm7128.hycohyco.domain.model.VideoStoryboard
import com.github.stm7128.hycohyco.domain.model.resolveStoryboardSheetUrl
import com.github.stm7128.hycohyco.util.safeLogE
import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.prepareGet
import io.ktor.client.request.preparePost
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.utils.io.readAvailable
import java.io.IOException

/**
 * ニコニコ動画 Domand ストーリーボード（サムネイルプレビュー）API クライアント
 */
class NicoStoryboardApiClient(
    private val httpClient: HttpClient = HycoHttpClientProvider.sharedKtorClient
) {
    /**
     * Domand ストーリーボードのアクセス権を取得し、マニフェスト URL と認可 Cookie (`domand_bid`) を返す。
     */
    suspend fun fetchDomandStoryboardAccessRight(
        videoId: String,
        watchTrackId: String,
        accessRightKey: String,
        nicosid: String = "",
        userSessionCookie: String = "",
    ): Pair<String, String> {
        requireNicoVideoId(videoId)
        val url = "https://nvapi.nicovideo.jp/v1/watch/$videoId/access-rights/storyboard"

        return httpClient.preparePost(url) {
            parameter("actionTrackId", watchTrackId)
            applyNicoHeaders(null, referer = "https://www.nicovideo.jp/", requestWith = null)
            header("X-Request-With", "nicovideo")
            header("Origin", "https://www.nicovideo.jp")
            header("X-Access-Right-Key", accessRightKey)

            val cookies = mutableListOf<String>()
            if (nicosid.isNotEmpty()) cookies.add("nicosid=$nicosid")
            if (userSessionCookie.isNotEmpty()) {
                val clean = if (userSessionCookie.startsWith("user_session=")) {
                    userSessionCookie
                } else {
                    "user_session=$userSessionCookie"
                }
                cookies.add(clean)
            }
            if (cookies.isNotEmpty()) {
                header(HttpHeaders.Cookie, cookies.joinToString("; "))
            }

            contentType(ContentType.Application.Json)
            setBody("{}")
        }.execute { response ->
            response.ensureSuccess("fetchDomandStoryboardAccessRight")

            val setCookieHeaders = response.headers.getAll(HttpHeaders.SetCookie) ?: emptyList()
            val domandBidCookie = setCookieHeaders
                .firstOrNull { it.contains("domand_bid=") }
                ?.substringAfter("domand_bid=")
                ?.substringBefore(";")
                ?.let { "domand_bid=$it" }
                ?: ""

            val rawText = response.bodyAsBoundedText(SMALL_API_RESPONSE_MAX_BYTES)
            val responseBody: DomandAccessRightResponseDto = try {
                NicoApiConstants.sharedJsonParser.decodeFromString(rawText)
            } catch (e: Exception) {
                safeLogE("NicoStoryboardApiClient", "ストーリーボードアクセス権応答の解析失敗: $videoId", e)
                throw IllegalStateException("ストーリーボードアクセス権の解析に失敗しました ($videoId)", e)
            }

            val contentUrl = responseBody.data?.contentUrl
                ?.takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("ストーリーボード contentUrl がレスポンスに含まれていません")
            val validatedUrl = parseNicoServiceUrl(contentUrl)?.toString()
                ?: throw IOException("ストーリーボード contentUrl の接続先を許可できません")

            Pair(validatedUrl, domandBidCookie)
        }
    }

    /**
     * ストーリーボードマニフェスト（最大 1 MB）を取得・検証し、[VideoStoryboard] を構築する。
     */
    suspend fun fetchStoryboardManifest(
        videoId: String,
        contentUrl: String,
        domandBidCookie: String,
    ): VideoStoryboard? {
        val manifestUrl = parseNicoServiceUrl(contentUrl)
            ?: throw IOException("ストーリーボードマニフェスト URL の接続先を許可できません")

        return httpClient.prepareGet(manifestUrl.toString()) {
            header(HttpHeaders.UserAgent, NicoApiConstants.USER_AGENT)
            header(HttpHeaders.Referrer, "https://www.nicovideo.jp/")
            domandBidCookieForHost(domandBidCookie, manifestUrl.host)?.let { cookie ->
                header(HttpHeaders.Cookie, cookie)
            }
        }.execute { response ->
            response.ensureSuccess("fetchStoryboardManifest")
            val rawText = response.bodyAsBoundedText(MAX_STORYBOARD_MANIFEST_BYTES)
            val manifest = try {
                NicoApiConstants.sharedJsonParser.decodeFromString<StoryboardManifestDto>(rawText)
            } catch (e: Exception) {
                safeLogE("NicoStoryboardApiClient", "ストーリーボードマニフェスト解析失敗: $videoId", e)
                throw IllegalStateException("ストーリーボードマニフェストの解析に失敗しました ($videoId)", e)
            }

            val intervalMs = manifest.resolveIntervalMs()
            if (
                manifest.thumbnailWidth <= 0 ||
                manifest.thumbnailHeight <= 0 ||
                manifest.columns <= 0 ||
                manifest.rows <= 0 ||
                intervalMs <= 0L ||
                manifest.images.isEmpty()
            ) {
                return@execute null
            }

            val manifestUrlString = manifestUrl.toString()
            val resolvedSheetUrls = ArrayList<String>(manifest.images.size)
            for (entry in manifest.images) {
                val resolved = resolveStoryboardSheetUrl(manifestUrlString, entry.url)
                    ?.let(::parseNicoServiceUrl)
                    ?.toString()
                    ?: return@execute null
                resolvedSheetUrls.add(resolved)
            }

            VideoStoryboard(
                videoId = videoId,
                thumbnailWidth = manifest.thumbnailWidth,
                thumbnailHeight = manifest.thumbnailHeight,
                columns = manifest.columns,
                rows = manifest.rows,
                intervalMs = intervalMs,
                sheetUrls = resolvedSheetUrls,
                domandBidCookie = domandBidCookie,
            )
        }
    }

    /**
     * ストーリーボードのスプライトシート画像（最大 4 MB）を取得する。
     */
    suspend fun fetchStoryboardSheetBytes(
        sheetUrl: String,
        domandBidCookie: String,
    ): ByteArray {
        val parsedUrl = parseNicoServiceUrl(sheetUrl)
            ?: throw IOException("ストーリーボードシート URL の接続先を許可できません")

        return httpClient.prepareGet(parsedUrl.toString()) {
            header(HttpHeaders.UserAgent, NicoApiConstants.USER_AGENT)
            header(HttpHeaders.Referrer, "https://www.nicovideo.jp/")
            domandBidCookieForHost(domandBidCookie, parsedUrl.host)?.let { cookie ->
                header(HttpHeaders.Cookie, cookie)
            }
        }.execute { response ->
            response.ensureSuccess("fetchStoryboardSheetBytes")
            val declaredSize = response.headers[HttpHeaders.ContentLength]?.toLongOrNull()
            val channel = response.bodyAsChannel()
            readBoundedResponse(declaredSize, MAX_STORYBOARD_SHEET_BYTES) { buffer, count ->
                channel.readAvailable(buffer, 0, count)
            }
        }
    }

    companion object {
        const val MAX_STORYBOARD_MANIFEST_BYTES = 1024 * 1024
        const val MAX_STORYBOARD_SHEET_BYTES = 4 * 1024 * 1024
    }
}
