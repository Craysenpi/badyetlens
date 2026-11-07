package com.example.budgettracker.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val BudgetColors = lightColorScheme(
    primary = Color(0xFF10583E),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE0F0DC),
    onPrimaryContainer = Color(0xFF163C2C),
    background = Color(0xFFFFFCF7),
    surface = Color(0xFFFFFCF7),
    onBackground = Color(0xFF202521),
    onSurface = Color(0xFF202521),
    secondaryContainer = Color(0xFFE0F0DC)
)

@Composable
fun BudgetTrackerTheme(theme: String, content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = budgetThemeColors(theme), typography = Typography, content = content)
}

internal fun budgetThemeColors(theme: String) = when (theme) {
        "Dark" -> darkColorScheme(
            primary = Color(0xFFA9DBB5), onPrimary = Color(0xFF09391C),
            background = Color(0xFF121915), surface = Color(0xFF171F19),
            primaryContainer = Color(0xFF254A32), onPrimaryContainer = Color(0xFFD5F7DB),
            secondaryContainer = Color(0xFF344D39), onSecondaryContainer = Color(0xFFD5F7DB)
        )
        "Sky" -> accentColors(0xFF155887, 0xFFD8EEFF, 0xFFF6FBFF)
        "Pink" -> accentColors(0xFF963B65, 0xFFFFDFEB, 0xFFFFF8FB)
        "Purple" -> accentColors(0xFF60479C, 0xFFECE1FF, 0xFFFCF8FF)
        else -> BudgetColors
}

private fun accentColors(primary: Long, container: Long, surface: Long) = BudgetColors.copy(
    primary = Color(primary), primaryContainer = Color(container),
    onPrimaryContainer = Color(primary), secondaryContainer = Color(container),
    onSecondaryContainer = Color(primary), background = Color(surface), surface = Color(surface),
    surfaceTint = Color(primary), surfaceContainer = Color(container)
)
