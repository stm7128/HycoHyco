package com.github.stm7128.hycohyco.ui.settings

import com.github.stm7128.hycohyco.domain.model.CommentCommandParser
import com.github.stm7128.hycohyco.domain.model.CommentFork
import com.github.stm7128.hycohyco.domain.model.CommentItem
import com.github.stm7128.hycohyco.player.danmaku.DanmakuRenderItem

/**
 * コメントアート・弾幕プレビュー用の入力エントリ。
 *
 * @property id プレビュー内での一意識別子
 * @property body コメント本文（複数行は `\n` 区切り）
 * @property commandsText 空白区切りのコマンド文字列（例: `"ue big red full @5"`）
 * @property vposMs 再生位置（ミリ秒）
 * @property isOwner 投稿者コメントとして扱うか
 * @property isMyComment 自身のコメントとして扱うか
 */
data class DanmakuPreviewEntry(
    val id: Long,
    val body: String,
    val commandsText: String,
    val vposMs: Long,
    val isOwner: Boolean = false,
    val isMyComment: Boolean = false,
)

/**
 * ワンタップ表示テスト用のプレビュープリセット定義。
 *
 * @property id プリセット識別子
 * @property label 表示名
 * @property description プリセット内容の短い説明
 * @property entries 含まれるプレビューエントリ一覧
 */
data class DanmakuPreviewPreset(
    val id: String,
    val label: String,
    val description: String,
    val entries: List<DanmakuPreviewEntry>,
)

/**
 * プレビュー入力からドメインモデルおよびタイムライン総尺を算出する純粋ビルダー。
 */
object DanmakuPreviewBuilder {

    /** プレビューで許容する `vposMs` の上限（ミリ秒） */
    const val MAX_PREVIEW_VPOS_MS = 60_000L

    /** タイムライン総尺の既定下限（ミリ秒） */
    const val DEFAULT_MIN_TIMELINE_DURATION_MS = 6_000L

    /** 最大表示終了時刻の後に設ける余白（ミリ秒） */
    const val TIMELINE_TAIL_MARGIN_MS = 500L

    // 半角空白・タブ・改行等の `\s` に加え、全角スペース（U+3000）を区切り文字として扱う。
    private val COMMAND_SEPARATOR_REGEX = Regex("[\\s\\u3000]+")

    /**
     * コマンド文字列を半角・全角スペース・タブ・改行区切りで分割し、空トークンを除外して返す。
     */
    fun parseCommandTokens(commandsText: String): List<String> =
        commandsText
            .split(COMMAND_SEPARATOR_REGEX)
            .filter { it.isNotEmpty() }

    /**
     * 単一のプレビューエントリを [CommentCommandParser.parse] 経由で [CommentItem] へ変換する。
     * `vposMs` は `0L..MAX_PREVIEW_VPOS_MS` にクランプし、`isOwner` は [CommentFork.OWNER] に反映する。
     */
    fun toCommentItem(entry: DanmakuPreviewEntry, index: Int): CommentItem {
        val parsed = CommentCommandParser.parse(parseCommandTokens(entry.commandsText))
        val clampedVposMs = entry.vposMs.coerceIn(0L, MAX_PREVIEW_VPOS_MS)
        val fork = if (entry.isOwner) CommentFork.OWNER else CommentFork.MAIN
        return CommentItem(
            id = "preview_${entry.id}",
            no = (index + 1).toLong(),
            vposMs = clampedVposMs,
            body = entry.body,
            position = parsed.position,
            size = parsed.size,
            colorInt = parsed.colorInt,
            font = parsed.font,
            isTranslucent = parsed.isTranslucent,
            is184 = parsed.is184,
            fork = fork,
            isMyComment = entry.isMyComment,
            isFull = parsed.isFull,
            isEnder = parsed.isEnder,
            isInvisible = parsed.isInvisible,
            customDurationMs = parsed.customDurationMs,
        )
    }

    /**
     * 空行・空白のみの本文エントリを除外し、残りを順次 [CommentItem] へ変換する。
     */
    fun toCommentItems(entries: List<DanmakuPreviewEntry>): List<CommentItem> =
        entries
            .filterNot { it.body.isBlank() }
            .mapIndexed { index, entry -> toCommentItem(entry, index) }

    /**
     * 描画アイテム一覧からタイムライン総尺（最大 `endMs + 500L` と `minDurationMs` の大きい方）を返す。
     */
    fun calculateTimelineDurationMs(
        renderItems: List<DanmakuRenderItem>,
        minDurationMs: Long = DEFAULT_MIN_TIMELINE_DURATION_MS,
    ): Long {
        val maxEndMs = renderItems.maxOfOrNull { it.endMs } ?: return minDurationMs
        return maxOf(maxEndMs + TIMELINE_TAIL_MARGIN_MS, minDurationMs)
    }
}

/**
 * コメントアート・弾幕表示テスト用の標準プリセット 4 種。
 */
object DanmakuPreviewPresets {

    private val basicCa = DanmakuPreviewPreset(
        id = "basic_ca",
        label = "基本 CA",
        description = "ue big full と shita small の複数行段組み、通常 naka 混在を確認します",
        entries = listOf(
            DanmakuPreviewEntry(1L, "┏━━━━━━━━━━┓\n┃  CA 上部見出し表示  ┃", "ue big full yellow", 0L),
            DanmakuPreviewEntry(2L, "段組み2段目（full 拡張幅テスト）\n┗━━━━━━━━━━┛", "ue medium full cyan", 0L),
            DanmakuPreviewEntry(3L, "下部コメント1行目\n下部コメント2行目", "shita small green", 0L),
            DanmakuPreviewEntry(4L, "固定下部・通常サイズ併用", "shita medium white", 500L),
            DanmakuPreviewEntry(5L, "通常コメントが横から流れます", "naka", 500L),
            DanmakuPreviewEntry(6L, "8888888888888888", "naka pink", 1_200L),
            DanmakuPreviewEntry(7L, "小さめ流れコメント混在テスト", "naka small orange", 2_000L),
        ),
    )

    private val criticalLines = DanmakuPreviewPreset(
        id = "critical_lines",
        label = "臨界改行・ender",
        description = "5 行以上の通常 ue 縮小と ender 非縮小の差を比較します",
        entries = listOf(
            DanmakuPreviewEntry(
                id = 101L,
                body = "通常 ue 1行目（縮小あり）\n通常 ue 2行目\n通常 ue 3行目\n通常 ue 4行目\n通常 ue 5行目",
                commandsText = "ue medium white",
                vposMs = 0L,
            ),
            DanmakuPreviewEntry(
                id = 102L,
                body = "ender ue 1行目（非縮小）\nender ue 2行目\nender ue 3行目\nender ue 4行目\nender ue 5行目",
                commandsText = "ue medium ender yellow",
                vposMs = 0L,
            ),
            DanmakuPreviewEntry(
                id = 103L,
                body = "通常 shita big 1行目\n通常 shita big 2行目\n通常 shita big 3行目",
                commandsText = "shita big cyan",
                vposMs = 3_500L,
            ),
            DanmakuPreviewEntry(
                id = 104L,
                body = "ender shita big 1行目\nender shita big 2行目\nender shita big 3行目",
                commandsText = "shita big ender pink",
                vposMs = 3_500L,
            ),
        ),
    )

    private val commandShowcase = DanmakuPreviewPreset(
        id = "command_showcase",
        label = "コマンド複合",
        description = "フォント・黒文字・HEX 色・@秒数・invisible の反映を確認します",
        entries = listOf(
            DanmakuPreviewEntry(201L, "明朝体 (mincho) 表示確認", "ue mincho white", 0L),
            DanmakuPreviewEntry(202L, "ゴシック (gothic) 標準コメント", "naka gothic yellow", 300L),
            DanmakuPreviewEntry(203L, "黒文字（白縁取り）確認", "shita black big", 500L),
            DanmakuPreviewEntry(204L, "カスタムカラー #ff66cc", "naka #ff66cc", 800L),
            DanmakuPreviewEntry(205L, "6 秒間表示 (@6 コマンド)", "ue small cyan @6", 1_000L),
            DanmakuPreviewEntry(206L, "このコメントは invisible で非表示になります", "naka invisible red", 1_000L),
            DanmakuPreviewEntry(207L, "半透明 (_live) 表示確認", "naka _live green", 1_500L),
        ),
    )

    private val highDensity = DanmakuPreviewPreset(
        id = "high_density",
        label = "高密度・上限テスト",
        description = "多数 naka・サイズ混在・投稿者／自コメントで衝突判定と上限を確認します",
        entries = buildList {
            add(DanmakuPreviewEntry(301L, "【投稿者コメント】高密度テスト開始", "ue big yellow full", 0L, isOwner = true))
            add(DanmakuPreviewEntry(302L, "【自コメント】枠線・強調表示テスト", "naka medium green", 200L, isMyComment = true))
            val samples = listOf(
                Triple("big red", "おおおおおお", 0L),
                Triple("small cyan", "細かい弾幕コメント A", 100L),
                Triple("medium white", "衝突回避テスト 1", 150L),
                Triple("small yellow", "細かい弾幕コメント B", 250L),
                Triple("big orange", "大きめ弾幕でレーン消費", 300L),
                Triple("medium pink", "衝突回避テスト 2", 350L),
                Triple("small white", "888888888888", 400L),
                Triple("medium green", "草草草草草草草", 450L),
                Triple("big blue2", "追い越し回避確認コメント", 500L),
                Triple("small purple", "密集コメント 3", 600L),
                Triple("medium orange2", "密集コメント 4", 700L),
                Triple("small white", "密集コメント 5", 800L),
                Triple("medium cyan", "密集コメント 6", 900L),
                Triple("big yellow", "密集コメント 7", 1_000L),
                Triple("small pink2", "密集コメント 8", 1_200L),
                Triple("medium white", "密集コメント 9", 1_400L),
            )
            samples.forEachIndexed { index, (commands, body, vposMs) ->
                add(DanmakuPreviewEntry(310L + index, body, "naka $commands", vposMs))
            }
            add(DanmakuPreviewEntry(340L, "下部固定・小サイズ併用", "shita small white", 600L))
        },
    )

    /** 全標準プリセット一覧 */
    val all: List<DanmakuPreviewPreset> = listOf(
        basicCa,
        criticalLines,
        commandShowcase,
        highDensity,
    )
}
