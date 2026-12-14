@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package com.solarfaultdetective.game.feature.home

import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.draw.drawBehind
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shadow
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.solarfaultdetective.game.R
import com.solarfaultdetective.game.core.engine.CaseDef
import com.solarfaultdetective.game.core.engine.DrillRecord
import com.solarfaultdetective.game.core.engine.Progression
import com.solarfaultdetective.game.core.engine.MissionState
import com.solarfaultdetective.game.core.engine.Phase
import com.solarfaultdetective.game.designsystem.SolarFonts
import com.solarfaultdetective.game.designsystem.Emblem
import com.solarfaultdetective.game.designsystem.HomePalette
import com.solarfaultdetective.game.designsystem.IconAction
import com.solarfaultdetective.game.designsystem.IconKind
import com.solarfaultdetective.game.designsystem.Palette
import com.solarfaultdetective.game.designsystem.Radius
import com.solarfaultdetective.game.designsystem.SolarIcon
import com.solarfaultdetective.game.designsystem.XpBar
import com.solarfaultdetective.game.designsystem.drawableId
import com.solarfaultdetective.game.designsystem.panel
import com.solarfaultdetective.game.designsystem.sceneDrawableId
import java.util.Locale

private val CardShape = RoundedCornerShape(Radius.Large)

// Selected callout only: warm graphite fill, gold keyline, pale-gold title.
private val SelectedFill = HomePalette.PanelBlue
private val SelectedBody = Color(0xFFC9D6E4)

/** Bundled artwork by resource name. Reserves its space and draws nothing if the file is absent. */
@Composable
internal fun ArtImage(
    name: String, modifier: Modifier, scale: ContentScale = ContentScale.Fit, alignment: Alignment = Alignment.Center,
    colorFilter: ColorFilter? = null,
) {
    val id = drawableId(name)
    if (id != 0) Image(painterResource(id), null, modifier, contentScale = scale, alignment = alignment, colorFilter = colorFilter)
    else Spacer(modifier)
}

@Composable
internal fun HomeEntryArt(name: String) {
    ArtImage(
        name,
        Modifier.clearAndSetSemantics { }
            .background(HomePalette.Paper, RoundedCornerShape(10.dp))
            .padding(5.dp)
            .size(50.dp),
        ContentScale.Fit,
    )
}

/** Desaturates locked badge art so "not yet earned" reads by more than opacity alone. */
internal val LockedArtFilter: ColorFilter = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })

/**
 * One run badge medallion: the badge art in colour when earned, grey and dimmed with a lock when not. Falls back to a native
 * monogram if the art is absent. Decorative; callers carry the label in text and semantics.
 */
@Composable
internal fun BadgeArt(badge: com.solarfaultdetective.game.core.engine.RunBadge, earned: Boolean, size: Dp) {
    val art = "badge_${badge.name.lowercase(Locale.US)}"
    Box(Modifier.size(size).clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
        if (drawableId(art) != 0) ArtImage(art, Modifier.fillMaxSize().alpha(if (earned) 1f else 0.45f), colorFilter = if (earned) null else LockedArtFilter)
        else Box(
            Modifier.size(size * 0.86f).alpha(if (earned) 1f else 0.35f).background(if (earned) Palette.Gold else Palette.Line, CircleShape),
            contentAlignment = Alignment.Center,
        ) { Text(badgeGlyph(badge), color = Palette.NavyDeep, fontSize = (size.value * 0.36f).sp, fontWeight = FontWeight.Bold) }
        if (!earned) Box(
            Modifier.align(Alignment.BottomEnd).size(size * 0.36f).background(Palette.NavyDeep, CircleShape).border(1.dp, Palette.Line, CircleShape),
            contentAlignment = Alignment.Center,
        ) { SolarIcon(IconKind.Lock, Palette.Muted, size * 0.2f) }
    }
}

/** Brand plus two always-visible 48dp actions: How to play and Settings. */
@Composable
internal fun BrandHeader(onOpenSettings: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(44.dp).clip(RoundedCornerShape(Radius.Medium)).border(1.dp, HomePalette.Line, RoundedCornerShape(Radius.Medium))
                .clearAndSetSemantics { },
        ) { Emblem(44) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f).semantics(mergeDescendants = true) { heading() }) {
            Text("SOLAR & BATTERY", color = HomePalette.BrassText, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium, letterSpacing = 1.4.sp)
            Text("Fault Detective", color = Color.White, fontSize = 21.sp, lineHeight = 25.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(4.dp))
        IconAction(IconKind.Settings, stringResource(R.string.home_settings_action), tint = HomePalette.BrassLight, onClick = onOpenSettings)
    }
}

/**
 * Career header: level and rank, a continuous XP bar to the next level, XP and reputation, and solved callouts.
 * Everything is derived from real saved progress plus the daily drill; nothing is bought or granted.
 */
@Composable
internal fun FieldRecordCard(
    cases: List<CaseDef>, states: Map<String, MissionState>, drill: DrillRecord, onOpenProfile: (() -> Unit)? = null,
    /** Profile passes the persona cutout as its avatar; Home keeps the statistics art. Falls back if the art is absent. */
    avatar: String? = null,
) {
    val k = career(cases, states, drill)
    val rep = k.reputation
    // At large text sizes (≥130%) the three-column record squeezes the XP copy into a thin column; stack it instead.
    if (LocalDensity.current.fontScale >= 1.3f) {
        FieldRecordStacked(k, avatar, onOpenProfile)
        return
    }
    Row(
        Modifier.fillMaxWidth().panel(Radius.Large, HomePalette.Line, HomePalette.Card)
            .then(if (onOpenProfile != null) Modifier.clickable(role = Role.Button, onClickLabel = "Open profile", onClick = onOpenProfile) else Modifier)
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .height(IntrinsicSize.Min)
            .semantics(mergeDescendants = true) {
                contentDescription = "Field record. Level ${k.level}, ${k.rank}. ${k.xp} XP, ${k.toNext} to the next level. " +
                    (if (rep != null) "Reputation $rep, ${Progression.reputationLabel(rep)}. " else "") + "${k.solved} of ${k.total} callouts solved."
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(72.dp).fillMaxHeight(), contentAlignment = Alignment.BottomEnd) {
            if (avatar != null && drawableId(avatar) != 0) {
                val well = RoundedCornerShape(Radius.Medium)
                ArtImage(
                    avatar,
                    Modifier.fillMaxSize().clip(well)
                        .background(Brush.verticalGradient(listOf(HomePalette.EnamelHigh, HomePalette.EnamelDeep)), well)
                        .border(1.dp, HomePalette.BrassMid, well),
                    ContentScale.Fit, Alignment.BottomCenter,
                )
            } else ArtImage("home_field_record", Modifier.size(44.dp))
            Text(
                "${k.level}", color = Palette.NavyDeep, fontSize = 11.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.background(Palette.Gold, RoundedCornerShape(50)).padding(horizontal = 5.dp, vertical = 1.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text("LEVEL ${k.level} · ${k.rank.uppercase(Locale.US)}", color = HomePalette.BrassLight, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp, maxLines = 1)
            Text("${k.xp} XP", color = Palette.Text, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold, style = TextStyle(fontFamily = SolarFonts.Sans, fontFeatureSettings = "tnum"))
            XpBar(k.progress, color = HomePalette.BrassLight)
            Text(
                "${k.toNext} XP to level ${k.level + 1}\n${k.solved} of ${k.total} callouts solved",
                color = HomePalette.Body, fontSize = 13.sp, lineHeight = 18.sp,
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            ArtImage("ui_best_score", Modifier.size(28.dp))
            Text(rep?.toString() ?: "–", color = HomePalette.Cream, fontSize = 18.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold, style = TextStyle(fontFamily = SolarFonts.Sans, fontFeatureSettings = "tnum"))
            Text(if (rep != null) Progression.reputationLabel(rep) else "Reputation", color = HomePalette.Highlight, fontSize = 10.5.sp, lineHeight = 13.sp, maxLines = 1)
        }
        if (onOpenProfile != null) {
            Spacer(Modifier.width(6.dp))
            SolarIcon(IconKind.Chevron, HomePalette.BrassLight, 18.dp)
        }
    }
}

@Composable
private fun FieldRecordStacked(k: Career, avatar: String?, onOpenProfile: (() -> Unit)?) {
    val rep = k.reputation
    Column(
        Modifier.fillMaxWidth().panel(Radius.Large, HomePalette.Line, HomePalette.Card)
            .then(if (onOpenProfile != null) Modifier.clickable(role = Role.Button, onClickLabel = "Open profile", onClick = onOpenProfile) else Modifier)
            .padding(14.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = "Field record. Level ${k.level}, ${k.rank}. ${k.xp} XP, ${k.toNext} to the next level. " +
                    (if (rep != null) "Reputation $rep, ${Progression.reputationLabel(rep)}. " else "") + "${k.solved} of ${k.total} callouts solved."
            },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(width = 64.dp, height = 76.dp), contentAlignment = Alignment.BottomEnd) {
                if (avatar != null && drawableId(avatar) != 0) {
                    val well = RoundedCornerShape(Radius.Medium)
                    ArtImage(
                        avatar,
                        Modifier.fillMaxSize().clip(well)
                            .background(Brush.verticalGradient(listOf(HomePalette.EnamelHigh, HomePalette.EnamelDeep)), well)
                            .border(1.dp, HomePalette.BrassMid, well),
                        ContentScale.Fit, Alignment.BottomCenter,
                    )
                } else ArtImage("home_field_record", Modifier.size(44.dp))
            }
            Column(Modifier.weight(1f)) {
                Text("LEVEL ${k.level} · ${k.rank.uppercase(Locale.US)}", color = HomePalette.BrassLight, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
                Text("${k.xp} XP", color = Palette.Text, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold, style = TextStyle(fontFamily = SolarFonts.Sans, fontFeatureSettings = "tnum"))
            }
            if (onOpenProfile != null) SolarIcon(IconKind.Chevron, HomePalette.BrassLight, 18.dp)
        }
        XpBar(k.progress, color = HomePalette.BrassLight)
        Text("${k.toNext} XP to level ${k.level + 1}\n${k.solved} of ${k.total} callouts solved", color = HomePalette.Body, fontSize = 13.sp, lineHeight = 18.sp)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ArtImage("ui_best_score", Modifier.size(24.dp))
            Text(rep?.toString() ?: "–", color = HomePalette.Cream, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold)
            Text(if (rep != null) Progression.reputationLabel(rep) else "Reputation", color = HomePalette.Highlight, fontSize = 13.sp, lineHeight = 17.sp)
        }
    }
}

/** Read-only chip with a translucent backing for contrast over artwork. */
@Composable
internal fun HomeChip(text: String, textColor: Color = HomePalette.Highlight) {
    val shape = RoundedCornerShape(Radius.Small)
    Text(
        text.uppercase(Locale.US), color = textColor, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.5.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.background(Palette.NavyDeep.copy(alpha = 0.80f), shape).padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

/**
 * The copy fade as (y, alpha) stops in card coordinates: clear [abovePx] over the copy, 0.88 at the copy's top so the
 * label row reads, 0.98 [belowPx] further down. A short ramp above keeps most of the scene clear.
 */
internal fun heroFadeStops(copyTop: Float, abovePx: Float, belowPx: Float): List<Pair<Float, Float>> =
    listOf(copyTop - abovePx to 0f, copyTop to 0.88f, copyTop + belowPx to 0.98f)

/** Draws the [heroFadeStops] fade; nothing until the copy has been measured. */
internal fun DrawScope.drawCopyFade(copyTop: Float, abovePx: Float, belowPx: Float) {
    if (copyTop.isNaN()) return
    val stops = heroFadeStops(copyTop, abovePx, belowPx)
    val from = stops.first().first; val span = stops.last().first - from
    drawRect(Brush.verticalGradient(*stops.map { (y, a) -> (y - from) / span to HomePalette.Scrim.copy(alpha = a) }.toTypedArray(), startY = from, endY = from + span))
}

/** The copy's top in card coordinates: its position in the padded column plus that column's padding. */
internal fun heroCopyTop(positionInColumn: Float, paddingPx: Float): Float = positionInColumn + paddingPx

/** Chips pushed to both ends, but wrapping rather than touching: FlowRow wraps on [spacing]. */
internal object ChipsArrangement : Arrangement.Horizontal {
    override val spacing = 8.dp
    override fun Density.arrange(totalSize: Int, sizes: IntArray, layoutDirection: LayoutDirection, outPositions: IntArray) =
        with(Arrangement.SpaceBetween) { arrange(totalSize, sizes, layoutDirection, outPositions) }
}

/** Space between the chips and the copy: most of the 3:2 frame stays scene, but never less than the Casebook card's 24dp. */
internal fun heroCopyGap(imageHeight: Dp): Dp = (imageHeight * 0.36f - 52.dp).coerceAtLeast(24.dp)

/** The next job, in the Casebook card style: house art with the copy and the primary action over a dark fade anchored to the copy. */
@Composable
internal fun DispatchHero(case: CaseDef, state: MissionState, modifier: Modifier, onStart: () -> Unit) {
    val art = sceneDrawableId(case.scene)
    val action = heroAction(case, state)
    val showSolvedStatus = state.phase == Phase.DEBRIEF || (state.phase == Phase.BRIEFING && isSolved(state))
    Column(modifier.clip(CardShape).background(HomePalette.Card).border(1.dp, HomePalette.Line, CardShape)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val scene = if (art != 0) painterResource(art) else null
            // One 3:2 frame for every case at default text, so a wide scene (the 2:1 utility bay) does not give a shorter card.
            val imageHeight = maxWidth * (2f / 3f)
            // The fade is anchored to where the copy starts, so a taller card at large text keeps the copy on the dark part.
            var copyTop by remember { mutableFloatStateOf(Float.NaN) }
            val abovePx = with(LocalDensity.current) { 32.dp.toPx() }
            val belowPx = with(LocalDensity.current) { 56.dp.toPx() }
            val padPx = with(LocalDensity.current) { 16.dp.toPx() }

            if (scene != null) {
                // A fixed 3:2 frame: longer copy extends the dark card under the scene instead of changing its crop.
                Box(Modifier.matchParentSize()) {
                    Image(scene, null, Modifier.fillMaxWidth().height(imageHeight).align(Alignment.TopCenter), contentScale = ContentScale.Crop)
                    // The frame's lower edge melts into the card, so a tall card never shows a hard line of bright pixels.
                    Box(Modifier.fillMaxWidth().height(40.dp).offset(y = imageHeight - 40.dp).background(Brush.verticalGradient(listOf(Color.Transparent, HomePalette.Card))))
                }
            } else {
                Box(Modifier.matchParentSize().background(HomePalette.Selected))
            }
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(0f to HomePalette.Scrim.copy(alpha = 0.45f), 0.22f to Color.Transparent)))
            // Read in the draw phase only: layout sets copyTop before the first draw, so the fade is there on frame one.
            Box(
                Modifier.matchParentSize().drawBehind {
                    drawCopyFade(copyTop, abovePx, belowPx)
                },
            )
            Column(
                Modifier.fillMaxWidth().heightIn(min = imageHeight).padding(16.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = ChipsArrangement, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    HomeChip(if (case.guidedDefault) "Guided" else "Practice")
                    HomeChip(
                        statusLabel(case, state),
                        textColor = if (showSolvedStatus) Palette.Good else if (state.phase != Phase.BRIEFING) HomePalette.BrassLight else HomePalette.Highlight,
                    )
                }
                Column(Modifier.padding(top = heroCopyGap(imageHeight)).onGloballyPositioned { copyTop = heroCopyTop(it.positionInParent().y, padPx) }) {
                    Text(
                        "CASE %02d".format(Locale.US, caseNumber(case.id) ?: 0) + if (case.callout.isBlank()) "" else " · ${case.callout.uppercase(Locale.US)}",
                        style = TextStyle(shadow = Shadow(Color.Black.copy(alpha = 0.7f), Offset(0f, 2f), 6f)), color = HomePalette.BrassLight, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.2.sp,
                    )
                    Text(
                        case.shortTitle, style = TextStyle(shadow = Shadow(Color.Black.copy(alpha = 0.7f), Offset(0f, 2f), 6f)), color = Color.White, fontSize = 22.sp, lineHeight = 27.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.semantics { heading() },
                    )
                    Spacer(Modifier.height(8.dp))
                    val fontScale = LocalDensity.current.fontScale
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        // Large text: the button drops under the copy, as on the Casebook card; the copy stays over the art.
                        val stack = maxWidth < 260.dp || fontScale >= 1.3f
                        val info: @Composable (Modifier) -> Unit = { m ->
                            Column(m, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                action.subtitle?.let { Text(it, color = HomePalette.BrassLight, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold) }
                                Text(symptomLine(case), color = Palette.Text, fontSize = 14.sp, lineHeight = 19.sp)
                            }
                        }
                        if (stack) {
                            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                info(Modifier.fillMaxWidth())
                                DispatchButton(action, state, Modifier.align(Alignment.End), onClick = onStart)
                            }
                        } else {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                info(Modifier.weight(1f))
                                DispatchButton(action, state, Modifier, shortLabel = if (state.phase == Phase.BRIEFING) "Start" else null, onClick = onStart)
                            }
                        }
                    }
                }
            }
        }

    }
}

/** Compact trailing action with a full phase-specific accessibility label. */
@Composable
internal fun DispatchButton(action: HeroAction, state: MissionState, modifier: Modifier, shortLabel: String? = null, compact: Boolean = false, decorative: Boolean = false, onClick: () -> Unit) {
    val short = shortLabel ?: when (state.phase) {
        Phase.BRIEFING -> "Start callout"
        Phase.DEBRIEF -> "Results"
        else -> "Resume"
    }
    val shape = RoundedCornerShape(10.dp)
    Box(
        // Compact sits inside a card that is itself the tap target, so the chip can be visually smaller.
        modifier.heightIn(min = if (compact) 36.dp else 48.dp).clip(shape)
            .background(Brush.horizontalGradient(listOf(HomePalette.EnamelDeep, HomePalette.EnamelHigh)), shape)
            .border(1.dp, Brush.verticalGradient(listOf(HomePalette.PanelEdge.copy(alpha = 0.9f), HomePalette.EnamelDeep)), shape)
            // Decorative inside a card that is itself the button: one stop for TalkBack and keyboard, not two.
            .then(if (decorative) Modifier.clearAndSetSemantics { } else Modifier.clickable(role = Role.Button, onClickLabel = action.label, onClick = onClick)
                .semantics { contentDescription = action.label + (action.subtitle?.let { ". $it" } ?: "") })
            .padding(start = if (compact) 12.dp else 16.dp, end = if (compact) 8.dp else 12.dp, top = if (compact) 6.dp else 9.dp, bottom = if (compact) 6.dp else 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.clearAndSetSemantics { }) {
            Text(short, color = HomePalette.Cream, fontSize = if (compact) 12.5.sp else 14.sp, lineHeight = if (compact) 16.sp else 18.sp, fontWeight = FontWeight.Bold, maxLines = 2, modifier = Modifier.weight(1f, fill = false))
            SolarIcon(IconKind.Chevron, HomePalette.BrassLight, if (compact) 12.dp else 14.dp)
        }
    }
}

/**
 * Casebook entry in the Home dispatch style: case art under the same bottom fade, mode and status chips on top,
 * case label, title, progress line and symptom over the fade, and a compact action at the bottom right.
 * The whole card is one tap target and opens the callout directly; the action button repeats it for clarity.
 */
@Composable
internal fun CaseArtCard(case: CaseDef, state: MissionState, art: String, active: Boolean, onClick: () -> Unit) {
    val action = heroAction(case, state)
    val solved = state.phase == Phase.DEBRIEF || (state.phase == Phase.BRIEFING && isSolved(state))
    val short = calloutAction(state)
    val label = "$short ${case.shortTitle}" + if (case.callout.isBlank()) "" else ", ${case.callout}"
    val subtitle = action.subtitle ?: if (case.callout.isNotBlank()) "Own save" else null
    val border = if (active) Palette.Gold else HomePalette.Line
    Box(
        Modifier.fillMaxWidth().clip(CardShape).background(HomePalette.Card).border(if (active) 2.dp else 1.dp, border, CardShape)
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick),
    ) {
        ArtImage(art, Modifier.matchParentSize().clearAndSetSemantics { }, ContentScale.Crop)
        // Same fade as the Home card: anchored to the copy, so it stays readable however tall large text makes the card.
        var copyTop by remember { mutableFloatStateOf(Float.NaN) }
        val density = LocalDensity.current
        val abovePx = with(density) { 32.dp.toPx() }; val belowPx = with(density) { 56.dp.toPx() }; val padPx = with(density) { 12.dp.toPx() }
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(0f to HomePalette.Scrim.copy(alpha = 0.45f), 0.22f to Color.Transparent)))
        Box(
            Modifier.matchParentSize().drawBehind {
                drawCopyFade(copyTop, abovePx, belowPx)
            },
        )
        Column(Modifier.fillMaxWidth().heightIn(min = 160.dp).padding(12.dp), verticalArrangement = Arrangement.SpaceBetween) {
            // FlowRow: at large text the status chip drops to its own line instead of clipping its score.
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = ChipsArrangement, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                HomeChip(if (case.guidedDefault) "Guided" else "Practice")
                HomeChip(
                    if (active && !solved && state.phase == Phase.BRIEFING) "Active" else statusLabel(case, state),
                    textColor = if (solved) Palette.Good else if (active || state.phase != Phase.BRIEFING) HomePalette.BrassLight else HomePalette.Highlight,
                )
            }
            Column(Modifier.padding(top = 24.dp).onGloballyPositioned { copyTop = heroCopyTop(it.positionInParent().y, padPx) }) {
                Text(
                    "CASE %02d".format(Locale.US, caseNumber(case.id) ?: 0) + if (case.callout.isBlank()) "" else " · ${case.callout.uppercase(Locale.US)}",
                    style = TextStyle(shadow = Shadow(Color.Black.copy(alpha = 0.7f), Offset(0f, 2f), 6f)), color = HomePalette.BrassLight, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.2.sp,
                )
                Text(case.shortTitle, style = TextStyle(shadow = Shadow(Color.Black.copy(alpha = 0.7f), Offset(0f, 2f), 6f)), color = Color.White, fontSize = 18.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold, fontFamily = SolarFonts.Display)
                val stack = LocalDensity.current.fontScale >= 1.3f
                val info: @Composable (Modifier) -> Unit = { m ->
                    Column(m, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        subtitle?.let { Text(it, color = HomePalette.BrassLight, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold) }
                        Text(symptomLine(case), color = Palette.Text, fontSize = 13.sp, lineHeight = 18.sp)
                    }
                }
                val button: @Composable (Modifier) -> Unit = { m ->
                    DispatchButton(HeroAction(label, subtitle), state, m, shortLabel = short, compact = true, decorative = true, onClick = onClick)
                }
                if (stack) Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    info(Modifier.fillMaxWidth()); button(Modifier.align(Alignment.End))
                } else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    // Bottom-aligned so the taller button never pushes the description away from the title.
                    info(Modifier.weight(1f)); button(Modifier)
                }
            }
        }
    }
}

/** Neutral, spoiler-free note shown wherever a case offers more than one callout (only C03 today). */
internal const val CALLOUT_NOTE = "Two separate investigations that start with the same symptom. Each callout keeps its own save."

/** Callout A / B as two equal cards (stacked on narrow screens or large text). Each keeps its own saved progress. */
@Composable
internal fun CalloutPicker(cases: List<CaseDef>, states: Map<String, MissionState>, activeId: String, onSelect: (String) -> Unit) {
    val fontScale = LocalDensity.current.fontScale
    Text(
        CALLOUT_NOTE, color = HomePalette.Body, fontSize = 12.sp, lineHeight = 16.sp,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
    )
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val stack = maxWidth < 330.dp || fontScale >= 1.3f
        val group = Modifier.fillMaxWidth().selectableGroup().semantics { contentDescription = "Choose callout" }
        if (stack) {
            Column(group, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                cases.forEach { c -> CalloutCard(c, states.getValue(c.id), c.id == activeId, Modifier.fillMaxWidth()) { onSelect(c.id) } }
            }
        } else {
            Row(group.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                // Equal-height cards side by side.
                cases.forEach { c -> CalloutCard(c, states.getValue(c.id), c.id == activeId, Modifier.weight(1f).fillMaxHeight()) { onSelect(c.id) } }
            }
        }
    }
}

@Composable
private fun CalloutCard(case: CaseDef, state: MissionState, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val mode = if (case.guidedDefault) "Guided" else "Practice"
    val status = if (state.phase == Phase.DEBRIEF || (state.phase == Phase.BRIEFING && isSolved(state))) "Solved" else statusLabel(case, state)
    val shape = RoundedCornerShape(Radius.Medium)
    Row(
        modifier.heightIn(min = 54.dp).clip(shape)
            .background(if (on) SelectedFill else HomePalette.Card, shape)
            .border(if (on) 1.5.dp else 1.dp, if (on) HomePalette.BrassLight else HomePalette.Line, shape)
            .selectable(selected = on, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ArtImage(if (case.guidedDefault) "ui_callout_guided" else "ui_callout_practice", Modifier.size(28.dp))
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(case.callout, color = if (on) HomePalette.Cream else Palette.Text, fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                if (on) {
                    Box(
                        Modifier.size(16.dp).background(HomePalette.EnamelDeep, CircleShape).border(1.dp, HomePalette.BrassLight, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        SolarIcon(IconKind.Check, HomePalette.BrassLight, 10.dp)
                    }
                }
            }
            Text("$mode · $status", color = if (on) SelectedBody else HomePalette.Body, fontSize = 11.sp, lineHeight = 14.sp, maxLines = 2)
        }
    }
}

/** Illustrated neighbourhood card that opens the read-only casebook roadmap. */
@Composable
internal fun CasebookCard(chapters: List<RoadmapChapter>, onClick: () -> Unit) {
    val total = chapters.sumOf { it.cases.size }
    val live = chapters.sumOf { it.playableCount() }
    Box(
        Modifier.fillMaxWidth().clip(CardShape).border(1.dp, HomePalette.Line, CardShape)
            .clickable(role = Role.Button, onClickLabel = "Open casebook", onClick = onClick),
    ) {
        val large = LocalDensity.current.fontScale >= 1.3f
        ArtImage("home_casebook", Modifier.matchParentSize(), ContentScale.Crop, BiasAlignment(0f, 0.78f))
        // Large text needs the full width, so the art becomes an even, dim backdrop instead of a clear left panel.
        if (large) Box(Modifier.matchParentSize().background(HomePalette.Scrim.copy(alpha = 0.86f)))
        else Box(
            Modifier.matchParentSize().background(
                Brush.horizontalGradient(
                    0f to Color.Transparent, 0.32f to HomePalette.Scrim.copy(alpha = 0.30f),
                    0.62f to HomePalette.Scrim.copy(alpha = 0.90f), 1f to HomePalette.Scrim.copy(alpha = 0.96f),
                ),
            ),
        )
        val contentWidth = if (large) 1f else 0.68f
        Row(
            Modifier.fillMaxWidth(contentWidth).align(Alignment.CenterEnd)
                .heightIn(min = 108.dp).padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ArtImage("home_missions", Modifier.size(28.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Casebook", color = Palette.Text, fontSize = 18.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold)
                Text("$total cases · ${chapters.size} chapters", color = HomePalette.Body, fontSize = 12.sp, lineHeight = 16.sp)
                Text(
                    if (live == total) "$live playable" else "$live playable · ${total - live} previews",
                    color = HomePalette.Highlight, fontSize = 12.sp, lineHeight = 16.sp,
                )
            }
            SolarIcon(IconKind.Chevron, HomePalette.BrassLight, 18.dp)
        }
    }
}

/** Tactile strip of the six real tool artworks. The whole card opens the tool guide. */
@Composable
internal fun SectionTitle(text: String, art: String) {
    Row(Modifier.padding(top = 4.dp).semantics { heading() }, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        ArtImage(art, Modifier.size(24.dp).clip(RoundedCornerShape(7.dp)))
        Text(text, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Black, letterSpacing = 1.5.sp)
    }
}

/** PipeCraft's My Tools card: count, bar and a strip of the kit, used items first. The whole card opens the kit. */
@Composable
internal fun PlayerToolbox(cases: List<CaseDef>, states: Map<String, MissionState>, open: () -> Unit) {
    val used = usedKitIds(cases, states)
    val entries = FIELD_KIT.filter { it.matches.isNotEmpty() || it.section == KitSection.TOOLS }
    val owned = entries.filter { e -> e.id in used || e.matches.any { it in used } }
    val total = entries.size
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(HomePalette.Card.copy(alpha = 0.85f), RoundedCornerShape(20.dp))
            .clickable(role = Role.Button, onClickLabel = "Open field kit, ${owned.size} of $total used", onClick = open)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            ArtImage("ui_toolbox", Modifier.size(52.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("${owned.size} of $total items used", color = Color.White, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.Black)
                XpBar(if (total == 0) 0f else owned.size.toFloat() / total, Palette.Gold, Modifier.fillMaxWidth())
                Text("Use tools and inspect parts on callouts to fill your kit.", color = Palette.Muted, fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold)
            }
            SolarIcon(IconKind.Chevron, Palette.Gold, 15.dp)
        }
        // A strip of the kit; it never scrolls or takes touches, so taps open the kit.
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState(), enabled = false).clearAndSetSemantics { },
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            (owned + (entries - owned.toSet())).take(14).forEach { e ->
                ArtImage(e.art, Modifier.background(HomePalette.Paper, RoundedCornerShape(12.dp)).padding(6.dp).size(48.dp))
            }
        }
    }
}
@Composable
internal fun HowToPlayRow(onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).panel(Radius.Large, HomePalette.Line, HomePalette.Card)
            .clickable(role = Role.Button, onClickLabel = stringResource(R.string.home_howto_action), onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ArtImage("home_hint", Modifier.size(36.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.home_howto_title), color = Palette.Text, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold)
            Text(stringResource(R.string.home_howto_body), color = HomePalette.Body, fontSize = 12.sp, lineHeight = 16.sp)
        }
        SolarIcon(IconKind.Chevron, HomePalette.BrassLight, 18.dp)
    }
}

/** Same shape as [HowToPlayRow]; opens full-screen Settings (which also leads to About and Privacy). */
@Composable
internal fun SettingsRow(onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).panel(Radius.Large, HomePalette.Line, HomePalette.Card)
            .clickable(role = Role.Button, onClickLabel = stringResource(R.string.home_settings_action), onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) { SolarIcon(IconKind.Settings, HomePalette.BrassLight, 26.dp) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.home_settings_title), color = Palette.Text, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold)
            Text(stringResource(R.string.home_settings_body), color = HomePalette.Body, fontSize = 12.sp, lineHeight = 16.sp)
        }
        SolarIcon(IconKind.Chevron, HomePalette.BrassLight, 18.dp)
    }
}
