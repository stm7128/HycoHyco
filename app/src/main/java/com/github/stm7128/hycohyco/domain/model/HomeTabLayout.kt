package com.github.stm7128.hycohyco.domain.model

/**
 * ホーム上部タブの表示順・非表示集合・有効な起動先を表す純粋 Kotlin ドメインモデル。
 *
 * 保存や並び替えの識別子には表示名や ordinal ではなく [HomeMode.name] を固定 ID として使用する。
 *
 * @property orderedModes 非表示を含む全5タブの並び順
 * @property hiddenModes 非表示に設定されたタブの集合（全5件の同時非表示は許容しない）
 * @property defaultHomeMode 表示中のタブから解決された有効な起動先
 */
data class HomeTabLayout(
    val orderedModes: List<HomeMode> = DEFAULT_ORDER,
    val hiddenModes: Set<HomeMode> = emptySet(),
    val defaultHomeMode: HomeMode = DEFAULT_STARTUP_MODE,
) {
    /** 現在の表示順を保った表示対象タブ一覧（最低1件）。 */
    val visibleModes: List<HomeMode>
        get() = orderedModes.filterNot { it in hiddenModes }

    /** 指定したタブが現在表示対象であるかを返す。 */
    fun isVisible(mode: HomeMode): Boolean = mode !in hiddenModes

    /** 指定したタブを非表示へ切り替えられるか（最後の1件ではないか）を返す。 */
    fun canHide(mode: HomeMode): Boolean = mode !in hiddenModes && visibleModes.size > 1

    /** 指定したタブを1つ上へ移動できるかを返す。 */
    fun canMoveUp(mode: HomeMode): Boolean = orderedModes.indexOf(mode) > 0

    /** 指定したタブを1つ下へ移動できるかを返す。 */
    fun canMoveDown(mode: HomeMode): Boolean {
        val index = orderedModes.indexOf(mode)
        return index in 0 until orderedModes.lastIndex
    }

    /**
     * 指定したタブを [toIndex] の位置へ移動したレイアウトを返す。
     *
     * ドラッグと上下移動ボタンの双方がこの共通移動規則を用いる。
     */
    fun moveMode(
        target: HomeMode,
        toIndex: Int,
        preferredDefaultHomeMode: HomeMode = defaultHomeMode,
    ): HomeTabLayout {
        val reordered = reorderModes(orderedModes = orderedModes, target = target, toIndex = toIndex)
        return resolve(
            orderedModes = reordered,
            hiddenModes = hiddenModes,
            defaultHomeMode = preferredDefaultHomeMode,
        )
    }

    /** 指定したタブを1段上へ移動したレイアウトを返す。 */
    fun moveUp(
        target: HomeMode,
        preferredDefaultHomeMode: HomeMode = defaultHomeMode,
    ): HomeTabLayout {
        val index = orderedModes.indexOf(target)
        if (index <= 0) return this
        return moveMode(target, index - 1, preferredDefaultHomeMode)
    }

    /** 指定したタブを1段下へ移動したレイアウトを返す。 */
    fun moveDown(
        target: HomeMode,
        preferredDefaultHomeMode: HomeMode = defaultHomeMode,
    ): HomeTabLayout {
        val index = orderedModes.indexOf(target)
        if (index < 0 || index >= orderedModes.lastIndex) return this
        return moveMode(target, index + 1, preferredDefaultHomeMode)
    }

    /**
     * 指定したタブの表示状態を切り替えたレイアウトを返す。
     *
     * 最後の1件を非表示にする操作は無視する。
     */
    fun setVisibility(
        target: HomeMode,
        visible: Boolean,
        preferredDefaultHomeMode: HomeMode = defaultHomeMode,
    ): HomeTabLayout {
        if (!visible && !canHide(target)) {
            return this
        }
        val nextHidden = if (visible) hiddenModes - target else hiddenModes + target
        return resolve(
            orderedModes = orderedModes,
            hiddenModes = nextHidden,
            defaultHomeMode = preferredDefaultHomeMode,
        )
    }

    /**
     * 並び順と全表示だけを初期状態へ戻し、意図された起動先は維持する。
     */
    fun resetOrderAndVisibility(
        preferredDefaultHomeMode: HomeMode = defaultHomeMode,
    ): HomeTabLayout {
        return resolve(
            orderedModes = DEFAULT_ORDER,
            hiddenModes = emptySet(),
            defaultHomeMode = preferredDefaultHomeMode,
        )
    }

    /**
     * 現在閲覧中のタブが新しい表示列に残っていれば維持し、消えていれば有効な起動先を返す。
     */
    fun resolveSelectedMode(currentMode: HomeMode?): HomeMode {
        val visible = visibleModes
        return if (currentMode != null && currentMode in visible) {
            currentMode
        } else {
            defaultHomeMode
        }
    }

    /** 保存形式向けの順序文字列を返す。 */
    fun encodeOrder(): String = encodeOrder(orderedModes)

    /** 保存形式向けの非表示識別子集合を返す。 */
    fun encodeHiddenModes(): Set<String> = encodeHiddenModes(hiddenModes)

    companion object {
        /** 既定のホームタブ順序（おすすめ / ランキング / フォロー新着 / ショート / タグ）。 */
        val DEFAULT_ORDER: List<HomeMode> = HomeMode.entries

        /** 未設定時・未知起動先時の既定起動タブ。 */
        val DEFAULT_STARTUP_MODE: HomeMode = HomeMode.RANKING

        /** 順序永続化時の区切り文字。 */
        const val ORDER_STORAGE_DELIMITER = ","

        /**
         * 任意の順序・非表示集合・起動先候補を正規化し、不変条件を満たす [HomeTabLayout] を返す。
         */
        fun resolve(
            orderedModes: List<HomeMode> = DEFAULT_ORDER,
            hiddenModes: Set<HomeMode> = emptySet(),
            defaultHomeMode: HomeMode = DEFAULT_STARTUP_MODE,
        ): HomeTabLayout {
            val normalizedOrder = normalizeOrder(orderedModes)
            val normalizedHidden = if (normalizedOrder.all { it in hiddenModes }) {
                emptySet()
            } else {
                hiddenModes.toSet()
            }
            val visible = normalizedOrder.filterNot { it in normalizedHidden }
            val resolvedDefault = if (defaultHomeMode in visible) {
                defaultHomeMode
            } else {
                visible.first()
            }
            return HomeTabLayout(
                orderedModes = normalizedOrder,
                hiddenModes = normalizedHidden,
                defaultHomeMode = resolvedDefault,
            )
        }

        /**
         * 永続化された区切り文字列・文字列集合・起動先名から厳密に正規化する。
         */
        fun resolveFromStorage(
            orderedModeNames: String?,
            hiddenModeNames: Set<String>?,
            defaultHomeModeName: String?,
        ): HomeTabLayout {
            val orderIds = orderedModeNames
                ?.split(ORDER_STORAGE_DELIMITER)
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
            return resolveFromIds(
                orderedModeNames = orderIds,
                hiddenModeNames = hiddenModeNames,
                defaultHomeModeName = defaultHomeModeName,
            )
        }

        /**
         * 文字列 ID のリスト・集合・起動先名から厳密に正規化する。
         *
         * 要素ごとに [HomeMode.fromName] を使うと未知値が [HomeMode.RANKING] に化けるため、
         * [HomeMode.fromNameOrNull] で厳密解析して未知値を無視する。
         */
        fun resolveFromIds(
            orderedModeNames: List<String>?,
            hiddenModeNames: Set<String>?,
            defaultHomeModeName: String?,
        ): HomeTabLayout {
            val parsedOrder = normalizeOrderIds(orderedModeNames)
            val parsedHidden = parseHiddenIds(hiddenModeNames)
            val parsedDefault = HomeMode.fromNameOrNull(defaultHomeModeName?.trim())
                ?: DEFAULT_STARTUP_MODE
            return resolve(
                orderedModes = parsedOrder,
                hiddenModes = parsedHidden,
                defaultHomeMode = parsedDefault,
            )
        }

        /**
         * 文字列 ID リストを厳密解析し、不明 ID 無視・重複先勝ち・欠損末尾補完を行う。
         */
        fun normalizeOrderIds(orderedModeNames: List<String>?): List<HomeMode> {
            val parsed = orderedModeNames.orEmpty().mapNotNull { HomeMode.fromNameOrNull(it.trim()) }
            return normalizeOrder(parsed)
        }

        /**
         * 順序リストを重複先勝ち・欠損既定順末尾補完で正規化する。
         */
        fun normalizeOrder(orderedModes: List<HomeMode>): List<HomeMode> {
            val seen = LinkedHashSet<HomeMode>(DEFAULT_ORDER.size)
            for (mode in orderedModes) {
                seen.add(mode)
            }
            for (mode in DEFAULT_ORDER) {
                seen.add(mode)
            }
            return seen.toList()
        }

        /**
         * 非表示文字列 ID 集合を厳密解析し、未知 ID を無視して返す。
         */
        fun parseHiddenIds(hiddenModeNames: Set<String>?): Set<HomeMode> {
            return hiddenModeNames
                .orEmpty()
                .mapNotNullTo(LinkedHashSet()) { HomeMode.fromNameOrNull(it.trim()) }
        }

        /**
         * 現在の全順序から [target] を取り除き、最終位置 [toIndex] に挿入した新しい順序を返す。
         */
        fun reorderModes(
            orderedModes: List<HomeMode>,
            target: HomeMode,
            toIndex: Int,
        ): List<HomeMode> {
            val normalized = normalizeOrder(orderedModes)
            val remaining = normalized.filterNot { it == target }.toMutableList()
            val clampedIndex = toIndex.coerceIn(0, remaining.size)
            remaining.add(clampedIndex, target)
            return remaining.toList()
        }

        /** 順序リストを区切り文字付き ID 文字列へ変換する。 */
        fun encodeOrder(orderedModes: List<HomeMode>): String {
            return normalizeOrder(orderedModes).joinToString(ORDER_STORAGE_DELIMITER) { it.name }
        }

        /** 非表示集合を ID 文字列集合へ変換する。 */
        fun encodeHiddenModes(hiddenModes: Set<HomeMode>): Set<String> {
            return hiddenModes.mapTo(LinkedHashSet()) { it.name }
        }
    }
}
