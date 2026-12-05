package com.github.stm7128.hycohyco.data.model

import com.github.stm7128.hycohyco.domain.model.OwnerProfile
import com.github.stm7128.hycohyco.domain.model.UserSearchPage
import kotlinx.serialization.Serializable

private const val CAS_DUMMY_ICON_URL = "https://example.com"

/**
 * ニコニコ公式 ユーザーキーワード検索 (api.cas.nicovideo.jp) レスポンス DTO
 */
@Serializable
data class CasUserSearchRootDto(
    val meta: CasMetaDto? = null,
    val data: CasUserDataDto? = null
)

@Serializable
data class CasMetaDto(
    val status: Int? = null,
    val totalCount: Int? = null
)

@Serializable
data class CasUserDataDto(
    val users: List<CasUserItemDto> = emptyList()
)

@Serializable
data class CasUserItemDto(
    val id: String = "",
    val nickname: String = "",
    val icons: CasUserIconsDto? = null,
    val description: String = "",
    val followerCount: Int = 0,
    val videoCount: Int = 0
)

@Serializable
data class CasUserIconsDto(
    val urls: Map<String, String> = emptyMap()
)

/**
 * ユーザー検索 DTO を 1 ページ分の結果へ変換する。
 *
 * 次ページ位置は不正 ID 除外前の生件数 (`data.users.size`) で進め、
 * `meta.totalCount` がある場合は総数との比較、無い場合は取得件数が `limit` に達したかで `hasMore` を判定する。
 */
fun CasUserSearchRootDto.toUserSearchPage(offset: Int, limit: Int): UserSearchPage {
    val rawCount = data?.users.orEmpty().size
    val nextOffset = offset + rawCount
    val total = meta?.totalCount
    val hasMore = rawCount > 0 && if (total != null) nextOffset < total else rawCount >= limit
    return UserSearchPage(
        users = toDomainProfiles(),
        hasMore = hasMore,
        nextOffset = nextOffset,
        totalCount = total
    )
}

/**
 * ユーザー検索 DTO をドメインモデル一覧へ変換する。
 * 不正 ID の要素を除外し、ダミー URL (`https://example.com`) しか無い場合は空文字にする。
 */
fun CasUserSearchRootDto.toDomainProfiles(): List<OwnerProfile> =
    data?.users.orEmpty().mapNotNull { item ->
        val uid = item.id.toLongOrNull()?.takeIf { it > 0L } ?: return@mapNotNull null
        val icon = item.icons?.urls?.get("150x150")?.takeIf { it.isNotBlank() }
            ?: item.icons?.urls?.get("50x50")?.takeIf { it.isNotBlank() && it != CAS_DUMMY_ICON_URL }
                .orEmpty()
        OwnerProfile(
            id = uid,
            nickname = item.nickname,
            description = item.description,
            iconUrl = icon,
            followerCount = item.followerCount.toLong().coerceAtLeast(0L)
        )
    }
