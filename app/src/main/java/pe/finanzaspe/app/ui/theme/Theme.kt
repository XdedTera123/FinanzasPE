package pe.finanzaspe.app.ui.theme

import pe.finanzaspe.app.data.preferences.AppearanceMode
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider

internal val DarkColorScheme = darkColorScheme(
    primary = DarkBrandNavy,
    onPrimary = DarkBrandNavyText,
    primaryContainer = DarkBrandNavyContainer,
    onPrimaryContainer = DarkBrandNavyContainerText,
    secondary = DarkBrandEmerald,
    onSecondary = DarkBrandEmeraldText,
    secondaryContainer = DarkBrandEmeraldContainer,
    background = AppDarkBackground,
    onBackground = AppDarkOnSurface,
    surface = AppDarkSurface,
    onSurface = AppDarkOnSurface,
    surfaceVariant = AppDarkSurfaceVariant,
    surfaceContainerLow = AppDarkSurface,
    surfaceContainer = AppDarkSurface,
    surfaceContainerHigh = AppDarkSurfaceVariant,
    surfaceContainerHighest = AppDarkSurfaceVariant,
    onSurfaceVariant = AppDarkOnSurfaceVariant,
    outlineVariant = AppDarkOutlineVariant,
    error = ExpenseDark
)

internal val LightColorScheme = lightColorScheme(
    primary = BrandNavy,
    onPrimary = AppLightSurface,
    primaryContainer = BrandNavySoft,
    onPrimaryContainer = BrandNavyDarkText,
    secondary = BrandEmerald,
    onSecondary = AppLightSurface,
    secondaryContainer = BrandEmeraldSoft,
    background = AppLightBackground,
    onBackground = AppLightOnSurface,
    surface = AppLightSurface,
    onSurface = AppLightOnSurface,
    surfaceVariant = AppLightSurfaceVariant,
    surfaceContainerLow = AppLightSurface,
    surfaceContainer = AppLightSurface,
    surfaceContainerHigh = AppLightSurface,
    surfaceContainerHighest = AppLightSurface,
    onSurfaceVariant = AppLightOnSurfaceVariant,
    outlineVariant = AppLightOutlineVariant,
    error = ExpenseLight
)

/** Rojo oscuro: cambia fondo, tarjetas y acentos del tema oscuro. */
internal val RedColorScheme = DarkColorScheme.copy(
    primary = Color(0xFFFF9E9E),
    onPrimary = Color(0xFF4A0A10),
    primaryContainer = Color(0xFF6B1A22),
    onPrimaryContainer = Color(0xFFFFDADA),
    secondary = Color(0xFFFFB689),
    onSecondary = Color(0xFF4A1F06),
    secondaryContainer = Color(0xFF5A1A20),
    onSecondaryContainer = Color(0xFFFFDADA),
    background = Color(0xFF14080A),
    surface = Color(0xFF220F12),
    surfaceVariant = Color(0xFF32171B),
    surfaceContainerLow = Color(0xFF220F12),
    surfaceContainer = Color(0xFF220F12),
    surfaceContainerHigh = Color(0xFF32171B),
    surfaceContainerHighest = Color(0xFF32171B),
    onSurfaceVariant = Color(0xFFD0B0B2),
    outlineVariant = Color(0xFF4F272C)
)

internal val GreenColorScheme = DarkColorScheme.copy(
    primary = Color(0xFF6FDDB0),
    onPrimary = Color(0xFF00382A),
    primaryContainer = Color(0xFF0D4A3B),
    onPrimaryContainer = Color(0xFFC9F5E2),
    secondary = Color(0xFFA8D98A),
    onSecondary = Color(0xFF17370A),
    secondaryContainer = Color(0xFF12503F),
    onSecondaryContainer = Color(0xFFC9F5E2),
    background = Color(0xFF06130F),
    surface = Color(0xFF0D201A),
    surfaceVariant = Color(0xFF153028),
    surfaceContainerLow = Color(0xFF0D201A),
    surfaceContainer = Color(0xFF0D201A),
    surfaceContainerHigh = Color(0xFF153028),
    surfaceContainerHighest = Color(0xFF153028),
    onSurfaceVariant = Color(0xFFA6C4B8),
    outlineVariant = Color(0xFF24463B)
)

internal val RedSemanticColors = DarkFinanzasSemanticColors.copy(
    chartPrimary = Color(0xFFFF9E9E),
    chartSecondary = Color(0xFFFFB689),
    chartGrid = Color(0xFF4F272C),
    heroStart = Color(0xFF4A0A10),
    heroEnd = Color(0xFF8C1D28)
)

internal val GreenSemanticColors = DarkFinanzasSemanticColors.copy(
    chartPrimary = Color(0xFF6FDDB0),
    chartSecondary = Color(0xFFA8D98A),
    chartGrid = Color(0xFF24463B),
    heroStart = Color(0xFF04382A),
    heroEnd = Color(0xFF0B6B50)
)

/** Antes de elegir un tema se sigue el modo claro u oscuro del celular. */
internal fun resolveAppearance(mode: AppearanceMode, systemDark: Boolean): AppearanceMode =
    if (mode == AppearanceMode.SYSTEM) (if (systemDark) AppearanceMode.DARK else AppearanceMode.LIGHT) else mode

@Composable
fun FinanzasPETheme(appearance: AppearanceMode, content: @Composable () -> Unit) {
    val (scheme, semantic) = when (resolveAppearance(appearance, isSystemInDarkTheme())) {
        AppearanceMode.DARK -> DarkColorScheme to DarkFinanzasSemanticColors
        AppearanceMode.RED -> RedColorScheme to RedSemanticColors
        AppearanceMode.GREEN -> GreenColorScheme to GreenSemanticColors
        else -> LightColorScheme to LightFinanzasSemanticColors
    }
    CompositionLocalProvider(LocalFinanzasColors provides semantic) {
        MaterialTheme(colorScheme = scheme, typography = Typography, shapes = Shapes, content = content)
    }
}
