package il.charuzim.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import il.charuzim.app.R

data class AppColors(
    val background: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val label: Color,
    val secondaryLabel: Color,
    val tertiaryLabel: Color,
    val separator: Color,
    val accent: Color,
    val accentSoft: Color,
    val tabBar: Color,
    val shadow: Color
)

val LightColors = AppColors(
    background = Color(0xFFF2F2F7),
    surface = Color(0xFFFFFFFF),
    surfaceElevated = Color(0xFFFFFFFF),
    label = Color(0xFF1C1C1E),
    secondaryLabel = Color(0xFF6C6C70),
    tertiaryLabel = Color(0xFF8E8E93),
    separator = Color(0x1F3C3C43),
    accent = Color(0xFF0A84FF),
    accentSoft = Color(0x1A0A84FF),
    tabBar = Color(0xF2FFFFFF),
    shadow = Color(0x26000000)
)

val DarkColors = AppColors(
    background = Color(0xFF000000),
    surface = Color(0xFF1C1C1E),
    surfaceElevated = Color(0xFF2C2C2E),
    label = Color(0xFFF5F5F7),
    secondaryLabel = Color(0xFFA1A1A6),
    tertiaryLabel = Color(0xFF8E8E93),
    separator = Color(0x24FFFFFF),
    accent = Color(0xFF0A84FF),
    accentSoft = Color(0x330A84FF),
    tabBar = Color(0xF21C1C1E),
    shadow = Color(0x66000000)
)

val LocalAppColors = staticCompositionLocalOf { LightColors }

val Rubik = FontFamily(
    Font(R.font.rubik_regular, FontWeight.Normal),
    Font(R.font.rubik_medium, FontWeight.Medium),
    Font(R.font.rubik_bold, FontWeight.Bold)
)

private fun typography(): Typography {
    val base = Typography()
    return base.copy(
        bodyLarge = base.bodyLarge.copy(fontFamily = Rubik, fontSize = 17.sp, lineHeight = 24.sp),
        bodyMedium = base.bodyMedium.copy(fontFamily = Rubik, fontSize = 15.sp, lineHeight = 22.sp),
        titleLarge = base.titleLarge.copy(fontFamily = Rubik, fontWeight = FontWeight.Bold, fontSize = 22.sp),
        labelLarge = base.labelLarge.copy(fontFamily = Rubik, fontSize = 15.sp)
    )
}

@Composable
fun CharuzimTheme(
    dark: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colors = if (dark) DarkColors else LightColors
    val scheme = if (dark) {
        darkColorScheme(
            primary = colors.accent,
            background = colors.background,
            surface = colors.surface,
            onSurface = colors.label,
            surfaceVariant = colors.surfaceElevated,
            outline = colors.separator
        )
    } else {
        lightColorScheme(
            primary = colors.accent,
            background = colors.background,
            surface = colors.surface,
            onSurface = colors.label,
            surfaceVariant = colors.surfaceElevated,
            outline = colors.separator
        )
    }
    CompositionLocalProvider(
        LocalAppColors provides colors,
        LocalLayoutDirection provides LayoutDirection.Rtl
    ) {
        MaterialTheme(colorScheme = scheme, typography = typography(), content = content)
    }
}

val AppColorsHolder: AppColors
    @Composable get() = LocalAppColors.current

fun TextStyle.rtl() = this.copy()
