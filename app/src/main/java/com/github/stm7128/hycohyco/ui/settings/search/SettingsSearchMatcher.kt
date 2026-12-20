package com.github.stm7128.hycohyco.ui.settings.search

import java.text.Normalizer
import java.util.Locale

/**
 * 検索シートに表示する正規化済み検索結果1件。
 */
data class SettingsSearchResult(
    val key: String,
    val sourceId: SettingId?,
    val categoryId: SettingsCategoryId,
    val title: String,
    val categoryTitle: String,
    val target: SettingsSearchTarget,
    val availabilityNote: String? = null,
    val rank: Int = 0,
    val orderIndex: Int = 0,
)

private const val RANK_TITLE_EXACT = 0
private const val RANK_ALIAS_EXACT = 1
private const val RANK_TITLE_PREFIX = 2
private const val RANK_TITLE_CONTAINS = 3
private const val RANK_ALIAS_CONTAINS = 4
private const val RANK_CATEGORY_CONTAINS = 5

private val ALNUM_HYPHEN_REGEX = Regex("(?<=[a-z0-9])[\\-‐‑‒–—―−－](?=[a-z0-9])")
private val WHITESPACE_REGEX = Regex("\\s+")

/**
 * 設定検索用のテキスト正規化。
 * NFKC → 小文字化 → カタカナ→ひらがな（長音「ー」は保持）→ 英数字間ハイフン除去 → 空白正規化。
 */
fun normalizeSettingsSearchText(raw: String): String {
    if (raw.isEmpty()) return ""
    val nfkc = Normalizer.normalize(raw, Normalizer.Form.NFKC)
    val lowered = nfkc.lowercase(Locale.ROOT)
    val hiragana = buildString(lowered.length) {
        for (ch in lowered) {
            if (ch in '\u30A1'..'\u30F6') {
                append((ch.code - 0x60).toChar())
            } else {
                append(ch)
            }
        }
    }
    var withoutHyphens = hiragana
    while (true) {
        val next = ALNUM_HYPHEN_REGEX.replace(withoutHyphens, "")
        if (next == withoutHyphens) break
        withoutHyphens = next
    }
    return WHITESPACE_REGEX.replace(withoutHyphens.trim(), " ")
}

/**
 * クエリ文字列を空白で分割し、正規化済みトークン列を返す。
 */
fun tokenizeSettingsSearchQuery(raw: String): List<String> {
    val normalized = normalizeSettingsSearchText(raw)
    if (normalized.isEmpty()) return emptyList()
    return normalized.split(' ').filter { it.isNotEmpty() }
}

/**
 * 正規化済み索引を1回だけ生成して再利用するマッチャー。
 */
class SettingsSearchMatcher(
    entries: List<SettingsSearchEntry> = SettingsCatalog.entries,
) {
    private data class IndexedEntry(
        val entry: SettingsSearchEntry,
        val titleNorm: String,
        val aliasesNorm: List<String>,
        val categoryNorm: String,
    )

    private val indexedEntries: List<IndexedEntry> = entries.map { entry ->
        IndexedEntry(
            entry = entry,
            titleNorm = normalizeSettingsSearchText(entry.title),
            aliasesNorm = entry.aliases.map(::normalizeSettingsSearchText).filter { it.isNotEmpty() },
            categoryNorm = normalizeSettingsSearchText(entry.categoryTitle),
        )
    }

    /**
     * 検索語と表示条件から一致項目一覧を返す。空欄・空白のみの場合は空リストを返す。
     * 複数語は各語が項目名・別名・所属カテゴリ名のいずれかに部分一致する AND 検索。
     */
    fun search(
        query: String,
        context: SettingsAvailabilityContext,
    ): List<SettingsSearchResult> {
        val tokens = tokenizeSettingsSearchQuery(query)
        if (tokens.isEmpty()) return emptyList()

        val candidates = ArrayList<SettingsSearchResult>()
        val collapsedBestByKey = LinkedHashMap<String, SettingsSearchResult>()
        val seenItemIds = HashSet<SettingId>()

        for (indexed in indexedEntries) {
            val rank = matchRank(indexed, tokens) ?: continue
            val entry = indexed.entry
            if (!seenItemIds.add(entry.id)) continue

            val availability = resolveSettingsAvailability(entry, context)
            val result = SettingsSearchResult(
                key = availability.collapseKey ?: "item:${entry.id.name}",
                sourceId = if (availability.collapseKey != null) null else entry.id,
                categoryId = entry.categoryId,
                title = availability.titleOverride ?: entry.title,
                categoryTitle = entry.categoryTitle,
                target = availability.target,
                availabilityNote = availability.note,
                rank = rank,
                orderIndex = entry.orderIndex,
            )

            val collapseKey = availability.collapseKey
            if (collapseKey != null) {
                val existing = collapsedBestByKey[collapseKey]
                if (existing == null || result.rank < existing.rank ||
                    (result.rank == existing.rank && result.orderIndex < existing.orderIndex)
                ) {
                    collapsedBestByKey[collapseKey] = result
                }
            } else {
                candidates.add(result)
            }
        }

        candidates.addAll(collapsedBestByKey.values)
        candidates.sortWith(compareBy<SettingsSearchResult> { it.rank }.thenBy { it.orderIndex })
        return candidates
    }

    private fun matchRank(indexed: IndexedEntry, tokens: List<String>): Int? {
        var totalRank = 0
        for (token in tokens) {
            val tokenRank = when {
                indexed.titleNorm == token -> RANK_TITLE_EXACT
                indexed.aliasesNorm.any { it == token } -> RANK_ALIAS_EXACT
                indexed.titleNorm.startsWith(token) -> RANK_TITLE_PREFIX
                indexed.titleNorm.contains(token) -> RANK_TITLE_CONTAINS
                indexed.aliasesNorm.any { it.contains(token) } -> RANK_ALIAS_CONTAINS
                indexed.categoryNorm.contains(token) -> RANK_CATEGORY_CONTAINS
                else -> return null
            }
            totalRank += tokenRank
        }
        return totalRank
    }
}
