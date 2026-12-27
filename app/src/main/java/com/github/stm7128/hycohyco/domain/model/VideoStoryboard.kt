package com.github.stm7128.hycohyco.domain.model

import java.net.URI

/**
 * 公式ストーリーボード（スプライトシート）の再生メタデータ。
 */
data class VideoStoryboard(
    val videoId: String,
    val thumbnailWidth: Int,
    val thumbnailHeight: Int,
    val columns: Int,
    val rows: Int,
    val intervalMs: Long,
    val sheetUrls: List<String>,
    val domandBidCookie: String = "",
) {
    /**
     * 指定再生位置（ミリ秒）に対応するシートと切り出し矩形を算出する。
     * 公式 `nvpc_next` の算出式と同一で、境界外は `[0, totalFrames - 1]` へクランプする。
     */
    fun resolveFrame(positionMs: Long): StoryboardFrameSpec? {
        if (
            intervalMs <= 0L ||
            columns <= 0 ||
            rows <= 0 ||
            thumbnailWidth <= 0 ||
            thumbnailHeight <= 0 ||
            sheetUrls.isEmpty()
        ) {
            return null
        }

        val framesPerSheet = columns.toLong() * rows.toLong()
        if (framesPerSheet <= 0L) return null
        val totalFrames = framesPerSheet * sheetUrls.size.toLong()
        if (totalFrames <= 0L) return null

        val safePositionMs = positionMs.coerceAtLeast(0L)
        val rawIndex = safePositionMs / intervalMs
        val frameIndex = rawIndex.coerceIn(0L, totalFrames - 1L)

        val sheetIndex = (frameIndex / framesPerSheet).toInt()
        val inSheetIndex = (frameIndex % framesPerSheet).toInt()
        val col = inSheetIndex % columns
        val row = inSheetIndex / columns

        val sheetUrl = sheetUrls.getOrNull(sheetIndex) ?: return null
        return StoryboardFrameSpec(
            sheetIndex = sheetIndex,
            sheetUrl = sheetUrl,
            srcX = col * thumbnailWidth,
            srcY = row * thumbnailHeight,
            width = thumbnailWidth,
            height = thumbnailHeight,
        )
    }
}

/**
 * 1 フレーム分のスプライトシート参照および切り出し座標。
 */
data class StoryboardFrameSpec(
    val sheetIndex: Int,
    val sheetUrl: String,
    val srcX: Int,
    val srcY: Int,
    val width: Int,
    val height: Int,
)

/**
 * マニフェスト URL のディレクトリを基準に、シート URL（相対・絶対）を解決する。
 * 公式 `nvpc_next` と同様に、同一オリジンの相対シート URL へはマニフェスト URL の
 * 署名クエリパラメータ（`Policy` / `Signature` 等）を引き継ぐ。
 * 不正な構文や HTTPS 以外の URL は `null` を返す。
 */
fun resolveStoryboardSheetUrl(manifestUrl: String, relativeOrAbsoluteUrl: String): String? {
    val trimmedBase = manifestUrl.trim()
    val trimmedTarget = relativeOrAbsoluteUrl.trim()
    if (trimmedBase.isEmpty() || trimmedTarget.isEmpty()) return null

    return runCatching {
        val baseUri = URI(trimmedBase)
        val resolved = baseUri.resolve(trimmedTarget)
        if (!resolved.scheme.equals("https", ignoreCase = true) || resolved.host.isNullOrBlank()) {
            return null
        }
        val sameOrigin = resolved.scheme.equals(baseUri.scheme, ignoreCase = true) &&
            resolved.host.equals(baseUri.host, ignoreCase = true) &&
            resolved.port == baseUri.port
        val rawQuery = resolved.rawQuery ?: if (sameOrigin) baseUri.rawQuery else null
        if (rawQuery.isNullOrEmpty() || resolved.rawQuery != null) {
            resolved.toString()
        } else {
            val baseWithoutFragment = resolved.toString().substringBefore('#')
            "$baseWithoutFragment?$rawQuery"
        }
    }.getOrNull()
}
