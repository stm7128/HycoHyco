package com.github.stm7128.hycohyco.data.repository

import com.github.stm7128.hycohyco.data.api.NicoInteractionApiClient
import com.github.stm7128.hycohyco.data.api.nicoCommentEndpointUrl
import com.github.stm7128.hycohyco.data.local.AuthPreferencesDataSource
import com.github.stm7128.hycohyco.domain.model.CommentItem
import com.github.stm7128.hycohyco.domain.model.LikeResult
import com.github.stm7128.hycohyco.domain.repository.InteractionRepository
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import com.github.stm7128.hycohyco.domain.util.suspendRunCatching

/**
 * ニコニコ双方向インタラクションリポジトリの実装クラス
 */
class InteractionRepositoryImpl(
    private val interactionApiClient: NicoInteractionApiClient,
    private val authPreferencesDataSource: AuthPreferencesDataSource,
    private val sessionTracker: AccountSessionTracker? = null,
) : InteractionRepository {

    private suspend fun verifyCookie(
        expectedSession: SessionRequestGuard?,
        requireLoggedIn: Boolean = true,
        loginRequiredMessage: String = "ログインが必要です",
    ): Result<String> = suspendRunCatching {
        resolveVerifiedSessionCookie(
            authPreferencesDataSource = authPreferencesDataSource,
            sessionTracker = sessionTracker,
            expectedSession = expectedSession,
            requireLoggedIn = requireLoggedIn,
            loginRequiredMessage = loginRequiredMessage,
        )
    }

    override suspend fun likeVideo(videoId: String, expectedSession: SessionRequestGuard?): Result<LikeResult> {
        val cookie = verifyCookie(expectedSession, loginRequiredMessage = "「いいね！」を送信するにはログインが必要です")
            .getOrElse { return Result.failure(it) }
        return interactionApiClient.likeVideo(videoId, cookie)
    }

    override suspend fun unlikeVideo(videoId: String, expectedSession: SessionRequestGuard?): Result<Unit> {
        val cookie = verifyCookie(expectedSession, loginRequiredMessage = "「いいね！」を解除するにはログインが必要です")
            .getOrElse { return Result.failure(it) }
        return interactionApiClient.unlikeVideo(videoId, cookie)
    }

    override suspend fun followUser(userId: Long, expectedSession: SessionRequestGuard?): Result<Unit> {
        val cookie = verifyCookie(expectedSession, loginRequiredMessage = "フォローするにはログインが必要です")
            .getOrElse { return Result.failure(it) }
        return interactionApiClient.followUser(userId, cookie)
    }

    override suspend fun unfollowUser(userId: Long, expectedSession: SessionRequestGuard?): Result<Unit> {
        val cookie = verifyCookie(expectedSession, loginRequiredMessage = "フォロー解除するにはログインが必要です")
            .getOrElse { return Result.failure(it) }
        return interactionApiClient.unfollowUser(userId, cookie)
    }

    override suspend fun isUserFollowed(userId: Long, expectedSession: SessionRequestGuard?): Result<Boolean> {
        val cookie = verifyCookie(expectedSession, requireLoggedIn = false)
            .getOrElse { return Result.failure(it) }
        if (cookie.isBlank()) {
            return Result.success(false)
        }
        return interactionApiClient.checkIsFollowing(userId, cookie)
    }

    override suspend fun postComment(
        videoId: String,
        threadId: Long,
        serverUrl: String,
        body: String,
        commands: List<String>,
        vposMs: Long,
        expectedSession: SessionRequestGuard?,
    ): Result<CommentItem> {
        runCatching { nicoCommentEndpointUrl(serverUrl) }.onFailure { return Result.failure(it) }
        val keyCookie = verifyCookie(expectedSession, loginRequiredMessage = "コメントを投稿するにはログインが必要です")
            .getOrElse { return Result.failure(it) }
        val postKey = interactionApiClient.getPostKey(threadId, keyCookie)
            .getOrElse { return Result.failure(it) }
        val sendCookie = verifyCookie(expectedSession, loginRequiredMessage = "コメントを投稿するにはログインが必要です")
            .getOrElse { return Result.failure(it) }

        return interactionApiClient.postComment(
            serverUrl = serverUrl,
            threadId = threadId,
            videoId = videoId,
            body = body,
            commands = commands,
            vposMs = vposMs,
            postKey = postKey,
            userSessionCookie = sendCookie
        )
    }

    override suspend fun deleteComment(
        videoId: String,
        threadId: Long,
        serverUrl: String,
        commentId: String,
        commentNo: Long,
        expectedSession: SessionRequestGuard?,
    ): Result<Unit> {
        runCatching { nicoCommentEndpointUrl(serverUrl) }.onFailure { return Result.failure(it) }
        val keyCookie = verifyCookie(expectedSession, loginRequiredMessage = "コメントを削除するにはログインが必要です")
            .getOrElse { return Result.failure(it) }
        val deleteKey = interactionApiClient.getDeleteKey(threadId, keyCookie)
            .getOrElse { return Result.failure(it) }
        val sendCookie = verifyCookie(expectedSession, loginRequiredMessage = "コメントを削除するにはログインが必要です")
            .getOrElse { return Result.failure(it) }

        return interactionApiClient.deleteComment(
            serverUrl = serverUrl,
            threadId = threadId,
            videoId = videoId,
            commentId = commentId,
            commentNo = commentNo,
            deleteKey = deleteKey,
            userSessionCookie = sendCookie
        )
    }

    override suspend fun postNicoru(
        videoId: String,
        threadId: Long,
        serverUrl: String,
        commentNo: Long,
        commentBody: String,
        fork: String,
        expectedSession: SessionRequestGuard?,
    ): Result<Pair<String, Int>> {
        runCatching { nicoCommentEndpointUrl(serverUrl) }.onFailure { return Result.failure(it) }
        val keyCookie = verifyCookie(expectedSession, loginRequiredMessage = "ニコるにはログインが必要です")
            .getOrElse { return Result.failure(it) }
        val nicoruKey = interactionApiClient.getNicoruKey(threadId, keyCookie, fork)
            .getOrElse { return Result.failure(it) }
        val verified = verifyCookie(expectedSession, loginRequiredMessage = "ニコるにはログインが必要です")
        if (verified.isFailure) return Result.failure(verified.exceptionOrNull()!!)

        return interactionApiClient.postNicoru(
            serverUrl = serverUrl,
            threadId = threadId,
            videoId = videoId,
            commentNo = commentNo,
            commentBody = commentBody,
            nicoruKey = nicoruKey,
            fork = fork
        )
    }

    override suspend fun deleteNicoru(nicoruId: String, expectedSession: SessionRequestGuard?): Result<Unit> {
        val cookie = verifyCookie(expectedSession, loginRequiredMessage = "ニコる解除にはログインが必要です")
            .getOrElse { return Result.failure(it) }
        return interactionApiClient.deleteNicoru(nicoruId, cookie)
    }
}
