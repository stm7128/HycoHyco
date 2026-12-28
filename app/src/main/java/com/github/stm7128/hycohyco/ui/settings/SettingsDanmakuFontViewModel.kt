package com.github.stm7128.hycohyco.ui.settings

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.stm7128.hycohyco.data.local.DanmakuFontDownloadProgress
import com.github.stm7128.hycohyco.data.local.DanmakuFontDownloader
import com.github.stm7128.hycohyco.data.local.DanmakuFontPreferencesDataSource
import com.github.stm7128.hycohyco.data.local.DanmakuFontStorage
import com.github.stm7128.hycohyco.domain.model.DanmakuFontConfig
import com.github.stm7128.hycohyco.domain.model.DanmakuFontMode
import com.github.stm7128.hycohyco.domain.model.DanmakuFontPackStatus
import com.github.stm7128.hycohyco.domain.model.DanmakuFontSlot
import com.github.stm7128.hycohyco.domain.model.DanmakuFontSpecs
import com.github.stm7128.hycohyco.player.danmaku.DanmakuFontRegistry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * コメント互換フォント設定シートの UI 状態。
 */
data class DanmakuFontUiState(
    val config: DanmakuFontConfig = DanmakuFontConfig(),
    val packStatus: DanmakuFontPackStatus = DanmakuFontPackStatus(),
    val isSheetVisible: Boolean = false,
    val isDownloading: Boolean = false,
    val downloadProgress: DanmakuFontDownloadProgress? = null,
    val isBusy: Boolean = false,
    val isDeleteConfirmVisible: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
) {
    /** 設定一覧行の要約文言。 */
    val preferenceSummary: String
        get() = when (config.mode) {
            DanmakuFontMode.SYSTEM -> "端末標準（変更なし）"
            DanmakuFontMode.NOTO_COMPAT -> if (packStatus.isComplete) {
                "Noto 互換パック（${DanmakuFontSpecs.formatFontSizeBytes(packStatus.notoTotalBytes)}）"
            } else {
                "Noto 互換パック（未取得・端末標準で表示中）"
            }
            DanmakuFontMode.CUSTOM -> {
                val configured = packStatus.customSlotBytes.size
                if (configured > 0) {
                    "カスタム（${configured} スロット設定済み）"
                } else {
                    "カスタム（未設定・フォールバック中）"
                }
            }
        }
}

/**
 * 「設定 → 弾幕・コメント表示設定 → コメントフォント（互換性）」の ViewModel。
 */
class SettingsDanmakuFontViewModel(
    private val preferences: DanmakuFontPreferencesDataSource,
    private val storage: DanmakuFontStorage,
    private val downloader: DanmakuFontDownloader,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

    private val _uiState = MutableStateFlow(DanmakuFontUiState())
    val uiState: StateFlow<DanmakuFontUiState> = _uiState.asStateFlow()

    private var downloadJob: Job? = null

    init {
        viewModelScope.launch {
            preferences.config.collect { config ->
                _uiState.update { it.copy(config = config) }
            }
        }
        refreshPackStatus()
    }

    fun openSheet() {
        _uiState.update { it.copy(isSheetVisible = true, statusMessage = null, errorMessage = null) }
        refreshPackStatus()
    }

    fun dismissSheet() {
        _uiState.update {
            it.copy(isSheetVisible = false, isDeleteConfirmVisible = false, statusMessage = null, errorMessage = null)
        }
    }

    fun refreshPackStatus() {
        viewModelScope.launch {
            val status = withContext(ioDispatcher) { storage.inspectPackStatus() }
            _uiState.update { it.copy(packStatus = status) }
        }
    }

    fun selectMode(mode: DanmakuFontMode) {
        if (mode == DanmakuFontMode.NOTO_COMPAT && !_uiState.value.packStatus.isComplete) {
            _uiState.update {
                it.copy(
                    statusMessage = null,
                    errorMessage = "先に下の「ダウンロード」ボタンから Noto 互換パックを取得してください。",
                )
            }
            return
        }
        viewModelScope.launch {
            preferences.setMode(mode)
            DanmakuFontRegistry.reload(mode, storage, ioDispatcher)
            _uiState.update {
                it.copy(
                    errorMessage = null,
                    statusMessage = "コメントフォントを「${mode.label}」に切り替えました。",
                )
            }
        }
    }

    fun startNotoDownload() {
        if (downloadJob?.isActive == true) return
        _uiState.update {
            it.copy(
                isDownloading = true,
                downloadProgress = null,
                statusMessage = null,
                errorMessage = null,
            )
        }
        downloadJob = viewModelScope.launch {
            try {
                val result = downloader.downloadNotoPack { progress ->
                    _uiState.update { it.copy(downloadProgress = progress) }
                }
                result.fold(
                    onSuccess = { status ->
                        preferences.setMode(DanmakuFontMode.NOTO_COMPAT)
                        DanmakuFontRegistry.reload(DanmakuFontMode.NOTO_COMPAT, storage, ioDispatcher)
                        _uiState.update {
                            it.copy(
                                packStatus = status,
                                isDownloading = false,
                                downloadProgress = null,
                                errorMessage = null,
                                statusMessage = "Noto 互換パックを取得して適用しました。",
                            )
                        }
                    },
                    onFailure = { error ->
                        val status = withContext(ioDispatcher) { storage.inspectPackStatus() }
                        _uiState.update {
                            it.copy(
                                packStatus = status,
                                isDownloading = false,
                                downloadProgress = null,
                                errorMessage = error.message ?: "互換フォントパックの取得に失敗しました。",
                            )
                        }
                    },
                )
            } catch (ce: CancellationException) {
                withContext(NonCancellable + ioDispatcher) {
                    val status = storage.inspectPackStatus()
                    _uiState.update {
                        it.copy(
                            packStatus = status,
                            isDownloading = false,
                            downloadProgress = null,
                            statusMessage = "ダウンロードをキャンセルしました。",
                        )
                    }
                }
                throw ce
            } finally {
                downloadJob = null
            }
        }
    }

    fun cancelNotoDownload() {
        downloadJob?.cancel()
    }

    fun requestDeleteNotoPack() {
        if (_uiState.value.isDownloading || _uiState.value.isBusy) return
        _uiState.update { it.copy(isDeleteConfirmVisible = true) }
    }

    fun dismissDeleteNotoPack() {
        _uiState.update { it.copy(isDeleteConfirmVisible = false) }
    }

    fun confirmDeleteNotoPack() {
        _uiState.update {
            it.copy(isDeleteConfirmVisible = false, isBusy = true, statusMessage = null, errorMessage = null)
        }
        viewModelScope.launch {
            val result = downloader.deleteNotoPackAndFallbackIfNeeded()
            val status = withContext(ioDispatcher) { storage.inspectPackStatus() }
            result.fold(
                onSuccess = { fellBack ->
                    val nextMode = if (fellBack) DanmakuFontMode.SYSTEM else _uiState.value.config.mode
                    DanmakuFontRegistry.reload(nextMode, storage, ioDispatcher)
                    _uiState.update {
                        it.copy(
                            packStatus = status,
                            isBusy = false,
                            statusMessage = if (fellBack) {
                                "Noto 互換パックを削除し、端末標準に戻しました。"
                            } else {
                                "Noto 互換パックを削除しました。"
                            },
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            packStatus = status,
                            isBusy = false,
                            errorMessage = error.message ?: "Noto 互換パックの削除に失敗しました。",
                        )
                    }
                },
            )
        }
    }

    fun importCustomFont(context: Context, uri: Uri, slot: DanmakuFontSlot) {
        if (_uiState.value.isBusy || _uiState.value.isDownloading) return
        _uiState.update { it.copy(isBusy = true, statusMessage = null, errorMessage = null) }
        val appContext = context.applicationContext
        viewModelScope.launch {
            val result = storage.importCustomFont(appContext, uri, slot)
            val status = withContext(ioDispatcher) { storage.inspectPackStatus() }
            result.fold(
                onSuccess = { savedName ->
                    preferences.setCustomFileName(slot, savedName)
                    if (_uiState.value.config.mode == DanmakuFontMode.CUSTOM) {
                        DanmakuFontRegistry.reload(DanmakuFontMode.CUSTOM, storage, ioDispatcher)
                    }
                    _uiState.update {
                        it.copy(
                            packStatus = status,
                            isBusy = false,
                            statusMessage = "${slot.label} に「$savedName」を読み込みました。",
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            packStatus = status,
                            isBusy = false,
                            errorMessage = error.message ?: "フォントファイルの読み込みに失敗しました。",
                        )
                    }
                },
            )
        }
    }

    fun clearCustomFont(slot: DanmakuFontSlot) {
        if (_uiState.value.isBusy || _uiState.value.isDownloading) return
        _uiState.update { it.copy(isBusy = true, statusMessage = null, errorMessage = null) }
        viewModelScope.launch {
            withContext(ioDispatcher) { storage.deleteCustomFont(slot) }
            preferences.clearCustomFileName(slot)
            val status = withContext(ioDispatcher) { storage.inspectPackStatus() }
            if (_uiState.value.config.mode == DanmakuFontMode.CUSTOM) {
                DanmakuFontRegistry.reload(DanmakuFontMode.CUSTOM, storage, ioDispatcher)
            }
            _uiState.update {
                it.copy(
                    packStatus = status,
                    isBusy = false,
                    statusMessage = "${slot.label} のカスタムフォントをクリアしました。",
                )
            }
        }
    }

    override fun onCleared() {
        downloadJob?.cancel()
        super.onCleared()
    }
}
