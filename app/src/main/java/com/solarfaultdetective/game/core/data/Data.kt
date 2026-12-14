package com.solarfaultdetective.game.core.data

import android.content.Context
import android.util.AtomicFile
import com.solarfaultdetective.game.core.engine.CaseDef
import com.solarfaultdetective.game.core.engine.Field
import com.solarfaultdetective.game.core.engine.MissionState
import com.solarfaultdetective.game.core.engine.ModelRefresh
import com.solarfaultdetective.game.core.engine.Phase
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.io.IOException

private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

object ScenarioLoader {
    /**
     * Cases in display order. The first entry is the default on a fresh install; players with a save keep the case they
     * had open. C03 and C03B keep their original ids and files so existing saves resume unchanged.
     */
    val FILES = listOf(
        "content/c01_no_sun_no_solar.json", "content/c02_the_shaded_roof.json",
        "content/c03_battery_not_charging.json", "content/c03b_battery_not_charging.json",
        "content/c04_sensor_gone_silent.json", "content/c05_the_inverter_warning.json", "content/c06_grid_not_available.json",
        "content/c07_cold_battery_morning.json", "content/c08_battery_nearly_full.json", "content/c09_unexpected_house_load.json",
        "content/c10_the_hidden_shade.json", "content/c11_conflicting_readings.json", "content/c12_the_double_clue.json",
        "content/c13_the_evening_drain.json", "content/c14_after_the_service_visit.json", "content/c15_the_hold_that_stayed.json",
        // Added after the original fifteen: appended so every earlier index, default and save keeps its place.
        "content/c16_flat_at_noon.json", "content/c17_back_online_still_dark.json", "content/c18_the_reversed_reading.json",
        "content/c19_one_input_dead.json", "content/c20_noon_dropouts.json", "content/c21_damp_mornings.json",
    )

    fun loadAll(context: Context): List<CaseDef> = loadWith { path -> context.assets.open(path).use { it.readBytes().decodeToString() } }

    /** Reads every bundled file through [read] and parses (and validates) each one. */
    fun loadWith(read: (String) -> String): List<CaseDef> = FILES.map { parse(read(it)) }

    /** Decodes one bundled case and checks the authored invariants its bench depends on. */
    fun parse(text: String): CaseDef = json.decodeFromString(CaseDef.serializer(), text).also { Field.validate(it) }
}

/** Progress for every callout plus which one is open. */
data class SavedProgress(val activeCaseId: String, val states: Map<String, MissionState>)

@Serializable
private data class SnapshotV1(val version: Int, val caseId: String, val state: MissionState)

@Serializable
private data class SnapshotV2(val version: Int = SnapshotCodec.VERSION, val activeCaseId: String, val cases: Map<String, MissionState>)

/**
 * Version-aware snapshot encoding (pure, unit-testable).
 *  - v1: single case, `{version, caseId, state}`. Migrated to a one-entry v2 map under the same id.
 *  - v2: `{version, activeCaseId, cases:{id:state}}`.
 *  - v3: same shape as v2, written by the energy model with conversion losses, battery ratings and a gradual taper.
 *    v1/v2 saves have their measurements refreshed to that model on load when the cases are given (see [ModelRefresh]).
 */
object SnapshotCodec {
    const val VERSION = 5
    /** Versions 2 to 4 share the current shape; their measurements come from older models and are re-read on load. */
    private val SAME_SHAPE = setOf(2, 3, 4)

    fun encode(p: SavedProgress): String =
        json.encodeToString(SnapshotV2.serializer(), SnapshotV2(VERSION, p.activeCaseId, p.states))

    /**
     * Returns null when the text is corrupt or from an unknown version. With [cases], a save from before v5 has its saved
     * measurements re-read from the current model; without them (or for a case no longer bundled) states load as saved.
     */
    fun decode(text: String, cases: List<CaseDef> = emptyList()): SavedProgress? = try {
        val version = json.parseToJsonElement(text).jsonObject["version"]?.jsonPrimitive?.int
        val p = when (version) {
            1 -> json.decodeFromString(SnapshotV1.serializer(), text).let {
                SavedProgress(it.caseId, mapOf(it.caseId to migrateV1(it.state)))
            }
            in SAME_SHAPE, VERSION -> json.decodeFromString(SnapshotV2.serializer(), text).let { SavedProgress(it.activeCaseId, it.cases) }
            else -> null
        }
        if (p != null && version != VERSION) refresh(p, cases) else p
    } catch (e: Exception) {
        null
    }

    /** Re-reads every saved measurement from the current model (saves from before the current version). */
    fun refresh(p: SavedProgress, cases: List<CaseDef>): SavedProgress {
        val byId = cases.associateBy { it.id }
        return p.copy(states = p.states.mapValues { (id, s) -> byId[id]?.let { ModelRefresh.refresh(it, s) } ?: s })
    }

    /**
     * v1 never required the battery-permission clue. A save that already passed the old evidence gate keeps
     * full evidence credit so its score and best score do not drop. Every other field carries over:
     * a legacy SAFE save still needs the explicit repair, a legacy REPAIRED save still needs player-chosen
     * verification, and a legacy DEBRIEF save keeps its recorded before/after readings.
     */
    fun migrateV1(s: MissionState): MissionState =
        if (s.phase >= Phase.DIAGNOSED) s.copy(evidenceCredit = true) else s
}

class SnapshotStore(dir: File) {
    private val file = AtomicFile(File(dir, "mission_snapshot.json"))

    /** Returns false on failure; AtomicFile then leaves the previous snapshot intact. */
    fun save(p: SavedProgress): Boolean {
        val out = try { file.startWrite() } catch (e: IOException) { return false }
        return try {
            out.write(SnapshotCodec.encode(p).toByteArray())
            file.finishWrite(out)
            true
        } catch (e: Exception) {
            file.failWrite(out)
            false
        }
    }

    /** Returns null when missing, corrupt, or from an unknown version. Older saves are refreshed against [cases]. */
    fun load(cases: List<CaseDef> = emptyList()): SavedProgress? = try {
        SnapshotCodec.decode(file.readFully().decodeToString(), cases)
    } catch (e: Exception) {
        null
    }
}

/** Daily drill record in its own atomic file, so a drill can never corrupt or change callout progress. */
class DrillStore(dir: File) {
    private val file = AtomicFile(File(dir, "drill_record.json"))

    fun save(r: com.solarfaultdetective.game.core.engine.DrillRecord): Boolean {
        val out = try { file.startWrite() } catch (e: IOException) { return false }
        return try {
            out.write(json.encodeToString(com.solarfaultdetective.game.core.engine.DrillRecord.serializer(), r).toByteArray())
            file.finishWrite(out)
            true
        } catch (e: Exception) {
            file.failWrite(out)
            false
        }
    }

    /** A missing or unreadable file starts a fresh record. */
    fun load(): com.solarfaultdetective.game.core.engine.DrillRecord = try {
        json.decodeFromString(com.solarfaultdetective.game.core.engine.DrillRecord.serializer(), file.readFully().decodeToString())
    } catch (e: Exception) {
        com.solarfaultdetective.game.core.engine.DrillRecord()
    }
}
