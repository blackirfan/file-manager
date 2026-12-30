package com.filemanager.app.ui.theme

import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.LocalActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.filemanager.app.data.ThemeMode
import com.filemanager.app.domain.FileCategory

private val LightColors = lightColorScheme(
    primary = Color(0xFF00695E),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFB9EDE3),
    onPrimaryContainer = Color(0xFF00201C),
    secondary = Color(0xFF48635E),
    secondaryContainer = Color(0xFFD3E8E2),
    onSecondaryContainer = Color(0xFF05201B),
    tertiary = Color(0xFF8A5100),
    tertiaryContainer = Color(0xFFFFDDB9),
    onTertiaryContainer = Color(0xFF2C1700),
    background = Color(0xFFF6FAF8),
    onBackground = Color(0xFF171D1B),
    surface = Color(0xFFF6FAF8),
    onSurface = Color(0xFF171D1B),
    surfaceVariant = Color(0xFFDBE5E1),
    onSurfaceVariant = Color(0xFF3F4946),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFEBF1EE),
    surfaceContainerHigh = Color(0xFFE5EBE8),
    surfaceContainerHighest = Color(0xFFDFE5E2),
    outline = Color(0xFF6F7976),
    outlineVariant = Color(0xFFC6D0CC),
    inverseSurface = Color(0xFF2B3230),
    inverseOnSurface = Color(0xFFECF2EF),
    inversePrimary = Color(0xFF7FD8CA),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF7FD8CA),
    onPrimary = Color(0xFF003731),
    primaryContainer = Color(0xFF005047),
    onPrimaryContainer = Color(0xFFB9EDE3),
    secondary = Color(0xFFB1CCC5),
    secondaryContainer = Color(0xFF334B46),
    onSecondaryContainer = Color(0xFFCDE8E1),
    tertiary = Color(0xFFFFB960),
    tertiaryContainer = Color(0xFF693C00),
    onTertiaryContainer = Color(0xFFFFDDB9),
    background = Color(0xFF0F1513),
    onBackground = Color(0xFFDEE4E1),
    surface = Color(0xFF0F1513),
    onSurface = Color(0xFFDEE4E1),
    surfaceVariant = Color(0xFF3F4946),
    onSurfaceVariant = Color(0xFFBEC9C5),
    surfaceContainerLowest = Color(0xFF0A0F0E),
    surfaceContainerLow = Color(0xFF171D1B),
    surfaceContainer = Color(0xFF1B211F),
    surfaceContainerHigh = Color(0xFF252B2A),
    surfaceContainerHighest = Color(0xFF303634),
    outline = Color(0xFF89938F),
    outlineVariant = Color(0xFF3F4946),
    inverseSurface = Color(0xFFDEE4E1),
    inverseOnSurface = Color(0xFF2B3230),
    inversePrimary = Color(0xFF00695E),
)

private val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
)

private val AppTypography = Typography().run {
    copy(
        headlineMedium = headlineMedium.copy(fontWeight = FontWeight.SemiBold),
        titleLarge = titleLarge.copy(fontWeight = FontWeight.SemiBold),
        titleMedium = titleMedium.copy(fontWeight = FontWeight.SemiBold),
    )
}

val LocalDarkTheme = staticCompositionLocalOf { false }

/** The familiar red of PDF files. */
@Composable
fun pdfColor(): Color = if (LocalDarkTheme.current) Color(0xFFEB6263) else Color(0xFFEC4647)

/**
 * One colour per file category. Charts place them side by side in the order of StorageBreakdown.chartOrder,
 * which was checked for colour blindness; check again before changing a value or the order.
 */
@Composable
fun FileCategory.color(): Color {
    val dark = LocalDarkTheme.current
    return when (this) {
        FileCategory.FOLDER -> if (dark) Color(0xFFFFC069) else Color(0xFFC77A00)
        FileCategory.IMAGE -> if (dark) Color(0xFF00A888) else Color(0xFF00B894)
        FileCategory.VIDEO -> if (dark) Color(0xFFE76624) else Color(0xFFF47230)
        FileCategory.AUDIO -> if (dark) Color(0xFFE24D8B) else Color(0xFFEE7FAC)
        FileCategory.DOCUMENT -> if (dark) Color(0xFF338CED) else Color(0xFF257DE0)
        FileCategory.ARCHIVE -> if (dark) Color(0xFFD28E05) else Color(0xFFF2A600)
        FileCategory.APP -> if (dark) Color(0xFF0AAC23) else Color(0xFF008A17)
        FileCategory.OTHER -> if (dark) Color(0xFFB4BFBB) else Color(0xFF6A7572)
    }
}

@Composable
fun FileManagerTheme(mode: ThemeMode, dynamicColor: Boolean, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val context = LocalContext.current
    val colors = when {
        dynamicColor && Build.VERSION.SDK_INT >= 31 ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> DarkColors
        else -> LightColors
    }
    // Keeps status bar icons readable when the app theme differs from the system theme.
    val activity = LocalActivity.current as? ComponentActivity
    LaunchedEffect(dark, activity) {
        val transparent = android.graphics.Color.TRANSPARENT
        val style = SystemBarStyle.auto(transparent, transparent) { dark }
        activity?.enableEdgeToEdge(style, style)
    }
    androidx.compose.runtime.CompositionLocalProvider(LocalDarkTheme provides dark) {
        MaterialTheme(colors, AppShapes, AppTypography, content)
    }
}
