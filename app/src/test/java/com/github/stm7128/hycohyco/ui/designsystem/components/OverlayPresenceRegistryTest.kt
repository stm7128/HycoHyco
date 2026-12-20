package com.github.stm7128.hycohyco.ui.designsystem.components

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [OverlayPresenceRegistry] の自己除外および外部オーバーレイ判定の単体テスト。
 */
class OverlayPresenceRegistryTest {

    @Test
    fun excludesOwnTagWhileDetectingAnyOtherOverlay() {
        val registry = OverlayPresenceRegistry()
        val searchTag = Any()
        val otherTag = Any()

        assertFalse(registry.hasOtherThan(searchTag))

        // 検索シート自身のみの表示では競合にならない
        registry.register(searchTag)
        assertFalse(registry.hasOtherThan(searchTag))

        // 外部オーバーレイが重なると即競合を検出する
        registry.register(otherTag)
        assertTrue(registry.hasOtherThan(searchTag))

        // 検索シートが閉じても外部オーバーレイが残っている間は true
        registry.unregister(searchTag)
        assertTrue(registry.hasOtherThan(searchTag))

        // 外部オーバーレイも閉じると false
        registry.unregister(otherTag)
        assertFalse(registry.hasOtherThan(searchTag))
    }

    @Test
    fun nestedRegistrationOfSameTagStaysSafeWithoutNegativeCount() {
        val registry = OverlayPresenceRegistry()
        val searchTag = Any()
        val otherTag = Any()

        registry.register(otherTag)
        registry.register(otherTag)
        registry.unregister(otherTag)
        assertTrue(registry.hasOtherThan(searchTag))

        registry.unregister(otherTag)
        assertFalse(registry.hasOtherThan(searchTag))

        // 余分な unregister でも負数にならない
        registry.unregister(otherTag)
        registry.register(otherTag)
        assertTrue(registry.hasOtherThan(searchTag))
    }
}
