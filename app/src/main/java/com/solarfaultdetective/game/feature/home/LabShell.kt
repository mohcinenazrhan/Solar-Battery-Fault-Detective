package com.solarfaultdetective.game.feature.home

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.solarfaultdetective.game.designsystem.*

/**
 * Native workspace for both labs, after the PLC playground: a fixed top bar (Back, title, compact live status), an optional
 * fixed strip (Pro's Build/Test switch), the focused scrollable workspace, and a persistent dock with the run controls and
 * the last step's feedback. The activity root already applies safe-drawing padding; the column is capped for tablets and
 * landscape so the board never stretches edge to edge.
 */
@Composable
internal fun LabWorkspace(
    title: String,
    status: String,
    statusColor: Color,
    onBack: () -> Unit,
    scroll: ScrollState,
    /** Rendered beside the title when the screen is wide, otherwise as a fixed strip under the top bar. */
    strip: (@Composable (Modifier) -> Unit)? = null,
    dock: @Composable ColumnScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val stripInBar = strip != null && maxWidth >= 600.dp && LocalDensity.current.fontScale < 1.3f
        Column(Modifier.widthIn(max = 760.dp).fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(start = 8.dp, end = 12.dp).heightIn(min = 56.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BackAction(onBack)
                Column(Modifier.weight(1f).padding(horizontal = 6.dp, vertical = 4.dp)) {
                    Text(
                        title, color = Palette.Text, fontSize = 19.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(status, color = statusColor, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold)
                }
                if (stripInBar) strip!!(Modifier.widthIn(min = 220.dp, max = 300.dp))
            }
            if (strip != null && !stripInBar) strip(Modifier.fillMaxWidth().padding(horizontal = 14.dp).padding(bottom = 6.dp))
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).padding(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                content = content,
            )
            Column(
                Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, top = 2.dp, bottom = 6.dp)
                    .panel(Radius.Large, HomePalette.Line, Palette.Sheet).padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                content = dock,
            )
        }
    }
}

/** One-line result of the last action, read out politely so a step is confirmed without moving focus. */
@Composable
internal fun DockFeedback(text: String, color: Color = Palette.Text) {
    Text(
        text, color = color, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
    )
}

/**
 * Three dock actions: two secondary, one primary (wider). Above 1.15x text or on very narrow widths the primary takes its
 * own full-width row and the secondaries share the second, so no label is clipped.
 */
@Composable
internal fun DockActions(
    first: @Composable (Modifier) -> Unit,
    second: @Composable (Modifier) -> Unit,
    primary: @Composable (Modifier) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val twoRows = LocalDensity.current.fontScale > 1.15f || maxWidth < 320.dp
        if (twoRows) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            primary(Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                first(Modifier.weight(1f).fillMaxHeight()); second(Modifier.weight(1f).fillMaxHeight())
            }
        } else Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            first(Modifier.weight(1f).fillMaxHeight()); second(Modifier.weight(1f).fillMaxHeight())
            primary(Modifier.weight(1.5f).fillMaxHeight())
        }
    }
}

internal val DockHeight = 48.dp

/** Two-option segmented switch (radio semantics, 48dp cells) used for Pro's Build/Test mode. */
@Composable
internal fun <T> Segmented(options: List<T>, selected: T, label: (T) -> String, description: (T) -> String, modifier: Modifier, onSelect: (T) -> Unit) {
    val shape = RoundedCornerShape(Radius.Medium)
    Row(
        modifier.clip(shape).background(Palette.NavyDeep.copy(alpha = 0.6f), shape).border(1.dp, Palette.Line, shape).padding(3.dp).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        options.forEach { o ->
            val on = o == selected
            val inner = RoundedCornerShape(Radius.Medium - 3.dp)
            Box(
                Modifier.weight(1f).heightIn(min = 48.dp).clip(inner)
                    // Selected tab uses the chip style (navy + gold keyline), so the gold fill stays reserved for the primary action.
                    .then(if (on) Modifier.background(Palette.CardHi, inner).border(2.dp, Palette.Gold, inner) else Modifier)
                    .selectable(selected = on, role = Role.Tab, onClick = { onSelect(o) })
                    .semantics { contentDescription = description(o) }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label(o), color = if (on) Palette.Gold else Palette.Muted, fontSize = 15.sp, lineHeight = 19.sp,
                    fontWeight = if (on) FontWeight.Bold else FontWeight.SemiBold, textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/** Sheet footer: one clear way to close, matching swipe-down, scrim tap and system Back. */
@Composable
internal fun SheetDone(onDone: () -> Unit) {
    Spacer(Modifier.height(16.dp))
    CtaButton("Done", Modifier.fillMaxWidth(), minHeight = DockHeight, onClick = onDone)
}

/** Unbordered group heading inside a sheet. */
@Composable
internal fun SheetGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        LabSection(title)
        content()
    }
}
