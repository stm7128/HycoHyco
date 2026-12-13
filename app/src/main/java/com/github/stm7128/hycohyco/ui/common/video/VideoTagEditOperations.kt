package com.github.stm7128.hycohyco.ui.common.video

import com.github.stm7128.hycohyco.domain.model.TagBatchMutationResult
import com.github.stm7128.hycohyco.domain.model.TagMutationOperation
import com.github.stm7128.hycohyco.domain.model.VideoDetail
import com.github.stm7128.hycohyco.domain.model.VideoTag
import com.github.stm7128.hycohyco.domain.repository.VideoRepository
import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard

internal data class BatchTagDeletePlan(
    val selectedCount: Int,
    val targetTags: List<VideoTag>,
    val lockedExcludedCount: Int,
) {
    val deletableCount: Int get() = targetTags.size
    val canExecute: Boolean get() = targetTags.isNotEmpty()
}

/** 選択されたタグ一覧から一括削除の実行対象とロック済み除外数を算出する。 */
internal fun buildBatchTagDeletePlan(selected: List<VideoTag>): BatchTagDeletePlan {
    val (locked, unlocked) = selected.partition { it.isLocked }
    return BatchTagDeletePlan(
        selectedCount = selected.size,
        targetTags = unlocked,
        lockedExcludedCount = locked.size,
    )
}

internal fun VideoDetail.startTagEdit(
    operations: List<TagMutationOperation>,
    isOfflineMode: Boolean = false
): VideoTagEditState {
    val error = when {
        isOfflineMode -> "オフライン再生中はタグを編集できません"
        !isTagEditable -> "この動画のタグは編集できません"
        !isOwner && operations.any { it is TagMutationOperation.SetLock } ->
            "タグのロックや解除は動画の投稿者本人のみ行えます"
        else -> null
    }
    return VideoTagEditState(
        isSubmitting = error == null,
        progressText = if (error == null) tagProgressText(0, operations.size) else null,
        feedbackMessage = error,
        feedbackIsError = error != null,
        submissionToken = Any()
    )
}

internal fun TagMutationOperation.successMessage(): String = when (this) {
    is TagMutationOperation.Add -> "タグ「$tag」を追加しました"
    is TagMutationOperation.Delete -> "タグ「$tag」を削除しました"
    is TagMutationOperation.SetLock -> if (isLocked) "タグ「$tag」をロックしました" else "タグ「$tag」のロックを解除しました"
}

/** 確定済みタグを順次通知し、最後にシート用の結果と大百科補完の対象を返す */
internal suspend fun VideoRepository.submitTagEdit(
    detail: VideoDetail,
    operations: List<TagMutationOperation>,
    successSummary: String,
    submission: VideoTagEditState,
    isBatch: Boolean,
    expectedSession: SessionRequestGuard? = null,
    canPublish: () -> Boolean = { true },
    publish: (VideoTagEditState, List<VideoTag>?) -> Unit
): List<VideoTag>? {
    val result = if (isBatch) {
        executeVideoTagOperations(detail.id, operations, detail.tags, detail.tagEditKey, expectedSession) { progress ->
            if (!canPublish()) return@executeVideoTagOperations
            val processed = progress.completedCount + progress.skippedCount
            publish(
                submission.copy(progressText = tagProgressText(processed, progress.totalCount)),
                progress.tags.takeIf { progress.completedCount > 0 }
            )
        }
    } else {
        submitSingleTagEdit(detail, operations.single(), expectedSession).map { TagBatchMutationResult(it, 1, completedCount = 1) }
    }.getOrElse { error ->
        TagBatchMutationResult(detail.tags, operations.size, failureMessage = error.message ?: "タグの編集に失敗しました")
    }

    if (!canPublish()) return null

    val tags = result.tags.takeIf { result.completedCount > 0 }
    val message = buildList {
        val failure = result.failureMessage
        if (failure != null) {
            add(if (isBatch) "${result.completedCount} 件処理後に失敗しました（$failure）" else failure)
        } else if (result.completedCount > 0) {
            add(successSummary)
        }
        if (result.skippedCount > 0) add("ロック中のタグ ${result.skippedCount} 件をスキップしました")
    }.joinToString("\n")
    publish(
        submission.copy(
            isSubmitting = false,
            progressText = null,
            feedbackMessage = message,
            feedbackIsError = result.failureMessage != null,
            completedCount = result.completedCount
        ),
        tags
    )
    return tags
}

private suspend fun VideoRepository.submitSingleTagEdit(
    detail: VideoDetail,
    operation: TagMutationOperation,
    expectedSession: SessionRequestGuard?,
) = when (operation) {
    is TagMutationOperation.Add -> addVideoTag(detail.id, operation.tag, detail.tagEditKey, expectedSession)
    is TagMutationOperation.Delete -> deleteVideoTag(detail.id, operation.tag, detail.tagEditKey, expectedSession)
    is TagMutationOperation.SetLock -> setVideoTagLock(detail.id, operation.tag, operation.isLocked, detail.tagEditKey, expectedSession)
}

private fun tagProgressText(processed: Int, total: Int) = "$processed / $total 件を処理中"
