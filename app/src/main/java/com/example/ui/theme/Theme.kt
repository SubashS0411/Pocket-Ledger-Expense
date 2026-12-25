package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.data.local.seed.DefaultCategories
import com.example.data.preferences.ThemeMode

private val LightColorScheme = lightColorScheme(
    primary = TealPrimaryLight,
    onPrimary = OnTealPrimaryLight,
    primaryContainer = TealContainerLight,
    onPrimaryContainer = OnTealContainerLight,
    secondary = TealSecondaryLight,
    onSecondary = OnTealSecondaryLight,
    secondaryContainer = TealSecondaryContainerLight,
    onSecondaryContainer = OnTealSecondaryContainerLight,
    background = BackgroundLight,
    onBackground = OnBackgroundLight,
    surface = SurfaceLight,
    onSurface = OnBackgroundLight,
    surfaceVariant = SurfaceVariantLight,
    onSurfaceVariant = OnSurfaceVariantLight,
    outline = OutlineLight,
    outlineVariant = OutlineVariantLight,
    error = ErrorLight,
    onError = OnErrorLight,
    errorContainer = ErrorContainerLight,
    onErrorContainer = OnErrorContainerLight,
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF7F8F6),
    surfaceContainer = Color(0xFFEEF2EF),
    surfaceContainerHigh = Color(0xFFE4EAE6),
    surfaceContainerHighest = Color(0xFFD5DFD9)
)

private val DarkColorScheme = darkColorScheme(
    primary = TealPrimaryDark,
    onPrimary = OnTealPrimaryDark,
    primaryContainer = TealContainerDark,
    onPrimaryContainer = OnTealContainerDark,
    secondary = TealSecondaryDark,
    onSecondary = OnTealSecondaryDark,
    secondaryContainer = TealSecondaryContainerDark,
    onSecondaryContainer = OnTealSecondaryContainerDark,
    background = BackgroundDark,
    onBackground = OnBackgroundDark,
    surface = SurfaceDark,
    onSurface = OnBackgroundDark,
    surfaceVariant = SurfaceVariantDark,
    onSurfaceVariant = OnSurfaceVariantDark,
    outline = OutlineDark,
    outlineVariant = OutlineVariantDark,
    error = ErrorDark,
    onError = OnErrorDark,
    errorContainer = ErrorContainerDark,
    onErrorContainer = OnErrorContainerDark,
    surfaceContainerLowest = Color(0xFF090F0D),
    surfaceContainerLow = Color(0xFF0D1512),
    surfaceContainer = Color(0xFF15201C),
    surfaceContainerHigh = Color(0xFF1E2D28),
    surfaceContainerHighest = Color(0xFF2B3F38)
)

@Immutable
data class LedgerSemanticColors(
    val isDark: Boolean,
    val budgetSafe: Color,
    val budgetWarning: Color,
    val budgetOver: Color,
    val success: Color,
    val transportFg: Color,
    val transportBg: Color,
    val foodFg: Color,
    val foodBg: Color,
    val educationFg: Color,
    val educationBg: Color,
    val personalFg: Color,
    val personalBg: Color,
    val otherFg: Color,
    val otherBg: Color
) {
    fun categoryTint(mainCategoryId: String): Pair<Color, Color> = when (mainCategoryId) {
        DefaultCategories.TRANSPORT -> transportFg to transportBg
        DefaultCategories.FOOD -> foodFg to foodBg
        DefaultCategories.EDUCATION -> educationFg to educationBg
        DefaultCategories.PERSONAL -> personalFg to personalBg
        else -> otherFg to otherBg
    }

    fun budgetColor(utilizationPercent: Float): Color = when {
        utilizationPercent >= 100f -> budgetOver
        utilizationPercent >= 80f -> budgetWarning
        else -> budgetSafe
    }
}

private val LightLedgerColors = LedgerSemanticColors(
    isDark = false,
    budgetSafe = BudgetSafeLight,
    budgetWarning = BudgetWarningLight,
    budgetOver = BudgetOverLight,
    success = SuccessLight,
    transportFg = CatTransportLight,
    transportBg = CatTransportBgLight,
    foodFg = CatFoodLight,
    foodBg = CatFoodBgLight,
    educationFg = CatEducationLight,
    educationBg = CatEducationBgLight,
    personalFg = CatPersonalLight,
    personalBg = CatPersonalBgLight,
    otherFg = CatOtherLight,
    otherBg = CatOtherBgLight
)

private val DarkLedgerColors = LedgerSemanticColors(
    isDark = true,
    budgetSafe = BudgetSafeDark,
    budgetWarning = BudgetWarningDark,
    budgetOver = BudgetOverDark,
    success = SuccessDark,
    transportFg = CatTransportDark,
    transportBg = CatTransportBgDark,
    foodFg = CatFoodDark,
    foodBg = CatFoodBgDark,
    educationFg = CatEducationDark,
    educationBg = CatEducationBgDark,
    personalFg = CatPersonalDark,
    personalBg = CatPersonalBgDark,
    otherFg = CatOtherDark,
    otherBg = CatOtherBgDark
)

val LocalLedgerColors = staticCompositionLocalOf { LightLedgerColors }

val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun PocketLedgerTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val semanticColors = if (darkTheme) DarkLedgerColors else LightLedgerColors

    CompositionLocalProvider(LocalLedgerColors provides semanticColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            shapes = AppShapes,
            content = content
        )
    }
}
