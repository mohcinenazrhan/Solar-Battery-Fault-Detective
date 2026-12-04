package com.solarfaultdetective.game.feature.home

import androidx.compose.ui.geometry.Offset
import com.solarfaultdetective.game.core.engine.ProBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UnsupportedRouteTest {
    private fun geo(width: Float, gap: Float): SchematicGeometry {
        val tileW = (width - 2 * gap) / 3
        val sh = 80f; val midH = 90f; val bh = 80f
        val cx = width / 2; val midY = sh + gap + midH / 2
        val height = sh + gap + midH + gap + bh
        return SchematicGeometry(
            mapOf(
                ProBlock.SOLAR to Offset(cx, sh / 2), ProBlock.GRID to Offset(tileW / 2, midY), ProBlock.INVERTER to Offset(cx, midY),
                ProBlock.HOUSE to Offset(width - tileW / 2, midY), ProBlock.BATTERY to Offset(cx, height - bh / 2),
            ), tileW, gap, midH, width, height,
        )
    }

    private val pairs = listOf(
        ProBlock.SOLAR to ProBlock.GRID, ProBlock.SOLAR to ProBlock.HOUSE, ProBlock.SOLAR to ProBlock.BATTERY,
        ProBlock.GRID to ProBlock.HOUSE, ProBlock.GRID to ProBlock.BATTERY, ProBlock.HOUSE to ProBlock.BATTERY,
    )

    @Test fun routesAreDeterministicAndOrderIndependent() {
        for ((w, g) in listOf(1000f to 84f, 1000f to 42f, 700f to 30f)) {
            val geo = geo(w, g)
            for ((a, b) in pairs) assertEquals(unsupportedRoute(a, b, geo), unsupportedRoute(b, a, geo))
        }
    }

    @Test fun everyPairHasItsOwnRouteAndDashSlot() {
        val geo = geo(1000f, 84f)
        assertEquals(6, pairs.map { (a, b) -> unsupportedRoute(a, b, geo) }.toSet().size)
        assertEquals(6, pairs.map { (a, b) -> unsupportedSlot(a, b) }.toSet().size)
    }

    @Test fun oppositePairsDetourAroundTheInverterGap() {
        val geo = geo(1000f, 84f)
        val hub = geo.centers.getValue(ProBlock.INVERTER)
        val (gc1, _) = unsupportedRoute(ProBlock.GRID, ProBlock.HOUSE, geo)
        assertTrue(gc1.y < hub.y - geo.midH / 2) // arcs above the middle row, not through the inverter
        val (sc1, _) = unsupportedRoute(ProBlock.SOLAR, ProBlock.BATTERY, geo)
        assertTrue(sc1.x < hub.x - geo.tileW / 2) // runs beside the inverter column
        assertNotEquals(gc1, sc1)
    }
}
