package com.github.stm7128.hycohyco.ui.settings

import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import com.github.stm7128.hycohyco.domain.model.HomeMode

internal fun fakeHomeTabLayoutInfo(
    order: List<HomeMode>,
    itemHeight: Int,
    spacing: Int,
    viewportStartOffset: Int = 0,
): LazyListLayoutInfo {
    val items = order.mapIndexed { index, mode ->
        fakeHomeTabItem(index, mode.name, offset = index * (itemHeight + spacing), size = itemHeight)
    }
    return customHomeTabLayoutInfo(
        items = items,
        viewportStart = viewportStartOffset,
        viewportEnd = order.size * (itemHeight + spacing) + viewportStartOffset,
        total = order.size,
    )
}

internal fun customHomeTabLayoutInfo(
    items: List<LazyListItemInfo>,
    viewportStart: Int = 0,
    viewportEnd: Int,
    total: Int,
): LazyListLayoutInfo = object : LazyListLayoutInfo {
    override val visibleItemsInfo: List<LazyListItemInfo> = items
    override val viewportStartOffset: Int = viewportStart
    override val viewportEndOffset: Int = viewportEnd
    override val totalItemsCount: Int = total
}

internal fun fakeHomeTabItem(index: Int, key: Any, offset: Int, size: Int): LazyListItemInfo =
    object : LazyListItemInfo {
        override val index: Int = index
        override val key: Any = key
        override val offset: Int = offset
        override val size: Int = size
        override val contentType: Any? = null
    }
