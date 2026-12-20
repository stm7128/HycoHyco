package com.github.stm7128.hycohyco.ui.settings.search

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * [awaitStableSettingsAnchorSnapshot] の早期終了・安定判定・取消・消失テスト（決定論的）。
 */
class SettingsSearchScrollStabilityTest {

    @Test
    fun exitsEarlyOnceInitialCoordinateRemainsStable() = runTest {
        val token = Any()
        var frameCount = 0
        val result = awaitStableSettingsAnchorSnapshot(
            maxFrames = 20,
            requiredStableFrames = 2,
            awaitFrame = { frameCount++ },
            isStillValid = { true },
            resolveSnapshot = { SettingsAnchorSnapshot(token = token, yPx = 320f, heightPx = 80f) },
        )

        assertNotNull(result)
        assertSame(token, result!!.token)
        assertEquals(320f, result.yPx, 0.01f)
        // 20フレーム全待機せず、2フレームで早期終了すること
        assertEquals(2, frameCount)
    }

    @Test
    fun waitsUntilAnchorAppearsAndStabilizesAfterLayoutMoves() = runTest {
        val token = Any()
        val sequence = listOf(
            null,
            null,
            SettingsAnchorSnapshot(token, 100f, 60f),
            SettingsAnchorSnapshot(token, 240f, 60f),
            SettingsAnchorSnapshot(token, 240.5f, 60f),
        )
        var idx = 0
        val result = awaitStableSettingsAnchorSnapshot(
            maxFrames = 20,
            awaitFrame = { },
            isStillValid = { true },
            resolveSnapshot = { sequence.getOrNull(idx++) },
        )

        assertNotNull(result)
        assertEquals(240.5f, result!!.yPx, 0.01f)
        assertEquals(5, idx)
    }

    @Test
    fun returnsNullWhenCoordinateNeverResolvesOrAlwaysMoves() = runTest {
        var missingFrames = 0
        val missingResult = awaitStableSettingsAnchorSnapshot(
            maxFrames = 6,
            awaitFrame = { missingFrames++ },
            isStillValid = { true },
            resolveSnapshot = { null },
        )
        assertNull(missingResult)
        assertEquals(6, missingFrames)

        val token = Any()
        var movingFrames = 0
        val movingResult = awaitStableSettingsAnchorSnapshot(
            maxFrames = 6,
            awaitFrame = { movingFrames++ },
            isStillValid = { true },
            resolveSnapshot = { SettingsAnchorSnapshot(token, movingFrames * 50f, 60f) },
        )
        assertNull(movingResult)
        assertEquals(6, movingFrames)
    }

    @Test
    fun resetsStabilityWhenAnchorDisappearsOrTokenChanges() = runTest {
        val tokenA = Any()
        val tokenB = Any()
        val sequence = listOf(
            SettingsAnchorSnapshot(tokenA, 200f, 60f),
            null, // 一旦消失：古い座標を再利用しない
            SettingsAnchorSnapshot(tokenB, 200f, 60f), // 別トークンで再登録
            SettingsAnchorSnapshot(tokenB, 200f, 60f),
        )
        var idx = 0
        val result = awaitStableSettingsAnchorSnapshot(
            maxFrames = 10,
            awaitFrame = { },
            isStillValid = { true },
            resolveSnapshot = { sequence.getOrNull(idx++) },
        )

        assertNotNull(result)
        assertSame(tokenB, result!!.token)
        assertEquals(4, idx)
    }

    @Test
    fun stopsImmediatelyWhenInvalidatedOrCancelled() = runTest {
        var frames = 0
        val invalidResult = awaitStableSettingsAnchorSnapshot(
            maxFrames = 20,
            awaitFrame = { frames++ },
            isStillValid = { frames < 2 },
            resolveSnapshot = { SettingsAnchorSnapshot(Any(), 100f, 60f) },
        )
        assertNull(invalidResult)
        assertEquals(2, frames)

        var cancelled = false
        try {
            awaitStableSettingsAnchorSnapshot(
                maxFrames = 20,
                awaitFrame = { throw CancellationException("テスト中断") },
                isStillValid = { true },
                resolveSnapshot = { SettingsAnchorSnapshot(Any(), 100f, 60f) },
            )
        } catch (_: CancellationException) {
            cancelled = true
        }
        assertEquals(true, cancelled)
    }
}
