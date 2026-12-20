package com.github.stm7128.hycohyco.ui.guide

import com.github.stm7128.hycohyco.domain.model.PlayerGestureMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OperationGuideModelTest {

    @Test
    fun `6項目が安定ID順で重複なく生成される`() {
        val specs = buildGuideItemSpecs(GuideEntryContext.FIRST_LAUNCH, PlayerGestureMode.FULLSCREEN_ONLY)
        assertEquals(6, specs.size)
        assertEquals(GuideItemId.entries, specs.map { it.id })
        assertEquals(6, specs.map { it.id.storageKey }.distinct().size)
        specs.forEach { spec ->
            assertTrue(spec.title.isNotBlank())
            assertTrue(spec.summary.isNotBlank())
            assertTrue(spec.steps.isNotEmpty())
        }
    }

    @Test
    fun `初回入口では設定経路に利用開始後を添える`() {
        val firstLaunchSpecs = buildGuideItemSpecs(GuideEntryContext.FIRST_LAUNCH, PlayerGestureMode.DISABLED)
        val settingsSpecs = buildGuideItemSpecs(GuideEntryContext.SETTINGS, PlayerGestureMode.DISABLED)

        val flHome = firstLaunchSpecs.first { it.id == GuideItemId.HOME_TABS }
        val stHome = settingsSpecs.first { it.id == GuideItemId.HOME_TABS }
        assertTrue(flHome.steps.first().contains("利用開始後、設定"))
        assertFalse(stHome.steps.first().contains("利用開始後"))

        val flGesture = firstLaunchSpecs.first { it.id == GuideItemId.FULLSCREEN_GESTURE }
        val stGesture = settingsSpecs.first { it.id == GuideItemId.FULLSCREEN_GESTURE }
        assertTrue(flGesture.steps.last().contains("利用開始後、設定"))
        assertFalse(stGesture.steps.last().contains("利用開始後"))
    }

    @Test
    fun `ジェスチャーモード別の説明が正確で無効時も全画面切替と長押し2倍速を誤適用しない`() {
        val always = buildGuideItemSpecs(GuideEntryContext.SETTINGS, PlayerGestureMode.ALWAYS)
            .first { it.id == GuideItemId.FULLSCREEN_GESTURE }
        assertTrue(always.steps.last().contains("両方"))

        val fsOnly = buildGuideItemSpecs(GuideEntryContext.SETTINGS, PlayerGestureMode.FULLSCREEN_ONLY)
            .first { it.id == GuideItemId.FULLSCREEN_GESTURE }
        assertTrue(fsOnly.steps.last().contains("全画面表示中のみ"))

        val disabled = buildGuideItemSpecs(GuideEntryContext.SETTINGS, PlayerGestureMode.DISABLED)
            .first { it.id == GuideItemId.FULLSCREEN_GESTURE }
        assertTrue(disabled.steps.last().contains("無効"))
        assertTrue(disabled.steps.last().contains("スライドジェスチャー"))
        assertTrue(disabled.note.orEmpty().contains("常に使えます"))

        val unknown = buildGuideItemSpecs(GuideEntryContext.SETTINGS, null)
            .first { it.id == GuideItemId.FULLSCREEN_GESTURE }
        assertTrue(unknown.steps.last().contains("全画面のみ"))
        assertTrue(unknown.steps.last().contains("常に"))
        assertTrue(unknown.steps.last().contains("無効"))
    }

    @Test
    fun `長押しとオフライン保存の説明が現行仕様の例外と注意を含む`() {
        val specs = buildGuideItemSpecs(GuideEntryContext.SETTINGS, PlayerGestureMode.FULLSCREEN_ONLY)
        val longPress = specs.first { it.id == GuideItemId.LONG_PRESS }
        assertTrue(longPress.steps.any { it.contains("1.25×") })
        assertTrue(longPress.note.orEmpty().contains("アクションメニュー"))

        val offline = specs.first { it.id == GuideItemId.OFFLINE_DOWNLOAD }
        assertTrue(offline.steps.any { it.contains("オフライン保存") })
        assertTrue(offline.note.orEmpty().contains("コメント未保存"))
        assertTrue(offline.note.orEmpty().contains("操作例"))

        val search = specs.first { it.id == GuideItemId.SETTINGS_SEARCH }
        assertTrue(search.steps.any { it.contains("ギガ") && it.contains("モバイルデータ通信時の画質") })
        assertTrue(search.note.orEmpty().contains("変わりません"))
    }
}
