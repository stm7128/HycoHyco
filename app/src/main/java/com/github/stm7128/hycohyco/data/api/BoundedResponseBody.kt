package com.github.stm7128.hycohyco.data.api

import java.io.ByteArrayOutputStream
import java.io.IOException
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import io.ktor.utils.io.jvm.javaio.toInputStream

/** 申告長と実際の読み取り量を制限し、上限到達後は次の 1 バイトの有無だけを確認する。 */
internal inline fun readBoundedResponse(
    declaredSize: Long?,
    maxBytes: Int,
    read: (buffer: ByteArray, count: Int) -> Int,
): ByteArray {
    if (declaredSize != null && declaredSize > maxBytes) throw IOException("応答サイズが上限を超えています")

    val buffer = ByteArray(minOf(DEFAULT_BUFFER_SIZE, maxBytes))
    val output = ByteArrayOutputStream(buffer.size)
    while (true) {
        val remaining = maxBytes - output.size()
        val count = read(buffer, minOf(buffer.size, remaining + 1))
        if (count == -1) return output.toByteArray()
        if (count > remaining) throw IOException("応答サイズが上限を超えています")
        output.write(buffer, 0, count)
    }
}

/**
 * 認証・キー取得・変更系など、正常応答が小さい API 向けの上限。
 * 一覧・検索など規模が読めない応答には使わず、共通上限に任せる。
 */
internal const val SMALL_API_RESPONSE_MAX_BYTES = 1024 * 1024

/** Ktor 応答を展開後の実読み取り量で制限して UTF-8 テキスト化する。 */
internal suspend fun HttpResponse.bodyAsBoundedText(maxBytes: Int): String {
    val declaredSize = headers[HttpHeaders.ContentLength]?.toLongOrNull()
    val bytes = bodyAsChannel().toInputStream().use { input ->
        readBoundedResponse(declaredSize, maxBytes) { buffer, count -> input.read(buffer, 0, count) }
    }
    return bytes.toString(Charsets.UTF_8)
}
