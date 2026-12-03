package com.github.stm7128.hycohyco.data.model

import com.github.stm7128.hycohyco.domain.model.ContentTreeItem
import com.github.stm7128.hycohyco.domain.model.ContentTreePage
import com.github.stm7128.hycohyco.domain.model.ContentTreeRelatives
import kotlinx.serialization.Serializable

/**
 * ニコニ・コモンズ コンテンツツリー `/v1/tree/{videoId}/relatives` レスポンス DTO
 */
@Serializable
data class CommonsRelativesRootDto(
    val meta: CommonsMetaDto = CommonsMetaDto(),
    val data: CommonsRelativesDataDto? = null,
)

@Serializable
data class CommonsMetaDto(
    val status: Int = 200,
)

@Serializable
data class CommonsRelativesDataDto(
    val parents: CommonsBucketDto = CommonsBucketDto(),
    val children: CommonsBucketDto = CommonsBucketDto(),
)

/**
 * `/v1/tree/{videoId}/relatives/parents` または `/children` ページングレスポンス DTO
 */
@Serializable
data class CommonsSingleSideRootDto(
    val meta: CommonsMetaDto = CommonsMetaDto(),
    val data: CommonsSingleSideDataDto? = null,
)

@Serializable
data class CommonsSingleSideDataDto(
    val parents: CommonsBucketDto? = null,
    val children: CommonsBucketDto? = null,
)

@Serializable
data class CommonsBucketDto(
    val total: Int = 0,
    val contents: List<CommonsTreeItemDto> = emptyList(),
)

@Serializable
data class CommonsTreeItemDto(
    val id: Long = 0L,
    val globalId: String = "",
    val contentKind: String = "",
    val visibleStatus: String = "",
    val title: String = "",
    val thumbnailURL: String = "",
    val watchURL: String = "",
    val treeURL: String = "",
    val logoURL: String = "",
    val userId: Long = 0L,
) {
    val isVisible: Boolean
        get() = visibleStatus.isBlank() || visibleStatus.equals("visible", ignoreCase = true)

    fun toDomainOrNull(): ContentTreeItem? {
        val safeGlobalId = globalId.trim()
        if (!isVisible || safeGlobalId.isBlank()) return null
        return ContentTreeItem(
            id = id,
            globalId = safeGlobalId,
            contentKind = contentKind,
            title = title.ifBlank { safeGlobalId },
            thumbnailUrl = thumbnailURL,
            watchUrl = watchURL,
            treeUrl = treeURL,
            logoUrl = logoURL,
            userId = userId,
        )
    }
}

fun CommonsRelativesRootDto.toDomain(): ContentTreeRelatives {
    val payload = data ?: return ContentTreeRelatives()
    return ContentTreeRelatives(
        parentsTotal = payload.parents.total.coerceAtLeast(0),
        parents = payload.parents.contents.mapNotNull { it.toDomainOrNull() },
        childrenTotal = payload.children.total.coerceAtLeast(0),
        children = payload.children.contents.mapNotNull { it.toDomainOrNull() },
    )
}

fun CommonsBucketDto.toDomainPage(offset: Int): ContentTreePage {
    val mapped = contents.mapNotNull { it.toDomainOrNull() }
    val rawNextOffset = offset + contents.size
    val safeTotal = total.coerceAtLeast(offset + mapped.size)
    val hasMore = contents.isNotEmpty() && rawNextOffset < total
    return ContentTreePage(
        total = safeTotal,
        items = mapped,
        hasMore = hasMore,
        nextOffset = rawNextOffset,
    )
}
