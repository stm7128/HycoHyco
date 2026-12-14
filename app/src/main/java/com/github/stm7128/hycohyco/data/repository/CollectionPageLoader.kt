package com.github.stm7128.hycohyco.data.repository

import com.github.stm7128.hycohyco.data.api.CollectionRawItem
import com.github.stm7128.hycohyco.data.api.CollectionRawPage
import com.github.stm7128.hycohyco.domain.model.CollectionMetadata
import com.github.stm7128.hycohyco.domain.model.CollectionVideoAvailability
import com.github.stm7128.hycohyco.domain.model.CollectionVideoEntry
import com.github.stm7128.hycohyco.domain.model.LoadedVideoCollection
import com.github.stm7128.hycohyco.domain.model.VideoCollectionTarget
import com.github.stm7128.hycohyco.domain.model.VideoSortOrder
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.util.suspendRunCatching
import kotlin.coroutines.cancellation.CancellationException

/**
 * 複数ページ取得で終端不整合・循環・安全上限超過を検出した場合の例外。
 */
class CollectionPagingException(message: String) : IllegalStateException(message)

/**
 * コレクション（あとで見る・マイリスト・シリーズ）を直列で全ページ取得し、
 * 重複排除・欠損除外・終端整合性検証・安全上限判定を行う共通ローダー。
 */
internal object CollectionPageLoader {
    const val DEFAULT_PAGE_SIZE = 100
    const val DEFAULT_MAX_PAGES = 100

    /**
     * ページ指定 API を 1 ページ目から終端まで直列取得して [LoadedVideoCollection] を構築する。
     */
    suspend fun loadPaged(
        target: VideoCollectionTarget,
        requestedSortOrder: VideoSortOrder,
        appliedSortOrder: VideoSortOrder,
        availableSortOrders: List<VideoSortOrder>,
        deduplicateByItemId: Boolean,
        allowDeletedManagement: Boolean = false,
        pageSize: Int = DEFAULT_PAGE_SIZE,
        maxPages: Int = DEFAULT_MAX_PAGES,
        firstPageResult: Result<CollectionRawPage>? = null,
        fetchPage: suspend (page: Int, pageSize: Int) -> Result<CollectionRawPage>,
    ): Result<LoadedVideoCollection> = suspendRunCatching {
        val accumulator = RowAccumulator(
            deduplicateByItemId = deduplicateByItemId,
            allowDeletedManagement = allowDeletedManagement,
        )
        val seenPageSignatures = HashSet<List<Pair<Long?, String>>>()
        var consumedRawCount = 0
        var latestMetadata: CollectionMetadata? = null
        var latestTotalCount: Int? = null
        var latestHasInvisible = false
        var page = 1

        while (true) {
            val rawPage = try {
                if (page == 1 && firstPageResult != null) {
                    firstPageResult.getOrThrow()
                } else {
                    fetchPage(page, pageSize).getOrThrow()
                }
            } catch (e: CancellationException) {
                throw e
            }

            if (latestMetadata == null) {
                latestMetadata = rawPage.metadata
            }
            if (rawPage.totalCount != null) {
                latestTotalCount = rawPage.totalCount
            }
            latestHasInvisible = latestHasInvisible || rawPage.hasInvisibleItems
            consumedRawCount += rawPage.rawItemCount

            if (rawPage.hasNext == true && rawPage.rawItemCount == 0) {
                throw CollectionPagingException("空のページが返されたため取得を中断しました（page=$page）")
            }

            if (rawPage.rawItemCount > 0) {
                val signature = rawPage.items.map { it.cloudItemId to it.video?.contentId.orEmpty() }
                if (!seenPageSignatures.add(signature)) {
                    throw CollectionPagingException("同じページが繰り返し返されたため取得を中断しました（page=$page）")
                }
            }

            accumulator.addAll(rawPage.items)

            val pageTotal = rawPage.totalCount
            if (pageTotal != null) {
                if (rawPage.hasNext == true && consumedRawCount >= pageTotal) {
                    throw CollectionPagingException("総数到達後も続きが示されたため取得を中断しました（page=$page）")
                }
                if (rawPage.hasNext == false && consumedRawCount < pageTotal && !rawPage.hasInvisibleItems) {
                    throw CollectionPagingException(
                        "総数（${pageTotal}件）に対して受信件数（${consumedRawCount}件）が不足しています"
                    )
                }
                if (rawPage.hasNext == null && rawPage.rawItemCount == 0 && consumedRawCount < pageTotal) {
                    throw CollectionPagingException(
                        "空のページが返され総数（${pageTotal}件）に到達できませんでした（page=$page）"
                    )
                }
            }

            val shouldContinue = when {
                rawPage.hasNext != null -> rawPage.hasNext
                pageTotal != null -> consumedRawCount < pageTotal
                else -> rawPage.rawItemCount >= pageSize
            }
            if (!shouldContinue) break
            if (page >= maxPages) {
                throw CollectionPagingException("取得上限（${maxPages}ページ）に達したため取得を中断しました")
            }
            page++
        }

        finalizeCollection(
            target = target,
            metadata = requireNotNull(latestMetadata),
            accumulator = accumulator,
            requestedSortOrder = requestedSortOrder,
            appliedSortOrder = appliedSortOrder,
            availableSortOrders = availableSortOrders,
            totalCount = latestTotalCount,
            hasInvisibleItems = latestHasInvisible,
        )
    }

    /**
     * シリーズを指定なし一括取得から開始し、全件未達または総数欠損時は
     * 最初の結果を破棄して `page=1 / pageSize=100` 方式へ切り替えて取得する。
     */
    suspend fun loadSeries(
        target: VideoCollectionTarget.Series,
        requestedSortOrder: VideoSortOrder,
        appliedSortOrder: VideoSortOrder,
        availableSortOrders: List<VideoSortOrder>,
        pageSize: Int = DEFAULT_PAGE_SIZE,
        maxPages: Int = DEFAULT_MAX_PAGES,
        fetchUnpaged: suspend () -> Result<CollectionRawPage>,
        fetchPaged: suspend (page: Int, pageSize: Int) -> Result<CollectionRawPage>,
    ): Result<LoadedVideoCollection> = suspendRunCatching {
        val unpaged = try {
            fetchUnpaged().getOrThrow()
        } catch (e: CancellationException) {
            throw e
        }

        val total = unpaged.totalCount
        if (total != null && unpaged.rawItemCount >= total) {
            val accumulator = RowAccumulator(
                deduplicateByItemId = false,
                allowDeletedManagement = false,
            )
            accumulator.addAll(unpaged.items)
            return@suspendRunCatching finalizeCollection(
                target = target,
                metadata = unpaged.metadata,
                accumulator = accumulator,
                requestedSortOrder = requestedSortOrder,
                appliedSortOrder = appliedSortOrder,
                availableSortOrders = availableSortOrders,
                totalCount = total,
                hasInvisibleItems = unpaged.hasInvisibleItems,
            )
        }

        loadPaged(
            target = target,
            requestedSortOrder = requestedSortOrder,
            appliedSortOrder = appliedSortOrder,
            availableSortOrders = availableSortOrders,
            deduplicateByItemId = false,
            pageSize = pageSize,
            maxPages = maxPages,
            fetchPage = fetchPaged,
        ).getOrThrow()
    }

    private fun finalizeCollection(
        target: VideoCollectionTarget,
        metadata: CollectionMetadata,
        accumulator: RowAccumulator,
        requestedSortOrder: VideoSortOrder,
        appliedSortOrder: VideoSortOrder,
        availableSortOrders: List<VideoSortOrder>,
        totalCount: Int?,
        hasInvisibleItems: Boolean,
    ): LoadedVideoCollection {
        val entries = accumulator.buildEntries()
        val videos = entries.filter { it.isPlayable }.map { it.video }
        val accountedCount = entries.size + accumulator.excludedCount
        if (totalCount != null && !hasInvisibleItems && accountedCount < totalCount) {
            throw CollectionPagingException(
                "一部の動画を取得できなかったため、先頭から再読み込みしてください（取得 ${accountedCount} 件 / 全 ${totalCount} 件）"
            )
        }
        return LoadedVideoCollection(
            target = target,
            metadata = metadata,
            videos = videos,
            entries = entries,
            requestedSortOrder = requestedSortOrder,
            appliedSortOrder = appliedSortOrder,
            availableSortOrders = availableSortOrders,
            totalCount = totalCount,
            excludedCount = accumulator.excludedCount,
        )
    }

    private class RowAccumulator(
        private val deduplicateByItemId: Boolean,
        private val allowDeletedManagement: Boolean,
    ) {
        private val entries = ArrayList<CollectionVideoEntry?>()
        private val seenItemIds = HashSet<Long>()
        private val contentIdsWithPositiveItemId = HashSet<String>()
        private val missingItemIdIndexByContentId = HashMap<String, Int>()
        private val excludedMissingItemDeletedContentIds = HashSet<String>()
        private val seenContentIds = HashSet<String>()
        var excludedCount: Int = 0
            private set

        fun addAll(items: List<CollectionRawItem>) {
            for (item in items) {
                val video = item.video
                val contentId = video?.contentId.orEmpty()
                val itemId = item.cloudItemId?.takeIf { it > 0L }
                if (video == null || contentId.isBlank()) {
                    if (!deduplicateByItemId || itemId == null || seenItemIds.add(itemId)) {
                        excludedCount++
                    }
                    continue
                }
                if (!deduplicateByItemId) {
                    if (seenContentIds.add(contentId)) {
                        if (item.isDeleted) excludedCount++ else entries.add(entryOf(video, null))
                    }
                    continue
                }

                if (itemId != null) {
                    if (!seenItemIds.add(itemId)) continue
                    if (item.isDeleted) {
                        if (allowDeletedManagement) {
                            entries.add(entryOf(video, itemId, CollectionVideoAvailability.DELETED))
                        } else {
                            excludedCount++
                        }
                        continue
                    }
                    contentIdsWithPositiveItemId.add(contentId)
                    missingItemIdIndexByContentId.remove(contentId)?.let { entries[it] = null }
                    entries.add(entryOf(video, itemId))
                } else {
                    if (item.isDeleted) {
                        if (contentId !in contentIdsWithPositiveItemId &&
                            contentId !in missingItemIdIndexByContentId &&
                            excludedMissingItemDeletedContentIds.add(contentId)
                        ) {
                            excludedCount++
                        }
                        continue
                    }
                    if (contentId in contentIdsWithPositiveItemId || contentId in missingItemIdIndexByContentId) continue
                    missingItemIdIndexByContentId[contentId] = entries.size
                    entries.add(entryOf(video, null))
                }
            }
        }

        private fun entryOf(
            video: VideoSummary,
            itemId: Long?,
            availability: CollectionVideoAvailability = CollectionVideoAvailability.AVAILABLE,
        ) = CollectionVideoEntry(
            video = video.copy(cloudItemId = itemId),
            cloudItemId = itemId,
            availability = availability,
        )

        fun buildEntries(): List<CollectionVideoEntry> = entries.filterNotNull()
    }
}
