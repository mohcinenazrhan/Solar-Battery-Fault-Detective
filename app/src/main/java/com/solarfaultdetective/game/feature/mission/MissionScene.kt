package com.solarfaultdetective.game.feature.mission

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.layout
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.solarfaultdetective.game.core.engine.CaseDef
import com.solarfaultdetective.game.core.engine.Guide
import com.solarfaultdetective.game.designsystem.CenteredNumeral
import com.solarfaultdetective.game.designsystem.Contrast
import com.solarfaultdetective.game.designsystem.Palette
import com.solarfaultdetective.game.designsystem.Radius
import com.solarfaultdetective.game.designsystem.panel
import com.solarfaultdetective.game.designsystem.sceneDrawableId

private val SCENE_SHAPE = RoundedCornerShape(14.dp)

/** Art at least this wide relative to its height (the 2:1 utility bay) is shown whole instead of cropped. */
internal fun isWideScene(aspect: Float) = aspect >= 1.8f
private val LABEL_WIDTH = 240.dp

/**
 * Illustrated scene with numbered markers. Marker positions use the same crop transform as the image
 * (normalised anchors map onto the drawn bitmap, not the container), so they stay aligned to the art.
 */
@Composable
internal fun SceneCard(
    case: CaseDef,
    selected: String?,
    inspecting: Boolean,
    toolLabel: String,
    maxHeight: Dp,
    recommended: String? = null,
    /** Preferred artwork resource; blank or missing falls back to the default daylight house. Markers use the same normalised anchors on either. */
    scene: String = "",
    onSelect: (String) -> Unit,
) {
    val artId = sceneDrawableId(scene)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val w = maxWidth
        if (artId == 0) {
            val h = minOf(maxHeight, 200.dp)
            Box(Modifier.fillMaxWidth().height(h).panel(Radius.Large), contentAlignment = Alignment.Center) {
                Text("Scene artwork unavailable. Use Components to inspect.", color = Palette.Muted, fontSize = 14.sp)
            }
            return@BoxWithConstraints
        }
        val painter = painterResource(artId)
        val iw = painter.intrinsicSize.width
        val ih = painter.intrinsicSize.height
        val aspect = if (iw > 0f && ih > 0f) iw / ih else 1.25f
        // Wide utility scenes keep their full width (Fit) so outer markers stay on the equipment; other art crops to fill.
        val fit = isWideScene(aspect)
        val h = if (fit) minOf(w / aspect, maxHeight).coerceAtLeast(120.dp)
        else maxOf(minOf((w / aspect).coerceIn(258.dp, 328.dp), maxHeight), 200.dp)

        // One transform for image and markers: ContentScale.Fit or Crop, centred.
        val drawnW = if (fit) minOf(w.value, h.value * aspect) else maxOf(w.value, h.value * aspect)
        val drawnH = drawnW / aspect
        val offX = (w.value - drawnW) / 2f
        val offY = (h.value - drawnH) / 2f

        Box(
            Modifier.fillMaxWidth().height(h).clip(SCENE_SHAPE)
                .then(if (fit) Modifier.background(Palette.NavyDeep) else Modifier)
                .border(1.dp, Palette.Line, SCENE_SHAPE),
        ) {
            Image(
                painter, "Illustrated solar scene. Use the numbered markers or the Components list.",
                Modifier.fillMaxSize(), contentScale = if (fit) ContentScale.Fit else ContentScale.Crop, alignment = Alignment.Center,
            )
            // Soft vignette keeps markers legible over bright art.
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent, Palette.NavyDeep.copy(alpha = 0.45f)))))

            val markerPos = case.hotspots.map { hs ->
                val x = (offX + drawnW * hs.x).coerceIn(24f, (w.value - 24f).coerceAtLeast(24f))
                val y = (offY + drawnH * hs.y).coerceIn(24f, (h.value - 24f).coerceAtLeast(24f))
                x to y
            }
            // Guided (a recommendation is active): only that marker is shown. Guide off: all markers.
            val visible = case.hotspots.indices.filter { recommended == null || case.hotspots[it].id == recommended }
            // Selected marker is drawn last so it sits on top.
            val order = visible.sortedBy { if (case.hotspots[it].id == selected) 1 else if (case.hotspots[it].id == recommended) 1 else 0 }
            order.forEach { i ->
                val hs = case.hotspots[i]
                val (x, y) = markerPos[i]
                val rec = hs.id == recommended
                Marker(
                    number = i + 1, active = hs.id == selected || rec, color = Palette.component(hs.id),
                    description = when {
                        rec -> "Recommended next: marker ${i + 1}, ${Guide.guidedName(hs.id, hs.label)}. Tap to inspect."
                        inspecting -> "Marker ${i + 1}, ${hs.label}. Use $toolLabel here."
                        else -> "Marker ${i + 1}, ${hs.label}. Select to highlight."
                    },
                    modifier = Modifier.offset(x.dp - 24.dp, y.dp - 24.dp),
                    onClick = { onSelect(hs.id) },
                )
            }
            visible.forEach { i ->
                val hs = case.hotspots[i]
                val rec = hs.id == recommended
                if (!rec && hs.id != selected) return@forEach
                val (x, y) = markerPos[i]
                // Recommended label uses the shared beginner name; non-recommended labels keep the authored name.
                val name = if (rec) Guide.guidedName(hs.id, hs.label) else hs.label
                val text = if (rec) "Tap: $name" else "${i + 1} · ${hs.label}"
                val others = visible.filter { it != i }.map { markerPos[it] }
                val tap = if (rec) Modifier.clickable(role = Role.Button, onClickLabel = "Inspect $name", onClick = { onSelect(hs.id) }) else Modifier
                // Measure the real pill, then place it: above, below, right or left of the marker, whichever stays inside
                // the scene and covers no other marker. Placement uses measured size, so the label is exactly centred.
                Box(
                    Modifier.layout { m, c ->
                        val p = m.measure(Constraints(maxWidth = minOf(LABEL_WIDTH.roundToPx(), (w - 8.dp).roundToPx())))
                        layout(0, 0) {
                            val pw = p.width.toDp().value; val ph = p.height.toDp().value; val gap = 4f
                            // The recommended pill sits centred in a 48dp touch box; place and collision-test the
                            // visible pill (text line + padding + border), then offset the box so the pill lands there.
                            val vh = minOf(ph, 13.sp.toDp().value * 1.35f + 10f)
                            val pad = (ph - vh) / 2
                            val spots = listOf(
                                (x - pw / 2) to (y - 24f - gap - vh - pad),
                                (x - pw / 2) to (y + 24f + gap - pad),
                                (x + 24f + gap) to (y - ph / 2),
                                (x - 24f - gap - pw) to (y - ph / 2),
                            )
                            // Clamp every candidate into the scene first, then score where it really lands: hiding its own
                            // marker is worst, hiding another marker's ring next; ties keep the above/below/right/left order.
                            val r = 20f
                            fun hits(l: Float, t: Float, ox: Float, oy: Float) = ox + r > l && ox - r < l + pw && oy + r > t + pad && oy - r < t + pad + vh
                            val placed = spots.map { (sl, st) ->
                                sl.coerceIn(4f, (w.value - pw - 4f).coerceAtLeast(4f)) to st.coerceIn(4f, (h.value - ph - 4f).coerceAtLeast(4f))
                            }
                            val (l, t) = placed.withIndex().minBy { (k, sp) ->
                                (if (hits(sp.first, sp.second, x, y)) 100f else 0f) +
                                    others.count { (ox, oy) -> hits(sp.first, sp.second, ox, oy) } * 10f + k * 0.1f
                            }.value
                            p.place(l.dp.roundToPx(), t.dp.roundToPx())
                        }
                    }.then(tap).heightIn(min = if (rec) 48.dp else 0.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    val pill = RoundedCornerShape(Radius.Small)
                    val comp = Palette.component(hs.id)
                    Text(
                        text, color = if (rec) Palette.OnAccent else Palette.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.background(if (rec) comp.copy(alpha = if (Contrast.enabled) 0.97f else 0.94f) else Palette.Card.copy(alpha = if (Contrast.enabled) 0.94f else 0.88f), pill)
                            .border(1.dp, comp, pill)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
        }
    }
}

/** 48dp tap target. Idle: dark slate disc + accent outline. Selected / recommended: solid accent disc + off-white ring. No glow or pulse. */
@Composable
private fun Marker(number: Int, active: Boolean, color: Color, description: String, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.size(48.dp).clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description; selected = active },
        contentAlignment = Alignment.Center,
    ) {
        if (active) {
            Box(
                Modifier.size(38.dp).background(color.copy(alpha = if (Contrast.enabled) 0.86f else 0.7f), CircleShape).border(2.dp, Palette.Text, CircleShape),
                contentAlignment = Alignment.Center,
            ) { CenteredNumeral("$number", Palette.OnAccent, 16.sp, weight = FontWeight.Bold) }
        } else {
            Box(
                Modifier.size(30.dp).background(Palette.NavyDeep.copy(alpha = if (Contrast.enabled) 0.76f else 0.55f), CircleShape).border(2.dp, color, CircleShape),
                contentAlignment = Alignment.Center,
            ) { CenteredNumeral("$number", Palette.Text, 14.sp, weight = FontWeight.SemiBold) }
        }
    }
}
