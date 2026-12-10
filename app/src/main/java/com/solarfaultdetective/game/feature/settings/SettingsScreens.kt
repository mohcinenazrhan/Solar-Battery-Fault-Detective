package com.solarfaultdetective.game.feature.settings

import android.content.Context
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.solarfaultdetective.game.R
import com.solarfaultdetective.game.core.engine.CaseDef
import com.solarfaultdetective.game.core.engine.Drill
import com.solarfaultdetective.game.core.engine.DrillRecord
import com.solarfaultdetective.game.core.engine.MissionState
import com.solarfaultdetective.game.core.engine.Progression
import com.solarfaultdetective.game.core.engine.RunBadge
import com.solarfaultdetective.game.designsystem.*

/** Current preference values plus the two device conditions that change how some rows read. */
data class SettingsValues(
    val sound: Boolean, val captions: Boolean, val haptics: Boolean,
    val reduceMotion: Boolean, val highContrast: Boolean,
    val systemHapticsOff: Boolean, val systemAnimationsOff: Boolean,
)

/** What the "Your progress" section shows, derived from saved callouts and the daily record. */
data class ProgressStats(
    val solved: Int, val total: Int, val reputation: Int?, val hints: Int, val wrongDiagnoses: Int,
    val unaided: Int, val dailyDays: Int, val bestRun: Int,
) {
    companion object {
        fun of(cases: List<CaseDef>, states: Map<String, MissionState>, drill: DrillRecord, today: Long): ProgressStats {
            val all = cases.mapNotNull { states[it.id] }
            return ProgressStats(
                solved = all.count { it.bestScore > 0 }, total = cases.size,
                reputation = Progression.reputation(cases, states),
                hints = all.sumOf { it.hintsUsed }, wrongDiagnoses = all.sumOf { it.wrongGuesses.size },
                unaided = all.count { RunBadge.SHARP_EYE.name in it.badges },
                dailyDays = drill.daysPlayed, bestRun = maxOf(drill.bestStreak, Drill.currentStreak(drill, today)),
            )
        }
    }
}

/** Full-screen Settings, laid out like PipeCraft's. Every switch writes through immediately; nothing to confirm or save. */
@Composable
fun SettingsScreen(
    values: SettingsValues, stats: ProgressStats, versionName: String, scroll: ScrollState,
    onSound: (Boolean) -> Unit, onCaptions: (Boolean) -> Unit, onHaptics: (Boolean) -> Unit,
    onReduceMotion: (Boolean) -> Unit, onHighContrast: (Boolean) -> Unit,
    onOpenGuide: () -> Unit, onOpenAbout: () -> Unit, onOpenPrivacy: () -> Unit, onOpenTerms: () -> Unit,
    onReset: () -> Unit, onBack: () -> Unit,
) {
    var confirmReset by rememberSaveable { mutableStateOf(false) }
    SolarScreen(stringResource(R.string.settings_title), onBack, scroll = scroll) {
        Section(stringResource(R.string.settings_section_feedback), IconKind.Bolt) {
            SwitchRow(stringResource(R.string.settings_sound_title), stringResource(R.string.settings_sound_body), values.sound, onSound)
            SwitchRow(stringResource(R.string.settings_captions_title), stringResource(R.string.settings_captions_body), values.captions, onCaptions)
            SwitchRow(
                stringResource(R.string.settings_haptics_title),
                stringResource(if (values.systemHapticsOff) R.string.settings_haptics_body_system else R.string.settings_haptics_body),
                values.haptics, onHaptics,
            )
        }
        Section("Comfort & accessibility", IconKind.Sun) {
            SwitchRow(
                stringResource(R.string.settings_reduce_motion_title),
                stringResource(if (values.systemAnimationsOff) R.string.settings_reduce_motion_body_system else R.string.settings_reduce_motion_body),
                values.reduceMotion, onReduceMotion,
            )
            SwitchRow(stringResource(R.string.settings_high_contrast_title), stringResource(R.string.settings_high_contrast_body), values.highContrast, onHighContrast)
            Text(
                "Text follows your phone's font size setting. Pass and fail always use an icon as well as colour.",
                color = Palette.Muted, fontSize = 12.sp, lineHeight = 16.sp,
            )
        }
        Section(stringResource(R.string.settings_section_help), IconKind.Help) {
            LinkRow(stringResource(R.string.settings_howto_title), onOpenGuide)
        }
        Section("Your progress", IconKind.Check) {
            StatRow("Callouts solved", "${stats.solved} of ${stats.total}")
            StatRow("Reputation", stats.reputation?.let { "$it · ${Progression.reputationLabel(it)}" } ?: "Not yet")
            StatRow("Solved without hints", "${stats.unaided}")
            StatRow("Hints used", "${stats.hints}")
            StatRow("Wrong diagnoses", "${stats.wrongDiagnoses}")
            // Same words as Profile: days played and the best streak, with proper singular/plural.
            StatRow("Daily jobs played", if (stats.dailyDays == 1) "1 day" else "${stats.dailyDays} days")
            StatRow("Best daily streak", if (stats.bestRun == 1) "1 day" else "${stats.bestRun} days")
            Text("Kept only on this device. Nothing is sent anywhere.", color = Palette.Muted, fontSize = 12.sp, lineHeight = 16.sp)
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button, onClickLabel = "Reset all progress") { confirmReset = true },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SolarIcon(IconKind.Close, Palette.Coral, 16.dp)
                Text("Reset all progress", color = Palette.Coral, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
        }
        Section(stringResource(R.string.settings_section_about), IconKind.Info) {
            LinkRow("About ${stringResource(R.string.app_name)}", onOpenAbout)
            LinkRow("Privacy policy", onOpenPrivacy)
            LinkRow("Terms of use", onOpenTerms)
            StatRow("Version", versionName)
        }
        Text(
            stringResource(R.string.about_notice_body),
            color = Palette.Muted, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 4.dp, start = 4.dp, end = 4.dp),
        )
    }
    if (confirmReset) AlertDialog(
        onDismissRequest = { confirmReset = false },
        containerColor = Palette.Card,
        title = { Text("Reset all progress?", color = Palette.Text, fontWeight = FontWeight.Bold) },
        text = {
            Text(
                "This deletes every callout's progress, score and badge, and your daily job record, on this device. Settings are kept. It cannot be undone.",
                color = Palette.Muted, fontSize = 14.sp, lineHeight = 20.sp,
            )
        },
        confirmButton = { TextButton({ confirmReset = false; onReset() }) { Text("Reset progress", color = Palette.Coral, fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton({ confirmReset = false }) { Text("Keep progress", color = Palette.Text) } },
    )
}

/** About: brand, version, what the game is, and links to the legal pages and acknowledgements. */
@Composable
fun AboutScreen(
    versionName: String, versionCode: Long, scroll: ScrollState,
    caseCount: Int, chapterCount: Int,
    onOpenPrivacy: () -> Unit, onOpenTerms: () -> Unit, onOpenAcknowledgements: () -> Unit, onBack: () -> Unit,
) {
    SolarScreen(stringResource(R.string.about_title), onBack, scroll = scroll) {
        Column(
            Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Emblem(120)
            Spacer(Modifier.height(6.dp))
            Text(stringResource(R.string.app_name), color = Color.White, fontSize = 24.sp, lineHeight = 29.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center)
            Text(
                stringResource(R.string.about_version, versionName) + " · " + stringResource(R.string.about_build, versionCode.toString()),
                color = Palette.Muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
            )
        }
        Panel {
            Text(
                "Solar & Battery Fault Detective turns home solar and battery callouts into evidence puzzles. Inspect a virtual house, " +
                    "take simulated readings, prove a diagnosis, make it safe, apply a symbolic fix and verify the result.",
                color = Color.White.copy(alpha = 0.9f), fontSize = 14.sp, lineHeight = 20.sp,
            )
        }
        // Three scannable facts instead of a paragraph listing every case name; the count comes from the bundled catalog.
        Column(Modifier.fillMaxWidth().panel(Radius.Large).padding(horizontal = 14.dp, vertical = 6.dp)) {
            AboutFact(IconKind.Notebook, "$caseCount cases in $chapterCount chapters", "Each one a home solar or battery callout")
            Hairline()
            AboutFact(IconKind.Lock, "Fully offline", "No account, no ads, no data leaves the phone")
            Hairline()
            AboutFact(IconKind.Info, "Everything is simulated", "Virtual readings, safe states and repairs only")
        }
        Column(Modifier.fillMaxWidth().panel(Radius.Large).padding(vertical = 4.dp)) {
            AboutRow("Privacy policy", IconKind.Lock, onOpenPrivacy)
            Hairline()
            AboutRow("Terms of use", IconKind.Notebook, onOpenTerms)
            Hairline()
            AboutRow("Acknowledgements", IconKind.Check, onOpenAcknowledgements)
        }
        Text(
            stringResource(R.string.about_notice_body) + "\n© 2026 Solar & Battery Fault Detective.",
            color = Palette.Muted, fontSize = 13.sp, lineHeight = 19.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Renders a bundled Markdown file from assets/legal: `#`/`##` headings, `-` bullets and `**bold**`. */
@Composable
fun LegalDocumentScreen(title: String, resource: String, scroll: ScrollState, onBack: () -> Unit) {
    val context = LocalContext.current
    val blocks = remember(resource) { LegalDocument.blocks(LegalDocument.load(context, resource)) }
    SolarScreen(title, onBack, scroll = scroll) {
        // The top bar already names the document, so a matching first heading is not repeated.
        blocks.filterIndexed { i, b -> !(i == 0 && b is LegalDocument.Block.Heading && b.level == 1 && b.text.equals(title, ignoreCase = true)) }.forEach { b ->
            when (b) {
                is LegalDocument.Block.Heading -> Text(
                    b.text, color = if (b.level == 1) Color.White else Palette.Gold,
                    fontSize = if (b.level == 1) 24.sp else 17.sp, lineHeight = if (b.level == 1) 29.sp else 22.sp, fontWeight = FontWeight.Black,
                    modifier = Modifier.padding(top = if (b.level == 1) 0.dp else 8.dp).semantics { heading() },
                )
                is LegalDocument.Block.Bullet -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("•", color = Palette.SolarBlue, fontSize = 15.sp, lineHeight = 22.sp)
                    Text(b.text, color = Color.White.copy(alpha = 0.9f), fontSize = 15.sp, lineHeight = 22.sp, modifier = Modifier.weight(1f))
                }
                is LegalDocument.Block.Paragraph -> Text(b.text, color = Color.White.copy(alpha = 0.9f), fontSize = 15.sp, lineHeight = 22.sp)
            }
        }
    }
}

/** Open-source libraries and content credits. */
@Composable
fun AcknowledgementsScreen(scroll: ScrollState, onBack: () -> Unit) {
    val items = listOf(
        "AndroidX and Jetpack Compose" to "The Android Open Source Project. Apache License 2.0.",
        "Material 3 for Compose" to "The Android Open Source Project. Apache License 2.0.",
        "Kotlin and kotlinx.serialization" to "JetBrains s.r.o. and contributors. Apache License 2.0.",
        "IBM Plex Sans and IBM Plex Mono" to "Copyright IBM Corp. SIL Open Font License 1.1. Bundled offline; notice in assets/legal/IBMPlex-OFL.txt.",
        "Barlow Semi Condensed" to "Copyright The Barlow Project Authors. SIL Open Font License 1.1. Bundled offline; notice in assets/legal/BarlowSemiCondensed-OFL.txt.",
        "Artwork" to "House scenes, tools, equipment, badges and medals were made for this game.",
        "Simulation" to "All systems, readings and device behaviours are fictional and simplified for learning. They describe no real product.",
    )
    SolarScreen("Acknowledgements", onBack, scroll = scroll) {
        items.forEach { (title, detail) ->
            Panel {
                Text(title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text(detail, color = Palette.Muted, fontSize = 13.sp, lineHeight = 18.sp)
            }
        }
    }
}

object LegalDocument {
    sealed interface Block {
        data class Heading(val text: String, val level: Int) : Block
        data class Bullet(val text: AnnotatedString) : Block
        data class Paragraph(val text: AnnotatedString) : Block
    }

    fun load(context: Context, resource: String): String =
        runCatching { context.assets.open("legal/$resource.md").bufferedReader().use { it.readText() } }.getOrDefault("")

    fun blocks(text: String): List<Block> = text.lines().mapNotNull { line ->
        val t = line.trim()
        when {
            t.isEmpty() -> null
            t.startsWith("## ") -> Block.Heading(t.drop(3), 2)
            t.startsWith("# ") -> Block.Heading(t.drop(2), 1)
            t.startsWith("- ") -> Block.Bullet(inline(t.drop(2)))
            else -> Block.Paragraph(inline(t))
        }
    }

    private val bold = Regex("""\*\*(.+?)\*\*""")

    fun inline(source: String): AnnotatedString = buildAnnotatedString {
        var i = 0
        for (m in bold.findAll(source)) {
            append(source.substring(i, m.range.first))
            withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = Color.White)) { append(m.groupValues[1]) }
            i = m.range.last + 1
        }
        append(source.substring(i))
    }
}

@Composable
private fun Section(title: String, icon: IconKind, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            Modifier.padding(start = 4.dp, top = 6.dp).semantics(mergeDescendants = true) { heading() },
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            SolarIcon(icon, Palette.Gold, 13.dp)
            Text(title.uppercase(), color = Palette.Gold, fontSize = 12.sp, fontWeight = FontWeight.Black, letterSpacing = 1.2.sp)
        }
        Panel(spacing = 14.dp, content = content)
    }
}

@Composable
private fun Panel(spacing: androidx.compose.ui.unit.Dp = 8.dp, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().panel(Radius.Large).padding(14.dp), verticalArrangement = Arrangement.spacedBy(spacing), content = content)
}

@Composable
private fun Hairline() {
    Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp).height(1.dp).background(Palette.LineSoft))
}

/** Whole row toggles (48dp+ target, Switch role, state spoken by the platform); the Switch is a visual only. */
@Composable
private fun SwitchRow(title: String, hint: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(value = checked, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = Color.White, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold)
            Text(hint, color = Palette.Muted, fontSize = 12.sp, lineHeight = 16.sp)
        }
        Switch(
            checked = checked, onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White, checkedTrackColor = Palette.Good, checkedBorderColor = Palette.Good,
                uncheckedThumbColor = Color.White, uncheckedTrackColor = Color.White.copy(alpha = 0.16f), uncheckedBorderColor = Color.Transparent,
            ),
        )
    }
}

@Composable
private fun LinkRow(title: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        SolarIcon(IconKind.Chevron, Palette.Muted, 14.dp)
    }
}

@Composable
private fun AboutRow(title: String, icon: IconKind, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.width(24.dp), contentAlignment = Alignment.Center) { SolarIcon(icon, Palette.Gold, 16.dp) }
        Text(title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        SolarIcon(IconKind.Chevron, Palette.Muted, 14.dp)
    }
}

@Composable
private fun AboutFact(icon: IconKind, title: String, detail: String) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 10.dp).semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.width(24.dp).height(20.dp), contentAlignment = Alignment.Center) { SolarIcon(icon, Palette.Gold, 16.dp) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = Color.White, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold)
            Text(detail, color = Palette.Muted, fontSize = 13.sp, lineHeight = 18.sp)
        }
    }
}

@Composable
private fun StatRow(title: String, value: String) {
    // Large text: label over value, so neither side is squeezed.
    if (androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.3f) {
        Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
            Text(title, color = Palette.Muted, fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold)
            Text(value, color = Color.White, fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold)
        }
        return
    }
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, color = Palette.Muted, fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.weight(1f))
        Text(value, color = Color.White, fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.End)
    }
}
