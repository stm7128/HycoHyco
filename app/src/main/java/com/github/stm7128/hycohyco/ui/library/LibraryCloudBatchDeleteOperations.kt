package com.github.stm7128.hycohyco.ui.library

import com.github.stm7128.hycohyco.data.api.NicoApiException
import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import java.io.IOException
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex

internal const val CLOUD_BATCH_REQUEST_INTERVAL_MS = 120L
internal const val DEFAULT_RATE_LIMIT_COOLDOWN_SECONDS = 60L
private const val MAX_CONSECUTIVE_5XX_ERRORS = 3

/** クラウド一括操作の中断理由。 */
enum class CloudBatchStopReason {
    NONE,
    UNAUTHORIZED_401,
    FORBIDDEN_403,
    RATE_LIMITED_429,
    SERVER_ERROR_LIMIT,
    NETWORK_ERROR,
    SESSION_CHANGED,
    CANCELLED,
}

/** クラウド一括削除・解除の結果集計（不変条件: 全件数 == 6 カウントの総和）。 */
data class CloudBatchDeleteResult<T>(
    val totalCount: Int,
    val succeededKeys: List<T> = emptyList(),
    val alreadyDeleted404Count: Int = 0,
    val invalidIdFailedCount: Int = 0,
    val failedCount: Int = 0,
    val unknownCount: Int = 0,
    val unprocessedCount: Int = 0,
    val stopReason: CloudBatchStopReason = CloudBatchStopReason.NONE,
    val retryAfterSeconds: Long? = null,
) {
    val succeededCount: Int get() = succeededKeys.size

    val shouldReload: Boolean
        get() = when (stopReason) {
            CloudBatchStopReason.UNAUTHORIZED_401,
            CloudBatchStopReason.FORBIDDEN_403,
            CloudBatchStopReason.RATE_LIMITED_429,
            CloudBatchStopReason.NETWORK_ERROR,
            CloudBatchStopReason.SESSION_CHANGED,
            CloudBatchStopReason.CANCELLED,
            -> false
            CloudBatchStopReason.SERVER_ERROR_LIMIT -> succeededKeys.isNotEmpty()
            CloudBatchStopReason.NONE -> succeededKeys.isNotEmpty() || alreadyDeleted404Count > 0
        }
}

/** クラウド画面で自動更新・自動ページング追加取得を許可してよいか判定する（操作中・エラー抑止・429クールダウン中は抑止）。 */
internal fun isCloudScopeAutoLoadAllowed(
    state: LibraryUiState,
    scope: LibrarySelectionScope,
    nowMs: Long = System.currentTimeMillis(),
): Boolean {
    if (state.selectionState.isBusy) return false
    if (scope in state.suppressedAutoReloadScopes) return false
    val untilMs = state.cloudRateLimitUntilMs[scope] ?: return true
    return nowMs >= untilMs
}

/**
 * `SessionRequestGuard`（Cookie 保持）を ViewModel 外・UI 状態へ露出せず、
 * 使い捨て確認トークン・二重送信防止 `Mutex`・操作所有権 ID を管理するホルダ。
 */
internal class CloudBatchCoordinator {
    val mutationMutex = Mutex()
    internal var clockMs: () -> Long = System::currentTimeMillis
    private val tokenGenerator = AtomicLong(1L)
    private val operationIdGenerator = AtomicLong(1L)
    private var activeToken: Long? = null
    private var activeGuard: SessionRequestGuard? = null

    @Volatile
    private var activeOperationId: Long? = null

    val isMutationRunning: Boolean
        get() = activeOperationId != null || mutationMutex.isLocked

    fun currentTimeMs(): Long = clockMs()

    fun nextOperationId(): Long = operationIdGenerator.getAndIncrement()

    fun markOperationStarted(operationId: Long) {
        activeOperationId = operationId
    }

    fun releaseOperation(operationId: Long) {
        if (activeOperationId == operationId) {
            activeOperationId = null
        }
        if (mutationMutex.isLocked) {
            mutationMutex.unlock()
        }
    }

    /** 確認ダイアログ表示時にトークンを発行し、裏側だけで `SessionRequestGuard` を保持する。 */
    fun issueConfirmation(guard: SessionRequestGuard): Long {
        val token = tokenGenerator.getAndIncrement()
        activeToken = token
        activeGuard = guard
        return token
    }

    /** トークンを 1 回消費して保持中の [SessionRequestGuard] を返す。不一致時は `null`。 */
    fun consumeConfirmation(token: Long): SessionRequestGuard? {
        if (activeToken != token) return null
        val guard = activeGuard
        activeToken = null
        activeGuard = null
        return guard
    }

    fun invalidate() {
        activeToken = null
        activeGuard = null
    }
}

/**
 * クラウド削除・解除リクエストを順次実行し、HTTP ステータス・429・404・中断・送信後キャンセルを全 12 ケースへ分類する。
 */
internal suspend fun <T> executeCloudBatchDelete(
    targets: List<T>,
    validateId: (T) -> Boolean,
    isSessionCurrent: () -> Boolean,
    sendDelete: suspend (T) -> Result<Unit>,
    intervalMs: Long = CLOUD_BATCH_REQUEST_INTERVAL_MS,
    onCancelledResult: ((CloudBatchDeleteResult<T>) -> Unit)? = null,
): CloudBatchDeleteResult<T> {
    if (targets.isEmpty()) return CloudBatchDeleteResult(totalCount = 0)
    val succeeded = mutableListOf<T>()
    var alreadyDeleted404 = 0
    var invalidIdFailed = 0
    var failed = 0
    var unknown = 0
    var unprocessed = 0
    var consecutive5xx = 0
    var stopReason = CloudBatchStopReason.NONE
    var retryAfterSeconds: Long? = null

    fun snapshotResult() = CloudBatchDeleteResult(
        totalCount = targets.size,
        succeededKeys = succeeded.toList(),
        alreadyDeleted404Count = alreadyDeleted404,
        invalidIdFailedCount = invalidIdFailed,
        failedCount = failed,
        unknownCount = unknown,
        unprocessedCount = unprocessed,
        stopReason = stopReason,
        retryAfterSeconds = retryAfterSeconds,
    )

    for ((index, target) in targets.withIndex()) {
        if (!currentCoroutineContext().isActive) {
            stopReason = CloudBatchStopReason.CANCELLED; unprocessed = targets.size - index
            onCancelledResult?.invoke(snapshotResult()); currentCoroutineContext().ensureActive()
        }
        if (!isSessionCurrent()) {
            stopReason = CloudBatchStopReason.SESSION_CHANGED; unprocessed = targets.size - index; break
        }
        if (!validateId(target)) { invalidIdFailed++; continue }
        if (index > 0 && intervalMs > 0L) {
            try { delay(intervalMs) } catch (ce: CancellationException) {
                stopReason = CloudBatchStopReason.CANCELLED; unprocessed = targets.size - index
                onCancelledResult?.invoke(snapshotResult()); throw ce
            }
        }
        if (!isSessionCurrent()) {
            stopReason = CloudBatchStopReason.SESSION_CHANGED; unprocessed = targets.size - index; break
        }
        val result = try { sendDelete(target) } catch (ce: CancellationException) {
            // 送信開始後のキャンセルは結果未確定を計測した上で CancellationException を正規伝播する
            unknown++; stopReason = CloudBatchStopReason.CANCELLED; unprocessed = targets.size - index - 1
            onCancelledResult?.invoke(snapshotResult()); throw ce
        } catch (io: IOException) {
            unknown++; stopReason = CloudBatchStopReason.NETWORK_ERROR; unprocessed = targets.size - index - 1; break
        }

        if (result.isSuccess) {
            succeeded.add(target)
            consecutive5xx = 0
            continue
        }

        val error = result.exceptionOrNull()
        when {
            error is CancellationException -> {
                unknown++
                stopReason = if (isSessionCurrent()) CloudBatchStopReason.CANCELLED else CloudBatchStopReason.SESSION_CHANGED
                unprocessed = targets.size - index - 1
                onCancelledResult?.invoke(snapshotResult())
                throw error
            }
            error is NicoApiException && error.statusCode == 401 -> {
                failed++
                stopReason = CloudBatchStopReason.UNAUTHORIZED_401
                unprocessed = targets.size - index - 1
                break
            }
            error is NicoApiException && error.statusCode == 403 -> {
                failed++
                stopReason = CloudBatchStopReason.FORBIDDEN_403
                unprocessed = targets.size - index - 1
                break
            }
            error is NicoApiException && error.statusCode == 404 -> {
                alreadyDeleted404++
                consecutive5xx = 0
            }
            error is NicoApiException && error.statusCode == 429 -> {
                failed++
                retryAfterSeconds = error.retryAfterSeconds
                stopReason = CloudBatchStopReason.RATE_LIMITED_429
                unprocessed = targets.size - index - 1
                break
            }
            error is NicoApiException && error.statusCode in 500..599 -> {
                unknown++
                consecutive5xx++
                if (consecutive5xx >= MAX_CONSECUTIVE_5XX_ERRORS) {
                    stopReason = CloudBatchStopReason.SERVER_ERROR_LIMIT
                    unprocessed = targets.size - index - 1
                    break
                }
            }
            else -> {
                unknown++
                stopReason = CloudBatchStopReason.NETWORK_ERROR
                unprocessed = targets.size - index - 1
                break
            }
        }
    }

    return CloudBatchDeleteResult(
        totalCount = targets.size,
        succeededKeys = succeeded,
        alreadyDeleted404Count = alreadyDeleted404,
        invalidIdFailedCount = invalidIdFailed,
        failedCount = failed,
        unknownCount = unknown,
        unprocessedCount = unprocessed,
        stopReason = stopReason,
        retryAfterSeconds = retryAfterSeconds,
    )
}

/** 集計結果を UI 表示用の簡潔な日本語メッセージへ整形する。 */
internal fun buildCloudBatchDeleteSummaryMessage(
    actionLabel: String,
    result: CloudBatchDeleteResult<*>,
): String {
    val parts = mutableListOf<String>()
    if (result.succeededCount > 0) parts += "${result.succeededCount}件を${actionLabel}しました"
    if (result.alreadyDeleted404Count > 0) parts += "既削除候補 ${result.alreadyDeleted404Count}件（再確認対象）"
    if (result.invalidIdFailedCount > 0) parts += "対象ID不正 ${result.invalidIdFailedCount}件"
    if (result.failedCount > 0) parts += "失敗 ${result.failedCount}件"
    if (result.unknownCount > 0) parts += "結果未確定 ${result.unknownCount}件"
    if (result.unprocessedCount > 0) parts += "未処理 ${result.unprocessedCount}件"

    val suffix = when (result.stopReason) {
        CloudBatchStopReason.UNAUTHORIZED_401 -> "（再ログインが必要です）"
        CloudBatchStopReason.FORBIDDEN_403 -> "（権限エラーで中断しました）"
        CloudBatchStopReason.RATE_LIMITED_429 -> result.retryAfterSeconds?.let { "（${it}秒後に再試行してください）" } ?: "（アクセス集中により中断しました）"
        CloudBatchStopReason.NETWORK_ERROR -> "（通信状況を確認のうえ再確認してください）"
        CloudBatchStopReason.SESSION_CHANGED -> "（アカウント切替により中断しました）"
        CloudBatchStopReason.CANCELLED -> "（処理を中断しました）"
        CloudBatchStopReason.SERVER_ERROR_LIMIT -> "（サーバーエラー連続のため中断しました）"
        CloudBatchStopReason.NONE -> ""
    }
    val base = if (parts.isEmpty()) "処理対象はありませんでした" else parts.joinToString("・")
    return base + suffix
}
