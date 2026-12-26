package com.github.stm7128.hycohyco.data.backup

import kotlinx.serialization.Serializable

/**
 * 視聴統計分析・振り返り表示用の動画メタデータ バックアップ DTO
 */
@Serializable
data class BackupPlaybackStatsVideoMetaDto(
    val videoId: String = "",
    val title: String = "",
    val thumbnailUrl: String = "",
    val ownerId: Long = 0L,
    val ownerName: String = "",
    val genre: String = "",
    val tags: List<String> = emptyList(),
    val contentType: String = "long",
    val durationSec: Long = 0L,
    val updatedAt: Long = 0L,
)
