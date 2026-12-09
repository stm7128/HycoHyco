package com.github.stm7128.hycohyco.ui.common.video

import com.github.stm7128.hycohyco.domain.model.TagMutationOperation

/** 動画詳細のタグ欄から呼び出す操作 */
data class VideoTagActions(
    val onTagClick: (String) -> Unit = {},
    val onAddTag: (String) -> Unit = {},
    val onDeleteTag: (String) -> Unit = {},
    val onToggleTagLock: (String, Boolean) -> Unit = { _, _ -> },
    val onBatchOperations: ((List<TagMutationOperation>, String) -> Unit)? = null,
    val onClearEditFeedback: () -> Unit = {}
)

/** タグ編集シートで共有する進捗と結果 */
data class VideoTagEditState(
    val isSubmitting: Boolean = false,
    val progressText: String? = null,
    val feedbackMessage: String? = null,
    val feedbackIsError: Boolean = false,
    val completedCount: Int = 0,
    val submissionToken: Any? = null
)
