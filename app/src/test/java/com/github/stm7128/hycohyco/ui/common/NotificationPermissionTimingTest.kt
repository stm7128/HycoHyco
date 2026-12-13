package com.github.stm7128.hycohyco.ui.common

import com.github.stm7128.hycohyco.ui.settings.resolveDynamicColorPreferenceUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationPermissionTimingTest {

    @Test
    fun `API33未満と許可済みでは通知権限要求を行わず閲覧や操作を妨げない`() {
        val gate = NotificationPermissionGateState()
        assertFalse(gate.tryAcquirePrompt(NotificationPermissionFeature.PLAYBACK, sdkInt = 32, isGranted = false))
        assertFalse(gate.tryAcquirePrompt(NotificationPermissionFeature.DOWNLOAD, sdkInt = 33, isGranted = true))
        assertFalse(gate.hasPrompted(NotificationPermissionFeature.PLAYBACK))
        assertFalse(gate.hasPrompted(NotificationPermissionFeature.DOWNLOAD))
    }

    @Test
    fun `API33以上の未許可時は再生と保存それぞれ初回導線のみ説明要求し拒否後も再ブロックしない`() {
        val gate = NotificationPermissionGateState()
        assertTrue(gate.tryAcquirePrompt(NotificationPermissionFeature.PLAYBACK, sdkInt = 33, isGranted = false))
        assertFalse(gate.tryAcquirePrompt(NotificationPermissionFeature.PLAYBACK, sdkInt = 33, isGranted = false))

        assertTrue(gate.tryAcquirePrompt(NotificationPermissionFeature.DOWNLOAD, sdkInt = 35, isGranted = false))
        assertFalse(gate.tryAcquirePrompt(NotificationPermissionFeature.DOWNLOAD, sdkInt = 35, isGranted = false))
    }

    @Test
    fun `API31未満ではDynamicColorスイッチを無効化し非対応理由を表示しつつ保存値は変えない`() {
        var savedPref = true
        val unsupportedUi = resolveDynamicColorPreferenceUi(sdkInt = 30, savedDynamicColorEnabled = savedPref)
        assertFalse(unsupportedUi.isSupported)
        assertFalse(unsupportedUi.enabled)
        assertFalse(unsupportedUi.checked)
        assertTrue(unsupportedUi.summary.contains("Android 12"))
        assertTrue(savedPref)

        val supportedUi = resolveDynamicColorPreferenceUi(sdkInt = 31, savedDynamicColorEnabled = savedPref)
        assertTrue(supportedUi.isSupported)
        assertTrue(supportedUi.enabled)
        assertTrue(supportedUi.checked)
    }
}
