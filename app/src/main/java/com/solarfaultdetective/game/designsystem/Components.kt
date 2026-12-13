package com.solarfaultdetective.game.designsystem

import android.os.Build
import android.view.View
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import com.solarfaultdetective.game.R

/** Flat slate surface with a neutral keyline. [border] carries semantic meaning only when it is not the default. */
fun Modifier.panel(radius: Dp = Radius.Large, border: Color = Palette.Line, fill: Color = Palette.Card): Modifier {
    val shape = RoundedCornerShape(radius)
    return this.clip(shape).background(fill, shape).border(if (Contrast.enabled) 2.dp else 1.dp, border, shape)
}

/**
 * Numeral/glyph text whose line box equals its font size with no font padding, so the glyph sits on the
 * geometric centre of whatever box contains it (badges, markers, pills) regardless of platform metrics.
 */
@Composable
fun CenteredNumeral(text: String, color: Color, fontSize: TextUnit, modifier: Modifier = Modifier, weight: FontWeight = FontWeight.SemiBold) {
    Text(
        text, modifier = modifier, color = color, maxLines = 1, softWrap = false, textAlign = TextAlign.Center,
        style = TextStyle(
            fontFamily = SolarFonts.Sans, fontSize = fontSize, fontWeight = weight, lineHeight = fontSize,
            platformStyle = PlatformTextStyle(includeFontPadding = false),
            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
        ),
    )
}

internal val ButtonShape = RoundedCornerShape(Radius.Medium)
internal val ButtonMinHeight = 56.dp

/** Primary action: matte accent fill, dark text. [locked] stays tappable but reads as gated (slate + caution keyline). */
@Composable
fun CtaButton(
    text: String,
    modifier: Modifier = Modifier,
    /** Not drawn: status/context is exposed to accessibility only, so the button stays a single-line row. */
    status: String? = null,
    locked: Boolean = false,
    minHeight: Dp = ButtonMinHeight,
    onClick: () -> Unit,
) {
    val bg = if (locked) Modifier.background(Palette.CardHi, ButtonShape).border(1.5.dp, Palette.Caution.copy(alpha = 0.8f), ButtonShape)
    else Modifier.background(Palette.PrimaryBrush, ButtonShape)
    val fg = if (locked) Palette.Text else Palette.OnPrimary
    Row(
        modifier.heightIn(min = minHeight).then(bg).clip(ButtonShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {
                contentDescription = if (status != null) "$text. $status" else text
            }
            .padding(horizontal = 14.dp, vertical = if (minHeight < ButtonMinHeight) 4.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (locked) { SolarIcon(IconKind.Lock, Palette.Caution, 18.dp); Spacer(Modifier.width(8.dp)) }
        Text(text, color = fg, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, textAlign = TextAlign.Center, lineHeight = 19.sp)
    }
}

/** Secondary action: slate fill with a visible neutral keyline. Same height, radius and type scale as [CtaButton]. */
@Composable
fun GhostButton(text: String, modifier: Modifier = Modifier, icon: IconKind? = null, art: String? = null, minHeight: Dp = ButtonMinHeight, onClick: () -> Unit) {
    val artId = if (art != null) drawableId(art) else 0
    // With raster art at enlarged text, shrink only the art, gap and side padding so the label keeps its width.
    val compactArt = artId != 0 && LocalDensity.current.fontScale > 1.15f
    val artSize = if (compactArt) 24.dp else 32.dp
    val artGap = if (compactArt) 6.dp else 8.dp
    val sidePad = if (compactArt) 8.dp else 14.dp
    Row(
        modifier.heightIn(min = minHeight).clip(ButtonShape)
            .background(Palette.Card, ButtonShape)
            .border(if (Contrast.enabled) 2.dp else 1.dp, Palette.Line, ButtonShape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = sidePad, vertical = if (minHeight < ButtonMinHeight) 4.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (artId != 0) {
            Image(painterResource(artId), null, Modifier.size(artSize), contentScale = ContentScale.Fit); Spacer(Modifier.width(artGap))
        } else if (icon != null) { SolarIcon(icon, Palette.Steel, 20.dp); Spacer(Modifier.width(8.dp)) }
        Text(text, color = Palette.Text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 19.sp, textAlign = TextAlign.Center)
    }
}

/**
 * The one two-button layout: secondary on the left, primary on the right, equal width and the height of the
 * taller button. When the viewport is narrow or the font scale is 1.3x or more the buttons stack at full width,
 * primary first, with the same treatment. Neither label is clipped.
 */
@Composable
fun ActionRow(
    modifier: Modifier = Modifier,
    secondary: @Composable (Modifier) -> Unit,
    primary: @Composable (Modifier) -> Unit,
) {
    val gap = 10.dp
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val stack = maxWidth < 300.dp || LocalDensity.current.fontScale >= 1.3f
        if (stack) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(gap)) {
                primary(Modifier.fillMaxWidth())
                secondary(Modifier.fillMaxWidth())
            }
        } else {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(gap)) {
                secondary(Modifier.weight(1f).fillMaxHeight())
                primary(Modifier.weight(1f).fillMaxHeight())
            }
        }
    }
}

/**
 * 48dp-touch icon action with an optional count badge. The circle clips only the icon disc; the badge sits in the
 * unclipped 48dp box so it is never cut by the circle.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IconAction(
    kind: IconKind, description: String, modifier: Modifier = Modifier, badge: String? = null, tint: Color = Palette.Steel,
    /** Optional raster art drawn instead of [kind] when bundled; [kind] stays the fallback. */
    art: String? = null,
    onClick: () -> Unit,
) {
    val artId = if (art != null) drawableId(art) else 0
    Box(
        modifier.size(48.dp).semantics(mergeDescendants = true) { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(40.dp).minimumInteractiveComponentSize().clip(CircleShape)
                .background(Palette.Card, CircleShape).border(1.dp, Palette.Line, CircleShape)
                .clickable(role = Role.Button, onClickLabel = description, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            if (artId != 0) Image(painterResource(artId), null, Modifier.size(28.dp), contentScale = ContentScale.Fit)
            else SolarIcon(kind, tint, 22.dp)
        }
        if (badge != null) {
            Box(
                Modifier.align(Alignment.TopEnd).heightIn(min = 18.dp).widthIn(min = 18.dp)
                    .background(Palette.Accent, RoundedCornerShape(9.dp))
                    .border(1.5.dp, Palette.Navy, RoundedCornerShape(9.dp)).padding(horizontal = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                // Capped at 1.3x: at 200% text the count otherwise covers the icon. The count is in the description too.
                val fs = LocalDensity.current.fontScale
                CenteredNumeral(badge, Palette.OnAccent, (10f * fs.coerceAtMost(1.3f) / fs).sp, weight = FontWeight.Bold)
            }
        }
    }
}

/** Compact status tag. Neutral tags use a slate fill; semantic colours are for meaning only. */
@Composable
fun Pill(text: String, color: Color, modifier: Modifier = Modifier, filled: Boolean = false) {
    val shape = RoundedCornerShape(Radius.Small)
    Text(
        text, color = if (filled) Palette.OnAccent else color, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.5.sp, maxLines = 1,
        modifier = modifier.background(if (filled) color else color.copy(alpha = 0.12f), shape)
            .border(1.dp, if (filled) color else color.copy(alpha = 0.45f), shape)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

/** Filled portion of a progress bar: the accent lightens to its own tone and deepens slightly. Tracks stay neutral. */
fun Modifier.progressFill(color: Color, shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(50)): Modifier =
    background(
        Brush.horizontalGradient(listOf(lerp(color, Color.White, 0.25f), color, lerp(color, Color.Black, 0.15f))),
        shape,
    )

/** Segmented progress bar (e.g. clues found). */
@Composable
fun SegmentBar(done: Int, total: Int, color: Color = Palette.Gold, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(total.coerceAtLeast(1)) { i ->
            Box(
                Modifier.weight(1f).height(5.dp)
                    .then(if (i < done) Modifier.progressFill(color) else Modifier.background(Palette.Line, RoundedCornerShape(50))),
            )
        }
    }
}

/** Continuous gradient progress bar (XP to the next level). [fraction] is 0..1. */
@Composable
fun XpBar(fraction: Float, color: Color = Palette.Gold, modifier: Modifier = Modifier, height: androidx.compose.ui.unit.Dp = 7.dp) {
    Box(modifier.fillMaxWidth().height(height).background(Palette.Line, RoundedCornerShape(50))) {
        if (fraction > 0f) Box(Modifier.fillMaxWidth(fraction.coerceIn(0.03f, 1f)).height(height).progressFill(color))
    }
}

/** Numbered badge: solid accent with a dark, geometrically centred numeral. */
@Composable
fun NumberBadge(number: Int, size: Dp = 28.dp) {
    // The circle grows with text size up to 1.4×, and the numeral always fills half of it, so large text never clips the digit.
    val fs = LocalDensity.current.fontScale
    val d = size * fs.coerceIn(1f, 1.4f)
    Box(Modifier.size(d).background(Palette.Gold, CircleShape), contentAlignment = Alignment.Center) {
        CenteredNumeral("$number", Palette.OnAccent, (d.value * 0.5f / fs).sp, weight = FontWeight.Bold)
    }
}

@Composable
fun SheetTitle(title: String, subtitle: String? = null, trailing: (@Composable () -> Unit)? = null) {
    // Large text: the trailing pill goes above the title so the subtitle keeps the full sheet width.
    if (trailing != null && LocalDensity.current.fontScale >= 1.3f) {
        Column(Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            trailing()
            Text(title, color = Palette.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            if (subtitle != null) Text(subtitle, color = Palette.Muted, fontSize = 13.sp, lineHeight = 18.sp)
        }
        return
    }
    Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Palette.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            if (subtitle != null) Text(subtitle, color = Palette.Muted, fontSize = 13.sp, lineHeight = 18.sp)
        }
        trailing?.invoke()
    }
}

/** 48dp Back target with a spoken label; the same destination as the system Back gesture. */
@Composable
fun BackAction(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val label = stringResource(R.string.common_back)
    Box(
        modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = label, onClick = onBack)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { SolarIcon(IconKind.Back, Palette.Text, 24.dp) }
}

/**
 * Full-screen destination: fixed header (Back, heading-marked title, optional trailing action) over a scrolling body.
 * Pass [scroll] from a saveable holder so the position survives navigating away and rotation. Content scrolls rather
 * than clips at 200% text and in short landscape.
 */
@Composable
fun SolarScreen(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    scroll: ScrollState = rememberScrollState(),
    trailing: (@Composable () -> Unit)? = null,
    /** Optional pinned action area under the scrolling body, kept in thumb reach. */
    bottomBar: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp).heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
            BackAction(onBack)
            Text(
                title, color = Palette.Text, fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, fontFamily = SolarFonts.Display,
                modifier = Modifier.weight(1f).padding(horizontal = 6.dp).semantics { heading() },
            )
            trailing?.invoke()
        }
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).padding(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
        bottomBar?.let { bar ->
            Column(
                Modifier.fillMaxWidth().background(Palette.NavyDeep.copy(alpha = 0.96f)).padding(horizontal = 18.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                content = bar,
            )
        }
    }
}

/** Small caps section label for settings-style screens. */
@Composable
fun SectionHeading(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(), color = Palette.Gold, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp,
        modifier = modifier.padding(start = 4.dp, top = 6.dp).semantics { heading() },
    )
}

enum class Tone { Neutral, Success, Caution, Error }

private fun Tone.color(): Color = when (this) {
    Tone.Neutral -> Palette.Steel
    Tone.Success -> Palette.Good
    Tone.Caution -> Palette.Caution
    Tone.Error -> Palette.Coral
}

/**
 * The single feedback surface for readings, clue acknowledgements and diagnosis / repair / verification outcomes:
 * neutral slate panel, semantic keyline + icon, one-line title, optional body, optional dismiss.
 */
@Composable
fun FeedbackPanel(
    title: String,
    modifier: Modifier = Modifier,
    tone: Tone = Tone.Neutral,
    body: String? = null,
    icon: IconKind = if (tone == Tone.Success) IconKind.Check else IconKind.Info,
    onDismiss: (() -> Unit)? = null,
    extra: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val c = tone.color()
    Row(
        modifier.fillMaxWidth().panel(Radius.Medium, border = c.copy(alpha = 0.65f))
            .padding(start = 12.dp, end = if (onDismiss != null) 0.dp else 12.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.heightIn(min = 40.dp), contentAlignment = Alignment.Center) { SolarIcon(icon, c, 20.dp) }
        Column(Modifier.weight(1f).padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, color = Palette.Text, fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold)
            if (body != null) Text(body, color = Palette.Muted, fontSize = 14.sp, lineHeight = 20.sp)
            extra?.invoke(this)
        }
        if (onDismiss != null) {
            Box(
                Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = "Dismiss", onClick = onDismiss)
                    .semantics { contentDescription = "Dismiss" },
                contentAlignment = Alignment.Center,
            ) { SolarIcon(IconKind.Close, Palette.Muted, 18.dp) }
        }
    }
}

/**
 * Keeps Android status and navigation icons light over the dark app inside a separate window (modal sheet or dialog).
 * The sheet window is not the activity window, so it must set its own system-bar appearance.
 */
@Composable
internal fun DarkSystemBars() {
    val view = LocalView.current
    SideEffect {
        fun apply() {
            val window = ((view as? DialogWindowProvider) ?: (view.parent as? DialogWindowProvider))?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = false
                    isAppearanceLightNavigationBars = false
                }
            } else if (Build.VERSION.SDK_INT >= 30) {
                view.windowInsetsController?.setSystemBarsAppearance(
                    0, android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
                )
            } else {
                @Suppress("DEPRECATION")
                view.systemUiVisibility = view.systemUiVisibility and
                    (View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or (if (Build.VERSION.SDK_INT >= 26) View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR else 0)).inv()
            }
        }
        apply()
        // The window may not be attached on first composition; re-apply once it is.
        view.post { apply() }
    }
}

/**
 * Modal bottom sheet in the app style. Content scrolls if it outgrows the sheet.
 * Material3 1.3.2 (BOM 2025.06.01) has no appearance flag on ModalBottomSheetProperties, so [DarkSystemBars] sets it on the sheet window.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SolarSheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        // Status-bar padding outside the surface: a tall sheet stops below the status bar, a short one is unaffected.
        modifier = Modifier.statusBarsPadding(),
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Palette.Sheet,
        contentColor = Palette.Text,
        scrimColor = Color(0xB30E151E),
        shape = RoundedCornerShape(topStart = Radius.Large + 6.dp, topEnd = Radius.Large + 6.dp),
        dragHandle = { BottomSheetDefaults.DragHandle(color = Palette.Muted.copy(alpha = 0.5f)) },
        // Top inset is already outside the sheet; applying it inside left an empty band above the handle.
        contentWindowInsets = { WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom) },
    ) {
        DarkSystemBars()
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
            content = content,
        )
    }
}

@Composable
fun SimulationNote(text: String, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.Top) {
        SolarIcon(IconKind.Info, Palette.Muted, 14.dp, Modifier.padding(top = 1.dp))
        Spacer(Modifier.width(6.dp))
        Text(text, color = Palette.Muted, fontSize = 12.sp, lineHeight = 16.sp)
    }
}
