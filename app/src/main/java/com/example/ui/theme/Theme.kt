package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.example.data.model.ThemeMode

private val LightColorScheme =
    lightColorScheme(
        primary = Navy900,
        onPrimary = CrispWhite,
        primaryContainer = NavyTint,
        onPrimaryContainer = Navy900,
        secondary = Navy700,
        onSecondary = CrispWhite,
        secondaryContainer = VideoAccentContainer,
        onSecondaryContainer = VideoAccent,
        tertiary = SuccessGreen,
        onTertiary = CrispWhite,
        tertiaryContainer = SuccessGreenContainer,
        onTertiaryContainer = SuccessGreen,
        background = IceSurface,
        onBackground = InkPrimary,
        surface = CrispWhite,
        onSurface = InkPrimary,
        surfaceVariant = IceSurfaceHigh,
        onSurfaceVariant = InkSecondary,
        surfaceContainerLowest = CrispWhite,
        surfaceContainerLow = IceSurface,
        surfaceContainer = IceSurfaceHigh,
        surfaceContainerHigh = ColorMix.surfaceHighLight,
        outline = SoftBorder,
        outlineVariant = SoftBorder,
        error = ErrorCrimson,
        onError = CrispWhite,
        errorContainer = ErrorCrimsonContainer,
        onErrorContainer = ErrorCrimson,
    )

private val DarkColorScheme =
    darkColorScheme(
        primary = InkLight,
        onPrimary = Navy950,
        primaryContainer = Navy800,
        onPrimaryContainer = InkLight,
        secondary = VideoAccentDark,
        onSecondary = Navy950,
        secondaryContainer = VideoAccentContainerDark,
        onSecondaryContainer = VideoAccentDark,
        tertiary = SuccessGreenDark,
        onTertiary = Navy950,
        tertiaryContainer = SuccessGreenContainerDark,
        onTertiaryContainer = SuccessGreenDark,
        background = DarkCanvas,
        onBackground = InkLight,
        surface = DarkSurface,
        onSurface = InkLight,
        surfaceVariant = DarkSurfaceHigh,
        onSurfaceVariant = InkLightSecondary,
        surfaceContainerLowest = DarkCanvas,
        surfaceContainerLow = DarkSurface,
        surfaceContainer = DarkSurfaceHigh,
        surfaceContainerHigh = NavyTintDark,
        outline = DarkBorder,
        outlineVariant = DarkBorder,
        error = ErrorCrimsonDark,
        onError = Navy950,
        errorContainer = ErrorCrimsonContainerDark,
        onErrorContainer = ErrorCrimsonDark,
    )

private object ColorMix {
  val surfaceHighLight = androidx.compose.ui.graphics.Color(0xFFE4ECF5)
}

val PinSaveShapes =
    Shapes(
        small = RoundedCornerShape(10.dp),
        medium = RoundedCornerShape(16.dp),
        large = RoundedCornerShape(22.dp),
        extraLarge = RoundedCornerShape(28.dp),
    )

@Composable
fun PinSaveTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit,
) {
  val darkTheme =
      when (themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
      }

  val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
  val view = LocalView.current
  if (!view.isInEditMode) {
    SideEffect {
      val window = (view.context as? Activity)?.window ?: return@SideEffect
      val controller = WindowCompat.getInsetsController(window, view)
      controller.isAppearanceLightStatusBars = !darkTheme
      controller.isAppearanceLightNavigationBars = !darkTheme
    }
  }

  MaterialTheme(
      colorScheme = colorScheme,
      typography = PinSaveTypography,
      shapes = PinSaveShapes,
      content = content,
  )
}
