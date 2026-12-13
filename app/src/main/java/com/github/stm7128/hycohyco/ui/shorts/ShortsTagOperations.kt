package com.github.stm7128.hycohyco.ui.shorts

import com.github.stm7128.hycohyco.domain.model.TagMutationOperation
import com.github.stm7128.hycohyco.domain.model.VideoTag
import com.github.stm7128.hycohyco.domain.model.mergeNicodicMetadataFrom
import com.github.stm7128.hycohyco.ui.common.video.startTagEdit
import com.github.stm7128.hycohyco.ui.common.video.submitTagEdit
import com.github.stm7128.hycohyco.ui.common.video.successMessage
import kotlinx.coroutines.launch

fun ShortsViewModel.addTag(tagName: String) = submitSingleTagEdit(TagMutationOperation.Add(tagName.trim()))

fun ShortsViewModel.deleteTag(tagName: String) = submitSingleTagEdit(TagMutationOperation.Delete(tagName.trim()))

fun ShortsViewModel.toggleTagLock(tagName: String, targetLocked: Boolean) =
    submitSingleTagEdit(TagMutationOperation.SetLock(tagName.trim(), targetLocked))

fun ShortsViewModel.executeTagBatch(operations: List<TagMutationOperation>, successSummary: String) =
    submitTagEdit(operations, successSummary, isBatch = true)

fun ShortsViewModel.clearTagEditFeedback() = updateUiState {
    it.copy(tagEditState = it.tagEditState.copy(feedbackMessage = null, feedbackIsError = false))
}

/** 中断した送信がサーバー側で反映された場合に備え、次回の表示で詳細を取り直す */
internal fun ShortsViewModel.cancelTagEdit() {
    if (tagMutationJob?.isActive == true && uiState.value.tagEditState.isSubmitting) {
        uiState.value.activeDetail?.id?.let { pageCache.remove(it) }
    }
    tagMutationJob?.cancel()
}

/** 現在表示している一覧とページキャッシュへ大百科メタデータだけを反映する */
internal fun ShortsViewModel.enrichTagsWithNicodic(videoId: String, tags: List<VideoTag>) {
    if (tags.isEmpty()) return
    scope.launch {
        val enriched = videoRepository.enrichTagsWithNicodic(tags)
        pageCache.computeIfPresent(videoId) { _, cached ->
            cached.copy(detail = cached.detail.copy(tags = cached.detail.tags.mergeNicodicMetadataFrom(enriched)))
        }
        updateUiState { state ->
            val detail = state.activeDetail
            if (detail?.id == videoId) {
                state.copy(activeDetail = detail.copy(tags = detail.tags.mergeNicodicMetadataFrom(enriched)))
            } else {
                state
            }
        }
    }
}

private fun ShortsViewModel.submitSingleTagEdit(operation: TagMutationOperation) {
    if (operation.tag.isNotBlank()) submitTagEdit(listOf(operation), operation.successMessage(), isBatch = false)
}

private fun ShortsViewModel.submitTagEdit(
    operations: List<TagMutationOperation>,
    successSummary: String,
    isBatch: Boolean
) {
    val state = uiState.value
    val detail = state.activeDetail ?: return
    if (state.tagEditState.isSubmitting || operations.isEmpty()) return

    val guard = currentSessionGuard()
    val submission = detail.startTagEdit(operations)
    updateUiState {
        it.copy(
            tagEditState = submission,
            feedbackMessage = if (isBatch) it.feedbackMessage else submission.feedbackMessage
        )
    }
    if (!submission.isSubmitting) return

    tagMutationJob?.cancel()
    tagMutationJob = scope.launch {
        val updatedTags = videoRepository.submitTagEdit(
            detail = detail,
            operations = operations,
            successSummary = successSummary,
            submission = submission,
            isBatch = isBatch,
            expectedSession = guard,
            canPublish = { isSessionCurrent(guard) },
        ) { editState, tags ->
            if (!isSessionCurrent(guard)) return@submitTagEdit
            if (tags != null) {
                pageCache.computeIfPresent(detail.id) { _, cached ->
                    val merged = tags.mergeNicodicMetadataFrom(cached.detail.tags)
                    cached.copy(detail = cached.detail.copy(tags = merged))
                }
            }
            updateUiState { current ->
                val currentDetail = current.activeDetail
                if (!isSessionCurrent(guard) || currentDetail?.id != detail.id || current.tagEditState.submissionToken !== submission.submissionToken) {
                    return@updateUiState current
                }
                current.copy(
                    activeDetail = tags?.let { currentDetail.copy(tags = it.mergeNicodicMetadataFrom(currentDetail.tags)) } ?: currentDetail,
                    tagEditState = editState,
                    feedbackMessage = if (isBatch) current.feedbackMessage else editState.feedbackMessage
                )
            }
        }
        if (isSessionCurrent(guard)) {
            updatedTags?.let { enrichTagsWithNicodic(detail.id, it) }
        }
    }
}
