package com.github.stm7128.hycohyco.ui.settings

import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.ui.common.isExternalWebLink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [IssueFeedbackHelper] の URL 生成・環境情報整形の単体テスト
 */
class IssueFeedbackHelperTest {

    @Test
    fun `デザインシステム識別子がIssueフォームの選択肢文字列と一致する`() {
        assertEquals("HyperOS", IssueFeedbackHelper.resolveThemeOption(AppThemeMode.HYPER_OS))
        assertEquals("Material You", IssueFeedbackHelper.resolveThemeOption(AppThemeMode.MATERIAL_YOU))
    }

    @Test
    fun `メーカー名の重複を避けて端末機種を整形できる`() {
        assertEquals(
            "Xiaomi 24129PN74G",
            IssueFeedbackHelper.formatDeviceModel("Xiaomi", "24129PN74G")
        )
        assertEquals(
            "Pixel 9",
            IssueFeedbackHelper.formatDeviceModel("Google", "Google Pixel 9").removePrefix("Google ")
        )
        assertEquals(
            "Google Pixel 9",
            IssueFeedbackHelper.formatDeviceModel("Google", "Google Pixel 9")
        )
        assertEquals("Unknown", IssueFeedbackHelper.formatDeviceModel(" ", ""))
    }

    @Test
    fun `不具合報告URLが環境情報クエリ付きで外部リンク検証を通過する`() {
        val info = DiagnosticInfo(
            appVersion = "1.3.1",
            osVersion = IssueFeedbackHelper.formatOsVersion("16", 36),
            deviceModel = "Xiaomi 24129PN74G",
            themeModeOption = "HyperOS",
        )
        val url = IssueFeedbackHelper.buildBugReportUrl(info)

        assertTrue(isExternalWebLink(url))
        assertTrue(isExternalWebLink(IssueFeedbackHelper.REPOSITORY_URL))
        assertTrue(isExternalWebLink(IssueFeedbackHelper.RELEASES_URL))
        assertTrue(isExternalWebLink(IssueFeedbackHelper.FEATURE_REQUEST_URL))
        assertTrue(isExternalWebLink(IssueFeedbackHelper.ISSUES_URL))
        assertEquals("https://github.com/stm7128/HycoHyco/releases", IssueFeedbackHelper.RELEASES_URL)
        assertTrue(url.contains("template=bug_report.yml"))
        assertTrue(url.contains("app_version=1.3.1"))
        assertTrue(url.contains("os_version=Android%2016%20%28API%2036%29"))
        assertTrue(url.contains("device_model=Xiaomi%2024129PN74G"))
        assertTrue(url.contains("theme_mode=HyperOS"))
        assertFalse(url.contains("+"))
    }

    @Test
    fun `環境情報テキストに必要な4項目のみ含まれ機密文字列を含まない`() {
        val info = DiagnosticInfo(
            appVersion = "1.3.1",
            osVersion = "Android 16 (API 36)",
            deviceModel = "Xiaomi 24129PN74G",
            themeModeOption = "Material You",
        )
        val text = IssueFeedbackHelper.buildDiagnosticSummaryText(info)

        assertTrue(text.contains("アプリバージョン: 1.3.1"))
        assertTrue(text.contains("Android OS: Android 16 (API 36)"))
        assertTrue(text.contains("端末機種: Xiaomi 24129PN74G"))
        assertTrue(text.contains("デザインシステム: Material You"))
        assertFalse(text.contains("user_session", ignoreCase = true))
    }
}
