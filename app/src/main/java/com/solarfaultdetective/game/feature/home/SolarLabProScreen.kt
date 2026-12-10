@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.solarfaultdetective.game.feature.home

import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.solarfaultdetective.game.core.engine.Lab
import com.solarfaultdetective.game.core.engine.LabLoad
import com.solarfaultdetective.game.core.engine.LabSun
import com.solarfaultdetective.game.core.engine.LabTemp
import com.solarfaultdetective.game.core.engine.LabPro
import com.solarfaultdetective.game.core.engine.ProBlock
import com.solarfaultdetective.game.core.engine.ProIssue
import com.solarfaultdetective.game.core.engine.ProLevel
import com.solarfaultdetective.game.core.engine.ProLink
import com.solarfaultdetective.game.core.engine.ProMode
import com.solarfaultdetective.game.core.engine.ProPreset
import com.solarfaultdetective.game.core.engine.ProReading
import com.solarfaultdetective.game.core.engine.ProState
import com.solarfaultdetective.game.core.engine.ProSupply
import com.solarfaultdetective.game.core.engine.SimView
import com.solarfaultdetective.game.designsystem.SolarFonts
import com.solarfaultdetective.game.designsystem.*
import java.util.Locale

private fun ProBlock.art() = when (this) {
    ProBlock.SOLAR -> "kit_pv_array"
    ProBlock.INVERTER -> "kit_inverter"
    ProBlock.BATTERY -> "kit_battery"
    ProBlock.GRID -> "kit_grid"
    ProBlock.HOUSE -> "diag_house_load"
}

private fun ProBlock.tint(): Color = when (this) {
    ProBlock.SOLAR -> Palette.Gold
    ProBlock.INVERTER -> Palette.InverterViolet
    ProBlock.BATTERY -> Palette.BatteryGreen
    ProBlock.GRID -> Palette.GridCoral
    ProBlock.HOUSE -> Palette.SolarBlue
}

/** What a block's link to the inverter is carrying, in words. */
private fun measure(b: ProBlock, r: ProReading, p: ProState): String {
    if (b !in p.placed) return "Off board"
    if (b == ProBlock.INVERTER) return r.lab.inverter.lowercase(Locale.US).replaceFirstChar { it.uppercase() }
    if (b !in r.linked) return "Not linked"
    val l = r.lab
    return when (b) {
        ProBlock.SOLAR -> if (l.curtailedW > 0) "${w(l.pvW)} · ${w(l.curtailedW)} held" else w(l.pvW)
        ProBlock.BATTERY -> when {
            l.chargeW > 0 -> "+${w(l.chargeW)} in"
            l.dischargeW > 0 -> "−${w(l.dischargeW)} out"
            else -> "${SimView.pct(l.soc)} · ${l.stage.lowercase(Locale.US)}"
        }
        ProBlock.GRID -> when {
            !p.run.gridOn -> "Interrupted"
            l.importW > 0 -> "${w(l.importW)} in"
            l.exportW > 0 -> "${w(l.exportW)} out"
            else -> "Live · idle"
        }
        ProBlock.HOUSE -> if (l.unservedW > 0) "${w(l.servedW)} of ${w(l.loadW)}" else w(l.servedW)
        ProBlock.INVERTER -> ""
    }
}

/**
 * Solar Lab Pro: a block-level schematic workshop. Build mode edits which blocks are on the board and how they are linked;
 * Test mode locks the board and steps time. Readouts come from [LabPro], which shares the simple lab's pure model. The board
 * lives in one saveable string and never reaches callout saves, score, XP, badges or the daily job.
 */
@Composable
fun SolarLabProScreen(scroll: ScrollState, onBack: () -> Unit) {
    var raw by rememberSaveable { mutableStateOf(LabPro.encode(ProState())) }
    var selectedName by rememberSaveable { mutableStateOf(ProBlock.INVERTER.name) }
    // Board, mode, selection and the open sheet are all saveable, so rotation and process recreation restore them.
    var sheet by rememberSaveable { mutableStateOf(LabSheet.NONE) }
    val p = LabPro.decode(raw)
    val update: (ProState) -> Unit = { raw = LabPro.encode(it) }
    val selected = ProBlock.entries.firstOrNull { it.name == selectedName } ?: ProBlock.INVERTER
    val r = LabPro.read(p)
    val issues = LabPro.check(p)
    val open = issues.count { it.level == ProLevel.ERROR || it.level == ProLevel.WARNING }
    val scope = rememberCoroutineScope()
    // A mode change closes any sheet and brings the schematic back to the top of the workspace.
    val setMode: (ProMode) -> Unit = { m ->
        if (m != p.mode) {
            update(LabPro.setMode(p, m)); sheet = LabSheet.NONE
            scope.launch { scroll.animateScrollTo(0) }
        }
    }
    val openBlock: (ProBlock) -> Unit = { selectedName = it.name; sheet = LabSheet.BLOCK }

    LabWorkspace(
        title = "Solar Lab Pro",
        status = if (p.mode == ProMode.BUILD) {
            "Build · " + if (open == 0) "ready to test" else "$open check${if (open == 1) "" else "s"} to look at"
        } else {
            "Test · ${clock(p.run.minutes)} · " + (if (ProBlock.BATTERY in r.linked) "Battery ${SimView.pct(p.run.soc)}" else "no battery") + " · ${r.supply.label}"
        },
        statusColor = when {
            p.mode == ProMode.BUILD && open > 0 -> Palette.Caution
            p.mode == ProMode.TEST && r.lab.unservedW > 0 -> Palette.Caution
            else -> HomePalette.BrassLight
        },
        onBack = onBack,
        scroll = scroll,
        strip = { m ->
            Segmented(
                ProMode.entries, p.mode, label = { if (it == ProMode.BUILD) "Build" else "Test" },
                description = { if (it == ProMode.BUILD) "Switch to Build: edit blocks and links" else "Switch to Test: lock the board and step time" },
                modifier = m, onSelect = setMode,
            )
        },
        dock = {
            if (p.mode == ProMode.BUILD) {
                DockFeedback(
                    when {
                        !LabPro.ready(p) -> "Unsupported parts carry nothing. You can still test the board."
                        open > 0 -> "Testable, with $open check${if (open == 1) "" else "s"} below."
                        else -> "Board ready. Test locks it and starts at 0 min."
                    },
                    if (open > 0) Palette.Caution else Palette.Muted,
                )
                DockActions(
                    first = { m -> GhostButton("Boards", m, minHeight = DockHeight) { sheet = LabSheet.BOARDS } },
                    second = { m -> GhostButton("Inputs", m, minHeight = DockHeight) { sheet = LabSheet.INPUTS } },
                    primary = { m ->
                        CtaButton("Test board", m, status = if (LabPro.ready(p)) "Board ready" else "Board has unsupported parts; they carry nothing", minHeight = DockHeight) {
                            setMode(ProMode.TEST)
                        }
                    },
                )
            } else {
                DockFeedback(stepFeedback(p.run), if (p.run.lastStepFromSoc >= 0) Palette.Text else Palette.Muted)
                DockActions(
                    first = { m -> GhostButton("Inputs", m, minHeight = DockHeight) { sheet = LabSheet.INPUTS } },
                    second = { m -> GhostButton("Reset", m, minHeight = DockHeight) { update(LabPro.resetRun(p)) } },
                    primary = { m ->
                        CtaButton("Step +${stepLabel(p.run.stepMinutes)}", m, status = "Advance virtual time by ${stepLabel(p.run.stepMinutes)}", minHeight = DockHeight) {
                            update(LabPro.step(p))
                        }
                    },
                )
            }
        },
    ) {
        Text(
            if (p.mode == ProMode.BUILD) "Tap a block to place it, take it off, or link it to another block."
            else "Board locked. Tap a block for its reading; switch to Build to change it.",
            color = Palette.Muted, fontSize = 12.5.sp, lineHeight = 17.sp,
        )
        Schematic(p, r, selected, onSelect = openBlock)
        if (p.mode == ProMode.BUILD) {
            Checks(issues, onShow = openBlock)
        } else {
            TestSummary(p, r)
            GhostButton("Link readings and run totals", Modifier.fillMaxWidth(), icon = IconKind.List, minHeight = DockHeight) { sheet = LabSheet.DETAILS }
            if (open > 0) FeedbackPanel(
                "$open board check${if (open == 1) "" else "s"} to look at", tone = Tone.Caution,
                body = "Switch to Build to see and fix ${if (open == 1) "it" else "them"}.",
            )
        }
        SimulationNote(
            "Unscored. A block-level simulation of a fictional system: not a wiring diagram or an installation design, and it gives " +
                "no sizing, wiring or equipment instructions.",
            Modifier.fillMaxWidth(),
        )
    }

    when (sheet) {
        LabSheet.INPUTS -> SolarSheet({ sheet = LabSheet.NONE }) {
            SheetTitle("Inputs", "Virtual conditions apply from now on; the charge carries over.")
            ProConditions(p, update)
            SheetDone { sheet = LabSheet.NONE }
        }
        LabSheet.BOARDS -> SolarSheet({ sheet = LabSheet.NONE }) {
            SheetTitle("Boards", "Load an example to start from, or reset to the standard board.")
            ProPresets(p) { update(it); selectedName = ProBlock.INVERTER.name; sheet = LabSheet.NONE }
            Spacer(Modifier.height(12.dp))
            GhostButton("Reset to the standard board", Modifier.fillMaxWidth(), minHeight = DockHeight) {
                update(LabPro.resetWorkshop()); selectedName = ProBlock.INVERTER.name; sheet = LabSheet.NONE
            }
            SheetDone { sheet = LabSheet.NONE }
        }
        LabSheet.BLOCK -> SolarSheet({ sheet = LabSheet.NONE }) {
            if (p.mode == ProMode.BUILD) Inspector(p, selected, update)
            else {
                BlockHeader(selected, "Reading")
                Total("${selected.short} now", measure(selected, r, p))
                Spacer(Modifier.height(8.dp))
                Text(blockRole(selected), color = Palette.Muted, fontSize = 13.sp, lineHeight = 18.sp)
                Spacer(Modifier.height(12.dp))
                GhostButton("Edit ${selected.short} in Build", Modifier.fillMaxWidth(), minHeight = DockHeight) {
                    setMode(ProMode.BUILD); selectedName = selected.name; sheet = LabSheet.BLOCK
                }
            }
            SheetDone { sheet = LabSheet.NONE }
        }
        LabSheet.DETAILS -> SolarSheet({ sheet = LabSheet.NONE }) {
            SheetTitle("Readings", "Test · ${clock(p.run.minutes)}")
            ProDetails(p, r)
            SheetDone { sheet = LabSheet.NONE }
        }
        LabSheet.NONE -> Unit
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProPresets(p: ProState, update: (ProState) -> Unit) {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ProPreset.entries.forEach { pr ->
            val shape = RoundedCornerShape(Radius.Medium)
            Column(
                Modifier.heightIn(min = 48.dp).clip(shape).background(HomePalette.Card, shape).border(1.dp, HomePalette.Line, shape)
                    .clickable(role = Role.Button, onClickLabel = "Load example board ${pr.label}") { update(LabPro.preset(pr, p.run.stepMinutes)) }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(pr.label, color = Palette.Text, fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold)
                Text(pr.detail, color = Palette.Muted, fontSize = 11.sp, lineHeight = 14.sp)
            }
        }
    }
}

/** Measured board layout in content pixels, so unsupported-link routes follow the real tile size and gap at any phone width. */
internal data class SchematicGeometry(
    val centers: Map<ProBlock, Offset> = emptyMap(), val tileW: Float = 0f, val gap: Float = 0f, val midH: Float = 0f,
    val width: Float = 0f, val height: Float = 0f,
)

/** Dash rhythms in dp, one per unsupported pair, so crossing coral links can still be told apart. */
private val UNSUPPORTED_DASHES = listOf(
    floatArrayOf(14f, 10f), floatArrayOf(4f, 6f), floatArrayOf(20f, 6f, 4f, 6f),
    floatArrayOf(8f, 5f), floatArrayOf(2f, 5f), floatArrayOf(24f, 8f),
).map { it.toList() }

/** Stable slot 0..5 for each of the six unsupported pairs (every pair not touching the inverter). */
internal fun unsupportedSlot(a: ProBlock, b: ProBlock): Int {
    val pair = setOf(a, b)
    return UNSUPPORTED_PAIRS.indexOf(pair).coerceAtLeast(0)
}

private val UNSUPPORTED_PAIRS = listOf(
    setOf(ProBlock.SOLAR, ProBlock.GRID), setOf(ProBlock.SOLAR, ProBlock.HOUSE), setOf(ProBlock.SOLAR, ProBlock.BATTERY),
    setOf(ProBlock.GRID, ProBlock.HOUSE), setOf(ProBlock.GRID, ProBlock.BATTERY), setOf(ProBlock.HOUSE, ProBlock.BATTERY),
)

/**
 * Cubic control points (drawn from a to b, either order of arguments gives the same curve) for an unsupported link.
 * Opposite pairs would run straight through the inverter, so Grid-House arcs over the top gap and Solar-Battery runs down
 * the gap left of the inverter; corner pairs bow outward, away from the hub. Pure geometry: no wiring meaning.
 */
internal fun unsupportedRoute(x: ProBlock, y: ProBlock, g: SchematicGeometry): Pair<Offset, Offset> {
    // Canonical order so the curve is identical whichever way the link stores its ends.
    val (a, b) = if (x.ordinal <= y.ordinal) x to y else y to x
    val pa = g.centers[a] ?: return Offset.Zero to Offset.Zero
    val pb = g.centers[b] ?: return Offset.Zero to Offset.Zero
    val hub = g.centers[ProBlock.INVERTER] ?: return pa to pb
    val pair = setOf(a, b)
    val route = when (pair) {
        setOf(ProBlock.GRID, ProBlock.HOUSE) -> {
            // Peak of a symmetric cubic sits 3/4 of the way to the controls: aim it at the middle of the gap above the middle row.
            val lane = hub.y - g.midH / 2 - g.gap / 2
            val cy = (lane - 0.25f * pa.y) / 0.75f
            Offset(pa.x, cy) to Offset(pb.x, cy)
        }
        setOf(ProBlock.SOLAR, ProBlock.BATTERY) -> {
            val lane = hub.x - g.tileW / 2 - g.gap / 2
            val cx = (lane - 0.25f * hub.x) / 0.75f
            Offset(cx, pa.y) to Offset(cx, pb.y)
        }
        else -> {
            val mid = Offset((pa.x + pb.x) / 2, (pa.y + pb.y) / 2)
            val d = mid - hub
            val away = if (d.getDistance() < 1f) Offset(0f, -1f) else d / d.getDistance()
            val q = mid + away * (g.gap * 1.8f)
            (pa + (q - pa) * (2f / 3f)) to (pb + (q - pb) * (2f / 3f))
        }
    }
    return route
}

/**
 * The board: solar above, grid left, inverter centre, house right, battery below. Links are drawn behind the tiles: gold when
 * carrying power (with a direction marker), cyan when linked and idle, dashed grey when inactive, dashed coral when unsupported.
 * Tiles are the accessible part; the drawing is decorative and the same facts are in the tiles and lists.
 */
@Composable
private fun Schematic(p: ProState, r: ProReading, selected: ProBlock, onSelect: (ProBlock) -> Unit) {
    var geo by remember { mutableStateOf(SchematicGeometry()) }
    val centers = geo.centers
    val order = listOf(ProBlock.SOLAR, ProBlock.GRID, ProBlock.INVERTER, ProBlock.HOUSE, ProBlock.BATTERY)
    // Narrower link gaps at large text so tiles get the width their labels need.
    val gapDp = if (LocalDensity.current.fontScale >= 1.3f) 14.dp else 30.dp
    Layout(
        content = { order.forEach { b -> BlockTile(b, p, r, b == selected) { onSelect(b) } } },
        modifier = Modifier.fillMaxWidth().panel(Radius.Large, HomePalette.Line, Palette.NavyDeep.copy(alpha = 0.6f)).padding(10.dp)
            .drawBehind {
                val stroke = 3.dp.toPx()
                for (l in p.links) {
                    val a = centers[l.a] ?: continue
                    val b = centers[l.b] ?: continue
                    val active = l.a in p.placed && l.b in p.placed
                    if (!l.supported) {
                        // Each unsupported pair gets its own fixed lane around the tiles and its own dash rhythm.
                        val (c1, c2) = unsupportedRoute(l.a, l.b, geo)
                        val (s, e) = if (l.a.ordinal <= l.b.ordinal) a to b else b to a // routes are defined in canonical order
                        val path = Path().apply { moveTo(s.x, s.y); cubicTo(c1.x, c1.y, c2.x, c2.y, e.x, e.y) }
                        val dash = UNSUPPORTED_DASHES[unsupportedSlot(l.a, l.b)].map { it * density }.toFloatArray()
                        drawPath(path, Palette.Coral.copy(alpha = if (active) 0.9f else 0.4f), style = Stroke(stroke, pathEffect = PathEffect.dashPathEffect(dash)))
                        continue
                    }
                    val block = l.other(ProBlock.INVERTER)
                    val lr = r.linkReading(block)
                    val flowing = active && lr.watts > 0 && block in r.linked
                    val color = when {
                        !active -> Palette.Line
                        flowing -> Palette.Gold
                        else -> Palette.SolarBlue
                    }
                    drawLine(
                        color, a, b, if (flowing) stroke * 1.5f else stroke, cap = StrokeCap.Round,
                        pathEffect = if (active) null else PathEffect.dashPathEffect(floatArrayOf(10f, 10f)),
                    )
                    if (flowing) {
                        val inv = centers[ProBlock.INVERTER] ?: continue
                        val from = if (lr.intoInverter) centers[block]!! else inv
                        val to = if (lr.intoInverter) inv else centers[block]!!
                        val d = (to - from).let { it / it.getDistance() }
                        // Direction marker at the middle of the link, between the tiles.
                        val tip = from + (to - from) * 0.5f + d * 7.dp.toPx()
                        val n = Offset(-d.y, d.x) * 6.dp.toPx()
                        val base = tip - d * 11.dp.toPx()
                        drawPath(Path().apply { moveTo(tip.x, tip.y); lineTo(base.x + n.x, base.y + n.y); lineTo(base.x - n.x, base.y - n.y); close() }, Palette.Gold)
                    }
                }
            },
    ) { measurables, constraints ->
        val gap = gapDp.roundToPx()
        val width = constraints.maxWidth
        val tileW = ((width - 2 * gap) / 3).coerceAtMost(170.dp.roundToPx()).coerceAtLeast(0)
        val ps = measurables.map { it.measure(Constraints(minWidth = tileW, maxWidth = tileW)) }
        val (solar, grid, inv, house, battery) = ps
        val midH = maxOf(grid.height, inv.height, house.height)
        val height = solar.height + gap + midH + gap + battery.height
        val cx = width / 2
        val midY = solar.height + gap + midH / 2
        val pos = mapOf(
            ProBlock.SOLAR to Offset(cx.toFloat(), solar.height / 2f),
            ProBlock.GRID to Offset(tileW / 2f, midY.toFloat()),
            ProBlock.INVERTER to Offset(cx.toFloat(), midY.toFloat()),
            ProBlock.HOUSE to Offset(width - tileW / 2f, midY.toFloat()),
            ProBlock.BATTERY to Offset(cx.toFloat(), (height - battery.height / 2).toFloat()),
        )
        layout(width, height) {
            // drawBehind sits inside the padding, so it shares these content coordinates.
            val next = SchematicGeometry(pos, tileW.toFloat(), gap.toFloat(), midH.toFloat(), width.toFloat(), height.toFloat())
            if (geo != next) geo = next
            order.zip(ps).forEach { (b, pl) ->
                val c = pos.getValue(b)
                pl.place((c.x - pl.width / 2f).toInt(), (c.y - pl.height / 2f).toInt())
            }
        }
    }
}

@Composable
private fun BlockTile(b: ProBlock, p: ProState, r: ProReading, selected: Boolean, onClick: () -> Unit) {
    val on = b in p.placed
    val linked = b == ProBlock.INVERTER || b in r.linked
    val value = measure(b, r, p)
    val shape = RoundedCornerShape(Radius.Medium)
    val big = LocalDensity.current.fontScale >= 1.5f
    val linkText = when {
        !on -> "off the board"
        b == ProBlock.INVERTER -> "on the board"
        linked -> "linked to the inverter"
        else -> "on the board, not linked"
    }
    Column(
        Modifier.clip(shape).alpha(if (on) 1f else 0.55f)
            .background(if (selected) HomePalette.PanelBlue else HomePalette.Card, shape)
            .border(if (selected) 2.dp else 1.dp, if (selected) HomePalette.BrassLight else if (on && linked) b.tint().copy(alpha = 0.7f) else Palette.Line, shape)
            .clickable(role = Role.Button, onClickLabel = if (p.mode == ProMode.BUILD) "Edit ${b.label}" else "Show ${b.label} reading", onClick = onClick)
            .semantics(mergeDescendants = true) {
                this.selected = selected
                contentDescription = "${b.label}, $linkText. $value"
            }
            .heightIn(min = 48.dp).padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        ArtImage(b.art(), Modifier.background(HomePalette.Paper, RoundedCornerShape(8.dp)).padding(3.dp).size(if (big) 24.dp else 32.dp))
        // Block names are single words in a fixed-width tile: their scale is capped at 1.35× so "INVERTER" and "BATTERY"
        // never break mid-word at 200% text. The value line below still scales fully and wraps on spaces.
        val fs = LocalDensity.current.fontScale
        val cap = if (fs > 1.35f) 1.35f / fs else 1f
        // One word per tile: capped at 1.35x text, then shrunk step by step only if the measured name still overflows
        // the tile, so no letter is ever clipped on narrow phones.
        var fit by remember(fs, b.short) { mutableFloatStateOf(1f) }
        val scale = cap * fit
        Text(
            b.short.uppercase(Locale.US), color = b.tint(), fontSize = (11f * scale).sp, lineHeight = (14f * scale).sp, fontWeight = FontWeight.Bold,
            letterSpacing = if (scale < 1f) 0.sp else 0.4.sp, textAlign = TextAlign.Center, maxLines = 1, softWrap = false,
            onTextLayout = { if (it.didOverflowWidth && fit > 0.6f) fit -= 0.05f },
        )
        Text(value, color = Palette.Text, fontSize = 11.5.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center, style = TextStyle(fontFamily = SolarFonts.Mono, fontFeatureSettings = "tnum"))
    }
}

@Composable
private fun BlockHeader(b: ProBlock, kicker: String) {
    Row(Modifier.padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ArtImage(b.art(), Modifier.background(HomePalette.Paper, RoundedCornerShape(10.dp)).padding(4.dp).size(40.dp))
        Column(Modifier.weight(1f)) {
            LabSection(kicker)
            Text(b.label, color = Palette.Text, fontSize = 19.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** Build-mode block sheet for the selected block: place or remove it, and link or unlink it to each other block by tap. */
@Composable
private fun Inspector(p: ProState, b: ProBlock, update: (ProState) -> Unit) {
    val on = b in p.placed
    BlockHeader(b, "Edit block")
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(blockRole(b), color = Palette.Muted, fontSize = 13.sp, lineHeight = 18.sp)
        GhostButton(if (on) "Take ${b.short} off the board" else "Place ${b.short} on the board", Modifier.fillMaxWidth()) { update(LabPro.togglePlaced(p, b)) }
        Text("LINKS", color = Palette.Muted, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
        ProBlock.entries.filter { it != b }.sortedBy { if (it == ProBlock.INVERTER) -1 else it.ordinal }.forEach { other ->
            val l = ProLink.of(b, other)
            val has = l in p.links
            val canAdd = on && other in p.placed
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
                    Text(l.label, color = Palette.Text, fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        when {
                            !l.supported -> if (has) "Linked · not a supported path, carries nothing" else "Not a supported path in this model"
                            has && !canAdd -> "Linked · inactive while a block is off the board"
                            has -> "Linked"
                            !canAdd -> "Place both blocks to link them"
                            else -> "Not linked"
                        },
                        color = if (!l.supported && has) Palette.Coral else Palette.Muted, fontSize = 11.5.sp, lineHeight = 15.sp,
                    )
                }
                StepButton(
                    if (has) "Unlink" else "Link",
                    if (has) "Unlink ${l.label}" else "Link ${l.label}",
                    enabled = has || canAdd,
                ) { update(LabPro.toggleLink(p, b, other)) }
            }
        }
        if (p.links.any { it.has(b) }) GhostButton("Clear all ${b.short} links", Modifier.fillMaxWidth()) { update(LabPro.unlinkAll(p, b)) }
        Text("Editing the board restarts the run from 0 min.", color = Palette.Muted, fontSize = 11.5.sp, lineHeight = 15.sp)
    }
}

private fun blockRole(b: ProBlock) = when (b) {
    ProBlock.SOLAR -> "Makes power from the light. Its output reaches the rest only through the inverter."
    ProBlock.INVERTER -> "The hub of this model: it routes solar, battery, grid and house. With backup on and a linked battery it can run without the grid."
    ProBlock.BATTERY -> "Stores spare solar and covers shortfalls. Charging tapers near full and holds when cold, as in the simple lab."
    ProBlock.GRID -> "Takes exported surplus and covers what solar and battery cannot. Interrupt it under Inputs."
    ProBlock.HOUSE -> "The demand. Set its size under Inputs."
}

/** Topology checks: level, what is wrong, the fix, and a jump to the block concerned. */
@Composable
private fun Checks(issues: List<ProIssue>, onShow: (ProBlock) -> Unit) {
    if (issues.isEmpty()) return
    Column(
        Modifier.fillMaxWidth().panel(Radius.Large, HomePalette.Line, HomePalette.Card).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        LabSection("Board checks")
        issues.forEach { i ->
            val (color, tag) = when (i.level) {
                ProLevel.ERROR -> Palette.Coral to "Unsupported"
                ProLevel.WARNING -> Palette.Caution to "Check"
                ProLevel.INFO -> Palette.SolarBlue to "Note"
                ProLevel.OK -> Palette.Good to "Ready"
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(Modifier.semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                    SolarIcon(if (i.level == ProLevel.OK) IconKind.Check else IconKind.Info, color, 18.dp, Modifier.padding(top = 1.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(tag.uppercase(Locale.US), color = color, fontSize = 10.5.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
                        Text(i.text, color = Palette.Text, fontSize = 13.sp, lineHeight = 18.sp)
                        i.fix?.let { Text("Fix: $it", color = HomePalette.BrassLight, fontSize = 12.5.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold) }
                    }
                }
                val target = i.block ?: i.link?.let { if (it.a == ProBlock.INVERTER) it.b else it.a }
                if (target != null) GhostButton("Edit ${target.short}", Modifier.padding(start = 26.dp), minHeight = 48.dp) { onShow(target) }
            }
        }
    }
}

/** Test-mode summary under the schematic: battery gauge, supply, live paths and a plain explanation. */
@Composable
private fun TestSummary(p: ProState, r: ProReading) {
    val l = r.lab
    Column(
        Modifier.fillMaxWidth().panel(Radius.Large, HomePalette.Line, HomePalette.Card).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().semantics(mergeDescendants = true) {
                contentDescription = (if (ProBlock.BATTERY in r.linked) "Battery ${SimView.pct(p.run.soc)}. " else "No battery linked. ") +
                    "Inverter ${l.inverter}, ${r.supply.label}."
            },
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (ProBlock.BATTERY in r.linked) "Battery ${SimView.pct(p.run.soc)}" else "No battery linked",
                    color = Palette.Text, fontSize = 20.sp, lineHeight = 25.sp, fontWeight = FontWeight.Medium, style = TextStyle(fontFamily = SolarFonts.Mono, fontFeatureSettings = "tnum"),
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "${l.inverter} · ${r.supply.label}", textAlign = TextAlign.End, fontSize = 12.5.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold,
                    color = when (r.supply) { ProSupply.GRID -> Palette.Good; ProSupply.BACKUP -> Palette.SolarBlue; else -> Palette.Caution },
                )
            }
            if (ProBlock.BATTERY in r.linked) XpBar((p.run.soc / 100.0).toFloat(), Palette.BatteryGreen, height = 8.dp)
        }
        val flows = l.flows()
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("PATHS (VIA THE INVERTER)", color = Palette.Muted, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
            if (flows.isEmpty()) Text("Nothing is flowing.", color = Palette.Text, fontSize = 13.sp, lineHeight = 18.sp)
            flows.forEach { FlowLine(it) }
            if (l.curtailedW > 0) Total("Solar held back", w(l.curtailedW))
        }
        if (l.unservedW > 0) Text("House not supplied: ${w(l.unservedW)} of ${w(l.loadW)}", color = Palette.Caution, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
            SolarIcon(IconKind.Info, Palette.Gold, 16.dp, Modifier.padding(top = 2.dp))
            Text(LabPro.explain(p, r), color = Palette.Text, fontSize = 13.5.sp, lineHeight = 19.sp, modifier = Modifier.weight(1f))
        }
    }
}

/** Readings sheet: per-link measurements, the balance, the synthetic event and run totals. */
@Composable
private fun ProDetails(p: ProState, r: ProReading) {
    val l = r.lab
    val s = p.run
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        LabSection("Link measurements")
        listOf(ProBlock.SOLAR, ProBlock.BATTERY, ProBlock.GRID, ProBlock.HOUSE).filter { it in p.placed }.forEach { b ->
            val lr = r.linkReading(b)
            Total(
                "${b.short} – Inverter",
                when {
                    !lr.active -> "not linked"
                    lr.watts == 0 -> "0 W"
                    lr.intoInverter -> "${w(lr.watts)} in"
                    else -> "${w(lr.watts)} out"
                },
            )
        }
    }
    SheetGroup("Power now") {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Total("Solar", w(l.pvW))
            Total("From battery", w(l.dischargeW))
            Total("From grid", w(l.importW))
            Total("House", w(l.servedW))
            Total("Into battery", w(l.chargeW))
            Total("To grid", w(l.exportW))
            Text("Sources equal uses: solar + battery + grid = house + charge + export.", color = Palette.Muted, fontSize = 12.sp, lineHeight = 16.sp)
            Total("Event", "${l.event} (synthetic)")
        }
    }
    SheetGroup("Since 0 min") {
        if (s.minutes == 0) Text("Step time to collect totals.", color = Palette.Muted, fontSize = 13.sp, lineHeight = 18.sp)
        else Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Total("Solar used", wh(s.solarWh))
            Total("House supplied", wh(s.loadWh))
            Total("Into battery", wh(s.chargeWh))
            Total("From battery", wh(s.dischargeWh))
            Total("From grid", wh(s.importWh))
            Total("To grid", wh(s.exportWh))
            if (s.curtailedWh > 0) Total("Solar held back", wh(s.curtailedWh))
            if (s.unservedWh > 0) Total("Not supplied", wh(s.unservedWh))
        }
        Text("Reset returns the battery to the starting ${s.startSoc}% at 0 min and keeps the board.", color = Palette.Muted, fontSize = 12.sp, lineHeight = 16.sp)
    }
}

/** The simple lab's condition controls, applied to the board's run, plus the inverter's virtual backup setting. */
@Composable
private fun ProConditions(p: ProState, update: (ProState) -> Unit) {
    val s = p.run
    val run: (com.solarfaultdetective.game.core.engine.LabState) -> Unit = { update(LabPro.withRun(p, it)) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        OptionRow("Time per step", Lab.STEP_CHOICES, s.stepMinutes, label = { stepLabel(it) }) { run(s.copy(stepMinutes = it)) }
        OptionRow("Sunlight", LabSun.entries, s.sun, art = "kit_pv_array", label = { it.label }, sub = { "${it.lightWm2} W/m²" }) { run(s.copy(sun = it)) }
        OptionRow("House load", LabLoad.entries, s.load, art = "diag_house_load", label = { it.label }, sub = { w(it.watts) }) { run(s.copy(load = it)) }
        OptionRow("Grid supply", listOf(true, false), s.gridOn, art = "kit_grid", label = { if (it) "Live" else "Interrupted" }) { run(s.copy(gridOn = it)) }
        OptionRow("Inverter backup", listOf(false, true), p.backup, art = "kit_inverter", label = { if (it) "On" else "Off" },
            sub = { if (it) "Battery carries the house" else "Waits for the grid" }) { update(LabPro.setBackup(p, it)) }
        SocStepper(s, run)
        OptionRow("Battery temperature", LabTemp.entries, s.temp, label = { it.label }, sub = { "${it.batteryC} °C" }) { run(s.copy(temp = it)) }
        Text(
            "Backup is a virtual setting of this model's inverter, not a product feature.",
            color = Palette.Muted, fontSize = 11.5.sp, lineHeight = 15.sp,
        )
    }
}

/** Entry to the Pro workshop, on Home and at the top of the simple lab. */
@Composable
internal fun SolarLabProCard(onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 72.dp).panel(Radius.Large, HomePalette.Line, HomePalette.Card)
            .clickable(role = Role.Button, onClickLabel = "Open Solar Lab Pro", onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        LabCardArt("home_lab_pro")
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                Text("Solar Lab Pro", color = Palette.Text, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold)
                HomeChip("Workshop")
            }
            Text("Build a block schematic, link it, then test sun, load and outages.", color = HomePalette.Body, fontSize = 14.sp, lineHeight = 19.sp)
        }
        SolarIcon(IconKind.Chevron, HomePalette.BrassLight, 18.dp)
    }
}
