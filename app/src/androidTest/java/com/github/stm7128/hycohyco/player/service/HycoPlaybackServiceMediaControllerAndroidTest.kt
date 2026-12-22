package com.github.stm7128.hycohyco.player.service

import android.content.ComponentName
import android.content.Context
import android.app.Instrumentation
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.github.stm7128.hycohyco.player.NicoPlaybackManager
import com.github.stm7128.hycohyco.player.PlaybackQueueBridge
import com.github.stm7128.hycohyco.player.QueueSkipAvailability
import com.google.common.util.concurrent.ListenableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext

/**
 * M68-F7（T-01 / F7-R02 / P01 / P06）：実 [HycoPlaybackService] への [MediaController] 接続、
 * 非同期スキップ完了待機、Main スレッド破棄制約、4 位置別前後コマンド期待値マトリクスの結合検証。
 */
@RunWith(AndroidJUnit4::class)
class HycoPlaybackServiceMediaControllerAndroidTest {

    @Test
    fun `P01_P06_実MediaControllerが全キュー位置のコマンド期待値と非同期スキップ完了に整合する`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        lateinit var playbackManager: NicoPlaybackManager
        instrumentation.runOnMainSync {
            playbackManager = GlobalContext.get().get<NicoPlaybackManager>()
        }
        val bridge = GlobalContext.get().get<PlaybackQueueBridge>()
        val owner = Any()
        val nextInvokedCount = AtomicInteger(0)
        val skipInvokedLatch = CountDownLatch(1)
        bridge.attachNavigator(
            owner = owner,
            onSkipPrevious = { true },
            onSkipNext = {
                nextInvokedCount.incrementAndGet()
                skipInvokedLatch.countDown()
                true
            },
        )
        bridge.updateAvailability(
            owner,
            QueueSkipAvailability(isQueueActive = true, canSkipPrevious = false, canSkipNext = true),
        )

        val token = SessionToken(context, ComponentName(context, HycoPlaybackService::class.java))
        val future: ListenableFuture<MediaController> = MediaController.Builder(context, token).buildAsync()
        var controller: MediaController? = null
        try {
            controller = future.get(10, TimeUnit.SECONDS)
            val activeController = requireNotNull(controller)

            // 1. 実 QueueAwareSessionPlayer インスタンスでの 4 位置一致確認
            instrumentation.runOnMainSync {
                val directWrapper = QueueAwareSessionPlayer(playbackManager.exoPlayer, bridge, playbackManager.sessionControlDelegate)
                try {
                    verifyQueueMatrix(bridge, owner) {
                        val cmds = directWrapper.availableCommands
                        for (cmd in SKIP_COMMANDS) {
                            assertEquals(cmds.contains(cmd), directWrapper.isCommandAvailable(cmd))
                        }
                        SKIP_COMMANDS.map { cmds.contains(it) }
                    }
                } finally {
                    directWrapper.dispose()
                }
            }

            // 2. 実 MediaController 経由での先頭・中間・末尾・単一マトリクス待機検証 + 非同期 skip 実行検証
            for ((availability, expected) in QUEUE_EXPECTATIONS) {
                awaitExpectedSkipCommands(
                    instrumentation = instrumentation,
                    activeController = activeController,
                    bridge = bridge,
                    owner = owner,
                    availability = availability,
                    expected = expected,
                )
            }

            // 3. 先頭状態へ戻して COMMAND_SEEK_TO_NEXT 有効化を待機してから seekToNext() を要求する
            awaitExpectedSkipCommands(
                instrumentation = instrumentation,
                activeController = activeController,
                bridge = bridge,
                owner = owner,
                availability = QueueSkipAvailability(isQueueActive = true, canSkipPrevious = false, canSkipNext = true),
                expected = listOf(false, false, true, true),
            )
            instrumentation.runOnMainSync { activeController.seekToNext() }
            assertTrue(skipInvokedLatch.await(5, TimeUnit.SECONDS))
            assertEquals(1, nextInvokedCount.get())
        } finally {
            instrumentation.runOnMainSync {
                MediaController.releaseFuture(future)
                bridge.detachNavigator(owner)
                playbackManager.stop()
            }
        }
    }

    private fun awaitExpectedSkipCommands(
        instrumentation: Instrumentation,
        activeController: MediaController,
        bridge: PlaybackQueueBridge,
        owner: Any,
        availability: QueueSkipAvailability,
        expected: List<Boolean>,
    ) {
        val matchedLatch = CountDownLatch(1)
        val observedRef = AtomicReference<List<Boolean>>(emptyList())
        val listener = object : Player.Listener {
            override fun onAvailableCommandsChanged(availableCommands: Player.Commands) {
                val actual = SKIP_COMMANDS.map { availableCommands.contains(it) }
                if (actual == expected) {
                    observedRef.set(actual)
                    matchedLatch.countDown()
                }
            }
        }
        instrumentation.runOnMainSync {
            activeController.addListener(listener)
            bridge.updateAvailability(owner, availability)
            val immediate = SKIP_COMMANDS.map { activeController.availableCommands.contains(it) }
            if (immediate == expected) {
                observedRef.set(immediate)
                matchedLatch.countDown()
            }
        }
        try {
            assertTrue("期待コマンド $expected へ収束すること (${observedRef.get()})", matchedLatch.await(5, TimeUnit.SECONDS))
            instrumentation.runOnMainSync {
                val cmds = activeController.availableCommands
                for ((idx, cmd) in SKIP_COMMANDS.withIndex()) {
                    assertEquals(expected[idx], cmds.contains(cmd))
                    assertEquals(cmds.contains(cmd), activeController.isCommandAvailable(cmd))
                }
            }
        } finally {
            instrumentation.runOnMainSync { activeController.removeListener(listener) }
        }
    }

    private fun verifyQueueMatrix(
        bridge: PlaybackQueueBridge,
        owner: Any,
        readActual: () -> List<Boolean>,
    ) {
        for ((availability, expected) in QUEUE_EXPECTATIONS) {
            bridge.updateAvailability(owner, availability)
            assertEquals("availability=$availability", expected, readActual())
        }
    }

    private companion object {
        val SKIP_COMMANDS = listOf(
            Player.COMMAND_SEEK_TO_PREVIOUS,
            Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
            Player.COMMAND_SEEK_TO_NEXT,
            Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
        )

        val QUEUE_EXPECTATIONS = listOf(
            QueueSkipAvailability(isQueueActive = true, canSkipPrevious = false, canSkipNext = true) to listOf(false, false, true, true),
            QueueSkipAvailability(isQueueActive = true, canSkipPrevious = true, canSkipNext = true) to listOf(true, true, true, true),
            QueueSkipAvailability(isQueueActive = true, canSkipPrevious = true, canSkipNext = false) to listOf(true, true, false, false),
            QueueSkipAvailability(isQueueActive = true, canSkipPrevious = false, canSkipNext = false) to listOf(false, false, false, false),
        )
    }
}
