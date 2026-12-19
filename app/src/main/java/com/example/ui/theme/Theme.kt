package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class AklatySemanticColors(
    val emerald: Color = StatusEmerald,
    val emeraldBg: Color = StatusEmeraldBg,
    val amber: Color = StatusAmber,
    val amberBg: Color = StatusAmberBg,
    val rose: Color = StatusRose,
    val roseBg: Color = StatusRoseBg,
    val water: Color = WaterBlue,
    val waterBg: Color = WaterBlueBg,
    val protein: Color = ProteinIndigo,
    val proteinBg: Color = ProteinIndigoBg,
    val aiAccent: Color = AiAccent,
    val aiAccentBg: Color = AiAccentBg,
    val tealSoftTint: Color = TealSoftTint,
    val cardBorder: Color = OutlineSubtle,
    val breakfast: Color = BreakfastColor,
    val breakfastBg: Color = BreakfastBg,
    val lunch: Color = LunchColor,
    val lunchBg: Color = LunchBg,
    val dinner: Color = DinnerColor,
    val dinnerBg: Color = DinnerBg,
    val snack: Color = SnackColor,
    val snackBg: Color = SnackBg,
)

val LocalAklatyColors = staticCompositionLocalOf { AklatySemanticColors() }

private val AklatyLightColorScheme = lightColorScheme(
    primary = TealPrimary,
    onPrimary = Color.White,
    primaryContainer = TealContainer,
    onPrimaryContainer = OnTealContainer,
    secondary = TealPrimaryDark,
    onSecondary = Color.White,
    secondaryContainer = TealSoftTint,
    onSecondaryContainer = TealPrimaryDark,
    tertiary = AiAccent,
    onTertiary = Color.White,
    tertiaryContainer = AiAccentBg,
    onTertiaryContainer = AiAccent,
    background = BackgroundSoft,
    onBackground = TextPrimary,
    surface = SurfaceWhite,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceVariantSoft,
    onSurfaceVariant = TextSecondary,
    outline = OutlineSubtle,
    outlineVariant = Color(0xFFE5EFED),
    error = StatusRose,
    onError = Color.White,
    errorContainer = StatusRoseBg,
    onErrorContainer = StatusRose
)

val AklatyShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun AklatyTheme(
    content: @Composable () -> Unit
) {
    CompositionLocalProvider(
        LocalAklatyColors provides AklatySemanticColors()
    ) {
        MaterialTheme(
            colorScheme = AklatyLightColorScheme,
            typography = AklatyTypography,
            shapes = AklatyShapes,
            content = content
        )
    }
}
