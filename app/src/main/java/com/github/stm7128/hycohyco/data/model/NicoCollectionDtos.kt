package com.github.stm7128.hycohyco.data.model

import kotlinx.serialization.Serializable

/**
 * 複数ページ読取用のコレクション API レスポンス DTO 群。
 *
 * 欠損値と明示的な 0 / false を区別するため、件数・終端・必須構造はすべて Nullable で保持し、
 * 作成・更新系 DTO (`NicoCloudDtos.kt`) とは分離する。
 */
@Serializable
data class CollectionWatchLaterRootDto(
    val meta: CloudMetaDto? = null,
    val data: CollectionWatchLaterDataDto? = null,
)

@Serializable
data class CollectionWatchLaterDataDto(
    val watchLater: CollectionWatchLaterPayloadDto? = null,
)

@Serializable
data class CollectionWatchLaterPayloadDto(
    val totalCount: Int? = null,
    val hasNext: Boolean? = null,
    val hasInvisibleItems: Boolean? = null,
    val items: List<CollectionVideoItemDto>? = null,
)

@Serializable
data class CollectionMylistDetailRootDto(
    val meta: CloudMetaDto? = null,
    val data: CollectionMylistDetailDataDto? = null,
)

@Serializable
data class CollectionMylistDetailDataDto(
    val mylist: CollectionMylistDetailPayloadDto? = null,
)

@Serializable
data class CollectionMylistDetailPayloadDto(
    val id: Long? = null,
    val name: String? = null,
    val description: String? = null,
    val isPublic: Boolean? = null,
    val totalItemCount: Int? = null,
    val totalCount: Int? = null,
    val hasNext: Boolean? = null,
    val hasInvisibleItems: Boolean? = null,
    val defaultSortKey: String? = null,
    val defaultSortOrder: String? = null,
    val items: List<CollectionVideoItemDto>? = null,
)

@Serializable
data class CollectionMylistListRootDto(
    val meta: CloudMetaDto? = null,
    val data: CollectionMylistListDataDto? = null,
)

@Serializable
data class CollectionMylistListDataDto(
    val totalCount: Int? = null,
    val mylists: List<CollectionMylistSummaryDto>? = null,
    val hasNext: Boolean? = null,
)

@Serializable
data class CollectionMylistSummaryDto(
    val id: Long? = null,
    val name: String? = null,
    val description: String? = null,
    val isPublic: Boolean? = null,
    val itemsCount: Int? = null,
)

@Serializable
data class CollectionVideoItemDto(
    val itemId: Long? = null,
    val watchId: String? = null,
    val addedAt: String? = null,
    val description: String? = null,
    val memo: String? = null,
    val status: String? = null,
    val video: CloudVideoItemDto? = null,
)

@Serializable
data class CollectionSeriesDetailRootDto(
    val meta: CloudMetaDto? = null,
    val data: CollectionSeriesDetailDataDto? = null,
)

@Serializable
data class CollectionSeriesDetailDataDto(
    val detail: CollectionSeriesHeaderDto? = null,
    val totalCount: Int? = null,
    val items: List<CollectionSeriesItemDto>? = null,
)

@Serializable
data class CollectionSeriesHeaderDto(
    val id: Long? = null,
    val title: String? = null,
    val description: String? = null,
    val thumbnailUrl: String? = null,
)

@Serializable
data class CollectionSeriesItemDto(
    val meta: CollectionSeriesItemMetaDto? = null,
    val video: CloudVideoItemDto? = null,
)

@Serializable
data class CollectionSeriesItemMetaDto(
    val id: String? = null,
    val order: Int? = null,
)
