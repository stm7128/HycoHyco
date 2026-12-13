package com.github.stm7128.hycohyco.ui.player

import com.github.stm7128.hycohyco.domain.model.TagMutationOperation
import com.github.stm7128.hycohyco.domain.model.VideoTag
import com.github.stm7128.hycohyco.domain.model.mergeNicodicMetadataFrom
import com.github.stm7128.hycohyco.ui.common.video.startTagEdit
import com.github.stm7128.hycohyco.ui.common.video.submitTagEdit
import com.github.stm7128.hycohyco.ui.common.video.successMessage
import kotlinx.coroutines.launch

fun PlayerViewModel.addTag(tagName: String) = submitSingleTagEdit(TagMutationOperation.Add(tagName.trim()))

fun PlayerViewModel.deleteTag(tagName: String) = submitSingleTagEdit(TagMutationOperation.Delete(tagName.trim()))

fun PlayerViewModel.toggleTagLock(tagName: String, targetLocked: Boolean) =
    submitSingleTagEdit(TagMutationOperation.SetLock(tagName.trim(), targetLocked))

fun PlayerViewModel.executeTagBatch(operations: List<TagMutationOperation>, successSummary: String) =
    submitTagEdit(operations, successSummary, isBatch = true)

fun PlayerViewModel.clearTagEditFeedback() = updatePlayerUiState {
    it.copy(tagEditState = it.tagEditState.copy(feedbackMessage = null, feedbackIsError = false))
}

/** 照会中にタグが編集されても、現在の一覧へ大百科メタデータだけを反映する */
internal fun PlayerViewModel.enrichTagsWithNicodic(videoId: String, tags: List<VideoTag>) {
    if (tags.isEmpty()) return
    scope.launch {
        val enriched = videoRepository.enrichTagsWithNicodic(tags)
        updatePlayerUiState { state ->
            val detail = state.videoDetail
            if (detail?.id == videoId && !state.isOfflineMode) {
                state.copy(videoDetail = detail.copy(tags = detail.tags.mergeNicodicMetadataFrom(enriched)))
            } else {
                state
            }
        }
    }
}

private fun PlayerViewModel.submitSingleTagEdit(operation: TagMutationOperation) {
    if (operation.tag.isNotBlank()) submitTagEdit(listOf(operation), operation.successMessage(), isBatch = false)
}

private fun PlayerViewModel.submitTagEdit(
    operations: List<TagMutationOperation>,
    successSummary: String,
    isBatch: Boolean
) {
    val state = uiState.value
    val detail = state.videoDetail ?: return
    if (state.tagEditState.isSubmitting || operations.isEmpty()) return

    val guard = currentSessionGuard()
    val submission = detail.startTagEdit(operations, state.isOfflineMode)
    updatePlayerUiState {
        it.copy(
            tagEditState = submission,
            userFeedbackMessage = if (isBatch) it.userFeedbackMessage else submission.feedbackMessage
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
            updatePlayerUiState { current ->
                val currentDetail = current.videoDetail
                if (!isSessionCurrent(guard) || currentDetail?.id != detail.id || current.tagEditState.submissionToken !== submission.submissionToken) {
                    return@updatePlayerUiState current
                }
                current.copy(
                    videoDetail = tags?.let { currentDetail.copy(tags = it.mergeNicodicMetadataFrom(currentDetail.tags)) } ?: currentDetail,
                    tagEditState = editState,
                    userFeedbackMessage = if (isBatch) current.userFeedbackMessage else editState.feedbackMessage
                )
            }
        }
        if (isSessionCurrent(guard)) {
            updatedTags?.let { enrichTagsWithNicodic(detail.id, it) }
        }
    }
}
