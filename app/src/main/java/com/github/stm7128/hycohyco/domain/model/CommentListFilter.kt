package com.github.stm7128.hycohyco.domain.model

enum class CommentSortOrder(val label: String, internal val comparator: Comparator<CommentItem>) {
    VPOS_ASC("再生順", compareBy({ it.vposMs }, { it.no })),
    NICORU_DESC("ニコる順", compareByDescending<CommentItem> { it.nicoruCount }.thenBy { it.vposMs }.thenBy { it.no }),
    NO_DESC("新着順", compareByDescending<CommentItem> { it.no }.thenBy { it.vposMs })
}

data class CommentListFilterOption(
    val sortOrder: CommentSortOrder = CommentSortOrder.VPOS_ASC,
    val searchQuery: String = "",
    val onlyMyComments: Boolean = false,
    val onlyOwnerComments: Boolean = false,
) {
    val isFilteringOrSorting: Boolean
        get() = sortOrder != CommentSortOrder.VPOS_ASC ||
            searchQuery.isNotBlank() ||
            onlyMyComments ||
            onlyOwnerComments
}

object CommentListFilter {
    fun apply(ngFilteredComments: List<CommentItem>, option: CommentListFilterOption): List<CommentItem> {
        val query = option.searchQuery.trim()
        val matches = if (option.onlyMyComments || option.onlyOwnerComments || query.isNotEmpty()) {
            ngFilteredComments.filter {
                (!option.onlyMyComments || it.isMyComment) &&
                    (!option.onlyOwnerComments || it.fork == CommentFork.OWNER) &&
                    it.body.contains(query, ignoreCase = true)
            }
        } else {
            ngFilteredComments
        }
        return matches.sortedWith(option.sortOrder.comparator)
    }
}

fun canAutoScrollComments(option: CommentListFilterOption): Boolean = !option.isFilteringOrSorting

fun resolveCurrentPlayingCommentId(
    displayComments: List<CommentItem>,
    currentPositionMs: Long,
    option: CommentListFilterOption
): String? {
    if (option.sortOrder != CommentSortOrder.VPOS_ASC) return null
    return displayComments.lastOrNull { it.vposMs <= currentPositionMs }?.id
}
