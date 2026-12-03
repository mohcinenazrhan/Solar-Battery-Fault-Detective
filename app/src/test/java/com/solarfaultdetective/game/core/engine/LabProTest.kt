package com.solarfaultdetective.game.core.engine

import org.junit.Assert.*
import org.junit.Test

/** Solar Lab Pro: topology decides the flows; the standard board matches the simple lab exactly. */
class LabProTest {
    private val inv = ProBlock.INVERTER

    private fun runs(): List<LabState> = buildList {
        for (sun in LabSun.entries) for (load in LabLoad.entries) for (grid in listOf(true, false)) for (temp in LabTemp.entries)
            for (soc in listOf(0, 50, 92, 100)) add(Lab.withStartSoc(LabState(sun = sun, load = load, gridOn = grid, temp = temp), soc))
    }

    /** Every subset of placed blocks and of the ten possible links would be large; a representative set of boards. */
    private fun boards(): List<ProState> {
        val all = ProBlock.entries.toSet()
        val boards = ProPreset.entries.map { LabPro.preset(it) }.toMutableList()
        for (drop in ProBlock.entries) {
            boards += ProState(placed = all - drop)
            boards += ProState(links = ProLink.STANDARD.filterNot { it.has(drop) }.toSet())
            boards += ProState(links = ProLink.STANDARD.filterNot { it.has(drop) }.toSet(), backup = true)
        }
        boards += ProState(links = ProLink.STANDARD + ProLink.of(ProBlock.SOLAR, ProBlock.HOUSE), backup = true)
        return boards
    }

    @Test fun standardBoardWithBackupOffMatchesTheSimpleLab() {
        for (s in runs()) {
            val p = ProState(run = s)
            assertEquals("$s", Lab.read(s), LabPro.read(p).lab)
            val test = p.copy(mode = ProMode.TEST)
            assertEquals("$s", Lab.step(s, 120), LabPro.step(test, 120).run)
        }
    }

    @Test fun everyBoardBalancesAndStaysInBounds() {
        for (b in boards()) for (s in runs()) {
            val p = b.copy(run = s, mode = ProMode.TEST)
            val r = LabPro.read(p).lab
            assertTrue("$p -> $r", r.balanced)
            assertTrue(r.chargeW >= 0 && r.dischargeW >= 0 && r.importW >= 0 && r.exportW >= 0 && r.curtailedW >= 0 && r.unservedW >= 0)
            assertEquals(r.pvAvailableW.takeIf { r.pvW + r.curtailedW > 0 } ?: 0, r.pvW + r.curtailedW)
            var t = p
            repeat(4) { t = LabPro.step(t, 60) }
            val x = t.run
            assertTrue(x.soc in 0.0..100.0)
            assertEquals("$p", x.solarWh + x.dischargeWh + x.importWh, x.loadWh + x.chargeWh + x.exportWh, 1e-6)
        }
    }

    @Test fun noInverterMeansNothingFlowsAndTheCheckSaysSo() {
        val p = ProState(placed = ProBlock.entries.toSet() - inv)
        val r = LabPro.read(p)
        assertEquals(ProSupply.NO_INVERTER, r.supply)
        assertTrue(r.linked.isEmpty())
        assertEquals(0, r.lab.servedW)
        assertEquals(r.lab.loadW, r.lab.unservedW)
        assertEquals(ProCode.NO_INVERTER, LabPro.check(p).first().code)
        assertFalse(LabPro.ready(p))
    }

    @Test fun unsupportedLinkCarriesNothingAndIsFlaggedWithAFix() {
        val p = LabPro.preset(ProPreset.PUZZLE)
        val r = LabPro.read(p)
        assertFalse(ProBlock.SOLAR in r.linked)
        assertEquals(0, r.lab.pvW)
        assertEquals(0, r.lab.servedW)
        val issues = LabPro.check(p)
        val bad = issues.single { it.code == ProCode.UNSUPPORTED_LINK }
        assertEquals(ProLevel.ERROR, bad.level)
        assertEquals(ProLink.of(ProBlock.SOLAR, ProBlock.HOUSE), bad.link)
        assertTrue(bad.fix!!.contains("Remove"))
        assertTrue(issues.any { it.code == ProCode.UNLINKED && it.block == ProBlock.SOLAR })
        assertFalse(LabPro.ready(p))

        // Following the fixes gives a ready board whose readings equal the simple lab.
        var f = LabPro.toggleLink(p, ProBlock.SOLAR, ProBlock.HOUSE)
        listOf(ProBlock.SOLAR, ProBlock.BATTERY, ProBlock.HOUSE).forEach { f = LabPro.toggleLink(f, it, inv) }
        assertEquals(ProCode.READY, LabPro.check(f).single().code)
        assertEquals(Lab.read(f.run), LabPro.read(f).lab)
    }

    @Test fun linksAreUndirectedAndToggle() {
        assertEquals(ProLink.of(ProBlock.HOUSE, inv), ProLink.of(inv, ProBlock.HOUSE))
        val p = ProState()
        val off = LabPro.toggleLink(p, inv, ProBlock.HOUSE)
        assertFalse(ProBlock.HOUSE in LabPro.linked(off))
        assertEquals(p.links, LabPro.toggleLink(off, ProBlock.HOUSE, inv).links)
        assertSame(p, LabPro.toggleLink(p, inv, inv))
    }

    @Test fun removingTheBatteryChangesTheSimulation() {
        val p = LabPro.preset(ProPreset.HYBRID)
        val withBattery = LabPro.read(p).lab
        assertTrue(withBattery.chargeW > 0)
        val noBattery = LabPro.togglePlaced(p, ProBlock.BATTERY)
        val r = LabPro.read(noBattery).lab
        assertEquals(0, r.chargeW)
        assertEquals(withBattery.exportW + withBattery.chargeW, r.exportW)
        assertEquals("Not linked", r.stage)
        assertTrue(LabPro.check(noBattery).any { it.code == ProCode.INACTIVE_LINK })
        // Placing it again restores the kept link.
        assertEquals(withBattery, LabPro.read(LabPro.togglePlaced(noBattery, ProBlock.BATTERY)).lab)
    }

    @Test fun gridInterruptionWaitsWithoutBackupAndIslandsWithIt() {
        val outage = LabPro.preset(ProPreset.BACKUP)
        val island = LabPro.read(outage)
        assertEquals(ProSupply.BACKUP, island.supply)
        assertEquals("BACKUP", island.lab.inverter)
        assertEquals(0, island.lab.unservedW)
        assertTrue(island.lab.dischargeW > 0)
        assertEquals(0, island.lab.importW + island.lab.exportW)

        val wait = LabPro.read(LabPro.setBackup(outage, false))
        assertEquals(ProSupply.WAITING, wait.supply)
        assertEquals("GRID WAIT", wait.lab.inverter)
        assertEquals(wait.lab.loadW, wait.lab.unservedW)

        val noBattery = LabPro.read(LabPro.toggleLink(outage, ProBlock.BATTERY, inv))
        assertEquals(ProSupply.WAITING, noBattery.supply)
        assertTrue(LabPro.check(LabPro.toggleLink(outage, ProBlock.BATTERY, inv)).any { it.code == ProCode.BACKUP_NEEDS_BATTERY })
    }

    @Test fun islandCurtailsWhatTheFullBatteryCannotTake() {
        val p = LabPro.preset(ProPreset.OFF_GRID).let { it.copy(run = Lab.withStartSoc(it.run, 100)) }
        val r = LabPro.read(p).lab
        assertFalse(r.gridLive)
        assertEquals(0, r.exportW)
        assertEquals(0, r.chargeW)
        assertEquals(r.pvAvailableW - r.loadW, r.curtailedW)
        assertTrue(LabPro.explain(p).contains("curtailed"))
    }

    @Test fun islandDrainsToEmptyThenLeavesLoadUnserved() {
        var p = LabPro.setMode(LabPro.preset(ProPreset.BACKUP).let { it.copy(run = Lab.withStartSoc(it.run, 10)) }, ProMode.TEST)
        repeat(12) { p = LabPro.step(p, 60) }
        assertEquals(0.0, p.run.soc, 0.0)
        assertTrue(p.run.unservedWh > 0)
        assertEquals(0.0, p.run.importWh, 0.0)
        assertTrue(LabPro.read(p).lab.unservedW > 0)
    }

    @Test fun buildModeLocksTimeAndTestModeLocksTheBoard() {
        val build = ProState()
        assertSame(build, LabPro.step(build, 60))
        val test = LabPro.setMode(build, ProMode.TEST)
        assertSame(test, LabPro.toggleLink(test, ProBlock.HOUSE, inv))
        assertSame(test, LabPro.togglePlaced(test, ProBlock.GRID))
        val stepped = LabPro.step(test, 60)
        assertEquals(60, stepped.run.minutes)
        // A topology edit back in Build restarts the run.
        val edited = LabPro.toggleLink(LabPro.setMode(stepped, ProMode.BUILD), ProBlock.HOUSE, inv)
        assertEquals(0, edited.run.minutes)
        assertEquals(edited.run.startSoc.toDouble(), edited.run.soc, 0.0)
    }

    @Test fun missingReferenceAndHouseAreFlagged() {
        val p = ProState(links = ProLink.STANDARD - ProLink.of(ProBlock.GRID, inv) - ProLink.of(ProBlock.HOUSE, inv))
        val codes = LabPro.check(p).map { it.code }
        assertTrue(ProCode.NO_REFERENCE in codes)
        assertTrue(ProCode.NO_HOUSE in codes)
        assertEquals(ProSupply.WAITING, LabPro.read(p).supply)
        assertTrue(LabPro.ready(p)) // warnings only: the board can still be tested
    }

    @Test fun roundTripsAndToleratesBadInput() {
        val p = LabPro.step(LabPro.setMode(LabPro.preset(ProPreset.PUZZLE), ProMode.TEST), 30)
        assertEquals(p, LabPro.decode(LabPro.encode(p)))
        assertEquals(ProState(), LabPro.decode("not json"))
        assertEquals(ProState(), LabPro.decode(null))
    }
}
