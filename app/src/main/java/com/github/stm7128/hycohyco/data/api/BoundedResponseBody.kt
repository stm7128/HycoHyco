package com.github.stm7128.hycohyco.data.api

import java.io.ByteArrayOutputStream
import java.io.IOException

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
