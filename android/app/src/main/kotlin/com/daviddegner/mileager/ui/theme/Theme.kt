package com.daviddegner.mileager.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val Green = Color(0xFF1B5E3B)
private val LightGreen = Color(0xFF8FD8A8)
private val Amber = Color(0xFFFFC94D)

private val LightColors = lightColorScheme(primary = Green, secondary = Color(0xFF4E6355), tertiary = Color(0xFF7A5900))
private val DarkColors = darkColorScheme(primary = LightGreen, secondary = Color(0xFFB5CCBA), tertiary = Amber)

/** Material 3 theme with dynamic color on Android 12+ and a green brand fallback. */
@Composable
fun MileagerTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColors
        else -> LightColors
    }
    MaterialTheme(colorScheme = colorScheme, content = content)
}
