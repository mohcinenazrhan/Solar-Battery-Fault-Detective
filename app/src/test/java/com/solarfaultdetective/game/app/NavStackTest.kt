package com.solarfaultdetective.game.app

import org.junit.Assert.assertEquals
import org.junit.Test

class NavStackTest {
    @Test fun roundTripsThroughOneSaveableString() {
        val stack = listOf(Route.Home, Route.Settings, Route.Privacy)
        assertEquals(stack, NavStack.decode(NavStack.encode(stack)))
    }

    @Test fun badOrEmptyInputFallsBackToHome() {
        assertEquals(listOf(Route.Home), NavStack.decode(null))
        assertEquals(listOf(Route.Home), NavStack.decode(""))
        assertEquals(listOf(Route.Home), NavStack.decode("Nonsense,Gone"))
        // A stack that does not start at Home is not trusted.
        assertEquals(listOf(Route.Home), NavStack.decode("Settings,About"))
    }

    @Test fun backReturnsToWhereTheScreenWasOpenedFrom() {
        var s = NavStack.initial(showGuide = false)
        s = NavStack.push(s, Route.Settings)
        s = NavStack.push(s, Route.Guide)
        assertEquals(Route.Guide, s.last())
        s = NavStack.pop(s)
        assertEquals(Route.Settings, s.last())
        s = NavStack.pop(s)
        assertEquals(Route.Home, s.last())
    }

    @Test fun backNeverPopsBelowHome() {
        assertEquals(listOf(Route.Home), NavStack.pop(listOf(Route.Home)))
    }

    @Test fun firstRunGuideSitsAboveHomeSoBackReachesHome() {
        val s = NavStack.initial(showGuide = true)
        assertEquals(listOf(Route.Home, Route.Guide), s)
        assertEquals(listOf(Route.Home), NavStack.pop(s))
    }

    @Test fun pushingHomeResetsAndDoubleTapsDoNotStack() {
        val deep = listOf(Route.Home, Route.Settings, Route.About)
        assertEquals(listOf(Route.Home), NavStack.push(deep, Route.Home))
        assertEquals(deep, NavStack.push(deep, Route.About))
    }
}
