package pe.finanzaspe.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalContext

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
    onSurfaceVariant = AppLightOnSurfaceVariant,
    outlineVariant = AppLightOutlineVariant,
    error = ExpenseLight
)

@Composable
fun FinanzasPETheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    // Dynamic color is available on Android 12+
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }

        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    CompositionLocalProvider(
        LocalFinanzasColors provides if (darkTheme) DarkFinanzasSemanticColors else LightFinanzasSemanticColors
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = Shapes,
            content = content
        )
    }
}
