package com.github.stm7128.hycohyco.player

import androidx.media3.common.Player
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * M68-F1 の遷移トークン厳密一致（FR-02）および初回読み込み中ウィジェット操作（FR-07）の回帰テスト。
 */
class PlaybackCommandDispatcherTransitionTest {

    @Test
    fun `FR-02_遷移解除後は非nullトークンを拒否し遷移中はnullトークンを拒否する`() {
        val guard = NicoPlaybackTransitionGuard()
        guard.beginTransition(token = 1L, targetVideoId = "smB", desiredPlayWhenReady = false)
        assertFalse(guard.resolveForPrepare(token = null))
        assertFalse(guard.completeTransition(token = null))
        assertTrue(guard.resolveForPrepare(token = 1L))

        guard.clear()
        assertFalse(guard.resolveForPrepare(token = 1L))
        assertFalse(guard.completeTransition(token = 1L))
        assertTrue(guard.resolveForPrepare(token = null))
        assertTrue(guard.completeTransition(token = null))
    }

    @Test
    fun `FR-07_初回読み込み中のウィジェット一時停止とシークはControllerとフォールバック両経路でリセットしない`() {
        var pauseCalled = false
        var seekCalled = false
        val emptyController = Proxy.newProxyInstance(
            Player::class.java.classLoader,
            arrayOf(Player::class.java),
        ) { _, method, _ ->
            when (method.name) {
                "getMediaItemCount" -> 0
                "pause" -> { pauseCalled = true; Unit }
                "seekTo" -> { seekCalled = true; Unit }
                else -> 0
            }
        } as Player

        // Controller 経路: 初回読み込み中（mediaItemCount=0, isTransitioning=true）の一時停止とシーク
        val pauseViaController = executeWidgetActionWithSession(
            actionLabel = "再生/一時停止",
            isTransitioning = true,
            controller = emptyController,
            controllerAction = { player, transitioning ->
                if (transitioning) { player.pause(); true } else false
            },
            localMediaCountProvider = { 0 },
            ensurePlaybackServiceStarted = { true },
            fallbackAction = { false },
        )
        assertTrue(pauseCalled)
        assertTrue(pauseViaController.executed)
        assertFalse(pauseViaController.shouldResetWidget)
        assertFalse(pauseViaController.shouldOpenApp)

        val seekViaController = executeWidgetActionWithSession(
            actionLabel = "シーク",
            isTransitioning = true,
            controller = emptyController,
            controllerAction = { _, transitioning -> transitioning },
            localMediaCountProvider = { 0 },
            ensurePlaybackServiceStarted = { true },
            fallbackAction = { false },
        )
        assertFalse(seekCalled)
        assertEquals(WidgetCommandResult(executed = true, shouldOpenApp = false, shouldResetWidget = false), seekViaController)

        // フォールバック経路: mediaItemCount=0 でも isTransitioning=true なら一時停止予約と無害シークが成功扱い
        var fallbackToggled = false
        val pauseViaFallback = executeWidgetActionWithSession(
            actionLabel = "再生/一時停止",
            isTransitioning = true,
            controller = null,
            controllerAction = { _, _ -> false },
            localMediaCountProvider = { 0 },
            ensurePlaybackServiceStarted = { true },
            fallbackAction = { fallbackToggled = true; true },
        )
        assertTrue(fallbackToggled)
        assertEquals(WidgetCommandResult(executed = true, shouldOpenApp = false, shouldResetWidget = false), pauseViaFallback)

        // 非遷移時（isTransitioning=false）で mediaItemCount=0 のときは従来どおり未再生リセット＋アプリ起動
        val idleResult = executeWidgetActionWithSession(
            actionLabel = "再生/一時停止",
            isTransitioning = false,
            controller = emptyController,
            controllerAction = { _, _ -> true },
            localMediaCountProvider = { 0 },
            ensurePlaybackServiceStarted = { true },
            fallbackAction = { true },
        )
        assertEquals(WidgetCommandResult(executed = false, shouldOpenApp = true, shouldResetWidget = true), idleResult)
    }
}
