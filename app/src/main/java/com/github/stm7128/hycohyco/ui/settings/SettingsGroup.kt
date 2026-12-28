package com.github.stm7128.hycohyco.ui.settings

import com.github.stm7128.hycohyco.ui.settings.search.SettingId
import com.github.stm7128.hycohyco.ui.settings.search.SettingsCatalog
import com.github.stm7128.hycohyco.ui.settings.search.SettingsCategoryId
import com.github.stm7128.hycohyco.ui.settings.search.SettingsSearchTarget

/**
 * 設定画面 2 階層構成のトップ画面に表示する 6 グループ定義。
 */
enum class SettingsGroupId(
    val title: String,
    val subtitle: String,
    val categories: List<SettingsCategoryId>,
) {
    APPEARANCE_HOME(
        title = "外観・ホーム",
        subtitle = "テーマ・ダークモード・ブラー・ホームタブ",
        categories = listOf(SettingsCategoryId.THEME, SettingsCategoryId.HOME),
    ),
    PLAYBACK_QUALITY(
        title = "再生・画質",
        subtitle = "ジェスチャー・自動再生・PiP・デフォルト画質",
        categories = listOf(SettingsCategoryId.PLAYER, SettingsCategoryId.QUALITY),
    ),
    COMMENTS_DANMAKU(
        title = "コメント・弾幕",
        subtitle = "弾幕表示・フォント互換性・NG フィルター",
        categories = listOf(SettingsCategoryId.DANMAKU, SettingsCategoryId.NG_FILTER),
    ),
    DATA_SYNC_SHARE(
        title = "データ・同期・共有",
        subtitle = "視聴履歴同期・バックアップ・ストレージ・共有",
        categories = listOf(
            SettingsCategoryId.WATCH_HISTORY_SYNC,
            SettingsCategoryId.BACKUP,
            SettingsCategoryId.STORAGE,
            SettingsCategoryId.SHARE,
        ),
    ),
    UPDATES(
        title = "アップデート",
        subtitle = "更新確認・更新履歴・自動確認・適用方式",
        categories = listOf(SettingsCategoryId.UPDATE),
    ),
    ABOUT(
        title = "このアプリについて",
        subtitle = "バージョン・クラッシュ診断・操作ガイド・サポート",
        categories = listOf(SettingsCategoryId.APP_INFO, SettingsCategoryId.SUPPORT),
    ),
}

/**
 * [SettingsCategoryId] が所属する [SettingsGroupId] を返す純粋関数。
 * トップ画面常設の [SettingsCategoryId.ACCOUNT] は `null` を返す。
 */
fun resolveSettingsGroupOfCategory(categoryId: SettingsCategoryId): SettingsGroupId? =
    if (categoryId == SettingsCategoryId.ACCOUNT) {
        null
    } else {
        SettingsGroupId.entries.firstOrNull { categoryId in it.categories }
    }

/**
 * [SettingsSearchTarget] の所属グループを返す純粋関数。
 * アカウント・視聴統計などトップ画面常設項目は `null` を返す。
 */
fun resolveSettingsGroup(target: SettingsSearchTarget): SettingsGroupId? = when (target) {
    is SettingsSearchTarget.Category -> resolveSettingsGroupOfCategory(target.id)
    is SettingsSearchTarget.Item -> when (target.id) {
        SettingId.ACCOUNT_CARD,
        SettingId.PLAYBACK_STATS -> null
        else -> resolveSettingsGroupOfCategory(SettingsCatalog.entryOf(target.id).categoryId)
    }
}
