package com.voxline.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.voxline.app.R

val BarlowCondensedFontFamily = FontFamily(
  Font(R.font.barlow_condensed, FontWeight.Normal),
  Font(R.font.barlow_condensed, FontWeight.Medium),
  Font(R.font.barlow_condensed, FontWeight.SemiBold),
  Font(R.font.barlow_condensed, FontWeight.Bold),
)

val DmSansFontFamily = FontFamily(
  Font(R.font.dm_sans, FontWeight.Normal),
  Font(R.font.dm_sans, FontWeight.Medium),
  Font(R.font.dm_sans, FontWeight.SemiBold),
  Font(R.font.dm_sans, FontWeight.Bold),
)

val JetBrainsMonoFontFamily = FontFamily(
  Font(R.font.jetbrains_mono, FontWeight.Normal),
  Font(R.font.jetbrains_mono, FontWeight.Medium),
  Font(R.font.jetbrains_mono, FontWeight.Bold),
)

val VoxLineTypography = Typography(
  displayLarge = TextStyle(
    fontFamily = BarlowCondensedFontFamily,
    fontWeight = FontWeight.Bold,
    fontSize = 40.sp,
    lineHeight = 44.sp,
    letterSpacing = 0.8.sp,
  ),
  displaySmall = TextStyle(
    fontFamily = BarlowCondensedFontFamily,
    fontWeight = FontWeight.Bold,
    fontSize = 30.sp,
    lineHeight = 34.sp,
    letterSpacing = 0.6.sp,
  ),
  headlineMedium = TextStyle(
    fontFamily = BarlowCondensedFontFamily,
    fontWeight = FontWeight.SemiBold,
    fontSize = 24.sp,
    lineHeight = 28.sp,
    letterSpacing = 0.8.sp,
  ),
  titleLarge = TextStyle(
    fontFamily = BarlowCondensedFontFamily,
    fontWeight = FontWeight.SemiBold,
    fontSize = 20.sp,
    lineHeight = 24.sp,
    letterSpacing = 0.6.sp,
  ),
  titleMedium = TextStyle(
    fontFamily = DmSansFontFamily,
    fontWeight = FontWeight.SemiBold,
    fontSize = 16.sp,
    lineHeight = 22.sp,
    letterSpacing = 0.2.sp,
  ),
  bodyLarge = TextStyle(
    fontFamily = DmSansFontFamily,
    fontWeight = FontWeight.Normal,
    fontSize = 15.sp,
    lineHeight = 22.sp,
    letterSpacing = 0.25.sp,
  ),
  bodyMedium = TextStyle(
    fontFamily = DmSansFontFamily,
    fontWeight = FontWeight.Normal,
    fontSize = 13.sp,
    lineHeight = 19.sp,
    letterSpacing = 0.25.sp,
  ),
  labelLarge = TextStyle(
    fontFamily = BarlowCondensedFontFamily,
    fontWeight = FontWeight.Bold,
    fontSize = 14.sp,
    lineHeight = 18.sp,
    letterSpacing = 1.1.sp,
  ),
  labelMedium = TextStyle(
    fontFamily = JetBrainsMonoFontFamily,
    fontWeight = FontWeight.Medium,
    fontSize = 12.sp,
    lineHeight = 16.sp,
    letterSpacing = 0.4.sp,
    fontFeatureSettings = "tnum",
  ),
  labelSmall = TextStyle(
    fontFamily = JetBrainsMonoFontFamily,
    fontWeight = FontWeight.Normal,
    fontSize = 11.sp,
    lineHeight = 14.sp,
    letterSpacing = 0.5.sp,
    fontFeatureSettings = "tnum",
  ),
)

val MonoReadoutLarge = TextStyle(
  fontFamily = JetBrainsMonoFontFamily,
  fontWeight = FontWeight.Bold,
  fontSize = 26.sp,
  lineHeight = 30.sp,
  letterSpacing = 0.5.sp,
  fontFeatureSettings = "tnum",
)

val MonoReadoutMedium = TextStyle(
  fontFamily = JetBrainsMonoFontFamily,
  fontWeight = FontWeight.Medium,
  fontSize = 14.sp,
  lineHeight = 18.sp,
  letterSpacing = 0.4.sp,
  fontFeatureSettings = "tnum",
)
