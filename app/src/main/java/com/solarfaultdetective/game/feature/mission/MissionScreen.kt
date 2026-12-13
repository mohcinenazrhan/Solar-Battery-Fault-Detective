package com.solarfaultdetective.game.feature.mission

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.background
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.solarfaultdetective.game.core.engine.*
import com.solarfaultdetective.game.designsystem.GhostButton
import com.solarfaultdetective.game.designsystem.Palette
import com.solarfaultdetective.game.designsystem.SolarSheet

private sealed interface Overlay {
    data object None : Overlay
    data class Finding(val probe: Probe) : Overlay
    data object Notebook : Overlay
    data object Components : Overlay
    data object Choice : Overlay
    data object Repair : Overlay
    data object Verify : Overlay
    data object SystemInfo : Overlay
    data object Pause : Overlay
    data object Hint : Overlay
    data object Field : Overlay
}

/**
 * One-screen HUD: top bar + progress, scene, telemetry strip, tools (or stage panel), bottom CTA.
 * The middle region scrolls only as a fallback on small screens / large fonts.
 */
@Composable
fun MissionScreen(case: CaseDef, state: MissionState, dispatch: (Intent) -> Unit, onExit: () -> Unit, exitLabel: String) {
    var hotspot by rememberSaveable { mutableStateOf<String?>(null) }
    var tool by rememberSaveable { mutableStateOf(case.tools.first().id) }
    var overlay by remember { mutableStateOf<Overlay>(Overlay.None) }
    var guessed by remember { mutableStateOf(false) }
    var repairTried by remember { mutableStateOf(false) }

    // Guide preference is kept per callout (SharedPreferences), so it survives pause, restart and process death.
    val prefs = LocalContext.current.getSharedPreferences("guide_prefs", Context.MODE_PRIVATE)
    var guideOn by remember { mutableStateOf(prefs.getBoolean(case.id, case.guidedDefault)) }
    fun setGuide(on: Boolean) { guideOn = on; prefs.edit().putBoolean(case.id, on).apply() }

    val inspecting = state.phase == Phase.INSPECT
    val toolLabel = case.tools.firstOrNull { it.id == tool }?.label ?: ""
    val guideStep = if (guideOn) Guide.next(case, state) else null

    fun probe(id: String, toolId: String = tool) {
        hotspot = id
        if (!inspecting) return
        val obs = case.observations.firstOrNull { it.hotspot == id && it.tool == toolId }
        val repeat = obs != null && obs.id in state.observations
        // A clue is "new" only if no earlier observation (from any equivalent tool) already provided it.
        val clue = obs?.let { Engine.clueOf(case, state, it) }
        val newClue = clue != null && clue !in Engine.cluesFound(case, state)
        overlay = Overlay.Finding(Probe(id, toolId, obs, repeat = repeat, newClue = newClue))
        dispatch(Intent.Inspect(id, toolId))
    }

    /** One tap: select the right tool and run the real Inspect intent on the right component. */
    fun guidedInspect(step: GuideStep) {
        // A bench clue is earned by playing the bench, never by a one-tap reading.
        if (step.field) { hotspot = step.hotspot; overlay = Overlay.Field; return }
        tool = step.tool
        probe(step.hotspot, step.tool)
    }

    fun onMarker(id: String) {
        val step = guideStep
        when {
            step != null && id == step.hotspot -> guidedInspect(step)
            // While guided only the recommended marker is shown; free exploration is via Hide guide or Components.
            step != null -> hotspot = id
            else -> probe(id)
        }
    }

    // Each sheet closes itself once its step is accepted.
    val shown = when {
        (overlay is Overlay.Choice || overlay is Overlay.Hint || overlay is Overlay.Field) && !inspecting -> Overlay.None
        overlay is Overlay.Repair && state.phase != Phase.SAFE -> Overlay.None
        overlay is Overlay.Verify && state.phase != Phase.REPAIRED -> Overlay.None
        else -> overlay
    }
    // System back: sheets/dialog handle their own dismissal; otherwise open pause.
    BackHandler(enabled = shown is Overlay.None) { overlay = Overlay.Pause }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        // 200% text or a short landscape window: compact phase text, and the tools + action dock scroll inline with the content
        // instead of being pinned (a pinned dock would starve the scene of height).
        val compact = maxHeight < 480.dp || LocalDensity.current.fontScale >= 1.3f
        val sceneMax = (maxHeight - if (compact) 96.dp else 440.dp).coerceAtLeast(200.dp)
        val sceneArt = if (Sim.sampleShown(case, state)) case.afterScene else case.scene
        val tools: (@Composable () -> Unit)? =
            if (inspecting && !guideOn) ({ ToolTray(case, tool, onShowGuide = { setGuide(true) }, dock = !compact) { tool = it } }) else null
        val actions: @Composable (Modifier) -> Unit = { m ->
            MissionBottomBar(
                case, state,
                onComponents = { overlay = Overlay.Components },
                onDiagnose = { guessed = false; overlay = Overlay.Choice },
                onRepair = { repairTried = false; overlay = Overlay.Repair },
                onVerify = { overlay = Overlay.Verify },
                dispatch = dispatch,
                guideStep = guideStep, onGuided = ::guidedInspect,
                modifier = m,
            )
        }
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.padding(horizontal = 12.dp).padding(top = 2.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                MissionTopBar(case, state, onPause = { overlay = Overlay.Pause }, onNotebook = { overlay = Overlay.Notebook },
                    onHint = if (inspecting && !guideOn) ({
                        // Reopening shows the current hint for free; the sheet's own button escalates.
                        if (state.hintText.isBlank()) dispatch(Intent.RequestHint)
                        overlay = Overlay.Hint
                    }) else null)
                MissionStepper(stepsFor(case), stepIndex(case, state), compact)
            }
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp).padding(top = 4.dp, bottom = 6.dp),
                verticalArrangement = Arrangement.spacedBy(SECTION_GAP),
            ) {
                SceneCard(case, hotspot, inspecting, toolLabel, sceneMax, recommended = guideStep?.hotspot, scene = sceneArt, onSelect = ::onMarker)
                val telemetry = Engine.telemetry(case, state)
                TelemetryStrip(telemetry) { overlay = Overlay.SystemInfo }
                ContextReadout(readoutItems(case.readout, telemetry))
                TraceCard(Sim.traceRows(case, state))
                if (inspecting) {
                    if (guideOn) GuidePanel(case, state, guideStep, onHide = { setGuide(false) })
                    FieldBenchCard(case, state) { overlay = Overlay.Field }
                    EvidencePanel(case, state, guided = guideOn) { overlay = Overlay.Notebook }
                } else StagePanel(case, state)
                if (compact) {
                    tools?.invoke()
                    actions(Modifier.padding(top = 4.dp))
                }
            }
            if (!compact) {
                // Tools sit directly above the primary action, in thumb reach.
                Column(Modifier.background(Palette.Navy).padding(horizontal = 12.dp).padding(top = 6.dp, bottom = 8.dp)) {
                    tools?.invoke()
                    actions(Modifier.padding(top = 4.dp))
                }
            }
        }
    }

    when (val o = shown) {
        Overlay.None -> {}
        is Overlay.Finding -> ObservationSheet(
            case, state, o.probe,
            onClose = { overlay = Overlay.None },
            onNotebook = { overlay = Overlay.Notebook },
            onDiagnose = { guessed = false; overlay = Overlay.Choice },
            guided = guideOn,
            onField = { overlay = Overlay.Field },
        )
        Overlay.Notebook -> NotebookSheet(case, state) { overlay = Overlay.None }
        Overlay.Components -> ComponentsSheet(
            case, state, hotspot, tool, inspecting,
            onTool = { tool = it },
            onPick = { overlay = Overlay.None; probe(it) },
            onClose = { overlay = Overlay.None },
        )
        Overlay.Choice -> ChoiceSheet(
            case, state, guessed,
            onSubmit = { guessed = true; dispatch(Intent.SubmitHypothesis(it)) },
            onClose = { overlay = Overlay.None },
        )
        Overlay.Repair -> RepairSheet(
            case, state, repairTried,
            onPick = { repairTried = true; dispatch(Intent.Repair(it)) },
            onClose = { overlay = Overlay.None },
        )
        Overlay.Verify -> VerifySheet(
            case, state,
            onToggle = { dispatch(Intent.ToggleCheck(it)) },
            onRun = { dispatch(Intent.RunVerification) },
            onClose = { overlay = Overlay.None },
        )
        Overlay.SystemInfo -> SystemInfoSheet(
            Engine.telemetry(case, state),
            showBms = Engine.bmsRevealed(case, state),
            showHold = Engine.holdRevealed(case, state),
        ) { overlay = Overlay.None }
        Overlay.Hint -> SolarSheet({ overlay = Overlay.None }) {
            HintPanel(state) { dispatch(Intent.RequestHint) }
            GhostButton("Back to inspecting", Modifier.fillMaxWidth().padding(top = 8.dp), minHeight = MissionCtaHeight) { overlay = Overlay.None }
        }
        Overlay.Field -> FieldBenchSheet(case, state, dispatch, onDiagnose = { guessed = false; overlay = Overlay.Choice }) { overlay = Overlay.None }
        Overlay.Pause -> {
            val steps = stepsFor(case); val i = stepIndex(case, state)
            val step = if (i >= steps.size) "All steps done" else "Step ${i + 1} of ${steps.size} · ${steps[i]}"
            PauseDialog(
                onResume = { overlay = Overlay.None }, onSaveExit = onExit, exitLabel = exitLabel,
                caseTitle = if (case.shortTitle.isBlank()) case.label else "${case.label} · ${case.shortTitle}",
                stepLine = step, goal = goalText(case, state),
            )
        }
    }
}
