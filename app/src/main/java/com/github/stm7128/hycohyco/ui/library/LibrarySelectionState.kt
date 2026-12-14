package com.github.stm7128.hycohyco.ui.library

/** ライブラリ選択一括操作の対象画面種別。 */
enum class LibrarySelectionScope {
    DOWNLOADS,
    LOCAL_HISTORY,
    LOCAL_PLAYLISTS,
    LOCAL_PLAYLIST_DETAIL,
    WATCH_LATER,
    CLOUD_MYLIST_LIST,
    CLOUD_MYLIST_DETAIL,
    CLOUD_WATCH_HISTORY,
    CLOUD_LIKE_HISTORY,
    CLOUD_NICORU_ACTIVE,
}

/**
 * ライブラリ各画面で共有する不変選択状態。
 *
 * 常に `selectedKeys ⊆ visibleKeys` を維持し、表示中集合が空になった場合は選択モードを終了する。
 */
data class LibrarySelectionState(
    val isActive: Boolean = false,
    val scope: LibrarySelectionScope? = null,
    val detailId: String? = null,
    val selectedKeys: Set<String> = emptySet(),
    val isBusy: Boolean = false,
) {
    /** 指定したスコープと表示中キー集合で選択モードを開始する。表示中が空なら非アクティブを維持する。 */
    fun enter(
        scope: LibrarySelectionScope,
        visibleKeys: Set<String>,
        detailId: String? = null,
        initialKey: String? = null,
    ): LibrarySelectionState {
        if (visibleKeys.isEmpty()) return LibrarySelectionState()
        val initialSelection = if (initialKey != null && initialKey in visibleKeys) {
            setOf(initialKey)
        } else {
            emptySet()
        }
        return LibrarySelectionState(
            isActive = true,
            scope = scope,
            detailId = detailId,
            selectedKeys = initialSelection,
            isBusy = false,
        )
    }

    /** 選択モードを終了し、選択キーを破棄する。 */
    fun exit(): LibrarySelectionState = LibrarySelectionState()

    /** 表示中キーに含まれる要素のみ選択状態を反転する。 */
    fun toggle(key: String, visibleKeys: Set<String>): LibrarySelectionState {
        if (!isActive || isBusy) return this
        if (visibleKeys.isEmpty()) return exit()
        val pruned = selectedKeys.intersect(visibleKeys)
        if (key !in visibleKeys) return copy(selectedKeys = pruned)
        val next = if (key in pruned) pruned - key else pruned + key
        return copy(selectedKeys = next)
    }

    /** 表示中の全キーを選択、または既に全選択中なら全解除する。 */
    fun selectAllOrClear(visibleKeys: Set<String>): LibrarySelectionState {
        if (!isActive || isBusy) return this
        if (visibleKeys.isEmpty()) return exit()
        val currentEffective = selectedKeys.intersect(visibleKeys)
        val next = if (currentEffective == visibleKeys) emptySet() else visibleKeys
        return copy(selectedKeys = next)
    }

    /** 絞り込み・一覧変化に追従して不可視キーを除去し、空集合時は選択モードを終了する。 */
    fun prune(visibleKeys: Set<String>): LibrarySelectionState {
        if (!isActive || isBusy) return this
        if (visibleKeys.isEmpty()) return exit()
        val next = selectedKeys.intersect(visibleKeys)
        return if (next == selectedKeys) this else copy(selectedKeys = next)
    }

    /** 現在表示中の項目に限定された実効選択キー集合を返す。 */
    fun effectiveSelected(visibleKeys: Set<String>): Set<String> =
        if (isActive) selectedKeys.intersect(visibleKeys) else emptySet()
}

/** 選択中ダウンロードの確定対象がダイアログ表示中に変化したか判定する。 */
internal fun hasSelectionTargetsChanged(
    snapshotKeys: List<String>,
    latestKeys: List<String>,
): Boolean = snapshotKeys != latestKeys

/** クラウド側の選択スコープ（アカウント切替時に強制解除すべき対象）か判定する。 */
internal fun LibrarySelectionScope?.isCloudSelectionScope(): Boolean = when (this) {
    LibrarySelectionScope.WATCH_LATER,
    LibrarySelectionScope.CLOUD_MYLIST_LIST,
    LibrarySelectionScope.CLOUD_MYLIST_DETAIL,
    LibrarySelectionScope.CLOUD_WATCH_HISTORY,
    LibrarySelectionScope.CLOUD_LIKE_HISTORY,
    LibrarySelectionScope.CLOUD_NICORU_ACTIVE,
    -> true
    LibrarySelectionScope.DOWNLOADS,
    LibrarySelectionScope.LOCAL_HISTORY,
    LibrarySelectionScope.LOCAL_PLAYLISTS,
    LibrarySelectionScope.LOCAL_PLAYLIST_DETAIL,
    null,
    -> false
}

/** クラウド画面（非所有マイリスト・ニコられた履歴の選択拒否）で一括選択を開始できるか判定する。 */
internal fun canStartCloudSelection(
    scope: LibrarySelectionScope,
    isOwnedCloudMylist: Boolean = true,
    isPassiveNicoru: Boolean = false,
): Boolean = when (scope) {
    LibrarySelectionScope.CLOUD_MYLIST_DETAIL -> isOwnedCloudMylist
    LibrarySelectionScope.CLOUD_NICORU_ACTIVE -> !isPassiveNicoru
    else -> true
}
