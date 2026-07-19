package com.example.ui.theme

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

private val DarkColorScheme = darkColorScheme(
  primary = GamingPrimary,
  onPrimary = Color.Black,
  secondary = GamingSecondary,
  onSecondary = Color.White,
  tertiary = GamingTertiary,
  onTertiary = TextPrimary,
  background = GamingBackground,
  onBackground = TextPrimary,
  surface = GamingSurface,
  onSurface = TextPrimary,
  surfaceVariant = GamingSurfaceVariant,
  onSurfaceVariant = TextSecondary,
  error = GamingError,
  onError = Color.White
)

private val LightColorScheme = DarkColorScheme // Forced Dark theme for elite gaming aesthetic as requested

@Composable
fun MyApplicationTheme(
  darkTheme: Boolean = true, // Force dark theme by default
  dynamicColor: Boolean = false, // Disable dynamic colors by default to preserve the exact gaming branding colors
  content: @Composable () -> Unit,
) {
  val colorScheme = when {
    dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
      val context = LocalContext.current
      if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    }
    else -> DarkColorScheme
  }

  MaterialTheme(
    colorScheme = colorScheme,
    typography = Typography,
    content = content
  )
}
