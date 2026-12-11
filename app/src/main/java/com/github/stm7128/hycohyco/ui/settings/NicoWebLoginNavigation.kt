package com.github.stm7128.hycohyco.ui.settings

import com.github.stm7128.hycohyco.data.api.isHostInDomain
import com.github.stm7128.hycohyco.data.api.parseHttpsUrl

private const val NICO_ACCOUNT_DOMAIN = "nicovideo.jp"

private val identityProviderHosts = setOf(
    "accounts.google.com",
    "appleid.apple.com", "account.apple.com", "idmsa.apple.com",
    "x.com", "www.x.com", "api.x.com", "twitter.com", "www.twitter.com", "api.twitter.com", "mobile.twitter.com",
    "access.line.me",
    "facebook.com", "www.facebook.com", "m.facebook.com",
    "accounts.nintendo.com",
    "id.sonyentertainmentnetwork.com",
)

/** 認証画面のトップレベル遷移を、公式サイトと外部 ID の認証先に絞る。 */
internal fun isNicoLoginNavigationAllowed(value: String): Boolean {
    val url = parseHttpsUrl(value) ?: return false
    return url.port == 443 && (
        isHostInDomain(url.host, NICO_ACCOUNT_DOMAIN) ||
            url.host in identityProviderHosts ||
            isHostInDomain(url.host, "login.yahoo.co.jp") ||
            isHostInDomain(url.host, "account.sony.com")
        )
}

/** reCAPTCHA や外部 ID が使う HTTPS リソースと WebView 内部の URL を許可する。 */
internal fun isNicoLoginResourceAllowed(scheme: String?, value: String): Boolean =
    when (scheme?.lowercase()) {
        "https", "blob", "data" -> true
        "about" -> value == "about:blank" || value == "about:srcdoc"
        else -> false
    }

private val nicoLoginCookieOrigins = listOf(
    "https://account.nicovideo.jp",
    "https://nicovideo.jp",
    "https://www.nicovideo.jp",
    "https://nvapi.nicovideo.jp",
)

/** 公式の HTTPS ページへ戻ってから、ログイン Cookie の候補を調べる。 */
internal fun nicoLoginCookieUrls(currentUrl: String?): List<String> {
    val value = currentUrl ?: return emptyList()
    val url = parseHttpsUrl(value) ?: return emptyList()
    if (url.port != 443 || !isHostInDomain(url.host, NICO_ACCOUNT_DOMAIN)) return emptyList()
    return (nicoLoginCookieOrigins + value).distinct()
}
