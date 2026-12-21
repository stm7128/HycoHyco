package com.github.stm7128.hycohyco.data.diagnostics

import java.util.concurrent.atomic.AtomicBoolean

/**
 * 既存の [Thread.UncaughtExceptionHandler] を保持し、有効時のみ最小診断情報を同期記録して
 * 必ず既存ハンドラへ委譲するクラッシュハンドラ。
 *
 * 通信・DI 解決・コルーチン待機・DB ロックは一切行わない。
 * 再入・並行クラッシュ時は二重書込を抑止し、保存失敗や OOM 時も通常終了処理を妨げない。
 */
internal class CrashDiagnosticsUncaughtHandler(
    private val store: CrashDiagnosticsStore,
    private val previousHandler: Thread.UncaughtExceptionHandler?,
) : Thread.UncaughtExceptionHandler {

    private val handlingCrash = AtomicBoolean(false)

    override fun uncaughtException(thread: Thread, throwable: Throwable) {
        val acquired = try {
            if (store.isEnabled()) handlingCrash.compareAndSet(false, true) else false
        } catch (_: Throwable) {
            false
        }

        try {
            if (acquired) {
                val expectedGeneration = store.currentGeneration()
                val record = buildCrashDiagnosticRecord(
                    throwable = throwable,
                    appVersion = store.appVersion,
                    apiLevel = store.apiLevel,
                )
                store.writeRecordDuringCrash(record, expectedGeneration)
            }
        } catch (_: Throwable) {
            // 書込不能・容量不足・メモリ不足時も既存ハンドラへの委譲を最優先する
        } finally {
            try {
                previousHandler?.uncaughtException(thread, throwable)
            } finally {
                if (acquired) {
                    handlingCrash.set(false)
                }
            }
        }
    }

    companion object {
        /**
         * 既定の未捕捉例外ハンドラを冪等にラップする。
         * 同一 [store] のラッパーがすでに登録済みであれば二重ラップしない。
         */
        fun install(store: CrashDiagnosticsStore): CrashDiagnosticsUncaughtHandler {
            val current = Thread.getDefaultUncaughtExceptionHandler()
            if (current is CrashDiagnosticsUncaughtHandler && current.store === store) {
                return current
            }
            val wrapper = CrashDiagnosticsUncaughtHandler(store = store, previousHandler = current)
            Thread.setDefaultUncaughtExceptionHandler(wrapper)
            return wrapper
        }
    }
}
