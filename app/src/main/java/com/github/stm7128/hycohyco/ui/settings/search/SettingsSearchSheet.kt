package com.github.stm7128.hycohyco.ui.settings.search

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIconButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoModalBottomSheet
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextField
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

/**
 * 閉鎖要求ごとの完了通知を不変の要求IDへ束縛し、1回限りで受理するディスパッチャ。
 * 共有の可変状態を介さないため、要求Aの重複・遅延通知が要求Bを消費できない。
 */
internal class ClosingDismissCallback(
    val requestId: Long,
) {
    private var consumed = false

    fun dispatchOnce(
        activeClosingRequestId: Long?,
        onFinished: (Long) -> Unit,
    ): Boolean {
        if (consumed || activeClosingRequestId != requestId) return false
        consumed = true
        onFinished(requestId)
        return true
    }
}

/**
 * 設定検索用の常駐ボトムシート。
 * `HycoModalBottomSheet` の常設 `visible` 契約を守り、閉鎖要求ごとに生成した不変IDトークンでのみ完了通知を消費する。
 */
@Composable
fun SettingsSearchSheet(
    uiState: SettingsSearchUiState,
    onQueryChange: (String) -> Unit,
    onClearQuery: () -> Unit,
    onSelectTarget: (SettingsSearchTarget) -> Unit,
    onDismissRequest: () -> Unit,
    onDismissFinished: (Long) -> Unit,
    modifier: Modifier = Modifier,
    overlayTag: Any? = null,
) {
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val listState = rememberLazyListState()
    val density = LocalDensity.current
    val windowInfo = LocalWindowInfo.current
    val imeInsets = WindowInsets.ime
    val systemBarInsets = WindowInsets.systemBars
    // 既存シート側の imePadding/navigationBarsPadding と重複適用せず、上限高の算出のみに参照する
    val maxListHeight = with(density) {
        computeSettingsSearchMaxListHeightDp(
            windowHeightDp = windowInfo.containerSize.height.toDp().value,
            imeBottomDp = imeInsets.getBottom(this).toDp().value,
            systemBarsVerticalDp = (systemBarInsets.getTop(this) + systemBarInsets.getBottom(this)).toDp().value,
            fontScale = fontScale,
        ).dp
    }

    // 閉鎖要求ごとに不変の要求IDトークンを合成時に生成し、SideEffect 遅延や要求間の上書きを排除する
    val latestClosingRequestId by rememberUpdatedState(uiState.closingRequestId)
    val latestOnDismissFinished by rememberUpdatedState(onDismissFinished)
    val latestIsSheetVisible by rememberUpdatedState(uiState.isSheetVisible)
    val latestQuery by rememberUpdatedState(uiState.query)
    val latestOnQueryChange by rememberUpdatedState(onQueryChange)
    val latestOnClearQuery by rememberUpdatedState(onClearQuery)
    val closingCallback = remember(uiState.closingRequestId) {
        uiState.closingRequestId?.let(::ClosingDismissCallback)
    }

    // Miuix OverlayBottomSheet の SideEffect ポータル経由で古い query が書き戻され、
    // IME 変換・カーソル位置・BS 長押しが壊れるのを防ぐためシート内同期 MutableState で保持する
    val inputQueryState = remember { mutableStateOf(uiState.query) }
    var lastSyncedRequestId by remember { mutableLongStateOf(uiState.requestId) }
    LaunchedEffect(uiState.requestId, uiState.isSheetVisible, uiState.closingRequestId) {
        val requestChanged = uiState.requestId != lastSyncedRequestId
        val fullyClosed = !uiState.isSheetVisible && uiState.closingRequestId == null
        if (requestChanged || fullyClosed) {
            lastSyncedRequestId = uiState.requestId
            inputQueryState.value = latestQuery
        }
    }

    LaunchedEffect(uiState.query, uiState.isSheetVisible) {
        if (uiState.isSheetVisible) {
            listState.scrollToItem(0)
        }
    }

    val handleClearQuery: () -> Unit = {
        if (latestIsSheetVisible) {
            inputQueryState.value = ""
            latestOnClearQuery()
        }
    }

    val handleSelect: (SettingsSearchTarget) -> Unit = { target ->
        focusManager.clearFocus()
        keyboardController?.hide()
        onSelectTarget(target)
    }

    HycoModalBottomSheet(
        visible = uiState.isSheetVisible,
        title = "設定を検索",
        overlayTag = overlayTag,
        onDismissRequest = {
            focusManager.clearFocus()
            keyboardController?.hide()
            onDismissRequest()
        },
        onDismissFinished = {
            closingCallback?.dispatchOnce(
                activeClosingRequestId = latestClosingRequestId,
                onFinished = latestOnDismissFinished,
            )
        },
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 12.dp),
        ) {
            HycoTextField(
                value = inputQueryState.value,
                onValueChange = { next ->
                    if (!latestIsSheetVisible) return@HycoTextField
                    inputQueryState.value = next
                    latestOnQueryChange(next)
                },
                placeholder = "項目名やキーワードを入力",
                singleLine = true,
                leadingIcon = {
                    HycoIcon(
                        imageVector = HycoIcons.Search,
                        contentDescription = null,
                        tint = HycoTheme.colors.onSurfaceVariant,
                    )
                },
                trailingIcon = if (inputQueryState.value.isNotEmpty()) {
                    {
                        HycoIconButton(
                            onClick = handleClearQuery,
                            modifier = Modifier.testTag("settings_search_clear"),
                        ) {
                            HycoIcon(
                                imageVector = HycoIcons.Clear,
                                contentDescription = "検索語を消去",
                                tint = HycoTheme.colors.onSurfaceVariant,
                            )
                        }
                    }
                } else {
                    null
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = {
                        focusManager.clearFocus()
                        keyboardController?.hide()
                    },
                ),
                modifier = Modifier.testTag("settings_search_input"),
            )

            Spacer(modifier = Modifier.height(8.dp))

            when {
                uiState.query.isBlank() -> SettingsSearchCategoryList(
                    categories = SettingsCatalog.categories,
                    listState = listState,
                    onSelectCategory = { category ->
                        handleSelect(SettingsSearchTarget.Category(category))
                    },
                    modifier = Modifier.heightIn(max = maxListHeight),
                )

                uiState.results.isEmpty() -> SettingsSearchEmptyState(
                    onClearQuery = handleClearQuery,
                )

                else -> SettingsSearchResultsList(
                    results = uiState.results,
                    listState = listState,
                    onSelectResult = { result -> handleSelect(result.target) },
                    modifier = Modifier.heightIn(max = maxListHeight),
                )
            }
        }
    }
}
