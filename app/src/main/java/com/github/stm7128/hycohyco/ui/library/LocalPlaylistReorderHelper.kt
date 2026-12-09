package com.github.stm7128.hycohyco.ui.library

import com.github.stm7128.hycohyco.domain.model.PlaylistVideoItem

internal fun movePlaylistItem(items: List<PlaylistVideoItem>, fromIndex: Int, toIndex: Int): List<PlaylistVideoItem> {
    if (fromIndex !in items.indices || toIndex !in items.indices || fromIndex == toIndex) return items
    val reordered = items.toMutableList()
    val movedItem = reordered.removeAt(fromIndex)
    reordered.add(toIndex, movedItem)
    return reordered.mapIndexed { index, item -> item.copy(orderIndex = index) }
}
