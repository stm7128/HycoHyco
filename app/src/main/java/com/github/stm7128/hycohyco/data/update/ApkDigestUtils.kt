package com.github.stm7128.hycohyco.data.update

import java.io.File
import java.security.MessageDigest

internal const val SHA_256_DIGEST_BYTES = 32
internal val SHA256_HEX_REGEX = Regex("""^[0-9a-f]{64}$""")

private val HEX_DIGITS = "0123456789abcdef".toCharArray()

/** バイト列をロケール非依存の小文字 16 進文字列へ変換する。 */
internal fun ByteArray.toLowerHex(): String {
    val chars = CharArray(size * 2)
    for (i in indices) {
        val value = this[i].toInt() and 0xFF
        chars[i * 2] = HEX_DIGITS[value ushr 4]
        chars[i * 2 + 1] = HEX_DIGITS[value and 0x0F]
    }
    return String(chars)
}

/** バイト列の SHA-256 ダイジェストを小文字 16 進文字列で返す。 */
internal fun sha256Hex(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).toLowerHex()

/**
 * ファイル全体の SHA-256 ダイジェストを算出する。
 * [expectedSize] 指定時は読み取り長が一致しない場合に `null` を返す。
 */
internal fun computeFileSha256Digest(file: File, expectedSize: Long? = null): ByteArray? {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        if (expectedSize != null) {
            var remaining = expectedSize
            while (remaining > 0L) {
                val read = input.read(buffer, 0, minOf(remaining, buffer.size.toLong()).toInt())
                if (read < 0) return null
                digest.update(buffer, 0, read)
                remaining -= read
            }
            if (input.read() != -1) return null
        } else {
            while (true) {
                val count = input.read(buffer)
                if (count == -1) break
                digest.update(buffer, 0, count)
            }
        }
    }
    return digest.digest()
}

/** ファイル全体の SHA-256 ダイジェストを小文字 16 進文字列で返す。 */
internal fun computeFileSha256Hex(file: File): String =
    checkNotNull(computeFileSha256Digest(file)).toLowerHex()
