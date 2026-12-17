package com.github.stm7128.hycohyco.data.repository

import com.github.stm7128.hycohyco.data.api.toDomainComments
import com.github.stm7128.hycohyco.data.local.db.DownloadDao
import com.github.stm7128.hycohyco.data.model.NvCommentResponseRootDto
import com.github.stm7128.hycohyco.domain.model.CommentCommandParser
import com.github.stm7128.hycohyco.domain.model.CommentFork
import com.github.stm7128.hycohyco.domain.model.CommentItem
import com.github.stm7128.hycohyco.domain.model.clearAccountOwnership
import com.github.stm7128.hycohyco.domain.model.DownloadEnqueueResult
import com.github.stm7128.hycohyco.domain.model.DownloadStatus
import com.github.stm7128.hycohyco.domain.model.DownloadedVideoItem
import com.github.stm7128.hycohyco.domain.repository.DownloadRepository
import com.github.stm7128.hycohyco.domain.repository.LocalCommentsLoadResult
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File

/**
 * [DownloadRepository] の実装クラス
 */
class DownloadRepositoryImpl(
    private val downloadDao: DownloadDao,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : DownloadRepository {

    override fun getAllDownloads(): Flow<List<DownloadedVideoItem>> {
        return downloadDao.observeChanges().map {
            downloadDao.getAllDownloads()
        }.flowOn(ioDispatcher)
    }

    override fun getDownload(videoId: String): DownloadedVideoItem? {
        return downloadDao.getDownload(videoId)
    }

    override fun getDownloadFlow(videoId: String): Flow<DownloadedVideoItem?> {
        return downloadDao.observeChanges().map {
            downloadDao.getDownload(videoId)
        }.flowOn(ioDispatcher)
    }

    override fun reserveDownload(item: DownloadedVideoItem): DownloadEnqueueResult = downloadDao.reserve(item)

    override fun updateProgress(videoId: String, progressPercent: Int) {
        downloadDao.updateProgress(videoId, progressPercent)
    }

    override fun updateProgressIfCurrent(
        videoId: String,
        expectedReservationId: String,
        progressPercent: Int,
    ): Boolean = downloadDao.updateProgressIfCurrent(videoId, expectedReservationId, progressPercent)

    override fun assignReservationIdIfEmpty(videoId: String, newReservationId: String): Boolean =
        downloadDao.assignReservationIdIfEmpty(videoId, newReservationId)

    override fun updateStatus(
        videoId: String,
        status: DownloadStatus,
        progressPercent: Int,
        errorMessage: String?
    ) {
        downloadDao.updateStatus(videoId, status, progressPercent, errorMessage)
    }

    override fun updateStatusIfCurrent(
        videoId: String,
        expectedStatus: DownloadStatus,
        newStatus: DownloadStatus,
        progressPercent: Int,
        errorMessage: String?,
        expectedReservationId: String?,
    ): Boolean = downloadDao.updateStatusIfCurrent(
        videoId = videoId,
        expectedStatus = expectedStatus,
        newStatus = newStatus,
        progressPercent = progressPercent,
        errorMessage = errorMessage,
        expectedReservationId = expectedReservationId,
    )

    override fun updateStatusIfLegacyEmptyReservation(
        videoId: String,
        expectedStatus: DownloadStatus,
        newStatus: DownloadStatus,
        progressPercent: Int,
        errorMessage: String?,
    ): Boolean = downloadDao.updateStatusIfLegacyEmptyReservation(
        videoId = videoId,
        expectedStatus = expectedStatus,
        newStatus = newStatus,
        progressPercent = progressPercent,
        errorMessage = errorMessage,
    )

    override fun markCompleted(
        videoId: String,
        mediaPath: String,
        commentsPath: String,
        thumbnailPath: String?,
        mediaSize: Long,
        commentsSize: Long
    ) {
        downloadDao.markCompleted(
            videoId = videoId,
            mediaPath = mediaPath,
            commentsPath = commentsPath,
            thumbnailPath = thumbnailPath,
            mediaSize = mediaSize,
            commentsSize = commentsSize
        )
    }

    override fun markCompletedIfCurrent(
        videoId: String,
        expectedReservationId: String,
        mediaPath: String,
        commentsPath: String,
        thumbnailPath: String?,
        mediaSize: Long,
        commentsSize: Long,
    ): Boolean = downloadDao.markCompletedIfCurrent(
        videoId = videoId,
        expectedReservationId = expectedReservationId,
        mediaPath = mediaPath,
        commentsPath = commentsPath,
        thumbnailPath = thumbnailPath,
        mediaSize = mediaSize,
        commentsSize = commentsSize,
    )

    override fun deleteDownload(videoId: String) {
        downloadDao.delete(videoId)
    }

    override fun deleteDownloadIfCurrent(videoId: String, expectedReservationId: String): Int =
        downloadDao.deleteIfCurrent(videoId, expectedReservationId)

    override fun getTotalDownloadSizeBytes(): Long {
        return downloadDao.getTotalSizeBytes()
    }

    private val commentJsonParser = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    override fun loadLocalComments(commentsFilePath: String?): List<CommentItem> =
        loadSanitizedLocalCommentsFile(commentsFilePath, commentJsonParser)

    override fun loadLocalCommentsResult(commentsFilePath: String?): LocalCommentsLoadResult =
        loadSanitizedLocalCommentsFileResult(commentsFilePath, commentJsonParser)
}

internal fun loadSanitizedLocalCommentsFile(
    commentsFilePath: String?,
    json: Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    },
): List<CommentItem> {
    return loadSanitizedLocalCommentsFileResult(commentsFilePath, json).comments
}

internal fun loadSanitizedLocalCommentsFileResult(
    commentsFilePath: String?,
    json: Json = Json { ignoreUnknownKeys = true; isLenient = true },
): LocalCommentsLoadResult {
    if (commentsFilePath.isNullOrBlank()) return LocalCommentsLoadResult(emptyList(), false)
    val file = File(commentsFilePath)
    if (!file.exists()) return LocalCommentsLoadResult(emptyList(), false)

    return try {
        val content = file.readText()
        val rootDto = json.decodeFromString<NvCommentResponseRootDto>(content)
        // 旧形式の取得失敗マーカー {} やエラー応答は「コメントなし」と区別する
        if (rootDto.meta?.status !in 200..299 || rootDto.data == null) {
            return LocalCommentsLoadResult(emptyList(), false)
        }
        LocalCommentsLoadResult(rootDto.toDomainComments().map { it.clearAccountOwnership() }, true)
    } catch (_: Exception) {
        LocalCommentsLoadResult(emptyList(), false)
    }
}
