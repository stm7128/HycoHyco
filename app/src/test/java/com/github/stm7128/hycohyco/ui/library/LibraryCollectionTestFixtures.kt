package com.github.stm7128.hycohyco.ui.library

import com.github.stm7128.hycohyco.domain.model.CloudMylist
import com.github.stm7128.hycohyco.domain.model.CloudMylistAccessScope
import com.github.stm7128.hycohyco.domain.model.CollectionMetadata
import com.github.stm7128.hycohyco.domain.model.LoadedVideoCollection
import com.github.stm7128.hycohyco.domain.model.UserSeries
import com.github.stm7128.hycohyco.domain.model.VideoCollectionTarget
import com.github.stm7128.hycohyco.domain.model.VideoSortOrder
import com.github.stm7128.hycohyco.domain.model.VideoSummary

internal fun testWatchLaterCollection(
    videos: List<VideoSummary> = emptyList(),
    sortOrder: VideoSortOrder = VideoSortOrder.ADDED_AT_DESC,
    excludedCount: Int = 0,
): LoadedVideoCollection = LoadedVideoCollection(
    target = VideoCollectionTarget.WatchLater,
    metadata = CollectionMetadata.WatchLater,
    videos = videos,
    requestedSortOrder = sortOrder,
    appliedSortOrder = sortOrder,
    availableSortOrders = VideoSortOrder.MYLIST_SORT_ORDERS,
    totalCount = videos.size,
    excludedCount = excludedCount,
)

internal fun testMylistCollection(
    mylistId: Long,
    videos: List<VideoSummary> = emptyList(),
    scope: CloudMylistAccessScope = CloudMylistAccessScope.OWNED,
    isPublic: Boolean = false,
    isPublicKnown: Boolean = true,
    sortOrder: VideoSortOrder = VideoSortOrder.ADDED_AT_DESC,
    excludedCount: Int = 0,
): LoadedVideoCollection = LoadedVideoCollection(
    target = VideoCollectionTarget.Mylist(mylistId, scope),
    metadata = CollectionMetadata.Mylist(
        mylist = CloudMylist(id = mylistId, name = "mylist-$mylistId", isPublic = isPublic, itemsCount = videos.size),
        isOwned = scope == CloudMylistAccessScope.OWNED,
        isPublicKnown = isPublicKnown,
        defaultSortOrder = VideoSortOrder.ADDED_AT_DESC,
    ),
    videos = videos,
    requestedSortOrder = sortOrder,
    appliedSortOrder = sortOrder,
    availableSortOrders = VideoSortOrder.MYLIST_SORT_ORDERS,
    totalCount = videos.size,
    excludedCount = excludedCount,
)

internal fun testSeriesCollection(
    seriesId: Long,
    videos: List<VideoSummary> = emptyList(),
    sortOrder: VideoSortOrder = VideoSortOrder.REGISTERED_AT_ASC,
): LoadedVideoCollection = LoadedVideoCollection(
    target = VideoCollectionTarget.Series(seriesId),
    metadata = CollectionMetadata.Series(
        series = UserSeries(id = seriesId, title = "series-$seriesId", itemsCount = videos.size),
    ),
    videos = videos,
    requestedSortOrder = sortOrder,
    appliedSortOrder = sortOrder,
    availableSortOrders = VideoSortOrder.SERIES_SORT_ORDERS,
    totalCount = videos.size,
)
