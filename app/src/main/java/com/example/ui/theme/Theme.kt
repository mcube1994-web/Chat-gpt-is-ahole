package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.example.data.local.AccentStyle
import com.example.data.local.ThemeMode

@Composable
fun MmsTheme(
  themeMode: ThemeMode = ThemeMode.DARK,
  accentStyle: AccentStyle = AccentStyle.INDIGO_PULSE,
  content: @Composable () -> Unit,
) {
  val useDark =
    when (themeMode) {
      ThemeMode.DARK -> true
      ThemeMode.LIGHT -> false
      ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

  val primaryAccent =
    when (accentStyle) {
      AccentStyle.ROYAL_GOLD -> RoyalGold
      AccentStyle.INDIGO_PULSE -> IndigoElectric
      AccentStyle.EMERALD_AURORA -> EmeraldAurora
      AccentStyle.CRIMSON_VELVET -> CrimsonVelvet
      AccentStyle.AMBER_SOLAR -> AmberSolar
      AccentStyle.CYAN_PRISM -> CyanPrism
    }

  val secondaryAccent =
    when (accentStyle) {
      AccentStyle.ROYAL_GOLD -> CyanPrism
      AccentStyle.INDIGO_PULSE -> CyanPrism
      AccentStyle.EMERALD_AURORA -> IndigoLight
      AccentStyle.CRIMSON_VELVET -> AmberSolar
      AccentStyle.AMBER_SOLAR -> CrimsonVelvet
      AccentStyle.CYAN_PRISM -> VioletNebula
    }

  val primaryContentColor =
    if (accentStyle == AccentStyle.ROYAL_GOLD) Color(0xFF140E02) else Color.White

  val colorScheme =
    if (useDark) {
      darkColorScheme(
        primary = primaryAccent,
        onPrimary = primaryContentColor,
        primaryContainer = primaryAccent.copy(alpha = 0.22f),
        onPrimaryContainer = Color.White,
        secondary = secondaryAccent,
        onSecondary = Color.White,
        secondaryContainer = secondaryAccent.copy(alpha = 0.18f),
        onSecondaryContainer = TextPrimaryDark,
        tertiary = if (accentStyle == AccentStyle.ROYAL_GOLD) RoyalChampagne else VioletNebula,
        background = ObsidianNight,
        onBackground = TextPrimaryDark,
        surface = DeepSlate,
        onSurface = TextPrimaryDark,
        surfaceVariant = CardSlate,
        onSurfaceVariant = TextSecondaryDark,
        outline = if (accentStyle == AccentStyle.ROYAL_GOLD) RoyalGold.copy(alpha = 0.36f) else BorderSlate,
      )
    } else {
      lightColorScheme(
        primary = primaryAccent,
        onPrimary = Color.White,
        primaryContainer = primaryAccent.copy(alpha = 0.14f),
        onPrimaryContainer = TextPrimaryLight,
        secondary = secondaryAccent,
        onSecondary = Color.White,
        background = PaperLight,
        onBackground = TextPrimaryLight,
        surface = SurfaceLight,
        onSurface = TextPrimaryLight,
        surfaceVariant = SurfaceVariantLight,
        onSurfaceVariant = TextSecondaryLight,
        outline = Color(0xFFCBD5E1),
      )
    }

  MaterialTheme(colorScheme = colorScheme, typography = MmsTypography, content = content)
}
