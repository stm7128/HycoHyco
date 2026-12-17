package com.github.stm7128.hycohyco.player

import com.github.stm7128.hycohyco.data.api.domandBidCookieForHost
import com.github.stm7128.hycohyco.data.api.parseNicoServiceUrl
import java.io.IOException
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response

/** HLS の全リソース要求を許可済み HTTPS 配信先に限定し、Cookie を Domand 配信先だけへ送る。 */
internal object NicoHlsHttp {

    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .addInterceptor { chain -> validateRequest(chain) }
            .build()
    }

    private fun validateRequest(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val uri = parseNicoServiceUrl(request.url.toString())
            ?: throw IOException("HLS 接続先を許可できません")
        return chain.proceed(sanitizeRequest(request, uri.host))
    }

    internal fun sanitizeRequest(request: okhttp3.Request, host: String): okhttp3.Request {
        val bid = request.header("Cookie")?.let { domandBidCookieForHost(it, host) }
        return request.newBuilder().apply {
            if (bid == null) removeHeader("Cookie") else header("Cookie", bid)
        }.build()
    }
}
