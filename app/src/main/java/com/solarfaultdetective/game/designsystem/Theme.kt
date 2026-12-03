package com.solarfaultdetective.game.designsystem

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp

/**
 * Diagnostic-console palette: layered ink-blue surfaces, gradient primary buttons, gold for active step / clues / PV,
 * violet for notebook, per-component marker colours, amber for warning, green for success, coral for rejection.
 */
object Palette {
    // Layered ink-blue surfaces
    val Navy = Color(0xFF141C23)       // app background (graphite)
    val NavyDeep = Color(0xFF0E151E)   // scrims, inset wells
    val Card = Color(0xFF16283B)       // raised panel (tool navy)
    val CardHi = Color(0xFF1F3249)     // higher raised / pressed
    val Selected = Color(0xFF2A2C26)   // selected tile fill (graphite with amber warmth)
    val Sheet = Color(0xFF1C2D42)

    // Filled primary action: equipment-gold gradient with dark ink text. CtaButton only.
    val PrimaryStart = Color(0xFFF8D477)
    val PrimaryEnd = Color(0xFFECB044)
    val Primary = PrimaryStart
    val OnPrimary = Color(0xFF1A1408)
    val PrimaryBrush: Brush
        get() = Brush.linearGradient(listOf(PrimaryStart, PrimaryEnd))

    // Selection / active: medium amber gold. Dark ink on gold fills.
    val Accent = Color(0xFFE0A93E)
    val OnAccent = Color(0xFF1A1408)

    // Neutral controls and data: restrained steel-blue
    val Steel: Color get() = if (Contrast.enabled) Color(0xFFC4DAEE) else Color(0xFF8FB0CC)

    // Role colours
    val Gold = Color(0xFFF2C45E)       // active step, clue progress, solar / PV
    val Violet = Color(0xFF9DB7D3)     // notebook / evidence (navy leather: light steel-blue)

    // Scene components
    val SolarBlue = Color(0xFF6FA4D8)
    val InverterViolet = Color(0xFFA894DC)
    val BatteryGreen = Color(0xFF50D69A)
    val GridCoral = Color(0xFFFF7884)

    fun component(id: String): Color = when (id) {
        "pv" -> SolarBlue
        "inverter" -> InverterViolet
        "battery" -> BatteryGreen
        "grid", "meter" -> GridCoral
        "gateway", "monitor" -> Gold
        "dryer" -> InverterViolet
        else -> Steel
    }

    // Semantic, used only for meaning
    val Caution = Color(0xFFE8B04A)
    val Good = Color(0xFF50D69A)
    val Coral = Color(0xFFFF7884)

    // Text: brushed silver / muted steel
    // Text, supporting text and keylines read [Contrast] so High contrast lifts them app-wide (Home, missions, settings).
    val Text: Color get() = if (Contrast.enabled) Color.White else Color(0xFFE9EDF0)
    val Muted: Color get() = if (Contrast.enabled) Color(0xFFE4ECF3) else Color(0xFFA8B9C9)

    // Keylines: blue steel
    val Line: Color get() = if (Contrast.enabled) Color(0xFFB6CADC) else Color(0xFF3A5267)
    val LineSoft: Color get() = if (Contrast.enabled) Color(0xFF7D97AE) else Color(0xFF2A3D50)

    val AppBackground: Brush
        get() = Brush.verticalGradient(listOf(Color(0xFF18222B), Navy, NavyDeep))
}

/** Home chrome: same graphite / tool-navy kit palette; the selected callout uses equipment gold. */
object HomePalette {
    val BgTop = Palette.Navy
    val BgBottom = Palette.NavyDeep
    val Card = Palette.Card
    val Selected = Palette.Sheet
    val Line: Color get() = Palette.Line
    val Focus = Color(0xFF6A879E)
    val Highlight: Color get() = if (Contrast.enabled) Color.White else Color(0xFFD5DEE6)   // brushed-silver highlight
    val Body: Color get() = Palette.Muted
    val Scrim = Palette.NavyDeep
    /** Small brass overline text ("SOLAR & BATTERY"). */
    val BrassText: Color get() = if (Contrast.enabled) Color(0xFFF2D58C) else Color(0xFFB9A57A)

    // Asset-sampled materials (Home only): toolbox enamel blues, solar-panel navy, beveled brass, paper.
    val EnamelHigh = Color(0xFF335A87)
    val EnamelDeep = Color(0xFF152B47)
    val PanelBlue = Color(0xFF213960)
    val PanelEdge = Color(0xFF364971)
    val BrassLight = Color(0xFFCEAA50)
    val BrassMid = Color(0xFFBB7E24)
    val Paper = Color(0xFFF7F7F2)
    val Cream = Color(0xFFFAF6EA)
    val Background: Brush
        get() = Brush.verticalGradient(listOf(BgTop, BgBottom))
}

/** Shared corner radii (8–14 dp). */
object Radius {
    val Small = 8.dp
    val Medium = 12.dp
    val Large = 14.dp
}

/**
 * The in-app High contrast preference. A single process-wide snapshot state, written only by the settings store, so every
 * composable that reads a [Palette] role or [panel] border recomposes when it flips. White tool wells ([HomePalette.Paper]) never read it.
 */
object Contrast {
    var enabled by mutableStateOf(false)
}

/** True when animated holds, fades and count-ups should be skipped (in-app switch or system "remove animations"). */
val LocalReduceMotion = compositionLocalOf { false }

@Composable
fun SolarTheme(reduceMotion: Boolean = false, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalReduceMotion provides reduceMotion) {
        MaterialTheme(
            colorScheme = darkColorScheme(
                primary = Palette.Primary, onPrimary = Palette.OnPrimary, background = Palette.Navy,
                surface = Palette.Card, onSurface = Palette.Text, onBackground = Palette.Text,
                secondary = Palette.Accent, onSecondary = Palette.OnAccent,
            ),
            typography = SolarTypography,
            content = content,
        )
    }
}

/** Looks up a drawable by name; returns 0 when the artwork is absent. */
@Composable
fun drawableId(name: String): Int {
    val ctx = LocalContext.current
    return remember(name) { ctx.resources.getIdentifier(name, "drawable", ctx.packageName) }
}

/** Preferred scene artwork (house_cutaway), falling back to house_day; 0 if neither is bundled. */
@Composable
fun sceneDrawableId(preferred: String = ""): Int {
    val own = drawableId(preferred)
    if (own != 0) return own
    val cutaway = drawableId("house_cutaway")
    return if (cutaway != 0) cutaway else drawableId("house_day")
}

@Composable
fun Emblem(size: Int = 96) {
    val id = launchEmblemId()
    if (id != 0) Image(painterResource(id), "Solar and Battery Fault Detective emblem", Modifier.size(size.dp), contentScale = ContentScale.Fit)
}

/** Branded launch emblem shared by launcher, splash and home; older artwork remains as a fallback. */
@Composable
fun launchEmblemId(): Int {
    val emblem = drawableId("launch_emblem")
    val field = drawableId("launcher_field")
    return if (emblem != 0) emblem else if (field != 0) field else drawableId("launcher_art")
}
