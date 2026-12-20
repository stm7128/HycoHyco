package com.github.stm7128.hycohyco.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.stm7128.hycohyco.domain.model.HomeMode
import com.github.stm7128.hycohyco.domain.model.HomeTabLayout
import com.github.stm7128.hycohyco.domain.repository.HomeTabLayoutConflictException
import com.github.stm7128.hycohyco.domain.repository.ThemeRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * ホームタブ編集シートの UI 状態。
 */
data class HomeTabEditorUiState(
    val isVisible: Boolean = false,
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    val isLayoutReady: Boolean = false,
    val baseLayout: HomeTabLayout? = null,
    val preferredDefaultHomeMode: HomeMode = HomeTabLayout.DEFAULT_STARTUP_MODE,
    val draftLayout: HomeTabLayout = HomeTabLayout(),
    val loadError: String? = null,
    val saveError: String? = null,
    val isConflictError: Boolean = false,
    val accessibilityAnnouncement: String? = null,
) {
    /** 編集操作（並べ替え・スイッチ・リセット）が可能か。 */
    val canEdit: Boolean
        get() = isVisible && isLayoutReady && !isLoading && !isSaving

    /** 保存ボタンを有効にできるか。 */
    val canSave: Boolean
        get() = canEdit && baseLayout != null

    /** 順序または表示状態を初期状態へ戻す意味があるか。 */
    val canReset: Boolean
        get() = canEdit && (
            draftLayout.orderedModes != HomeTabLayout.DEFAULT_ORDER ||
                draftLayout.hiddenModes.isNotEmpty()
            )

    /** 起動タブが非表示になり、保存後の起動先が変わる場合の予告文言。 */
    val startupChangeNotice: String?
        get() {
            val base = baseLayout ?: return null
            if (!isLayoutReady) return null
            return if (draftLayout.defaultHomeMode != base.defaultHomeMode) {
                "起動タブ「${base.defaultHomeMode.title}」が非表示のため、保存後の起動先は「${draftLayout.defaultHomeMode.title}」に変更されます"
            } else {
                null
            }
        }
}

/**
 * ホーム上部タブ編集シート専用 ViewModel。
 *
 * 保存済み状態の正は [ThemeRepository] に置き、編集中のみ下書きを保持する。
 */
class HomeTabEditorViewModel(
    private val themeRepository: ThemeRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeTabEditorUiState())
    val uiState: StateFlow<HomeTabEditorUiState> = _uiState.asStateFlow()

    private var openSessionId: Long = 0L
    private var loadJob: Job? = null
    private var saveJob: Job? = null

    /**
     * 編集シートを開き、ストレージ上の最新設定から下書きを初期化する。
     */
    fun openEditor() {
        val current = _uiState.value
        if (current.isVisible || current.isSaving) return
        val sessionId = ++openSessionId
        _uiState.value = HomeTabEditorUiState(
            isVisible = true,
            isLoading = true,
        )
        fetchLatestLayout(sessionId)
    }

    /**
     * 読込失敗時または保存競合時にストレージから最新設定を再読込する。
     */
    fun reload() {
        val current = _uiState.value
        if (!current.isVisible || current.isSaving) return
        val sessionId = ++openSessionId
        _uiState.value = current.copy(
            isLoading = true,
            isLayoutReady = false,
            baseLayout = null,
            loadError = null,
            saveError = null,
            isConflictError = false,
        )
        fetchLatestLayout(sessionId)
    }

    /** 指定タブを [toIndex] へ移動する（ドラッグ確定用）。 */
    fun moveMode(target: HomeMode, toIndex: Int) {
        updateDraft { state ->
            val next = state.draftLayout.moveMode(
                target = target,
                toIndex = toIndex,
                preferredDefaultHomeMode = state.preferredDefaultHomeMode,
            )
            val newIndex = next.orderedModes.indexOf(target)
            next to "${target.title}を${newIndex + 1}番目へ移動しました"
        }
    }

    /** 指定タブを1段上へ移動する。 */
    fun moveUp(target: HomeMode) {
        updateDraft { state ->
            val next = state.draftLayout.moveUp(
                target = target,
                preferredDefaultHomeMode = state.preferredDefaultHomeMode,
            )
            if (next == state.draftLayout) {
                next to null
            } else {
                val newIndex = next.orderedModes.indexOf(target)
                next to "${target.title}を${newIndex + 1}番目へ移動しました"
            }
        }
    }

    /** 指定タブを1段下へ移動する。 */
    fun moveDown(target: HomeMode) {
        updateDraft { state ->
            val next = state.draftLayout.moveDown(
                target = target,
                preferredDefaultHomeMode = state.preferredDefaultHomeMode,
            )
            if (next == state.draftLayout) {
                next to null
            } else {
                val newIndex = next.orderedModes.indexOf(target)
                next to "${target.title}を${newIndex + 1}番目へ移動しました"
            }
        }
    }

    /** 指定タブの表示・非表示を切り替える。 */
    fun setModeVisible(target: HomeMode, visible: Boolean) {
        updateDraft { state ->
            val next = state.draftLayout.setVisibility(
                target = target,
                visible = visible,
                preferredDefaultHomeMode = state.preferredDefaultHomeMode,
            )
            val message = when {
                next == state.draftLayout && !visible -> "${target.title}は最後の1件のため非表示にできません"
                visible -> "${target.title}を表示にしました"
                else -> "${target.title}を非表示にしました"
            }
            next to message
        }
    }

    /** 並び順と全表示だけを初期状態へ戻し、元の起動先は維持する。 */
    fun resetToDefault() {
        updateDraft { state ->
            val next = state.draftLayout.resetOrderAndVisibility(
                preferredDefaultHomeMode = state.preferredDefaultHomeMode,
            )
            next to "並び順と表示状態を初期状態へ戻しました"
        }
    }

    /** 下書きを一括保存し、成功時のみシートを閉じる。 */
    fun save() {
        val current = _uiState.value
        val expectedBase = current.baseLayout
        if (!current.canSave || expectedBase == null) return
        val sessionId = openSessionId
        saveJob?.cancel()
        _uiState.value = current.copy(
            isSaving = true,
            saveError = null,
            isConflictError = false,
        )
        saveJob = viewModelScope.launch {
            try {
                val result = themeRepository.saveHomeTabLayout(
                    layout = current.draftLayout,
                    expectedBaseLayout = expectedBase,
                )
                if (openSessionId != sessionId) return@launch
                result.onSuccess {
                    resetClosedState()
                }.onFailure { error ->
                    _uiState.value = _uiState.value.copy(
                        isSaving = false,
                        saveError = error.localizedMessage ?: "設定の保存に失敗しました",
                        isConflictError = error is HomeTabLayoutConflictException,
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            }
        }
    }

    /** 未保存の下書きを破棄してシートを閉じる（保存中は抑止）。 */
    fun requestDismiss() {
        if (_uiState.value.isSaving) return
        resetClosedState()
    }

    /** 画面離脱等で下書きと進行中読込を強制破棄する。 */
    fun forceResetOnDispose() {
        resetClosedState()
    }

    fun consumeAnnouncement() {
        if (_uiState.value.accessibilityAnnouncement != null) {
            _uiState.value = _uiState.value.copy(accessibilityAnnouncement = null)
        }
    }

    private fun fetchLatestLayout(sessionId: Long) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            try {
                val result = themeRepository.loadHomeTabLayout()
                if (openSessionId != sessionId || !_uiState.value.isVisible) return@launch
                result.onSuccess { loaded ->
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        isLayoutReady = true,
                        baseLayout = loaded,
                        preferredDefaultHomeMode = loaded.defaultHomeMode,
                        draftLayout = loaded,
                        loadError = null,
                    )
                }.onFailure { error ->
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        isLayoutReady = false,
                        baseLayout = null,
                        loadError = error.localizedMessage ?: "設定の読み込みに失敗しました",
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            }
        }
    }

    private fun updateDraft(transform: (HomeTabEditorUiState) -> Pair<HomeTabLayout, String?>) {
        val current = _uiState.value
        if (!current.canEdit) return
        val (nextLayout, announcement) = transform(current)
        _uiState.value = current.copy(
            draftLayout = nextLayout,
            saveError = null,
            isConflictError = false,
            accessibilityAnnouncement = announcement ?: current.accessibilityAnnouncement,
        )
    }

    private fun resetClosedState() {
        openSessionId++
        loadJob?.cancel()
        loadJob = null
        saveJob?.cancel()
        saveJob = null
        _uiState.value = HomeTabEditorUiState()
    }

    override fun onCleared() {
        resetClosedState()
        super.onCleared()
    }
}
