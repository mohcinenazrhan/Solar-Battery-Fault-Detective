package com.solarfaultdetective.game.core.engine

import kotlinx.serialization.Serializable

/** Telemetry as the player sees it. Always derived from [SimView]; never authored. */
@Serializable
data class Telemetry(
    val pvVoltageV: Int,
    val pvPowerW: Int,
    val loadW: Int,
    val socPercent: Double,
    val inverterStatus: String,
    val gridConnected: Boolean,
    val bmsAllowsCharging: Boolean,
    val batteryChargeW: Int = 0,
    /** Case-specific state readouts; blank/negative means the case does not model them. */
    val exportW: Int = 0,
    val feedAgeText: String = "",
    val gatewayLoadW: Int = -1,
    val profileText: String = "",
    /** Case-specific context inputs; null means the case does not model them. */
    val batteryTempC: Int? = null,
    val ambientC: Int? = null,
    val dischargeW: Int = 0,
    /** Charge stage label ("Bulk", "Taper", "Held · cold", "Idle") for cases that model it; blank otherwise. */
    val chargeStage: String = "",
    /** Ambient light of the shown sample in W/m²; negative when not modelled. */
    val lightWm2: Int = -1,
    /** Inverter AC rating in W for cases that model a power ceiling (C16); 0 otherwise. */
    val ratingW: Int = 0,
    /** What the monitoring dashboard says about the grid, for cases that model a frozen status sample (C17); blank otherwise. */
    val feedStatusText: String = "",
    /** Signed grid flow (+ export, − import) at the local meter and on the dashboard, for direction cases (C18); null otherwise. */
    val gridFlowW: Int? = null,
    val dashGridW: Int? = null,
    /** Who holds charge when a configured or stale limit (not the pack) does it; blank when the pack itself decides. */
    val holdNote: String = "",
)

const val HOLD_SITE_LIMIT = "SITE_LIMIT"
const val HOLD_STALE_LIMIT = "STALE_LIMIT"

/** The single injected fault of a callout. Resolved only by the matching symbolic repair. */
@Serializable
enum class FaultKind {
    PATH_OPEN, CONTROLLER_HOLD, NONE, STALE_FEED, PROFILE_MISMATCH, SENSOR_BIAS,
    /** The dashboard's grid channel reports export and import with the sign swapped; the local meter is right (C18). */
    SIGN_INVERTED,
    /** One inverter input's string is open before the inverter: no voltage, no current on that input (C19). */
    INPUT_OPEN,
    /** The inverter's AC cable adds too much voltage rise while exporting, so its terminals reach the trip limit (C20). */
    VOLTAGE_RISE,
    /** Damaged DC insulation lets moisture pull the array's insulation reading below the inverter's start limit (C21). */
    INSULATION_LOW,
}

/** One historical production sample: a day/time label, the ambient light then, and the PV output then. */
@Serializable
data class TracePoint(val label: String, val lightWm2: Int, val pvPowerW: Int)

/** A row of the generation trace as the player sees it. [low] means output below what that light normally gives. */
data class TraceRow(val label: String, val lightWm2: Int, val pvPowerW: Int, val low: Boolean, val current: Boolean)

/** Ambient condition of the inspected sample. Observation cases are DAY after the comparison sample. */
@Serializable
enum class SimCondition { DAY, NIGHT, SHADE }

/** How a case ends: a symbolic service repair (C03), or an observation outcome that needs no repair. */
@Serializable
enum class Resolution { SAFE_SERVICE, EXPECTED, CONTEXT }

/**
 * Authored simulation inputs. Every displayed number is computed from these plus [MissionState].
 * The optional fields describe a before sample and a comparison ("after") sample; a negative after value means unchanged.
 */
@Serializable
data class SimParams(
    val pvVoltageV: Int,
    val pvPowerW: Int,
    val loadW: Int,
    val socPercent: Double,
    val batteryCapacityWh: Int,
    val sampleMinutes: Int,
    val fault: FaultKind = FaultKind.NONE,
    val gridConnected: Boolean = true,
    val condition: SimCondition = SimCondition.DAY,
    val irradianceWm2: Int = 0,
    val afterIrradianceWm2: Int = -1,
    val afterPvPowerW: Int = -1,
    val afterPvVoltageV: Int = -1,
    val timeLabel: String = "",
    val afterTimeLabel: String = "",
    /** Comparison-sample house load; negative means unchanged. */
    val afterLoadW: Int = -1,
    /** Comparison-sample grid state; null means unchanged. Models a virtual utility restoration. */
    val afterGridConnected: Boolean? = null,
    /** STALE_FEED: the older gateway snapshot (age in minutes, the load it still shows). */
    val staleAgeMin: Int = 0,
    val staleLoadW: Int = -1,
    /** PROFILE_MISMATCH: the virtual control profile currently loaded versus the commissioned one. */
    val profileLoaded: String = "",
    val profileCommissioned: String = "",
    /** Virtual battery/ambient temperatures (°C) for the inspected and comparison samples; null = not modelled / unchanged. */
    val batteryTempC: Int? = null,
    val afterBatteryTempC: Int? = null,
    val ambientC: Int? = null,
    val afterAmbientC: Int? = null,
    /** Fictional lowest battery temperature at which the model allows charging; null = no temperature protection. */
    val chargeMinTempC: Int? = null,
    /** Comparison-sample starting state of charge; negative means unchanged. */
    val afterSocPercent: Double = -1.0,
    /**
     * From this SOC upward this virtual pack's charge limit falls smoothly from [batteryMaxChargeW] to a small tail, and to 0 W
     * at 100% (an SOC-based stand-in for a real charger's constant-voltage finish); negative disables the taper.
     */
    val taperStartPercent: Double = -1.0,
    /** The battery's own power ratings (W): it never takes or gives more, whatever the surplus or shortfall. */
    val batteryMaxChargeW: Int = 5000,
    val batteryMaxDischargeW: Int = 5000,
    /**
     * True when the inverter has a backup output that keeps (some) house circuits running without the grid. Without one,
     * anti-islanding stops all solar and battery flow while the utility is gone, and the house is dark.
     */
    val backupCircuit: Boolean = false,
    /** When true the battery supplies any shortfall even in a DAY sample (a heavy house load). */
    val batteryCoversLoad: Boolean = false,
    /** Earlier production samples at a steady light; a recurring low at one time of day is a localized shadow. */
    val trace: List<TracePoint> = emptyList(),
    /** SENSOR_BIAS: how far above the true load the fresh gateway feed reads while the source sensor is biased. */
    val sensorBiasW: Int = 0,
    /**
     * SENSOR_BIAS: when above 0 the fresh feed reads the true load times this percentage (200 = double), the way a real
     * monitoring input does when it is set for a different clamp rating than the clamp fitted. Takes precedence over [sensorBiasW].
     */
    val sensorScalePercent: Int = 0,
    /**
     * CONTROLLER_HOLD only: where the 0 A charge limit comes from. Blank = the battery's own controller holds charge.
     * [HOLD_SITE_LIMIT] = the pack permits charging but the site's configured charge limit is 0 A (C03B);
     * [HOLD_STALE_LIMIT] = the pack permits charging but the inverter keeps a stale 0 A limit from the link (C15).
     */
    val holdSource: String = "",
    /** Service cases only: the verification window is also a clear (comparison) sample, so after-values apply once it has run. */
    val clearAfterRepair: Boolean = false,
    /** Inverter AC rating (W). Above it the model holds output flat however much light there is (C16); 0 = not modelled. */
    val inverterRatingW: Int = 0,
    /** STALE_FEED: the grid state recorded in the frozen dashboard sample; null when the case does not model it (C17). */
    val staleGridConnected: Boolean? = null,
    /** INPUT_OPEN: share of the array (percent) wired to the second inverter input; 0 = inputs not modelled (C19). */
    val openInputPercent: Int = 0,
    /** VOLTAGE_RISE (C20): grid voltage at the meter, the AC cable's rise at full export as found and after the repair, and the inverter's trip limit (10-minute average at its terminals); 0 = not modelled. */
    val gridVoltageV: Int = 0,
    val cableRiseV: Int = 0,
    val fixedRiseV: Int = 0,
    val tripVoltageV: Int = 0,
    /** INSULATION_LOW (C21): the array's insulation reading as found and after the repair, and the inverter's start limit (kΩ); 0 = not modelled. */
    val isoKohm: Int = 0,
    val fixedIsoKohm: Int = 0,
    val isoLimitKohm: Int = 0,
)

/**
 * How the case's situation shows up at real homes: shown on the debrief once the case is solved, so it never hints at the
 * answer. It describes patterns and who deals with them, never a procedure.
 */
@Serializable
data class RealWorld(
    val headline: String,
    val text: String,
    /** Tell-tale signs an owner or technician sees at a real installation. */
    val signs: List<String> = emptyList(),
    /** Who normally deals with it: nobody, the owner, the installer or the utility. */
    val handledBy: String = "",
    /** Photograph resource name (drawable-nodpi); blank or missing art shows the card without a picture. */
    val art: String = "",
)

/** The one case-specific action that closes an observation case's diagnosis (no safe state, no repair). */
@Serializable
data class ConfirmAction(val label: String, val detail: String, val resultText: String)

/** An authored guided inspection step: a real (hotspot, tool) pair that yields a required clue. */
@Serializable
data class GuideStepDef(
    val hotspot: String, val tool: String, val question: String, val cta: String, val nextLabel: String, val meaning: String,
)

@Serializable data class Hotspot(val id: String, val label: String, val x: Float, val y: Float)
@Serializable data class ToolDef(val id: String, val label: String, val drawable: String)
@Serializable data class ClueDef(val id: String, val label: String, val required: Boolean)

/** [text] may contain simulation tokens such as {pvKw} or {chargeW}; see [SimView.fill]. */
@Serializable
data class Observation(
    val id: String, val hotspot: String, val tool: String,
    val title: String, val text: String, val clue: String? = null,
)

@Serializable
data class Hypothesis(val id: String, val label: String, val correct: Boolean, val feedback: String)

/** A symbolic repair option. It resolves the simulation only when [fixes] equals the case's fault. */
@Serializable
data class RepairOption(
    val id: String, val label: String, val detail: String,
    val fixes: FaultKind, val appliedText: String, val wrongText: String,
)

@Serializable
enum class CheckRole { REQUIRED, SUPPORTING, WEAK }

/** A verification measurement the player may choose. Values are computed from the simulation. */
@Serializable
data class CheckDef(val id: String, val label: String, val detail: String, val role: CheckRole, val why: String = "")

@Serializable
data class CaseDef(
    val schemaVersion: Int,
    val id: String,
    /** Neutral label such as "Callout A". Must not hint at the cause. */
    val callout: String,
    val title: String,
    val briefing: String,
    val sim: SimParams,
    /** Clue id that reports battery charge permission; gates the BMS row of the HUD. */
    val permissionClue: String = "",
    /** The single clue that most directly proves the diagnosis (daily job principle round). Blank: first required clue. */
    val proofClue: String = "",
    val requiredClues: List<String>,
    val clues: List<ClueDef>,
    val hotspots: List<Hotspot>,
    val tools: List<ToolDef>,
    val observations: List<Observation>,
    val fallbackObservation: String,
    val hypotheses: List<Hypothesis>,
    val safeStateText: String,
    val repairs: List<RepairOption>,
    val checks: List<CheckDef>,
    val debrief: String,
    val disclaimer: String,
    /** The real-life pattern behind the case, shown on the debrief. */
    val realWorld: RealWorld? = null,
    /** True for the guided callout: the guide starts on. Practice callouts start with it off. */
    val guidedDefault: Boolean = false,
    /** Scene artwork resource shown while inspecting; blank uses the default daylight house. */
    val scene: String = "",
    /** Artwork once the comparison sample has run; blank returns to the default daylight house. */
    val afterScene: String = "",
    /** Neutral compact symptom line; blank falls back to the battery-level symptom. */
    val symptom: String = "",
    /** The plain-language question the diagnosis answers. */
    val question: String = "What is stopping the battery from charging?",
    val resolution: Resolution = Resolution.SAFE_SERVICE,
    /** Required for EXPECTED and CONTEXT cases: the single action that closes the diagnosis. */
    val confirm: ConfirmAction? = null,
    /** What the verification step is asked to prove; blank uses the service-repair wording. */
    val verifyHint: String = "",
    /** Debrief headline; blank means "CASE SOLVED". */
    val outcomeLabel: String = "",
    /** Authored guide steps; empty uses the original C03 plan. */
    val guide: List<GuideStepDef> = emptyList(),
    /** Context readout keys shown under the telemetry strip (see ContextReadout); empty shows none. */
    val readout: List<String> = emptyList(),
    /** When non-blank the generation trace is shown once this clue is found (or after diagnosis); blank means no trace. */
    val traceClue: String = "",
    /** Optional learn-by-doing field bench. On fresh runs its clue can only be recorded by playing the bench. */
    val field: FieldDef? = null,
) {
    /** Title without the case-number prefix, e.g. "Battery Not Charging". */
    val shortTitle: String get() = title.substringAfter("· ", title)

    val isService: Boolean get() = resolution == Resolution.SAFE_SERVICE

    /** "C03" plus the callout label when there is one. */
    val label: String get() = id + if (callout.isBlank()) "" else " · $callout"
}

enum class Phase { BRIEFING, INSPECT, DIAGNOSED, SAFE, REPAIRED, DEBRIEF }

/** [role] is a [CheckRole] name, or empty for readings saved by the original single-case build. */
@Serializable
data class Reading(val label: String, val before: String, val after: String, val ok: Boolean, val role: String = "")

@Serializable
data class Verification(
    val readings: List<Reading>,
    val passed: Boolean,
    val checks: List<String> = emptyList(),
    val minutes: Int = 0,
)

/**
 * Everything the player has done in one case. All fields added after snapshot v1 have defaults so
 * old saves decode unchanged; see SnapshotCodec for the version-aware migration.
 */
@Serializable
data class MissionState(
    val phase: Phase = Phase.BRIEFING,
    val observations: List<String> = emptyList(),
    val duplicateTaps: Int = 0,
    val wrongGuesses: List<String> = emptyList(),
    val feedback: String = "",
    val verification: Verification? = null,
    val bestScore: Int = 0,
    /** Repair option ids tried against the wrong fault. */
    val wrongRepairs: List<String> = emptyList(),
    /** Verification checks the player has ticked. Persisted so the sheet resumes exactly. */
    val selectedChecks: List<String> = emptyList(),
    /** Virtual minutes elapsed in the single sample window. 0 until the window has run. */
    val sampleMinutes: Int = 0,
    /** Distinct insufficient check sets already tried (keys), used to dedupe efficiency penalties. */
    val incompleteAttempts: List<String> = emptyList(),
    /** Set by migration for v1 saves that already passed the old evidence gate, so score is not reduced. */
    val evidenceCredit: Boolean = false,
    /** Hint ladder: what the current hint is about (a clue id, or "DIAGNOSE"), how far it has escalated (1-3), and its text. */
    val hintTarget: String = "",
    val hintLevel: Int = 0,
    val hintText: String = "",
    /** Hint steps revealed in this run; each costs one efficiency point (at most five in total). */
    val hintsUsed: Int = 0,
    /** Distinct [RunBadge] names ever earned on this callout. Kept through replay and return home, like [bestScore]. */
    val badges: List<String> = emptyList(),
    /**
     * True for runs started by this build on a case with a field bench: the bench's clue then comes only from the bench,
     * never from a one-tap observation. False for older saves, which keep the evidence they already earned.
     */
    val fieldGated: Boolean = false,
    /** Current bench setting: loads paused in the model (load bench), or the one selected time slot / load level. */
    val fieldSetting: List<String> = emptyList(),
    /** Bench readings the player logged, as sample keys (see [Field.key]); deduplicated, oldest dropped past the cap. */
    val fieldSamples: List<String> = emptyList(),
    /** Clues recorded from the bench. */
    val fieldClues: List<String> = emptyList(),
    /** The comparison text recorded with the bench clue, kept for the notebook and evidence recap. */
    val fieldRecord: String = "",
    /** True once the logged readings made a valid comparison on a bench that asks for an interpretation; cleared when readings change. */
    val fieldAsk: Boolean = false,
    /** Wrong interpretations chosen on the bench, deduplicated; each costs one efficiency point like a wrong diagnosis. */
    val fieldWrong: List<String> = emptyList(),
)

sealed interface Intent {
    data object Start : Intent
    data class Inspect(val hotspot: String, val tool: String) : Intent
    data class SubmitHypothesis(val id: String) : Intent
    data object EnterSafeState : Intent
    data class Repair(val optionId: String) : Intent
    /** Observation cases only: accept the case's confirmation/context action after the correct diagnosis. */
    data object ConfirmResolution : Intent
    /** Inspection only: reveal the next step of the hint ladder (nudge, then direction, then explanation). */
    data object RequestHint : Intent
    data class ToggleCheck(val checkId: String) : Intent
    data object RunVerification : Intent
    /** Field bench (inspection only): pause/resume a modelled load, or select a time slot / load level. */
    data class FieldAdjust(val id: String) : Intent
    /**
     * Profile mat: put a card in the Commissioned or Loaded now slot ([Field.SLOT_COMMISSIONED] / [Field.SLOT_LOADED]), or back on the tray ([Field.TRAY]).
     * Charge recorder: capture the level with that point id into slot A or B ([Field.SLOT_A] / [Field.SLOT_B]), or empty its slot ([Field.TRAY]).
     */
    data class FieldPlace(val cardId: String, val slotId: String) : Intent
    /** Field bench: log a reading at the current setting. */
    data object FieldLog : Intent
    /** Field bench: record the clue, accepted only when the logged readings make a meaningful comparison. */
    data object FieldRecord : Intent
    /** Field bench: choose what a valid comparison shows. The clue is recorded only for the reading the samples support. */
    data class FieldInterpret(val id: String) : Intent
    /** Field bench: clear logged readings (recorded clues stay). */
    data object FieldClear : Intent
    data object Replay : Intent
    data object ReturnHome : Intent
}

enum class Reject {
    WRONG_PHASE, EVIDENCE_REQUIRED, SAFETY_GATE, UNKNOWN_ID, VERIFICATION_FAILED,
    REPAIR_MISMATCH, VERIFICATION_INCOMPLETE, NOT_APPLICABLE, INCONCLUSIVE,
    /** A bench comparison was read the wrong way. */
    MISREAD,
}

sealed interface Outcome {
    data object Accepted : Outcome
    data class Rejected(val reason: Reject) : Outcome
}

data class Step(val state: MissionState, val outcome: Outcome)
