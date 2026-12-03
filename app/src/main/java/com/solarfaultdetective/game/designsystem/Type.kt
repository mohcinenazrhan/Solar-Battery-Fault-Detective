package com.solarfaultdetective.game.designsystem

import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.solarfaultdetective.game.R

/**
 * Bundled offline typefaces (OFL; notices in assets/legal). Glyphs a face lacks fall back to the system font.
 * [Sans] is the default for every Material role; [Display] (Barlow Semi Condensed Bold) is for screen / case / lesson titles;
 * [Mono] (IBM Plex Mono Medium) is for live numeric readings only.
 */
object SolarFonts {
    val Sans = FontFamily(
        Font(R.font.plex_sans_regular, FontWeight.Normal),
        Font(R.font.plex_sans_medium, FontWeight.Medium),
        Font(R.font.plex_sans_semibold, FontWeight.SemiBold),
        Font(R.font.plex_sans_bold, FontWeight.Bold),
    )
    val Display = FontFamily(Font(R.font.barlow_semicondensed_bold, FontWeight.Bold))
    val Mono = FontFamily(Font(R.font.plex_mono_medium, FontWeight.Medium))
}

/** Material3 defaults with every role set to IBM Plex Sans; sizes, weights and line heights are unchanged. */
val SolarTypography: Typography = Typography().let { t ->
    Typography(
        displayLarge = t.displayLarge.copy(fontFamily = SolarFonts.Sans),
        displayMedium = t.displayMedium.copy(fontFamily = SolarFonts.Sans),
        displaySmall = t.displaySmall.copy(fontFamily = SolarFonts.Sans),
        headlineLarge = t.headlineLarge.copy(fontFamily = SolarFonts.Sans),
        headlineMedium = t.headlineMedium.copy(fontFamily = SolarFonts.Sans),
        headlineSmall = t.headlineSmall.copy(fontFamily = SolarFonts.Sans),
        titleLarge = t.titleLarge.copy(fontFamily = SolarFonts.Sans),
        titleMedium = t.titleMedium.copy(fontFamily = SolarFonts.Sans),
        titleSmall = t.titleSmall.copy(fontFamily = SolarFonts.Sans),
        bodyLarge = t.bodyLarge.copy(fontFamily = SolarFonts.Sans),
        bodyMedium = t.bodyMedium.copy(fontFamily = SolarFonts.Sans),
        bodySmall = t.bodySmall.copy(fontFamily = SolarFonts.Sans),
        labelLarge = t.labelLarge.copy(fontFamily = SolarFonts.Sans),
        labelMedium = t.labelMedium.copy(fontFamily = SolarFonts.Sans),
        labelSmall = t.labelSmall.copy(fontFamily = SolarFonts.Sans),
    )
}
