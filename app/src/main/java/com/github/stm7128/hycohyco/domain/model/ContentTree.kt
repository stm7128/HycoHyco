package com.github.stm7128.hycohyco.domain.model

/**
 * コンテンツツリー（親作品・子作品）の 1 作品アイテム
 *
 * @property id コモンズ内の登録レコード ID
 * @property globalId グローバルコンテンツ ID（例: "sm9", "nc12345", "im12345", "lv12345"）
 * @property contentKind 作品種別（"video", "commons", "seiga", "live" 等）
 * @property title 作品タイトル
 * @property thumbnailUrl サムネイル画像 URL
 * @property watchUrl 視聴/閲覧ページ URL
 * @property treeUrl コンテンツツリー詳細ページ URL
 * @property logoUrl サービスロゴ URL
 * @property userId 投稿者ユーザー ID
 */
data class ContentTreeItem(
    val id: Long,
    val globalId: String,
    val contentKind: String,
    val title: String,
    val thumbnailUrl: String = "",
    val watchUrl: String = "",
    val treeUrl: String = "",
    val logoUrl: String = "",
    val userId: Long = 0L,
) {
    /** アプリ内で動画またはショート動画として直接再生可能か */
    val isPlayableVideo: Boolean
        get() {
            val lowerId = globalId.lowercase()
            return contentKind.equals("video", ignoreCase = true) ||
                lowerId.startsWith("sm") ||
                lowerId.startsWith("nm") ||
                lowerId.startsWith("so") ||
                lowerId.startsWith("ss")
        }

    /** ニコニコショート対象IDかどうか */
    val isShort: Boolean
        get() = globalId.startsWith("ss", ignoreCase = true)

    /** 画面表示用の日本語種別ラベル */
    val kindLabel: String
        get() = when {
            isShort -> "ショート"
            isPlayableVideo -> "動画"
            contentKind.equals("commons", ignoreCase = true) || globalId.startsWith("nc", ignoreCase = true) -> "コモンズ"
            contentKind.equals("seiga", ignoreCase = true) || globalId.startsWith("im", ignoreCase = true) -> "静画"
            contentKind.equals("live", ignoreCase = true) || globalId.startsWith("lv", ignoreCase = true) -> "生放送"
            else -> "作品"
        }

    /** アプリ外で開く場合の優先 URL */
    val preferredExternalUrl: String
        get() = watchUrl.ifBlank { treeUrl }
}

/**
 * 動画に紐づく親作品・子作品プレビュー一覧
 */
data class ContentTreeRelatives(
    val parentsTotal: Int = 0,
    val parents: List<ContentTreeItem> = emptyList(),
    val childrenTotal: Int = 0,
    val children: List<ContentTreeItem> = emptyList(),
)

/**
 * 親作品または子作品のページング取得結果
 */
data class ContentTreePage(
    val total: Int = 0,
    val items: List<ContentTreeItem> = emptyList(),
    val hasMore: Boolean = false,
    val nextOffset: Int = items.size,
)
