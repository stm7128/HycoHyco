package com.github.stm7128.hycohyco.ui.settings.search

/**
 * 設定画面の14カテゴリと基本56項目の静的定義カタログ。
 * 個人データ・現在値・入力内容・ログは一切含めない。
 */
object SettingsCatalog {

    val categories: List<SettingsCategoryId> = SettingsCategoryId.entries

    val entries: List<SettingsSearchEntry> = (
        settingsCoreCatalogEntries + settingsSystemCatalogEntries
    ).mapIndexed { index, entry -> entry.copy(orderIndex = index) }

    private val entriesById: Map<SettingId, SettingsSearchEntry> = entries.associateBy { it.id }

    fun entryOf(id: SettingId): SettingsSearchEntry =
        entriesById.getValue(id)

    fun titleOf(id: SettingId): String =
        entryOf(id).title

    fun titleOf(categoryId: SettingsCategoryId): String =
        categoryId.title
}
