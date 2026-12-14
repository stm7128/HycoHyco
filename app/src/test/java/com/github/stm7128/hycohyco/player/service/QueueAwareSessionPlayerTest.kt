package com.github.stm7128.hycohyco.player.service

import androidx.media3.common.Player
import com.github.stm7128.hycohyco.player.PlaybackQueueBridge
import com.github.stm7128.hycohyco.player.QueueSkipAvailability
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * M68-2b の `mergeQueueCommandCodes`・[SessionListenerRegistry]・[QueueAwareSessionPlayer] 単体テスト（P01, P04, P05, P06, P16）。
 */
class QueueAwareSessionPlayerTest {

    private class FakePlayerState {
        val listeners = mutableListOf<Player.Listener>()
        var releaseCalled = false
        var seekPrevCalled = 0
        var seekNextCalled = 0
    }

    private fun fakePlayer(state: FakePlayerState): Player = Proxy.newProxyInstance(
        Player::class.java.classLoader,
        arrayOf(Player::class.java),
    ) { _, method, args ->
        when (method.name) {
            "addListener" -> { state.listeners.add(args!![0] as Player.Listener); Unit }
            "removeListener" -> { state.listeners.remove(args!![0] as Player.Listener); Unit }
            "release" -> { state.releaseCalled = true; Unit }
            "seekToPrevious", "seekToPreviousMediaItem" -> { state.seekPrevCalled++; Unit }
            "seekToNext", "seekToNextMediaItem" -> { state.seekNextCalled++; Unit }
            "getPlaybackState" -> Player.STATE_READY
            "getPlayWhenReady", "isPlaying" -> false
            "getCurrentPosition", "getDuration", "getBufferedPosition" -> 0L
            "getMediaItemCount", "getCurrentMediaItemIndex", "getRepeatMode" -> 0
            "toString" -> "FakePlayer"
            "hashCode" -> System.identityHashCode(state)
            "equals" -> args?.get(0) === state
            else -> null
        }
    } as Player

    @Test
    fun `P04_P05_コマンド合成がキュー位置と切替中フラグを正確に反映する`() {
        val base = setOf(
            Player.COMMAND_PLAY_PAUSE,
            Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
            Player.COMMAND_SEEK_BACK,
            Player.COMMAND_SEEK_FORWARD,
            Player.COMMAND_SEEK_TO_DEFAULT_POSITION,
            Player.COMMAND_SEEK_TO_PREVIOUS,
        )

        // キュー無効時は base を無変更透過
        assertEquals(base, mergeQueueCommandCodes(base, QueueSkipAvailability(isQueueActive = false)))

        // 単一項目キューは前後4コマンドをすべて除去
        val singleItem = mergeQueueCommandCodes(
            base,
            QueueSkipAvailability(isQueueActive = true, canSkipPrevious = false, canSkipNext = false),
        )
        assertFalse(singleItem.contains(Player.COMMAND_SEEK_TO_PREVIOUS))
        assertFalse(singleItem.contains(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM))
        assertFalse(singleItem.contains(Player.COMMAND_SEEK_TO_NEXT))
        assertFalse(singleItem.contains(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM))

        // 中間項目＋切替中は前後4コマンドを公開しつつシーク系を除外
        val middleTransitioning = mergeQueueCommandCodes(
            base,
            QueueSkipAvailability(isQueueActive = true, canSkipPrevious = true, canSkipNext = true),
            isTransitioning = true,
        )
        assertTrue(middleTransitioning.contains(Player.COMMAND_SEEK_TO_PREVIOUS))
        assertTrue(middleTransitioning.contains(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM))
        assertTrue(middleTransitioning.contains(Player.COMMAND_SEEK_TO_NEXT))
        assertTrue(middleTransitioning.contains(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM))
        assertFalse(middleTransitioning.contains(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM))
        assertFalse(middleTransitioning.contains(Player.COMMAND_SEEK_BACK))
        assertFalse(middleTransitioning.contains(Player.COMMAND_SEEK_FORWARD))
        assertFalse(middleTransitioning.contains(Player.COMMAND_SEEK_TO_DEFAULT_POSITION))
    }

    @Test
    fun `P06_キュー有効時のスキップ要求が委譲され無効方向は基底へ漏れない`() {
        val state = FakePlayerState()
        val bridge = PlaybackQueueBridge()
        val owner = Any()
        var nextCalls = 0
        bridge.attachNavigator(owner, onSkipPrevious = { true }, onSkipNext = { nextCalls++; true })
        bridge.updateAvailability(owner, QueueSkipAvailability(isQueueActive = true, canSkipPrevious = false, canSkipNext = true))

        val wrapper = QueueAwareSessionPlayer(fakePlayer(state), bridge)
        wrapper.seekToPrevious()
        wrapper.seekToPreviousMediaItem()
        wrapper.seekToNext()
        assertEquals(0, state.seekPrevCalled)
        assertEquals(0, state.seekNextCalled)
        assertEquals(1, nextCalls)

        // release() は dispose() のみ実行し、共有 Player の release() は呼ばない
        wrapper.release()
        assertFalse(state.releaseCalled)
    }

    @Test
    fun `P16_複数Listenerへの差分通知と自己解除およびdispose全解除を保証する`() {
        val detached = mutableListOf<String>()
        val registry = SessionListenerRegistry<String, String>(onDetachProxy = { detached.add(it) })
        val calls1 = mutableListOf<String>()
        val calls2 = mutableListOf<String>()

        assertTrue(registry.register("L1", "P1"))
        assertFalse(registry.register("L1", "P1_DUP"))
        assertTrue(registry.register("L2", "P2"))

        val commandsA = setOf(Player.COMMAND_PLAY_PAUSE, Player.COMMAND_SEEK_TO_NEXT)
        registry.notifyAllIfChanged(commandsA) { listener ->
            if (listener == "L1") calls1.add("A") else calls2.add("A")
        }
        assertEquals(listOf("A"), calls1)
        assertEquals(listOf("A"), calls2)

        // 同一集合は再通知しない
        registry.notifyAllIfChanged(commandsA) { listener ->
            if (listener == "L1") calls1.add("A_DUP") else calls2.add("A_DUP")
        }
        assertEquals(listOf("A"), calls1)
        assertEquals(listOf("A"), calls2)

        // 通知中の自己解除でも例外なく全件処理される
        val commandsB = setOf(Player.COMMAND_PLAY_PAUSE)
        registry.notifyAllIfChanged(commandsB) { listener ->
            if (listener == "L1") {
                calls1.add("B")
                registry.unregister("L1")
            } else {
                calls2.add("B")
            }
        }
        assertEquals(listOf("A", "B"), calls1)
        assertEquals(listOf("A", "B"), calls2)

        registry.disposeAll()
        assertEquals(listOf("P2"), detached)
        assertFalse(registry.contains("L1"))
        assertFalse(registry.contains("L2"))
    }

    @Test
    fun `P01_実インスタンスのisCommandAvailableと通知ブリッジ生成コマンド集合が一致する`() {
        val state = FakePlayerState()
        val bridge = PlaybackQueueBridge()
        val owner = Any()
        bridge.attachNavigator(owner, onSkipPrevious = { true }, onSkipNext = { true })
        bridge.updateAvailability(owner, QueueSkipAvailability(isQueueActive = true, canSkipPrevious = true, canSkipNext = false))

        var transitioning = false
        val testNotificationBridge = object : SessionNotificationBridge {
            override fun readCommandCodes(player: Player): Set<Int> = setOf(
                Player.COMMAND_PLAY_PAUSE,
                Player.COMMAND_SEEK_BACK,
                Player.COMMAND_SEEK_FORWARD,
                Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
                Player.COMMAND_SEEK_TO_DEFAULT_POSITION,
            )
            override fun buildCommands(codes: Set<Int>): Player.Commands = error("JVM では buildCommands を呼ばない")
            override fun extractCommandCodes(commands: Player.Commands): Set<Int> = emptySet()
            override fun extractEventCodes(events: Player.Events): List<Int> = emptyList()
            override fun dispatchCommandsChanged(listener: Player.Listener, codes: Set<Int>) = Unit
            override fun dispatchEvents(listener: Player.Listener, player: Player, eventCodes: List<Int>) = Unit
        }
        val controlDelegate = object : PlaybackSessionControlDelegate {
            override val isTransitioning: Boolean get() = transitioning
        }
        val wrapper = QueueAwareSessionPlayer(fakePlayer(state), bridge, controlDelegate, testNotificationBridge)

        val expectedNonTrans = wrapper.computeMergedCommandCodes()
        for (cmd in listOf(
            Player.COMMAND_PLAY_PAUSE,
            Player.COMMAND_SEEK_BACK,
            Player.COMMAND_SEEK_FORWARD,
            Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
            Player.COMMAND_SEEK_TO_DEFAULT_POSITION,
            Player.COMMAND_SEEK_TO_PREVIOUS,
            Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
            Player.COMMAND_SEEK_TO_NEXT,
            Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
        )) {
            assertEquals("コマンド $cmd の一致", cmd in expectedNonTrans, wrapper.isCommandAvailable(cmd))
        }
        assertTrue(wrapper.isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS))
        assertFalse(wrapper.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT))
        assertTrue(wrapper.isCommandAvailable(Player.COMMAND_SEEK_BACK))

        transitioning = true
        val expectedTrans = wrapper.computeMergedCommandCodes()
        assertFalse(wrapper.isCommandAvailable(Player.COMMAND_SEEK_BACK))
        assertFalse(wrapper.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM))
        assertTrue(wrapper.isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS))
        assertEquals(expectedTrans.contains(Player.COMMAND_SEEK_BACK), wrapper.isCommandAvailable(Player.COMMAND_SEEK_BACK))

        // F7-R02: 先頭・中間・末尾・単一の全4キュー位置で4コマンド期待値と isCommandAvailable が一致する
        transitioning = false
        val matrix = listOf(
            QueueSkipAvailability(true, canSkipPrevious = false, canSkipNext = true) to listOf(false, false, true, true),
            QueueSkipAvailability(true, canSkipPrevious = true, canSkipNext = true) to listOf(true, true, true, true),
            QueueSkipAvailability(true, canSkipPrevious = true, canSkipNext = false) to listOf(true, true, false, false),
            QueueSkipAvailability(true, canSkipPrevious = false, canSkipNext = false) to listOf(false, false, false, false),
        )
        val skipCmds = listOf(
            Player.COMMAND_SEEK_TO_PREVIOUS,
            Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
            Player.COMMAND_SEEK_TO_NEXT,
            Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
        )
        for ((avail, expected) in matrix) {
            bridge.updateAvailability(owner, avail)
            assertEquals(expected, skipCmds.map { wrapper.isCommandAvailable(it) })
        }
    }

    @Test
    fun `P16_dispose後に共有Playerへ新ラッパーを再接続してもスキップとリスナーが正常動作する`() {
        val state = FakePlayerState()
        val basePlayer = fakePlayer(state)
        val bridge = PlaybackQueueBridge()
        val owner = Any()
        var nextCount = 0
        bridge.attachNavigator(owner, onSkipPrevious = { true }, onSkipNext = { nextCount++; true })
        bridge.updateAvailability(owner, QueueSkipAvailability(isQueueActive = true, canSkipPrevious = false, canSkipNext = true))

        val first = QueueAwareSessionPlayer(basePlayer, bridge)
        val l1 = object : Player.Listener {}
        first.addListener(l1)
        assertEquals(1, state.listeners.size)
        first.dispose()
        assertFalse(state.releaseCalled)
        assertEquals(0, state.listeners.size)

        val second = QueueAwareSessionPlayer(basePlayer, bridge)
        val l2 = object : Player.Listener {}
        second.addListener(l2)
        second.seekToNext()
        assertEquals(1, nextCount)
        assertEquals(1, state.listeners.size)
        second.release()
        assertFalse(state.releaseCalled)
        assertEquals(0, state.listeners.size)
    }
}
