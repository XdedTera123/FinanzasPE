package pe.finanzaspe.app.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// Azul marino (confianza) y verde esmeralda (dinero): paleta habitual en banca.
val BrandNavy = Color(0xFF0B3A82)
val BrandNavySoft = Color(0xFFDCE6F7)
val BrandNavyDarkText = Color(0xFF061C40)
val BrandEmerald = Color(0xFF0E8F6E)
val BrandEmeraldSoft = Color(0xFFD3F3E8)
val BrandNavyDeep = Color(0xFF06204A)

val DarkBrandNavy = Color(0xFF8FB4F5)
val DarkBrandNavyText = Color(0xFF04173A)
val DarkBrandNavyContainer = Color(0xFF1B3460)
val DarkBrandNavyContainerText = Color(0xFFDCE6F7)
val DarkBrandEmerald = Color(0xFF4FD1A5)
val DarkBrandEmeraldText = Color(0xFF00382A)
val DarkBrandEmeraldContainer = Color(0xFF0D4A3B)

val AppLightBackground = Color(0xFFF3F6FA)
val AppLightSurface = Color(0xFFFFFFFF)
val AppLightSurfaceVariant = Color(0xFFEAF0F7)
val AppLightOnSurface = Color(0xFF0F1B2D)
val AppLightOnSurfaceVariant = Color(0xFF5B6B80)
val AppLightOutlineVariant = Color(0xFFD7E0EB)

val AppDarkBackground = Color(0xFF0A1220)
val AppDarkSurface = Color(0xFF111C2E)
val AppDarkSurfaceVariant = Color(0xFF1A2740)
val AppDarkOnSurface = Color(0xFFEFF3F8)
val AppDarkOnSurfaceVariant = Color(0xFFA3B1C6)
val AppDarkOutlineVariant = Color(0xFF2A3A55)

val SuccessLight = Color(0xFF0E8F6E)
val ExpenseLight = Color(0xFFD14343)
val WarningLight = Color(0xFFC77700)
val SuccessDark = Color(0xFF4FD1A5)
val ExpenseDark = Color(0xFFF87171)
val WarningDark = Color(0xFFFBBF24)

data class FinanzasSemanticColors(
    val positive: Color,
    val negative: Color,
    val warning: Color,
    val chartPrimary: Color,
    val chartSecondary: Color,
    val chartGrid: Color,
    val heroStart: Color,
    val heroEnd: Color
)

val LightFinanzasSemanticColors = FinanzasSemanticColors(
    positive = SuccessLight,
    negative = ExpenseLight,
    warning = WarningLight,
    chartPrimary = BrandNavy,
    chartSecondary = BrandEmerald,
    chartGrid = AppLightOutlineVariant,
    heroStart = BrandNavyDeep,
    heroEnd = BrandNavy
)

val DarkFinanzasSemanticColors = FinanzasSemanticColors(
    positive = SuccessDark,
    negative = ExpenseDark,
    warning = WarningDark,
    chartPrimary = DarkBrandNavy,
    chartSecondary = DarkBrandEmerald,
    chartGrid = AppDarkOutlineVariant,
    heroStart = Color(0xFF0D2A57),
    heroEnd = Color(0xFF16407F)
)

val LocalFinanzasColors = staticCompositionLocalOf { LightFinanzasSemanticColors }

object FinanzasTheme {
    val colors: FinanzasSemanticColors
        @Composable
        @ReadOnlyComposable
        get() = LocalFinanzasColors.current
}
