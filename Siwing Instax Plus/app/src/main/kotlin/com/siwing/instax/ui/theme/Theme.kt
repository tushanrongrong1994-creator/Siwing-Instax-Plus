package com.siwing.instax.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val InstaxColorScheme = darkColorScheme(
    primary = InstaxPaperCream,
    onPrimary = InstaxChassisBlack,
    secondary = InstaxAmberAccent,
    onSecondary = InstaxChassisBlack,
    background = InstaxChassisBlack,
    onBackground = InstaxTextPrimary,
    surface = InstaxChassisSurface,
    onSurface = InstaxTextPrimary,
    outline = InstaxChassisBorder
)

@Composable
fun SiwingInstaxTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = InstaxColorScheme,
        typography = Typography,
        content = content
    )
}
