package com.github.stm7128.hycohyco.data.backup

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `BackupThemeDto` の `isBlurEnabled` 後方互換シリアライズ・デシリアライズ単体テスト
 */
class BackupThemeDtoSerializationTest {

    private val json = Json {
        ignoreUnknownKeys = true
    }

    @Test
    fun `旧バージョンJSONにisBlurEnabledが無くても既定値trueで復元される`() {
        val legacyJson = """
            {
              "version": 1,
              "themeSettings": {
                "themeMode": "HYPER_OS",
                "darkThemeConfig": "FOLLOW_SYSTEM",
                "isDynamicColor": true,
                "isAmoledBlack": true
              }
            }
        """.trimIndent()

        val decoded = json.decodeFromString<BackupRootDto>(legacyJson)
        assertTrue(decoded.themeSettings.isBlurEnabled)
        assertTrue(decoded.themeSettings.isAmoledBlack)
    }

    @Test
    fun `isBlurEnabledをfalseに設定して往復シリアライズできる`() {
        val original = BackupRootDto(
            themeSettings = BackupThemeDto(
                themeMode = "HYPER_OS",
                isBlurEnabled = false
            )
        )
        val encoded = json.encodeToString(original)
        val decoded = json.decodeFromString<BackupRootDto>(encoded)
        assertFalse(decoded.themeSettings.isBlurEnabled)
    }
}
