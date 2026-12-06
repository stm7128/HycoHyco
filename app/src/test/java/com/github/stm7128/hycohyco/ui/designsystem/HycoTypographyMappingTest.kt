package com.github.stm7128.hycohyco.ui.designsystem

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import org.junit.Assert.assertEquals
import org.junit.Test

class HycoTypographyMappingTest {

    @Test
    fun `mapHycoRoleToMiuixSlot maps all semantic roles deterministically`() {
        assertEquals(MiuixTextStyleSlot.TITLE2, mapHycoRoleToMiuixSlot(HycoTypeRole.HEADLINE_MEDIUM))
        assertEquals(MiuixTextStyleSlot.TITLE3, mapHycoRoleToMiuixSlot(HycoTypeRole.HEADLINE_SMALL))
        assertEquals(MiuixTextStyleSlot.TITLE3, mapHycoRoleToMiuixSlot(HycoTypeRole.TITLE_LARGE))
        assertEquals(MiuixTextStyleSlot.TITLE4, mapHycoRoleToMiuixSlot(HycoTypeRole.TITLE_MEDIUM))
        assertEquals(MiuixTextStyleSlot.HEADLINE1, mapHycoRoleToMiuixSlot(HycoTypeRole.TITLE_SMALL))
        assertEquals(MiuixTextStyleSlot.BODY1, mapHycoRoleToMiuixSlot(HycoTypeRole.BODY_LARGE))
        assertEquals(MiuixTextStyleSlot.BODY2, mapHycoRoleToMiuixSlot(HycoTypeRole.BODY_MEDIUM))
        assertEquals(MiuixTextStyleSlot.FOOTNOTE1, mapHycoRoleToMiuixSlot(HycoTypeRole.BODY_SMALL))
        assertEquals(MiuixTextStyleSlot.BODY2, mapHycoRoleToMiuixSlot(HycoTypeRole.LABEL_LARGE))
        assertEquals(MiuixTextStyleSlot.FOOTNOTE2, mapHycoRoleToMiuixSlot(HycoTypeRole.LABEL_MEDIUM))
        assertEquals(MiuixTextStyleSlot.FOOTNOTE2, mapHycoRoleToMiuixSlot(HycoTypeRole.LABEL_SMALL))
    }

    @Test
    fun `createHycoTypography switches style source by AppThemeMode`() {
        val miuixStyles = mapOf(
            MiuixTextStyleSlot.TITLE2 to TextStyle(fontSize = 24.sp),
            MiuixTextStyleSlot.TITLE3 to TextStyle(fontSize = 20.sp),
            MiuixTextStyleSlot.TITLE4 to TextStyle(fontSize = 18.sp),
            MiuixTextStyleSlot.HEADLINE1 to TextStyle(fontSize = 17.sp),
            MiuixTextStyleSlot.BODY1 to TextStyle(fontSize = 16.sp),
            MiuixTextStyleSlot.BODY2 to TextStyle(fontSize = 14.sp),
            MiuixTextStyleSlot.FOOTNOTE1 to TextStyle(fontSize = 13.sp),
            MiuixTextStyleSlot.FOOTNOTE2 to TextStyle(fontSize = 11.sp),
        )
        val materialStyles = mapOf(
            HycoTypeRole.HEADLINE_MEDIUM to TextStyle(fontSize = 28.sp),
            HycoTypeRole.HEADLINE_SMALL to TextStyle(fontSize = 24.sp),
            HycoTypeRole.TITLE_LARGE to TextStyle(fontSize = 22.sp),
            HycoTypeRole.TITLE_MEDIUM to TextStyle(fontSize = 16.sp),
            HycoTypeRole.TITLE_SMALL to TextStyle(fontSize = 14.sp),
            HycoTypeRole.BODY_LARGE to TextStyle(fontSize = 16.sp),
            HycoTypeRole.BODY_MEDIUM to TextStyle(fontSize = 14.sp),
            HycoTypeRole.BODY_SMALL to TextStyle(fontSize = 12.sp),
            HycoTypeRole.LABEL_LARGE to TextStyle(fontSize = 14.sp),
            HycoTypeRole.LABEL_MEDIUM to TextStyle(fontSize = 12.sp),
            HycoTypeRole.LABEL_SMALL to TextStyle(fontSize = 11.sp),
        )

        val hyperOs = createHycoTypography(
            themeMode = AppThemeMode.HYPER_OS,
            miuixStyleResolver = { slot -> miuixStyles.getValue(slot) },
            materialStyleResolver = { role -> materialStyles.getValue(role) },
        )
        assertEquals(24.sp, hyperOs.headlineMedium.fontSize)
        assertEquals(20.sp, hyperOs.titleLarge.fontSize)
        assertEquals(18.sp, hyperOs.titleMedium.fontSize)
        assertEquals(16.sp, hyperOs.bodyLarge.fontSize)
        assertEquals(11.sp, hyperOs.labelSmall.fontSize)

        val materialYou = createHycoTypography(
            themeMode = AppThemeMode.MATERIAL_YOU,
            miuixStyleResolver = { slot -> miuixStyles.getValue(slot) },
            materialStyleResolver = { role -> materialStyles.getValue(role) },
        )
        assertEquals(28.sp, materialYou.headlineMedium.fontSize)
        assertEquals(22.sp, materialYou.titleLarge.fontSize)
        assertEquals(16.sp, materialYou.titleMedium.fontSize)
        assertEquals(16.sp, materialYou.bodyLarge.fontSize)
        assertEquals(11.sp, materialYou.labelSmall.fontSize)
    }
}
