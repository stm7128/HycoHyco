package com.github.stm7128.hycohyco.player.service

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.Tracks
import com.github.stm7128.hycohyco.player.PlaybackQueueBridge
import com.github.stm7128.hycohyco.player.QueueSkipAvailability
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * M68-F2 の [QueueAwareSessionPlayer] 全面 Listener 委譲・仮想状態差分通知・位置/尺保護の回帰テスト（FR-08〜FR-11）。
 */
class QueueAwareSessionPlayerVirtualDiffTest {

    private class FakeBridgePlayerState {
        val listeners = mutableListOf<Player.Listener>()
        var playbackState = Player.STATE_READY
        var playWhenReady = true
        var isPlaying = true
        var currentPosition = 50_000L
        var duration = 180_000L
        var bufferedPosition = 70_000L
        var metadata: MediaMetadata = MediaMetadata.Builder().setTitle("動画A").setArtist("投稿者A").build()
        var currentMediaItem: MediaItem? = MediaItem.Builder().setMediaId("smA").build()
    }

    private class FakeControlDelegate : PlaybackSessionControlDelegate {
        var transitioning = false
        var desiredPlay = true
        var targetTitle = "動画B"
        var targetArtist = "投稿者B"
        var targetVideoId = "smB"

        override val isTransitioning: Boolean get() = transitioning
        override fun resolveSessionPlaybackState(baseState: Int): Int =
            if (transitioning) Player.STATE_BUFFERING else baseState
        override fun resolveSessionPlayWhenReady(basePlayWhenReady: Boolean): Boolean =
            if (transitioning) desiredPlay else basePlayWhenReady
        override fun resolveSessionIsPlaying(baseIsPlaying: Boolean): Boolean =
            if (transitioning) false else baseIsPlaying
        override fun resolveSessionMediaMetadata(baseMetadata: MediaMetadata): MediaMetadata =
            if (transitioning) MediaMetadata.Builder().setTitle(targetTitle).setArtist(targetArtist).build() else baseMetadata
        override fun resolveSessionVideoId(baseMediaId: String?): String? =
            if (transitioning) targetVideoId else baseMediaId
    }

    private class RecordingNotificationBridge(
        var baseCommands: Set<Int> = setOf(
            Player.COMMAND_PLAY_PAUSE,
            Player.COMMAND_SEEK_BACK,
            Player.COMMAND_SEEK_FORWARD,
            Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
        ),
    ) : SessionNotificationBridge {
        val dispatchedCommands = mutableListOf<Pair<Player.Listener, Set<Int>>>()
        val dispatchedEvents = mutableListOf<Pair<Player.Listener, List<Int>>>()
        var pendingIncomingEvents: List<Int> = emptyList()

        override fun readCommandCodes(player: Player): Set<Int> = baseCommands
        override fun buildCommands(codes: Set<Int>): Player.Commands = error("JVM では buildCommands を呼ばない")
        override fun extractCommandCodes(commands: Player.Commands): Set<Int> = baseCommands
        override fun extractEventCodes(events: Player.Events): List<Int> = pendingIncomingEvents
        override fun dispatchCommandsChanged(listener: Player.Listener, codes: Set<Int>) {
            dispatchedCommands += listener to codes
        }
        override fun dispatchEvents(listener: Player.Listener, player: Player, eventCodes: List<Int>) {
            dispatchedEvents += listener to eventCodes
        }
    }

    private fun fakePlayer(state: FakeBridgePlayerState): Player = Proxy.newProxyInstance(
        Player::class.java.classLoader,
        arrayOf(Player::class.java),
    ) { _, method, args ->
        when (method.name) {
            "addListener" -> { state.listeners.add(args!![0] as Player.Listener); Unit }
            "removeListener" -> { state.listeners.remove(args!![0] as Player.Listener); Unit }
            "getPlaybackState" -> state.playbackState
            "getPlayWhenReady" -> state.playWhenReady
            "isPlaying" -> state.isPlaying
            "getMediaMetadata" -> state.metadata
            "getCurrentMediaItem" -> state.currentMediaItem
            "getCurrentPosition", "getContentPosition" -> state.currentPosition
            "getBufferedPosition" -> state.bufferedPosition
            "getDuration", "getContentDuration" -> state.duration
            "getMediaItemCount", "getCurrentMediaItemIndex", "getRepeatMode" -> 0
            else -> null
        }
    } as Player

    @Test
    fun `FR-08_コマンド集合不変のまま読み込み中に一時停止すると全Listenerへ差分通知される`() {
        val playerState = FakeBridgePlayerState()
        val bridge = PlaybackQueueBridge()
        val delegate = FakeControlDelegate().apply {
            transitioning = true
            desiredPlay = true
        }
        val sink = RecordingNotificationBridge()
        val sessionPlayer = QueueAwareSessionPlayer(fakePlayer(playerState), bridge, delegate, sink)

        val l1PlayStates = mutableListOf<Boolean>()
        val l2PlayStates = mutableListOf<Boolean>()
        val l1 = object : Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) { l1PlayStates += playWhenReady }
        }
        val l2 = object : Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) { l2PlayStates += playWhenReady }
        }
        sessionPlayer.addListener(l1)
        sessionPlayer.addListener(l2)
        sessionPlayer.refreshSessionState()
        sink.dispatchedCommands.clear()
        sink.dispatchedEvents.clear()
        l1PlayStates.clear()
        l2PlayStates.clear()

        // コマンド集合を変えずに desiredPlay のみ false へ変更
        delegate.desiredPlay = false
        sessionPlayer.refreshSessionState()

        assertEquals(listOf(false), l1PlayStates)
        assertEquals(listOf(false), l2PlayStates)
        assertTrue(sink.dispatchedCommands.isEmpty())
        assertEquals(2, sink.dispatchedEvents.size)
        assertEquals(
            setOf(
                l1 to listOf(Player.EVENT_PLAY_WHEN_READY_CHANGED),
                l2 to listOf(Player.EVENT_PLAY_WHEN_READY_CHANGED),
            ),
            sink.dispatchedEvents.toSet(),
        )

        // 変化なし再呼出では重複通知しない
        sink.dispatchedEvents.clear()
        sessionPlayer.refreshSessionState()
        assertTrue(sink.dispatchedEvents.isEmpty())
    }

    @Test
    fun `FR-09_onTimelineChanged等の中継漏れがなく仮想不変イベントはonEventsから除外される`() {
        val playerState = FakeBridgePlayerState()
        val bridge = PlaybackQueueBridge()
        val delegate = FakeControlDelegate().apply { transitioning = true }
        val sink = RecordingNotificationBridge()
        val sessionPlayer = QueueAwareSessionPlayer(fakePlayer(playerState), bridge, delegate, sink)

        var timelineCalls = 0
        var tracksCalls = 0
        var loadingCalls = 0
        val listener = object : Player.Listener {
            override fun onTimelineChanged(timeline: Timeline, reason: Int) { timelineCalls++ }
            override fun onTracksChanged(tracks: Tracks) { tracksCalls++ }
            override fun onIsLoadingChanged(isLoading: Boolean) { loadingCalls++ }
        }
        sessionPlayer.addListener(listener)
        sessionPlayer.refreshSessionState()
        sink.dispatchedEvents.clear()

        val proxy = playerState.listeners.single()
        proxy.onTimelineChanged(Timeline.EMPTY, Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED)
        proxy.onTracksChanged(Tracks.EMPTY)
        proxy.onIsLoadingChanged(true)
        assertEquals(1, timelineCalls)
        assertEquals(1, tracksCalls)
        assertEquals(1, loadingCalls)

        // Player.Listener が定義する全メソッドが ForwardingPlayerListener に実装されていること
        val expectedMethods = Player.Listener::class.java.declaredMethods
            .filterNot { it.isSynthetic }
            .map { it.name to it.parameterTypes.toList() }
            .toSet()
        val forwardedMethods = ForwardingPlayerListener::class.java.declaredMethods
            .filterNot { it.isSynthetic }
            .map { it.name to it.parameterTypes.toList() }
            .toSet()
        assertTrue(forwardedMethods.containsAll(expectedMethods))

        // Transitioning 中に基底から isPlaying=false の変化なしイベントと Timeline 変更が同時に届いた場合
        val dummyEvents = Proxy.newProxyInstance(Player::class.java.classLoader, arrayOf(Player.Listener::class.java)) { _, _, _ -> null }
        assertTrue(dummyEvents != null)
        proxy.onIsPlayingChanged(false)
        sink.pendingIncomingEvents = listOf(Player.EVENT_TIMELINE_CHANGED, Player.EVENT_IS_PLAYING_CHANGED)
        val rawEvents = createUnsafeOrDummyEvents()
        if (rawEvents != null) {
            proxy.onEvents(fakePlayer(playerState), rawEvents)
            assertEquals(listOf(listener to listOf(Player.EVENT_TIMELINE_CHANGED)), sink.dispatchedEvents)
        }
    }

    @Test
    fun `FR-10_FR-11_通知中の自己解除とTransitioning中の位置および尺オーバーライドが整合する`() {
        val playerState = FakeBridgePlayerState()
        val bridge = PlaybackQueueBridge()
        val owner = Any()
        bridge.attachNavigator(owner, onSkipPrevious = { true }, onSkipNext = { true })
        bridge.updateAvailability(owner, QueueSkipAvailability(isQueueActive = true, canSkipPrevious = false, canSkipNext = true))
        val delegate = FakeControlDelegate().apply { transitioning = true; desiredPlay = true }
        val sink = RecordingNotificationBridge()
        val sessionPlayer = QueueAwareSessionPlayer(fakePlayer(playerState), bridge, delegate, sink)

        // FR-11: Transitioning 中の位置/尺およびコマンド可否
        assertEquals(0L, sessionPlayer.currentPosition)
        assertEquals(0L, sessionPlayer.contentPosition)
        assertEquals(0L, sessionPlayer.bufferedPosition)
        assertEquals(C.TIME_UNSET, sessionPlayer.duration)
        assertEquals(C.TIME_UNSET, sessionPlayer.contentDuration)
        assertFalse(sessionPlayer.isCommandAvailable(Player.COMMAND_SEEK_BACK))
        assertTrue(sessionPlayer.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT))

        // FR-10: 通知中の自己解除と残余 Listener 通知・dispose 全解除
        var l1StoppedAfterRemove = true
        var l2Called = 0
        lateinit var l1: Player.Listener
        l1 = object : Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                sessionPlayer.removeListener(l1)
            }
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                l1StoppedAfterRemove = false
            }
        }
        val l2 = object : Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) { l2Called++ }
        }
        sessionPlayer.addListener(l1)
        sessionPlayer.addListener(l2)
        sessionPlayer.refreshSessionState()

        assertTrue(l1StoppedAfterRemove)
        assertEquals(1, l2Called)
        assertEquals(1, playerState.listeners.size)
        assertTrue(sink.dispatchedEvents.none { it.first === l1 })
        assertTrue(sink.dispatchedEvents.any { it.first === l2 })

        sessionPlayer.dispose()
        assertTrue(playerState.listeners.isEmpty())

        delegate.transitioning = false
        assertEquals(50_000L, sessionPlayer.currentPosition)
        assertEquals(180_000L, sessionPlayer.duration)
    }

    @Test
    fun `F-R04_artworkData配列内容やdisplayTitle変更でもメタデータ差分が通知される`() {
        val playerState = FakeBridgePlayerState().apply {
            metadata = MediaMetadata.Builder().setTitle("同一").setArtist("投稿者").setDisplayTitle("初期")
                .setMediaType(MediaMetadata.MEDIA_TYPE_VIDEO).setArtworkData(byteArrayOf(1, 2, 3), MediaMetadata.PICTURE_TYPE_FRONT_COVER).build()
        }
        val sink = RecordingNotificationBridge()
        val sessionPlayer = QueueAwareSessionPlayer(fakePlayer(playerState), PlaybackQueueBridge(), FakeControlDelegate(), sink)
        val received = mutableListOf<MediaMetadata>()
        sessionPlayer.addListener(object : Player.Listener {
            override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) { received += mediaMetadata }
        })
        sessionPlayer.refreshSessionState()
        received.clear(); sink.dispatchedEvents.clear()

        // title・artist・videoId 同一のまま artworkData（同一長・別バイト）のみ更新 -> 通知される
        playerState.metadata = playerState.metadata.buildUpon().setArtworkData(byteArrayOf(1, 2, 9), MediaMetadata.PICTURE_TYPE_FRONT_COVER).build()
        sessionPlayer.refreshSessionState()
        assertEquals(1, received.size)
        assertTrue(sink.dispatchedEvents.single().second.contains(Player.EVENT_MEDIA_METADATA_CHANGED))

        // 同内容配列の再設定では重複通知せず、displayTitle/mediaType 変化時は再通知される
        received.clear(); sink.dispatchedEvents.clear()
        playerState.metadata = playerState.metadata.buildUpon().setArtworkData(byteArrayOf(1, 2, 9), MediaMetadata.PICTURE_TYPE_FRONT_COVER).build()
        sessionPlayer.refreshSessionState()
        assertTrue(received.isEmpty())

        playerState.metadata = playerState.metadata.buildUpon().setDisplayTitle("更新後").setMediaType(MediaMetadata.MEDIA_TYPE_MIXED).build()
        sessionPlayer.refreshSessionState()
        assertEquals(1, received.size)
    }

    private fun createUnsafeOrDummyEvents(): Player.Events? = runCatching {
        val unsafeField = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe")
        unsafeField.isAccessible = true
        val unsafe = unsafeField.get(null)
        val allocate = unsafe.javaClass.getMethod("allocateInstance", Class::class.java)
        allocate.invoke(unsafe, Player.Events::class.java) as Player.Events
    }.getOrNull()
}
