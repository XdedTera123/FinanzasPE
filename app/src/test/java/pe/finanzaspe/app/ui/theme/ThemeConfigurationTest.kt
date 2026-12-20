package pe.finanzaspe.app.ui.theme

import pe.finanzaspe.app.data.preferences.AppearanceMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ThemeConfigurationTest {
    @Test
    fun appearanceModeSupportsSystemLightAndDarkWithSystemDefault() {
        assertEquals(AppearanceMode.SYSTEM, AppearanceMode.fromStorage(null))
        assertEquals(AppearanceMode.SYSTEM, AppearanceMode.fromStorage("system"))
        assertEquals(AppearanceMode.LIGHT, AppearanceMode.fromStorage("light"))
        assertEquals(AppearanceMode.DARK, AppearanceMode.fromStorage("dark"))
        assertEquals(AppearanceMode.RED, AppearanceMode.fromStorage("red"))
        assertEquals(AppearanceMode.GREEN, AppearanceMode.fromStorage("green"))
        assertEquals(4, AppearanceMode.choices.size)
        assertEquals(AppearanceMode.DARK, resolveAppearance(AppearanceMode.SYSTEM, systemDark = true))
        assertEquals(AppearanceMode.LIGHT, resolveAppearance(AppearanceMode.SYSTEM, systemDark = false))
        assertEquals(AppearanceMode.RED, resolveAppearance(AppearanceMode.RED, systemDark = false))
    }

    @Test
    fun lightAndDarkSchemesUseBrandColorsAndReadableBackgrounds() {
        assertEquals(BrandNavy, LightColorScheme.primary)
        assertEquals(BrandEmerald, LightColorScheme.secondary)
        assertEquals(AppLightBackground, LightColorScheme.background)
        assertEquals(DarkBrandNavy, DarkColorScheme.primary)
        assertEquals(DarkBrandEmerald, DarkColorScheme.secondary)
        assertEquals(AppDarkBackground, DarkColorScheme.background)
        assertNotEquals(androidx.compose.ui.graphics.Color.Black, DarkColorScheme.background)
    }

    @Test
    fun semanticColorsExposePositiveNegativeWarningAndCharts() {
        assertEquals(SuccessLight, LightFinanzasSemanticColors.positive)
        assertEquals(ExpenseLight, LightFinanzasSemanticColors.negative)
        assertEquals(WarningLight, LightFinanzasSemanticColors.warning)
        assertEquals(BrandNavy, LightFinanzasSemanticColors.chartPrimary)
        assertEquals(BrandEmerald, LightFinanzasSemanticColors.chartSecondary)
        assertEquals(SuccessDark, DarkFinanzasSemanticColors.positive)
        assertEquals(ExpenseDark, DarkFinanzasSemanticColors.negative)
        assertEquals(WarningDark, DarkFinanzasSemanticColors.warning)
    }
}
