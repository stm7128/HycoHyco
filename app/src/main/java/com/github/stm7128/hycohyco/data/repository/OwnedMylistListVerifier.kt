package com.github.stm7128.hycohyco.data.repository

import com.github.stm7128.hycohyco.data.api.NicoCollectionPageApi
import com.github.stm7128.hycohyco.domain.model.CloudMylist
import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import com.github.stm7128.hycohyco.domain.util.suspendRunCatching

internal class OwnedMylistListIncompleteException :
    IllegalStateException("所有マイリスト一覧の完全性を確認できませんでした")

/**
 * 所有マイリスト一覧 (`/v1/users/me/mylists`) を最大 50 件/ページで最後まで取得し、
 * 総数整合性・不正 ID・重複・早期終了・上限超過を検証する補助処理。
 */
internal suspend fun fetchOwnedMylistsVerified(
    pageApi: NicoCollectionPageApi,
    requireCompleteTotal: Boolean,
    sessionGeneration: Long = 0L,
    verifyCookie: suspend () -> String,
): Result<List<CloudMylist>> = suspendRunCatching {
    val all = mutableListOf<CloudMylist>()
    val seenIds = HashSet<Long>()
    var expectedTotal: Int? = null
    var consumedRaw = 0
    var page = 1
    while (page <= CollectionPageLoader.DEFAULT_MAX_PAGES) {
        val cookie = verifyCookie()
        val result = pageApi.fetchOwnedMylistsPage(
            userSessionCookie = cookie,
            page = page,
            pageSize = NicoCollectionPageApi.OWNED_MYLIST_LIST_PAGE_SIZE,
            sessionGeneration = sessionGeneration,
        ).getOrThrow()

        if (requireCompleteTotal) {
            val total = result.totalCount ?: throw OwnedMylistListIncompleteException()
            if (expectedTotal == null) {
                expectedTotal = total
            } else if (expectedTotal != total) {
                throw OwnedMylistListIncompleteException()
            }
            if (result.mylists.size != result.rawItemCount) {
                throw OwnedMylistListIncompleteException()
            }
            for (mylist in result.mylists) {
                if (!seenIds.add(mylist.id)) throw OwnedMylistListIncompleteException()
            }
            consumedRaw += result.rawItemCount
            if (result.hasNext == true && (result.rawItemCount == 0 || consumedRaw >= total)) {
                throw OwnedMylistListIncompleteException()
            }
            if (result.hasNext == false && consumedRaw < total) {
                throw OwnedMylistListIncompleteException()
            }
            if (result.hasNext == null && result.rawItemCount == 0 && consumedRaw < total) {
                throw OwnedMylistListIncompleteException()
            }
            val shouldContinue = result.hasNext ?: (consumedRaw < total)
            all.addAll(result.mylists)
            if (!shouldContinue) {
                if (consumedRaw != total || seenIds.size != total || all.size != total) {
                    throw OwnedMylistListIncompleteException()
                }
                return@suspendRunCatching all
            }
        } else {
            all.addAll(result.mylists)
            consumedRaw += result.rawItemCount
            val total = result.totalCount ?: return@suspendRunCatching all
            if (result.hasNext == false || consumedRaw >= total || result.rawItemCount == 0) {
                return@suspendRunCatching all
            }
        }
        page++
    }
    throw OwnedMylistListIncompleteException()
}
