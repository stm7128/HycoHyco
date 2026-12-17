package com.github.stm7128.hycohyco.data.api

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.IOException
import java.net.URI

private val nicoServiceDomains = setOf("nicovideo.jp", "dmc.nico", "nimg.jp")
private val nicoVideoIdPattern = Regex("(?:sm|nm|so|ss)\\d+", RegexOption.IGNORE_CASE)
private val pathSegmentPattern = Regex("[A-Za-z0-9_-]{1,128}")

/** URL パスへ埋め込む動画 ID を検証する。 */
internal fun requireNicoVideoId(value: String): String = value
    .takeIf(nicoVideoIdPattern::matches)
    ?: throw IllegalArgumentException("動画 ID の形式が不正です")

/** URL パスへ埋め込む不透明 ID から区切り文字・制御文字を除外する。 */
internal fun requireSafePathSegment(value: String): String = value
    .takeIf(pathSegmentPattern::matches)
    ?: throw IllegalArgumentException("ID の形式が不正です")

/** URL の構文と接続先を確認し、認証情報を含まない HTTPS URL のみを返す。 */
internal fun parseHttpsUrl(value: String): HttpUrl? {
    val uri = runCatching { URI(value) }.getOrNull() ?: return null
    if (!uri.scheme.equals("https", ignoreCase = true) || uri.host == null || uri.rawUserInfo != null) return null
    return value.toHttpUrlOrNull()
}

internal fun isHostInDomain(host: String, domain: String): Boolean =
    host == domain || host.endsWith(".$domain")

private const val DOMAND_DOMAIN = "domand.nicovideo.jp"

/** domand_bid は Domand 配信先にだけ送り、それ以外の接続先では Cookie 自体を付けない。 */
internal fun domandBidCookieForHost(cookie: String, host: String): String? {
    if (!isHostInDomain(host.lowercase(), DOMAND_DOMAIN)) return null
    return cookie.split(';')
        .firstOrNull { it.trim().startsWith("domand_bid=") }
        ?.trim()
        ?.takeIf { it.length > "domand_bid=".length }
}

internal fun parseNicoServiceUrl(value: String): HttpUrl? =
    parseHttpsUrl(value)?.takeIf { url ->
        url.port == 443 && nicoServiceDomains.any { isHostInDomain(url.host, it) }
    }

/** コメントサーバー URL の接続先と構成を検証し、指定相対パスの正規エンドポイント URL を組み立てる。 */
internal fun nicoCommentEndpointUrl(server: String, relativePath: String = ""): String {
    val url = parseNicoServiceUrl(server)?.takeIf { it.query == null && it.fragment == null }
        ?: throw IOException("コメントサーバー URL の接続先を許可できません")
    val normalizedBase = url.encodedPath.trimEnd('/')
    val normalizedRelative = relativePath.trimStart('/')
    val fullPath = if (normalizedRelative.isEmpty()) {
        normalizedBase.ifEmpty { "/" }
    } else {
        "$normalizedBase/$normalizedRelative"
    }
    return url.newBuilder()
        .encodedPath(fullPath)
        .build()
        .toString()
}
