package com.solarfaultdetective.game.core.engine

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Solar Lab Pro: a block-level, virtual-only schematic workshop over the same pure model as [Lab]. The player places blocks,
 * links them, and the topology decides what can flow. It is not an installation designer: there are no terminals, ratings
 * or wiring, only five fictional blocks and logical links.
 *
 * Supported model: the hybrid inverter is the hub. Solar, battery, grid and house each reach the others only through a link
 * to the inverter. Any other link is accepted on the board but flagged as unsupported and carries nothing. With the standard
 * topology and backup off, every reading equals the simple [Lab] (the regression tests check that). With backup on, a
 * linked battery lets the inverter keep the house supplied when no grid is live (an island); spare solar it cannot store is
 * curtailed. Like the lab, Pro is unscored and never touches callout saves, score, XP, badges or the daily job.
 */
@Serializable
enum class ProBlock(val label: String, val short: String) {
    SOLAR("Solar array", "Solar"),
    INVERTER("Hybrid inverter", "Inverter"),
    BATTERY("Battery", "Battery"),
    GRID("Grid", "Grid"),
    HOUSE("House load", "House"),
}

/** An undirected logical link, stored in a canonical order so A–B and B–A are the same link. */
@Serializable
data class ProLink(val a: ProBlock, val b: ProBlock) {
    val supported: Boolean get() = (a == ProBlock.INVERTER) != (b == ProBlock.INVERTER)
    fun has(x: ProBlock) = a == x || b == x
    fun other(x: ProBlock) = if (a == x) b else a
    val label: String get() = "${a.short} – ${b.short}"

    companion object {
        fun of(x: ProBlock, y: ProBlock): ProLink {
            require(x != y) { "A block cannot link to itself" }
            return if (x.ordinal < y.ordinal) ProLink(x, y) else ProLink(y, x)
        }
        /** The four links the model routes energy through. */
        val STANDARD: Set<ProLink> = listOf(ProBlock.SOLAR, ProBlock.BATTERY, ProBlock.GRID, ProBlock.HOUSE).map { of(it, ProBlock.INVERTER) }.toSet()
    }
}

/** Build edits the board; Test steps time with the board locked. */
@Serializable
enum class ProMode { BUILD, TEST }

/** How the virtual inverter is running right now. */
enum class ProSupply(val label: String) {
    NO_INVERTER("No inverter"),
    GRID("Grid-tied"),
    BACKUP("Backup island"),
    WAITING("Waiting"),
}

enum class ProPreset(val label: String, val detail: String) {
    HYBRID("Hybrid home", "All five blocks, backup off: same as the simple lab"),
    GRID_TIED("No battery", "Solar and grid only"),
    BACKUP("Grid outage", "Evening outage with backup on"),
    OFF_GRID("No grid", "Solar and battery, island all day"),
    PUZZLE("Fix the board", "Miswired on purpose: read the checks"),
}

@Serializable
data class ProState(
    val placed: Set<ProBlock> = ProBlock.entries.toSet(),
    val links: Set<ProLink> = ProLink.STANDARD,
    /** Virtual backup output: with a linked battery the inverter can carry the house when no grid is live. */
    val backup: Boolean = false,
    val mode: ProMode = ProMode.BUILD,
    /** Conditions, charge, clock and totals: the same state the simple lab steps. */
    val run: LabState = LabState(),
)

enum class ProLevel { ERROR, WARNING, INFO, OK }

enum class ProCode { NO_INVERTER, UNSUPPORTED_LINK, UNLINKED, INACTIVE_LINK, NO_HOUSE, NO_SOURCE, NO_REFERENCE, BACKUP_NEEDS_BATTERY, READY }

/** One topology finding: what is wrong, and the virtual action that fixes it on this board. */
data class ProIssue(val code: ProCode, val level: ProLevel, val text: String, val fix: String? = null, val block: ProBlock? = null, val link: ProLink? = null)

/** Measured power on one supported link; [intoInverter] gives the direction. */
data class ProLinkReading(val block: ProBlock, val watts: Int, val intoInverter: Boolean, val active: Boolean)

data class ProReading(
    val lab: LabReading,
    val supply: ProSupply,
    /** Blocks that are placed and linked to a placed inverter. */
    val linked: Set<ProBlock>,
) {
    fun linkReading(b: ProBlock): ProLinkReading {
        val on = b in linked
        val r = lab
        return when (b) {
            ProBlock.SOLAR -> ProLinkReading(b, r.pvW, true, on)
            ProBlock.BATTERY -> if (r.dischargeW > 0) ProLinkReading(b, r.dischargeW, true, on) else ProLinkReading(b, r.chargeW, false, on)
            ProBlock.GRID -> if (r.importW > 0) ProLinkReading(b, r.importW, true, on) else ProLinkReading(b, r.exportW, false, on)
            ProBlock.HOUSE -> ProLinkReading(b, r.servedW, false, on)
            ProBlock.INVERTER -> ProLinkReading(b, r.pvW + r.dischargeW + r.importW, true, on)
        }
    }
}

object LabPro {
    fun linked(p: ProState): Set<ProBlock> =
        if (ProBlock.INVERTER !in p.placed) emptySet()
        else p.links.filter { it.supported && it.a in p.placed && it.b in p.placed }.map { it.other(ProBlock.INVERTER) }.toSet()

    /** The instant for this board, at charge [soc]. Reuses [Lab.params] and [SimView] for taper, cold hold and stage. */
    fun read(p: ProState, soc: Double = p.run.soc): ProReading {
        val s = p.run
        val linked = linked(p)
        val pvL = ProBlock.SOLAR in linked; val batL = ProBlock.BATTERY in linked
        val gridL = ProBlock.GRID in linked; val houseL = ProBlock.HOUSE in linked
        val available = Lab.pvAvailableW(s.sun)
        val demand = if (ProBlock.HOUSE in p.placed) s.load.watts else 0
        val gridLive = gridL && s.gridOn
        val supply = when {
            ProBlock.INVERTER !in p.placed -> ProSupply.NO_INVERTER
            gridLive -> ProSupply.GRID
            p.backup && batL -> ProSupply.BACKUP
            else -> ProSupply.WAITING
        }
        val pvIn = if (pvL && supply != ProSupply.WAITING && supply != ProSupply.NO_INVERTER) available else 0
        val load = if (houseL) demand else 0
        val v = SimView(
            Lab.params(s, soc).copy(pvPowerW = pvIn, loadW = load, gridConnected = gridLive, backupCircuit = supply == ProSupply.BACKUP),
            faultActive = false, lockout = false, minutes = 0,
        )
        if (supply == ProSupply.NO_INVERTER || supply == ProSupply.WAITING) {
            val label = when {
                supply == ProSupply.NO_INVERTER -> "NO INVERTER"
                gridL -> v.inverterStatus // GRID WAIT, as in the simple lab and C06
                else -> "WAITING"
            }
            val event = when {
                supply == ProSupply.NO_INVERTER -> "NO_INVERTER_BLOCK"
                gridL -> v.eventCode
                else -> "NO_GRID_REFERENCE"
            }
            return ProReading(
                LabReading(
                    s.sun.lightWm2, available, 0, if (pvL || supply == ProSupply.NO_INVERTER && ProBlock.SOLAR in p.placed) v.pvVoltageV else 0,
                    demand, 0, 0, 0, 0, 0, label, if (batL) "Standby" else "Not linked", event, v.tempOk, soc, gridLive = false,
                ),
                supply, linked,
            )
        }
        val charge = if (batL) v.chargeW else 0
        val discharge = if (batL && soc > 0.0) v.dischargeW else 0
        val surplus = v.surplusW
        val export = if (gridLive) surplus - charge else 0
        val curtailed = if (gridLive) 0 else surplus - charge
        val import = if (gridLive) (load - pvIn - discharge).coerceAtLeast(0) else 0
        val served = minOf(load, pvIn + discharge + import)
        val stage = if (batL) Lab.stage(v, charge, discharge, soc) else "Not linked"
        val label = if (supply == ProSupply.BACKUP) "BACKUP" else v.inverterStatus
        val event = if (supply == ProSupply.BACKUP && v.eventCode == "GRID_UNAVAILABLE") "VIRTUAL_BACKUP_ACTIVE" else v.eventCode
        return ProReading(
            LabReading(
                s.sun.lightWm2, available, pvIn - curtailed, if (pvL) v.pvVoltageV else 0, demand, served, charge, discharge, import, export,
                label, stage, event, v.tempOk, soc, curtailedW = curtailed, gridLive = gridLive,
            ),
            supply, linked,
        )
    }

    /** Topology checks, errors first. Each names the block or link and a virtual fix on this board. */
    fun check(p: ProState): List<ProIssue> {
        val out = mutableListOf<ProIssue>()
        val inv = ProBlock.INVERTER in p.placed
        val linked = linked(p)
        if (!inv) out += ProIssue(
            ProCode.NO_INVERTER, ProLevel.ERROR,
            "No hybrid inverter on the board. In this model every path runs through it, so nothing can flow.",
            "Place the hybrid inverter.", block = ProBlock.INVERTER,
        )
        p.links.filter { !it.supported }.sortedBy { it.a.ordinal * 10 + it.b.ordinal }.forEach { l ->
            out += ProIssue(
                ProCode.UNSUPPORTED_LINK, ProLevel.ERROR,
                "${l.label} is not a path this model supports. Energy only moves through the hybrid inverter here, so this link carries nothing.",
                "Remove ${l.label}, then link each block to the inverter.", link = l,
            )
        }
        if (inv) listOf(ProBlock.SOLAR, ProBlock.BATTERY, ProBlock.GRID, ProBlock.HOUSE).forEach { b ->
            if (b in p.placed && b !in linked) out += ProIssue(
                ProCode.UNLINKED, ProLevel.WARNING,
                "${b.label} is on the board but not linked to the inverter, so it takes no part.",
                "Link ${b.short} – Inverter.", block = b,
            )
        }
        p.links.filter { it.a !in p.placed || it.b !in p.placed }.forEach { l ->
            val off = if (l.a !in p.placed) l.a else l.b
            out += ProIssue(ProCode.INACTIVE_LINK, ProLevel.INFO, "${l.label} is inactive while ${off.short} is off the board.", "Place ${off.short} again, or remove the link.", block = off, link = l)
        }
        if (inv) {
            if (ProBlock.HOUSE !in linked) out += ProIssue(
                ProCode.NO_HOUSE, ProLevel.WARNING, "No house load is linked, so nothing in the house is supplied. Solar can only charge or export.",
                if (ProBlock.HOUSE in p.placed) "Link House – Inverter." else "Place the house load and link it.", block = ProBlock.HOUSE,
            )
            if (linked.none { it == ProBlock.SOLAR || it == ProBlock.BATTERY || it == ProBlock.GRID }) out += ProIssue(
                ProCode.NO_SOURCE, ProLevel.WARNING, "No solar, battery or grid is linked, so there is nothing to supply anything.", "Link at least one source to the inverter.",
            )
            if (ProBlock.GRID !in linked && !(p.backup && ProBlock.BATTERY in linked)) out += ProIssue(
                ProCode.NO_REFERENCE, ProLevel.WARNING,
                "No grid is linked and there is no backup battery, so this virtual inverter has nothing to run against and waits.",
                if (ProBlock.BATTERY in linked) "Turn backup on, or link the grid." else "Link the grid, or link a battery and turn backup on.",
            )
            if (p.backup && ProBlock.BATTERY !in linked) out += ProIssue(
                ProCode.BACKUP_NEEDS_BATTERY, ProLevel.INFO, "Backup is on but no battery is linked, so a grid interruption still stops supply.", "Link Battery – Inverter.",
            )
        }
        if (out.none { it.level == ProLevel.ERROR || it.level == ProLevel.WARNING }) out += ProIssue(
            ProCode.READY, ProLevel.OK,
            if (linked.size == 4) "Every block is linked through the inverter. Ready to test." else "No problems found for the blocks on the board. Ready to test.",
        )
        return out.sortedBy { it.level.ordinal }
    }

    fun ready(p: ProState): Boolean = check(p).none { it.level == ProLevel.ERROR }

    // ---- Edits. Build mode only; every topology edit restarts the run so readings and totals match the board. ----

    fun togglePlaced(p: ProState, b: ProBlock): ProState =
        if (p.mode != ProMode.BUILD) p else p.copy(placed = if (b in p.placed) p.placed - b else p.placed + b, run = Lab.reset(p.run))

    /** Links or unlinks two placed blocks. Unsupported links are allowed on the board and flagged by [check]. */
    fun toggleLink(p: ProState, x: ProBlock, y: ProBlock): ProState {
        if (p.mode != ProMode.BUILD || x == y) return p
        val l = ProLink.of(x, y)
        if (l !in p.links && (x !in p.placed || y !in p.placed)) return p
        return p.copy(links = if (l in p.links) p.links - l else p.links + l, run = Lab.reset(p.run))
    }

    /** Clears every link touching [b]. */
    fun unlinkAll(p: ProState, b: ProBlock): ProState =
        if (p.mode != ProMode.BUILD) p else p.copy(links = p.links.filterNot { it.has(b) }.toSet(), run = Lab.reset(p.run))

    fun setBackup(p: ProState, on: Boolean): ProState = if (p.backup == on) p else p.copy(backup = on)

    /** Entering Test restarts the clock from the starting charge, so every test begins at 0 min. */
    fun setMode(p: ProState, m: ProMode): ProState = when {
        p.mode == m -> p
        m == ProMode.TEST -> p.copy(mode = m, run = Lab.reset(p.run))
        else -> p.copy(mode = m)
    }

    fun withRun(p: ProState, run: LabState): ProState = p.copy(run = run)

    /** Advances virtual time in Test mode only; the board decides every flow. */
    fun step(p: ProState, minutes: Int = p.run.stepMinutes): ProState =
        if (p.mode != ProMode.TEST) p else p.copy(run = Lab.integrate(p.run, minutes) { read(p, it).lab })

    fun resetRun(p: ProState): ProState = p.copy(run = Lab.reset(p.run))

    /** Back to the standard hybrid board in Build with default conditions. */
    fun resetWorkshop(): ProState = ProState()

    fun preset(pr: ProPreset, stepMinutes: Int = 30): ProState {
        fun run(sun: LabSun, load: LabLoad, grid: Boolean, soc: Int) =
            LabState(sun = sun, load = load, gridOn = grid, startSoc = soc, soc = soc.toDouble(), stepMinutes = stepMinutes)
        val all = ProBlock.entries.toSet()
        return when (pr) {
            ProPreset.HYBRID -> ProState(run = run(LabSun.FULL, LabLoad.NORMAL, true, 50))
            ProPreset.GRID_TIED -> ProState(
                placed = all - ProBlock.BATTERY, links = ProLink.STANDARD - ProLink.of(ProBlock.BATTERY, ProBlock.INVERTER),
                run = run(LabSun.BRIGHT, LabLoad.EVENING, true, 50),
            )
            ProPreset.BACKUP -> ProState(backup = true, run = run(LabSun.DUSK, LabLoad.EVENING, false, 80))
            ProPreset.OFF_GRID -> ProState(
                placed = all - ProBlock.GRID, links = ProLink.STANDARD - ProLink.of(ProBlock.GRID, ProBlock.INVERTER), backup = true,
                run = run(LabSun.FULL, LabLoad.NORMAL, true, 60),
            )
            ProPreset.PUZZLE -> ProState(
                links = setOf(ProLink.of(ProBlock.SOLAR, ProBlock.HOUSE), ProLink.of(ProBlock.GRID, ProBlock.INVERTER)),
                run = run(LabSun.FULL, LabLoad.NORMAL, true, 50),
            )
        }
    }

    /** Plain-language account of what this board is doing. Simulation only; no equipment procedure. */
    fun explain(p: ProState, r: ProReading = read(p)): String {
        val s = p.run
        val l = r.lab
        val house = ProBlock.HOUSE in p.placed && ProBlock.HOUSE !in r.linked
        val houseNote = if (house) " The house is on the board but not linked, so it gets nothing." else ""
        return when (r.supply) {
            ProSupply.NO_INVERTER -> "Without the hybrid inverter nothing can move between blocks, so the house has no supply."
            ProSupply.WAITING -> when {
                ProBlock.GRID in r.linked && ProBlock.BATTERY !in r.linked ->
                    "The grid is interrupted and no battery is linked, so the inverter waits (GRID WAIT). No solar is delivered and the house has no supply."
                ProBlock.GRID in r.linked ->
                    "The grid is interrupted and backup is off, so the inverter waits, as in the simple lab. Turn backup on to let the linked battery carry the house."
                ProBlock.BATTERY in r.linked ->
                    "No grid is linked and backup is off, so the inverter has nothing to run against and waits."
                else -> "No grid and no backup battery are linked, so the inverter waits and the house has no supply."
            }
            ProSupply.BACKUP -> when {
                l.unservedW > 0 && ProBlock.HOUSE in r.linked -> "Backup island: the battery is empty and solar alone cannot cover the house, so part of the load is not supplied."
                l.curtailedW > 0 && l.chargeW == 0 && !l.chargeAllowed -> "Backup island: the battery is too cold to charge and there is no grid to export to, so spare solar is held back (curtailed)."
                l.curtailedW > 0 && l.chargeW == 0 -> "Backup island: the battery is full and there is no grid to export to, so spare solar is held back (curtailed)."
                l.curtailedW > 0 -> "Backup island: the battery takes what it can and the rest of the spare solar is held back, since there is no grid to export to."
                l.dischargeW > 0 -> "Backup island: no grid is live, so the linked battery carries the house."
                l.chargeW > 0 -> "Backup island: solar covers the house and the spare charges the battery."
                else -> "Backup island: no grid is live; nothing needs supplying right now."
            } + houseNote
            ProSupply.GRID -> when {
                ProBlock.BATTERY !in r.linked && l.exportW > 0 -> "No battery is linked, so all spare solar is exported."
                ProBlock.BATTERY !in r.linked && l.importW > 0 -> "No battery is linked, so the grid covers whatever solar cannot."
                ProBlock.BATTERY !in r.linked -> "No battery is linked; solar and grid share the house."
                ProBlock.HOUSE !in r.linked -> when {
                    l.chargeW > 0 -> "No house load is linked, so solar charges the battery and the rest is exported."
                    l.exportW > 0 -> "No house load is linked and the battery takes nothing, so all solar is exported."
                    else -> "No house load is linked, so the battery has nothing to supply."
                }
                else -> Lab.explain(s, l)
            } + houseNote
        }
    }

    private val json = Json { ignoreUnknownKeys = true }

    fun encode(p: ProState): String = json.encodeToString(p)
    /** A bad or older bundle starts a fresh workshop. */
    fun decode(raw: String?): ProState = raw?.let { runCatching { json.decodeFromString<ProState>(it) }.getOrNull() } ?: ProState()
}
