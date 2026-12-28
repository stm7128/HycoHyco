package com.github.stm7128.hycohyco.ui.common

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.stm7128.hycohyco.data.local.WatchedTagPreferencesDataSource
import com.github.stm7128.hycohyco.domain.model.WatchedTagMutationResult
import com.github.stm7128.hycohyco.domain.model.WatchedTagSettings
import com.github.stm7128.hycohyco.util.safeLogW
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

/**
 * 動画詳細タグメニューや検索結果上部からタグウォッチを追加・解除するための共有アクション契約。
 */
data class WatchedTagUiActions(
    val watchedTags: List<String>,
    val isWatched: (String) -> Boolean,
    val onToggleWatchTag: (String) -> Unit,
)

val LocalWatchedTagActions = compositionLocalOf<WatchedTagUiActions?> { null }

/**
 * アプリ全体で [LocalWatchedTagActions] を供給するホストコンポーザブル。
 */
@Composable
fun ProvideWatchedTagActions(
    dataSource: WatchedTagPreferencesDataSource = koinInject(),
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val watchedTags by dataSource.watchedTags.collectAsStateWithLifecycle(initialValue = emptyList())

    val actions = remember(watchedTags, dataSource, context, scope) {
        WatchedTagUiActions(
            watchedTags = watchedTags,
            isWatched = { tag -> WatchedTagSettings.containsTag(watchedTags, tag) },
            onToggleWatchTag = { tag ->
                scope.launch {
                    val outcome = try {
                        dataSource.toggleTag(tag)
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (e: Exception) {
                        safeLogW("WatchedTagActions", "タグウォッチ更新に失敗しました", e)
                        Toast.makeText(context, "タグウォッチの保存に失敗しました", Toast.LENGTH_SHORT).show()
                        return@launch
                    }
                    val message = when (outcome) {
                        is WatchedTagMutationResult.Added -> "「${outcome.tag}」をタグウォッチに追加しました"
                        is WatchedTagMutationResult.Removed -> "「${outcome.tag}」をタグウォッチから解除しました"
                        is WatchedTagMutationResult.AlreadyExists -> "「${outcome.tag}」はすでに登録済みです"
                        is WatchedTagMutationResult.LimitExceeded -> "タグウォッチは最大 ${outcome.maxCount} 件まで登録できます"
                        is WatchedTagMutationResult.Invalid -> outcome.reason
                    }
                    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                }
            },
        )
    }

    CompositionLocalProvider(LocalWatchedTagActions provides actions, content = content)
}
