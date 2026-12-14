package com.github.stm7128.hycohyco.player.service

import android.content.ComponentName
import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.stm7128.hycohyco.player.NicoPlaybackManager
import com.github.stm7128.hycohyco.player.PlaybackQueueBridge
import com.github.stm7128.hycohyco.player.QueueSkipAvailability
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext

/**
 * M68-F6（P06）：実 [HycoPlaybackService] への [MediaController] 接続と前後スキップ公開コマンド整合検証。
 */
@RunWith(AndroidJUnit4::class)
class HycoPlaybackServiceMediaControllerAndroidTest {

    @Test
    fun `P06_実MediaControllerがHycoPlaybackServiceへ接続しキュー前後コマンドを取得できる`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val bridge = GlobalContext.get().get<PlaybackQueueBridge>()
        val owner = Any()
        var nextInvoked = false
        bridge.attachNavigator(owner, onSkipPrevious = { true }, onSkipNext = { nextInvoked = true; true })
        bridge.updateAvailability(owner, QueueSkipAvailability(isQueueActive = true, canSkipPrevious = false, canSkipNext = true))

        val token = SessionToken(context, ComponentName(context, HycoPlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        val controller = future.get(10, TimeUnit.SECONDS)
        val mainHandler = Handler(Looper.getMainLooper())
        try {
            var nextAvailable = false
            val latch = java.util.concurrent.CountDownLatch(1)
            mainHandler.post {
                val commands = controller.availableCommands
                assertEquals(commands.contains(Player.COMMAND_SEEK_TO_NEXT), controller.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT))
                nextAvailable = controller.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT)
                if (nextAvailable) controller.seekToNext()
                latch.countDown()
            }
            assertTrue(latch.await(5, TimeUnit.SECONDS))
            assertTrue(nextAvailable)
            assertTrue(nextInvoked)
        } finally {
            mainHandler.post { controller.release() }
            bridge.detachNavigator(owner)
            GlobalContext.get().get<NicoPlaybackManager>().stop()
        }
    }
}
