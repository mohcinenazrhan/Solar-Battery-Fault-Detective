package com.solarfaultdetective.game.app

/** App destinations. [Play] is the mission or, once solved, its debrief; the engine phase decides which. */
enum class Route { Home, Play, Casebook, Settings, About, Privacy, Guide, Profile, Drill, Terms, Acknowledgements, Lab, LabPro, Lessons }

/**
 * A tiny back stack that round-trips through one saveable String, so the current screen and its Back destination survive
 * rotation and process recreation. The stack always starts at [Route.Home]; Back at Home leaves the app.
 * Pure on purpose: covered by unit tests.
 */
internal object NavStack {
    private const val SEP = ","

    fun encode(stack: List<Route>): String = stack.joinToString(SEP) { it.name }

    /** Unknown or empty input (an older build, a bad bundle) falls back to Home alone. */
    fun decode(raw: String?): List<Route> {
        val parsed = raw.orEmpty().split(SEP).mapNotNull { name -> Route.entries.firstOrNull { it.name == name } }
        return if (parsed.firstOrNull() == Route.Home) parsed else listOf(Route.Home)
    }

    /** Pushing Home resets to Home alone; pushing the current top is a no-op (double taps). */
    fun push(stack: List<Route>, route: Route): List<Route> = when {
        route == Route.Home -> listOf(Route.Home)
        stack.lastOrNull() == route -> stack
        else -> stack + route
    }

    fun pop(stack: List<Route>): List<Route> = if (stack.size <= 1) stack else stack.dropLast(1)

    /** A first launch lands on Home with the guide on top, so Back from the guide reaches Home rather than exiting. */
    fun initial(showGuide: Boolean): List<Route> = if (showGuide) listOf(Route.Home, Route.Guide) else listOf(Route.Home)
}
