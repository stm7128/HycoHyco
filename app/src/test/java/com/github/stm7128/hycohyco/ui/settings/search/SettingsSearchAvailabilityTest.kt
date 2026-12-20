package com.github.stm7128.hycohyco.ui.settings.search

import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.domain.model.DarkThemeConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [resolveSettingsAvailability] と [resolveExecutableTarget] の条件分岐テスト。
 */
class SettingsSearchAvailabilityTest {

    private val matcher = SettingsSearchMatcher()

    @Test
    fun themeMismatchRedirectsToThemeSwitchAndTakesPriorityOverApiLevel() {
        val hyperOsApi30 = SettingsAvailabilityContext(
            themeMode = AppThemeMode.HYPER_OS,
            darkThemeConfig = DarkThemeConfig.LIGHT,
            sdkInt = 30,
            isLoggedIn = false,
            isWatchHistorySyncReady = false,
            isAutoUpdateCheckEnabled = false,
        )
        val monet = matcher.search("Monet", hyperOsApi30).single()
        assertEquals(SettingsSearchTarget.Item(SettingId.THEME_MODE), monet.target)
        assertEquals("Material You で表示", monet.availabilityNote)

        val amoled = matcher.search("AMOLED", hyperOsApi30).single()
        assertEquals(SettingsSearchTarget.Item(SettingId.THEME_MODE), amoled.target)
        assertEquals("Material You で表示", amoled.availabilityNote)

        val materialYouApi30 = hyperOsApi30.copy(themeMode = AppThemeMode.MATERIAL_YOU)
        val blur = matcher.search("Blur", materialYouApi30).single()
        assertEquals(SettingsSearchTarget.Item(SettingId.THEME_MODE), blur.target)
        assertEquals("HyperOS で表示", blur.availabilityNote)
    }

    @Test
    fun osVersionAndLightModeConstraintsKeepSelfTargetWithReason() {
        val materialApi30 = SettingsAvailabilityContext(
            themeMode = AppThemeMode.MATERIAL_YOU,
            darkThemeConfig = DarkThemeConfig.LIGHT,
            sdkInt = 30,
            isLoggedIn = true,
            isWatchHistorySyncReady = true,
            isAutoUpdateCheckEnabled = false,
        )
        val dynamic30 = matcher.search("Monet", materialApi30).single()
        assertEquals(SettingsSearchTarget.Item(SettingId.DYNAMIC_COLOR), dynamic30.target)
        assertEquals("Android 12 以降で利用できます", dynamic30.availabilityNote)

        val dynamic31 = matcher.search("Monet", materialApi30.copy(sdkInt = 31)).single()
        assertNull(dynamic31.availabilityNote)

        val amoledLight = matcher.search("AMOLED", materialApi30).single()
        assertEquals(SettingsSearchTarget.Item(SettingId.AMOLED_BLACK), amoledLight.target)
        assertEquals("ダークモード時に有効", amoledLight.availabilityNote)

        val amoledDark = matcher.search("AMOLED", materialApi30.copy(darkThemeConfig = DarkThemeConfig.DARK)).single()
        assertNull(amoledDark.availabilityNote)

        val hyperApi32 = materialApi30.copy(themeMode = AppThemeMode.HYPER_OS, sdkInt = 32)
        val blur32 = matcher.search("Blur", hyperApi32).single()
        assertEquals(SettingsSearchTarget.Item(SettingId.CHROME_BLUR), blur32.target)
        assertEquals("Android 13 以降で利用できます", blur32.availabilityNote)

        val blur33 = matcher.search("Blur", hyperApi32.copy(sdkInt = 33)).single()
        assertNull(blur33.availabilityNote)

        val intervalOff = matcher.search("アップデート確認間隔", materialApi30).single()
        assertEquals(SettingsSearchTarget.Item(SettingId.UPDATE_CHECK_INTERVAL), intervalOff.target)
        assertEquals("起動時の自動確認がオフのため無効", intervalOff.availabilityNote)
    }

    @Test
    fun watchHistorySyncCollapsesToSingleCategoryResultWhenGuestOrNotReady() {
        val guest = SettingsAvailabilityContext(
            themeMode = AppThemeMode.HYPER_OS,
            darkThemeConfig = DarkThemeConfig.DARK,
            sdkInt = 34,
            isLoggedIn = false,
            isWatchHistorySyncReady = false,
            isAutoUpdateCheckEnabled = true,
        )
        val guestResults = matcher.search("同期 wifi", guest)
        assertEquals(1, guestResults.size)
        assertEquals(SettingsSearchTarget.Category(SettingsCategoryId.WATCH_HISTORY_SYNC), guestResults.single().target)
        assertEquals("ログイン後に利用できます", guestResults.single().availabilityNote)

        val loadingResults = matcher.search("同期", guest.copy(isLoggedIn = true, isWatchHistorySyncReady = false))
        assertEquals(1, loadingResults.size)
        assertEquals(SettingsSearchTarget.Category(SettingsCategoryId.WATCH_HISTORY_SYNC), loadingResults.single().target)
        assertEquals("準備中・読み込み中", loadingResults.single().availabilityNote)

        val readyResults = matcher.search("同期", guest.copy(isLoggedIn = true, isWatchHistorySyncReady = true))
        assertTrue(readyResults.size >= 4)
        assertNotNull(readyResults.firstOrNull { it.sourceId == SettingId.WATCH_HISTORY_SYNC_NOW })
    }

    @Test
    fun resolveExecutableTargetDropsItemThatDisappearedAfterConditionChange() {
        val hyperOs = SettingsAvailabilityContext(
            themeMode = AppThemeMode.HYPER_OS,
            darkThemeConfig = DarkThemeConfig.DARK,
            sdkInt = 34,
            isLoggedIn = false,
            isWatchHistorySyncReady = false,
            isAutoUpdateCheckEnabled = true,
        )
        assertNull(resolveExecutableTarget(SettingsSearchTarget.Item(SettingId.DYNAMIC_COLOR), hyperOs))
        assertNull(resolveExecutableTarget(SettingsSearchTarget.Item(SettingId.WATCH_HISTORY_SYNC_NOW), hyperOs))
        assertEquals(
            SettingsSearchTarget.Item(SettingId.CHROME_BLUR),
            resolveExecutableTarget(SettingsSearchTarget.Item(SettingId.CHROME_BLUR), hyperOs),
        )
        assertEquals(
            SettingsSearchTarget.Item(SettingId.HOME_TAB_LAYOUT),
            resolveExecutableTarget(SettingsSearchTarget.Item(SettingId.HOME_TAB_LAYOUT), hyperOs),
        )
        assertEquals(
            SettingsSearchTarget.Category(SettingsCategoryId.WATCH_HISTORY_SYNC),
            resolveExecutableTarget(SettingsSearchTarget.Category(SettingsCategoryId.WATCH_HISTORY_SYNC), hyperOs),
        )
        assertEquals(
            SettingsSearchTarget.Item(SettingId.SUPPORT_OPERATION_GUIDE),
            resolveExecutableTarget(SettingsSearchTarget.Item(SettingId.SUPPORT_OPERATION_GUIDE), hyperOs),
        )
    }
}
