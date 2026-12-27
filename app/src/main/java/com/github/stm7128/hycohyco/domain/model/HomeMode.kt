package com.github.stm7128.hycohyco.domain.model

/**
 * ホーム画面の表示モード (おすすめ / ランキング / フォロー新着 / ショート / タグ)
 */
enum class HomeMode(val title: String) {
    RECOMMEND("おすすめ"),
    RANKING("ランキング"),
    FOLLOW("フォロー新着"),
    SHORTS("ショート"),
    TAG_WATCH("タグ");

    companion object {
        /**
         * 識別子名から厳密に [HomeMode] を解決し、未知値や null の場合は null を返す。
         */
        fun fromNameOrNull(name: String?): HomeMode? {
            return entries.firstOrNull { it.name == name }
        }

        fun fromName(name: String?): HomeMode {
            return fromNameOrNull(name) ?: RANKING
        }
    }
}
