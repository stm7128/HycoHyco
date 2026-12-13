package com.github.stm7128.hycohyco.data.repository

import com.github.stm7128.hycohyco.data.model.WatchResponseRootDto
import com.github.stm7128.hycohyco.domain.model.QualityPreference

internal data class DomandStreamPlan(
    val watchTrackId: String,
    val accessRightKey: String,
    val selectedVideoId: String,
    val selectedAudioId: String,
    val outputs: List<List<String>>,
)

/** Domand HLS 取得に必要な映像・音声トラックと出力候補組を決定する。 */
internal fun resolveDomandStreamPlan(
    rootDto: WatchResponseRootDto,
    preferredQualityId: String?,
    qualityPreference: QualityPreference,
): DomandStreamPlan {
    val payload = rootDto.data
        ?: throw IllegalStateException("動画メタデータの取得に失敗しました")
    val clientDto = payload.client
        ?: throw IllegalStateException("client.watchTrackId が見つかりません")
    val domandDto = payload.media?.domand
        ?: throw IllegalStateException("media.domand 情報が見つかりません")

    val availableVideos = domandDto.videos.filter { it.isAvailable }
    if (availableVideos.isEmpty()) throw IllegalStateException("再生可能な映像トラックがありません")

    val availableAudios = domandDto.audios.filter { it.isAvailable }
    if (availableAudios.isEmpty()) throw IllegalStateException("再生可能な音声トラックがありません")

    // 音声は最高ビットレートのトラックを選択
    val selectedAudio = availableAudios.maxByOrNull { it.bitRate } ?: availableAudios.first()

    // 映像トラックの決定 & 画質固定フラグ判定
    val (selectedVideo, isQualityFixed) = if (preferredQualityId != null) {
        val matched = availableVideos.find { it.id == preferredQualityId } ?: availableVideos.first()
        matched to true
    } else {
        val targetHeight = qualityPreference.targetHeight
        if (targetHeight == null) {
            (availableVideos.maxByOrNull { it.height } ?: availableVideos.first()) to false
        } else {
            val matched = availableVideos.filter { it.height <= targetHeight }.maxByOrNull { it.height }
                ?: availableVideos.minByOrNull { it.height }
                ?: availableVideos.first()
            matched to true
        }
    }

    // 画質固定時は選択画質ペアのみ要求し、AUTO時は全直積ペアを要求してExoPlayerのABRを動作させる
    val outputs = if (isQualityFixed) {
        listOf(listOf(selectedVideo.id, selectedAudio.id))
    } else {
        availableVideos.flatMap { video ->
            availableAudios.map { audio -> listOf(video.id, audio.id) }
        }
    }

    return DomandStreamPlan(
        watchTrackId = clientDto.watchTrackId,
        accessRightKey = domandDto.accessRightKey,
        selectedVideoId = selectedVideo.id,
        selectedAudioId = selectedAudio.id,
        outputs = outputs,
    )
}
