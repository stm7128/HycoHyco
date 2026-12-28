package com.github.stm7128.hycohyco.player.danmaku

import android.graphics.Typeface
import com.github.stm7128.hycohyco.data.local.DanmakuFontPreferencesDataSource
import com.github.stm7128.hycohyco.data.local.DanmakuFontStorage
import com.github.stm7128.hycohyco.domain.model.CommentFont
import com.github.stm7128.hycohyco.domain.model.DanmakuFontMode
import com.github.stm7128.hycohyco.domain.model.DanmakuFontSlot
import java.io.File
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * 弾幕フォントのロード済み [Typeface] スナップショット。
 */
data class DanmakuTypefaceSnapshot(
    val defont: Typeface,
    val gothic: Typeface,
    val mincho: Typeface,
)

/**
 * 弾幕描画（[DanmakuCanvas]）と文字幅計測（[DanmakuTextMeasurer]）で同一の [Typeface] を共有するシングルトンレジストリ。
 *
 * 破損・欠損ファイルがあってもクラッシュさせず、該当スロットのみシステム標準へフォールバックする。
 */
object DanmakuFontRegistry {
    private val _revision = MutableStateFlow(0L)

    /** 適用中のフォント構成が更新されるたびにインクリメントされるリビジョン番号。 */
    val revision: StateFlow<Long> = _revision.asStateFlow()

    @Volatile
    private var snapshot: DanmakuTypefaceSnapshot? = null

    private val reloadMutex = Mutex()
    private val reloadGeneration = AtomicLong(0L)
    private var observerJob: Job? = null

    /**
     * アプリ起動時にバックグラウンド（[Dispatchers.IO]）で設定を購読し、非同期初期化する。
     */
    fun initializeAsync(
        storage: DanmakuFontStorage,
        preferences: DanmakuFontPreferencesDataSource,
        scope: CoroutineScope,
    ) {
        observerJob?.cancel()
        observerJob = preferences.config
            .map { it.mode }
            .distinctUntilChanged()
            .onEach { mode -> reload(mode, storage) }
            .launchIn(scope)
    }

    /**
     * 指定モードとストレージ内容から 3 スロットの [Typeface] を再読込し、[revision] を進める。
     */
    suspend fun reload(
        mode: DanmakuFontMode,
        storage: DanmakuFontStorage,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    ) {
        val generation = reloadGeneration.incrementAndGet()
        reloadMutex.withLock {
            if (generation != reloadGeneration.get()) return
            val next = withContext(ioDispatcher) {
                try {
                    buildSnapshot(mode, storage)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                    null
                }
            } ?: return
            if (generation != reloadGeneration.get()) return
            snapshot = next
            _revision.update { it + 1L }
        }
    }

    /**
     * 現在適用中の [CommentFont] に対応する [Typeface] を返す。
     * 未初期化時や JVM 単体テスト環境ではシステム標準フォントを返す（未モック環境での例外は呼び出し側で保護）。
     */
    fun resolveTypeface(font: CommentFont): Typeface {
        val current = snapshot
        if (current != null) {
            return when (font) {
                CommentFont.DEFONT -> current.defont
                CommentFont.GOTHIC -> current.gothic
                CommentFont.MINCHO -> current.mincho
            }
        }
        return createSystemTypeface(font)
    }

    /**
     * 3 スロットの [Typeface] スナップショットを返す。
     */
    fun currentSnapshot(): DanmakuTypefaceSnapshot =
        snapshot ?: DanmakuTypefaceSnapshot(
            defont = createSystemTypeface(CommentFont.DEFONT),
            gothic = createSystemTypeface(CommentFont.GOTHIC),
            mincho = createSystemTypeface(CommentFont.MINCHO),
        )

    private fun buildSnapshot(
        mode: DanmakuFontMode,
        storage: DanmakuFontStorage,
    ): DanmakuTypefaceSnapshot = DanmakuTypefaceSnapshot(
        defont = resolveForSlot(mode, DanmakuFontSlot.DEFONT, CommentFont.DEFONT, storage),
        gothic = resolveForSlot(mode, DanmakuFontSlot.GOTHIC, CommentFont.GOTHIC, storage),
        mincho = resolveForSlot(mode, DanmakuFontSlot.MINCHO, CommentFont.MINCHO, storage),
    )

    private fun resolveForSlot(
        mode: DanmakuFontMode,
        slot: DanmakuFontSlot,
        font: CommentFont,
        storage: DanmakuFontStorage,
    ): Typeface {
        when (mode) {
            DanmakuFontMode.SYSTEM -> Unit
            DanmakuFontMode.NOTO_COMPAT -> {
                tryLoadTypeface(storage.notoFileForSlot(slot))?.let { return it }
            }
            DanmakuFontMode.CUSTOM -> {
                tryLoadTypeface(storage.customFileForSlot(slot))?.let { return it }
                tryLoadTypeface(storage.notoFileForSlot(slot))?.let { return it }
            }
        }
        return createSystemTypeface(font)
    }

    private fun tryLoadTypeface(file: File): Typeface? {
        if (!DanmakuFontStorage.hasValidFontMagicHeader(file)) return null
        return try {
            Typeface.createFromFile(file)
        } catch (_: Throwable) {
            null
        }
    }

    private fun createSystemTypeface(font: CommentFont): Typeface = when (font) {
        CommentFont.DEFONT -> Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        CommentFont.GOTHIC -> Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        CommentFont.MINCHO -> Typeface.create(Typeface.SERIF, Typeface.NORMAL)
    }
}
