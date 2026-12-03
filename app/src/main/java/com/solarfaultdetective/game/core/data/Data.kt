package com.solarfaultdetective.game.core.data

import android.content.Context
import android.util.AtomicFile
import com.solarfaultdetective.game.core.engine.CaseDef
import com.solarfaultdetective.game.core.engine.MissionState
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
    )

    fun loadAll(context: Context): List<CaseDef> = FILES.map { path ->
        context.assets.open(path).use { json.decodeFromString(CaseDef.serializer(), it.readBytes().decodeToString()) }
    }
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
 */
object SnapshotCodec {
    const val VERSION = 2

    fun encode(p: SavedProgress): String =
        json.encodeToString(SnapshotV2.serializer(), SnapshotV2(VERSION, p.activeCaseId, p.states))

    /** Returns null when the text is corrupt or from an unknown version. */
    fun decode(text: String): SavedProgress? = try {
        when (json.parseToJsonElement(text).jsonObject["version"]?.jsonPrimitive?.int) {
            1 -> json.decodeFromString(SnapshotV1.serializer(), text).let {
                SavedProgress(it.caseId, mapOf(it.caseId to migrateV1(it.state)))
            }
            VERSION -> json.decodeFromString(SnapshotV2.serializer(), text).let { SavedProgress(it.activeCaseId, it.cases) }
            else -> null
        }
    } catch (e: Exception) {
        null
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

    /** Returns null when missing, corrupt, or from an unknown version. */
    fun load(): SavedProgress? = try {
        SnapshotCodec.decode(file.readFully().decodeToString())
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
