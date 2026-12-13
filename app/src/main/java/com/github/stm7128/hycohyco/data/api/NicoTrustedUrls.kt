package com.github.stm7128.hycohyco.data.api

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.IOException
import java.net.URI

private val nicoServiceDomains = setOf("nicovideo.jp", "dmc.nico", "nimg.jp")

/** URL の構文と接続先を確認し、認証情報を含まない HTTPS URL のみを返す。 */
internal fun parseHttpsUrl(value: String): HttpUrl? {
    val uri = runCatching { URI(value) }.getOrNull() ?: return null
    if (!uri.scheme.equals("https", ignoreCase = true) || uri.host == null || uri.rawUserInfo != null) return null
    return value.toHttpUrlOrNull()
}

internal fun isHostInDomain(host: String, domain: String): Boolean =
    host == domain || host.endsWith(".$domain")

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
