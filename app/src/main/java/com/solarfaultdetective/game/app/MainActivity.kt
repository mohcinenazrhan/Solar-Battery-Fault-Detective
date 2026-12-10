package com.solarfaultdetective.game.app

import com.solarfaultdetective.game.feature.home.playableCases
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.solarfaultdetective.game.core.data.SavedProgress
import com.solarfaultdetective.game.core.data.ScenarioLoader
import com.solarfaultdetective.game.core.data.SnapshotStore
import com.solarfaultdetective.game.core.engine.*
import com.solarfaultdetective.game.designsystem.HomePalette
import com.solarfaultdetective.game.designsystem.Palette
import com.solarfaultdetective.game.designsystem.SolarTheme
import com.solarfaultdetective.game.feature.home.CasebookScreen
import com.solarfaultdetective.game.feature.home.HomeScreen
import com.solarfaultdetective.game.feature.home.roadmap
import com.solarfaultdetective.game.feature.home.ProfileScreen
import com.solarfaultdetective.game.feature.home.HowToPlayScreen
import com.solarfaultdetective.game.feature.home.DrillScreen
import com.solarfaultdetective.game.feature.home.SolarLabScreen
import com.solarfaultdetective.game.feature.home.SolarLabProScreen
import com.solarfaultdetective.game.feature.home.SolarLessonsScreen
import com.solarfaultdetective.game.core.engine.Drill
import com.solarfaultdetective.game.core.data.DrillStore
import com.solarfaultdetective.game.feature.mission.MissionScreen
import com.solarfaultdetective.game.feature.results.DebriefScreen
import com.solarfaultdetective.game.feature.settings.AboutScreen
import com.solarfaultdetective.game.feature.settings.AcknowledgementsScreen
import com.solarfaultdetective.game.feature.settings.LegalDocumentScreen
import com.solarfaultdetective.game.feature.settings.ProgressStats
import com.solarfaultdetective.game.feature.settings.SettingsScreen
import com.solarfaultdetective.game.feature.settings.SettingsValues

/** Coordinates pure engine state with snapshot persistence. Each callout keeps its own independent progress. */
class MissionHost(val cases: List<CaseDef>, private val store: SnapshotStore) {
    private val saved = store.load(cases)

    var activeId by mutableStateOf(saved?.activeCaseId?.takeIf { id -> cases.any { it.id == id } } ?: cases.first().id)
        private set

    var states by mutableStateOf(cases.associate { it.id to (saved?.states?.get(it.id) ?: MissionState()) })
        private set

    var saveFailed by mutableStateOf(false)
        private set

    val case: CaseDef get() = cases.first { it.id == activeId }
    val state: MissionState get() = states.getValue(activeId)

    fun select(id: String) {
        if (cases.none { it.id == id } || id == activeId) return
        activeId = id
        persist()
    }

    fun dispatch(intent: Intent) {
        states = states + (activeId to Engine.reduce(case, state, intent).state)
        persist()
    }

    /** Settings > Reset all progress: every callout back to a fresh briefing, first case active. */
    fun resetAll() {
        states = cases.associate { it.id to MissionState() }
        activeId = cases.first().id
        persist()
    }

    private fun persist() { saveFailed = !store.save(SavedProgress(activeId, states)) }
}

class MainActivity : ComponentActivity() {
    private var feedback: FeedbackPlayer? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Android 12+: remove the system splash the moment its exit starts, so its wordmark never ghosts over the branded loader.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            splashScreen.setOnExitAnimationListener { view -> view.remove() }
        }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        val settings = AppSettings(this)
        val player = FeedbackPlayer(settings, window.decorView).also { feedback = it }
        val host = MissionHost(ScenarioLoader.loadAll(this), SnapshotStore(filesDir))
        val drillStore = DrillStore(filesDir)
        val (versionName, versionCode) = installedVersion()
        // Only a genuine launch (no saved instance state) shows the brand hold; recreation and hot resume skip it.
        // Effective reduced motion (in-app switch or system "remove animations") skips the animated hold and fade entirely;
        // the system splash and the Home header still carry the branding.
        val genuineLaunch = savedInstanceState == null && !settings.effectiveReduceMotion()
        setContent {
            val reduceMotion = settings.effectiveReduceMotion()
            SolarTheme(reduceMotion = reduceMotion) {
                // Not saveable: a recreation passes genuineLaunch = false, so a rotation mid-hold can't replay the splash.
                var showLaunch by remember(genuineLaunch) { mutableStateOf(genuineLaunch) }
                // Back stack as one saveable string: the current screen and its Back destination survive rotation and
                // process recreation. Every fresh launch lands on Home (with the first-run guide on top the very first time);
                // Home's Resume button returns to the exact saved mission state.
                var stackRaw by rememberSaveable { mutableStateOf(NavStack.encode(NavStack.initial(showGuide = !settings.guideSeen))) }
                // True only while the automatic first-run guide is the one on screen; any exit from it clears the flag.
                var firstRunGuide by rememberSaveable { mutableStateOf(!settings.guideSeen) }
                var drill by remember { mutableStateOf(drillStore.load()) }
                // Local calendar day; the drill and its streak follow the device date.
                val today = java.time.LocalDate.now().toEpochDay()
                // The day the daily job was opened on: pinned for that visit (and across recreation) so midnight never swaps the job.
                var drillDay by rememberSaveable { mutableLongStateOf(today) }
                val stack = NavStack.decode(stackRaw)
                val s = host.state
                val case = host.case
                val top = stack.last()
                // Once the mission is back at briefing (e.g. after Replay) the Home dashboard shows, as before.
                val screen = if (top == Route.Play && s.phase == Phase.BRIEFING) Route.Home else top

                fun navigate(route: Route) { stackRaw = NavStack.encode(NavStack.push(stack, route)) }
                fun back() {
                    if (screen == Route.Guide) firstRunGuide = false
                    stackRaw = NavStack.encode(NavStack.pop(stack))
                }
                fun goHome() { stackRaw = NavStack.encode(NavStack.push(stack, Route.Home)) }
                fun finishGuide() {
                    if (firstRunGuide) {
                        // Deliberate Start or Skip: only now is the first-run guide marked done.
                        settings.markGuideSeen()
                        firstRunGuide = false
                        player.cue(Cue.Click)
                        goHome()
                    } else back()
                }

                val dispatch: (Intent) -> Unit = { intent ->
                    val before = host.state
                    host.dispatch(intent)
                    cueForTransition(before, host.state)?.let(player::cue)
                }

                // The mission and its dialogs own Back while a callout is in progress; everywhere else Back pops one screen.
                BackHandler(enabled = stack.size > 1 && !(screen == Route.Play && s.phase != Phase.DEBRIEF)) { back() }

                // Casebook and Lesson Deck rows open one exact callout: briefing starts, progress resumes, a solved one shows results.
                // A Lesson Deck row stacks the mission on the Lessons screen so Back and the exit buttons return to that lesson.
                fun openCase(id: String, fromLesson: Boolean = false) {
                    host.select(id)
                    player.cue(Cue.Click)
                    if (host.state.phase == Phase.BRIEFING) dispatch(Intent.Start)
                    if (fromLesson) navigate(Route.Play) else stackRaw = NavStack.encode(listOf(Route.Home, Route.Play))
                }
                // The mission was opened from a lesson when Lessons sits directly beneath Play.
                val playFromLesson = top == Route.Play && stack.getOrNull(stack.size - 2) == Route.Lessons

                val holder = rememberSaveableStateHolder()
                Box(Modifier.fillMaxSize()) {
                    Column(
                        Modifier.fillMaxSize()
                            .background(if (screen == Route.Play) Palette.AppBackground else HomePalette.Background)
                            .safeDrawingPadding()
                            // Hide the UI from accessibility services until the branded overlay is dismissed.
                            .then(if (showLaunch) Modifier.clearAndSetSemantics { } else Modifier),
                    ) {
                        if (host.saveFailed) androidx.compose.material3.Text(
                            "Progress could not be saved. Your last saved step is kept; keep the app open to continue.",
                            color = Palette.Caution, fontSize = 12.sp, lineHeight = 15.sp,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
                        )
                        Box(Modifier.weight(1f).fillMaxWidth()) {
                            // Each destination keeps its own saved scroll and UI state while it is off screen.
                            val stateKey = if (screen == Route.Play) "play:${case.id}" else screen.name
                            holder.SaveableStateProvider(stateKey) {
                                when (screen) {
                                    Route.Home -> HomeScreen(
                                        host.cases, host.states, case.id,
                                        drill = drill, today = today, onOpenDrill = {
                                            holder.removeState(Route.Drill.name)
                                            drillDay = today
                                            navigate(Route.Drill)
                                        },
                                        onSelect = host::select,
                                        onStart = {
                                            player.cue(Cue.Click)
                                            if (s.phase == Phase.BRIEFING) dispatch(Intent.Start)
                                            stackRaw = NavStack.encode(listOf(Route.Home, Route.Play))
                                        },
                                        onOpenCasebook = { navigate(Route.Casebook) },
                                        onOpenLab = { navigate(Route.Lab) },
                                        onOpenLabPro = { navigate(Route.LabPro) },
                                        onOpenLessons = { navigate(Route.Lessons) },
                                        onOpenProfile = { navigate(Route.Profile) },
                                        onOpenGuide = { navigate(Route.Guide) },
                                        onOpenSettings = { navigate(Route.Settings) },
                                    )
                                    // Mission and debrief state is per callout.
                                    Route.Play -> key(case.id) {
                                        val onReturn = if (playFromLesson) ::back else ::goHome
                                        if (s.phase == Phase.DEBRIEF) {
                                            DebriefScreen(
                                                case, s, onReplay = { dispatch(Intent.Replay) }, onReturn = onReturn,
                                                returnLabel = if (playFromLesson) "Return to lesson" else "Return home",
                                            )
                                        } else MissionHaptics(settings) {
                                            MissionScreen(
                                                case, s, dispatch, onExit = onReturn,
                                                exitLabel = if (playFromLesson) "Save and return to lesson" else "Save and exit to home",
                                            )
                                        }
                                    }
                                    Route.Profile -> ProfileScreen(host.cases, host.states, drill, today, rememberScrollState(), ::back)
                                    Route.Drill -> DrillScreen(
                                        host.cases, drill, drillDay, rememberScrollState(),
                                        onProgress = { progress ->
                                            val next = Drill.keep(drill, progress)
                                            drillStore.save(next).also { saved -> if (saved) drill = next }
                                        },
                                        onFinish = { progress, targetSeconds ->
                                            val next = Drill.complete(drill, progress, targetSeconds = targetSeconds)
                                            drillStore.save(next).also { saved ->
                                                if (saved) {
                                                    drill = next
                                                    player.cue(Cue.Click)
                                                }
                                            }
                                        },
                                        onBack = ::back,
                                    )
                                    Route.Casebook -> CasebookScreen(
                                        host.cases, host.states, case.id, rememberScrollState(),
                                        // A casebook card opens its callout directly (briefing starts, progress resumes,
                                        // a solved one shows its results). Leaving the mission still returns Home.
                                        onOpenCase = { openCase(it) },
                                        onBack = ::back,
                                    )
                                    Route.Guide -> HowToPlayScreen(
                                        firstRun = firstRunGuide, scroll = rememberScrollState(),
                                        onBack = ::back, onFinish = ::finishGuide,
                                    )
                                    Route.Settings -> SettingsScreen(
                                        SettingsValues(
                                            sound = settings.soundEnabled, captions = settings.soundCaptions, haptics = settings.haptics,
                                            reduceMotion = settings.reduceMotion, highContrast = settings.highContrast,
                                            systemHapticsOff = settings.systemHapticsOff(),
                                            systemAnimationsOff = AppSettings.systemAnimationsOff(this@MainActivity),
                                        ),
                                        stats = ProgressStats.of(host.cases, host.states, drill, today),
                                        versionName = versionName, scroll = rememberScrollState(),
                                        // Turning a channel on plays one confirming cue through the live settings.
                                        onSound = { settings.updateSound(it); if (it) player.cue(Cue.Click) },
                                        onCaptions = { settings.updateCaptions(it); if (it) player.cue(Cue.Click) },
                                        onHaptics = { settings.updateHaptics(it); if (it) player.cue(Cue.Click) },
                                        onReduceMotion = settings::updateReduceMotion,
                                        onHighContrast = settings::updateHighContrast,
                                        onOpenGuide = { navigate(Route.Guide) },
                                        onOpenAbout = { navigate(Route.About) },
                                        onOpenPrivacy = { navigate(Route.Privacy) },
                                        onOpenTerms = { navigate(Route.Terms) },
                                        onReset = { host.resetAll(); drill = com.solarfaultdetective.game.core.engine.DrillRecord(); drillStore.save(drill) },
                                        onBack = ::back,
                                    )
                                    Route.About -> {
                                        val aboutChapters = remember(host.cases) { roadmap(host.cases) }
                                        AboutScreen(
                                        versionName, versionCode, rememberScrollState(),
                                        caseCount = aboutChapters.playableCases(), chapterCount = aboutChapters.size,
                                        onOpenPrivacy = { navigate(Route.Privacy) }, onOpenTerms = { navigate(Route.Terms) },
                                        onOpenAcknowledgements = { navigate(Route.Acknowledgements) }, onBack = ::back,
                                        )
                                    }
                                    Route.Privacy -> LegalDocumentScreen("Privacy policy", "PrivacyPolicy", rememberScrollState(), onBack = ::back)
                                    Route.Terms -> LegalDocumentScreen("Terms of use", "Terms", rememberScrollState(), onBack = ::back)
                                    Route.Acknowledgements -> AcknowledgementsScreen(rememberScrollState(), onBack = ::back)
                                    // Unscored sandbox: its state stays inside the screen and never reaches host, saves or the drill.
                                    Route.Lab -> SolarLabScreen(rememberScrollState(), onOpenPro = { navigate(Route.LabPro) }, onBack = ::back)
                                    // Pro workshop: same separation as the lab; its board lives in one saveable string.
                                    Route.LabPro -> SolarLabProScreen(rememberScrollState(), onBack = ::back)
                                    // Read-only deck: progress comes from solved callouts; quick checks keep state inside the screen.
                                    // Start/Resume/Results open the exact callout like the Casebook; Lab Pro's Back returns to the same lesson.
                                    Route.Lessons -> SolarLessonsScreen(
                                        host.cases, host.states, rememberScrollState(),
                                        onOpenCase = { openCase(it, fromLesson = true) }, onOpenLabPro = { navigate(Route.LabPro) }, onBack = ::back,
                                    )
                                }
                            }
                        }
                    }
                    CueCaptionHost(player, reduceMotion)
                    AnimatedVisibility(showLaunch, exit = if (reduceMotion) ExitTransition.None else fadeOut(tween(220))) {
                        SolarLaunchScreen { showLaunch = false }
                    }
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun installedVersion(): Pair<String, Long> = try {
        val info = packageManager.getPackageInfo(packageName, 0)
        (info.versionName ?: "?") to info.longVersionCode
    } catch (_: Exception) {
        "?" to 0L
    }

    // Release the platform tone generator when the app leaves the screen so no audio resource outlives it.
    override fun onStop() {
        feedback?.release()
        super.onStop()
    }

    override fun onDestroy() {
        feedback?.release()
        feedback = null
        super.onDestroy()
    }
}
