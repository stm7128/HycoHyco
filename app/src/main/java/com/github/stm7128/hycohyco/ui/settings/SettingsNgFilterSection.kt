package com.github.stm7128.hycohyco.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.github.stm7128.hycohyco.domain.model.CommentNgConfig
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoDropdownPreference
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoPreferenceDivider
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoPreferenceSection
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoSwitchPreference
import com.github.stm7128.hycohyco.ui.settings.search.SettingId
import com.github.stm7128.hycohyco.ui.settings.search.SettingsCatalog
import com.github.stm7128.hycohyco.ui.settings.search.SettingsCategoryId
import com.github.stm7128.hycohyco.ui.settings.search.SettingsSearchTarget
import com.github.stm7128.hycohyco.ui.settings.search.settingsSearchAnchor

private val NG_SCORE_LEVELS = listOf(
    -1000 to "強 (-1000)",
    -4800 to "中 (-4800)",
    -10000 to "弱 (-10000)",
    -100000 to "無効",
)

/**
 * メイン設定画面用のコメント NG フィルター管理セクション。
 */
@Composable
fun SettingsNgFilterSection(
    ngConfig: CommentNgConfig,
    onUpdateNgConfig: (CommentNgConfig) -> Unit,
    modifier: Modifier = Modifier,
) {
    var wordInput by remember { mutableStateOf("") }
    var userIdInput by remember { mutableStateOf("") }

    val submitWord = {
        val trimmed = wordInput.trim()
        if (trimmed.isNotEmpty() && !ngConfig.ngWords.contains(trimmed)) {
            onUpdateNgConfig(ngConfig.copy(ngWords = ngConfig.ngWords + trimmed))
            wordInput = ""
        }
    }
    val submitUserId = {
        val trimmed = userIdInput.trim()
        if (trimmed.isNotEmpty() && !ngConfig.ngUserIds.contains(trimmed)) {
            onUpdateNgConfig(ngConfig.copy(ngUserIds = ngConfig.ngUserIds + trimmed))
            userIdInput = ""
        }
    }

    val presetIndex = NG_SCORE_LEVELS.indexOfFirst { it.first == ngConfig.minScoreThreshold }
    val scoreLevels = remember(ngConfig.minScoreThreshold, presetIndex) {
        if (presetIndex >= 0) {
            NG_SCORE_LEVELS
        } else {
            listOf(ngConfig.minScoreThreshold to "カスタム (${ngConfig.minScoreThreshold})") + NG_SCORE_LEVELS
        }
    }
    val scoreLevelIndex = if (presetIndex >= 0) presetIndex else 0

    HycoPreferenceSection(
        title = SettingsCatalog.titleOf(SettingsCategoryId.NG_FILTER),
        modifier = modifier.settingsSearchAnchor(SettingsSearchTarget.Category(SettingsCategoryId.NG_FILTER)),
    ) {
        // 1. 184 (匿名) コメント非表示
        HycoSwitchPreference(
            title = SettingsCatalog.titleOf(SettingId.NG_HIDE_184),
            summary = "コマンド 184 付きの匿名コメントを一括で非表示にします",
            checked = ngConfig.hide184Comments,
            onCheckedChange = { hide ->
                onUpdateNgConfig(ngConfig.copy(hide184Comments = hide))
            },
            modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Item(SettingId.NG_HIDE_184)),
        )

        // 2. NG 共有レベル（最小許容スコア閾値）
        HycoDropdownPreference(
            title = SettingsCatalog.titleOf(SettingId.NG_SCORE_LEVEL),
            summary = "指定スコア未満の低評価コメントを自動非表示にします",
            items = scoreLevels.map { it.second },
            selectedIndex = scoreLevelIndex,
            onSelectedIndexChange = { index ->
                scoreLevels.getOrNull(index)?.let { (threshold, _) ->
                    onUpdateNgConfig(ngConfig.copy(minScoreThreshold = threshold))
                }
            },
            modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Item(SettingId.NG_SCORE_LEVEL)),
        )

        HycoPreferenceDivider()

        // 3. NG ワード管理（カスタムスロット）
        NgTagEditorBlock(
            title = "${SettingsCatalog.titleOf(SettingId.NG_WORDS)} (${ngConfig.ngWords.size}件)",
            placeholder = "非表示にするワードを入力...",
            emptyLabel = "登録されている NG ワードはありません",
            inputValue = wordInput,
            onInputValueChange = { wordInput = it },
            onSubmit = submitWord,
            tags = ngConfig.ngWords,
            onRemoveTag = { target ->
                onUpdateNgConfig(ngConfig.copy(ngWords = ngConfig.ngWords - target))
            },
            modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Item(SettingId.NG_WORDS)),
        )

        HycoPreferenceDivider()

        // 4. NG ユーザー ID 管理（カスタムスロット）
        NgTagEditorBlock(
            title = "${SettingsCatalog.titleOf(SettingId.NG_USER_IDS)} (${ngConfig.ngUserIds.size}件)",
            placeholder = "非表示にするユーザーIDを入力...",
            emptyLabel = "登録されている NG ユーザーはありません（コメント長押しからも追加可能）",
            inputValue = userIdInput,
            onInputValueChange = { userIdInput = it },
            onSubmit = submitUserId,
            tags = ngConfig.ngUserIds,
            onRemoveTag = { target ->
                onUpdateNgConfig(ngConfig.copy(ngUserIds = ngConfig.ngUserIds - target))
            },
            modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Item(SettingId.NG_USER_IDS)),
        )
    }
}
