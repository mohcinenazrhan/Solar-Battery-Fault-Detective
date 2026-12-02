package com.solarfaultdetective.game.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.solarfaultdetective.game.feature.home.HomeScreen
import com.solarfaultdetective.game.feature.mission.MissionScreen
import com.solarfaultdetective.game.feature.results.DebriefScreen

/** Coordinates pure engine state with snapshot persistence. Each callout keeps its own independent progress. */
class MissionHost(val cases: List<CaseDef>, private val store: SnapshotStore) {
    private val saved = store.load()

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

    private fun persist() { saveFailed = !store.save(SavedProgress(activeId, states)) }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        val host = MissionHost(ScenarioLoader.loadAll(this), SnapshotStore(filesDir))
        // Only a genuine launch (no saved instance state) shows the brand hold; recreation and hot resume skip it.
        val genuineLaunch = savedInstanceState == null
        setContent {
            SolarTheme {
                // Not saveable: a recreation passes genuineLaunch = false, so a rotation mid-hold can't replay the splash.
                var showLaunch by remember(genuineLaunch) { mutableStateOf(genuineLaunch) }
                // "Save and exit" only changes which screen shows; the engine state is already persisted.
                // Every fresh launch lands on Home, even with a saved callout; its Resume button returns to the exact saved state.
                // rememberSaveable keeps the current screen across rotation and process recreation.
                var atHome by rememberSaveable { mutableStateOf(true) }
                val homeShown = host.state.phase == Phase.BRIEFING || atHome
                Box(Modifier.fillMaxSize()) {
                    Column(
                        Modifier.fillMaxSize()
                            .background(if (homeShown) HomePalette.Background else Palette.AppBackground)
                            .safeDrawingPadding()
                            // Hide the UI from accessibility services until the branded overlay is dismissed.
                            .then(if (showLaunch) Modifier.clearAndSetSemantics { } else Modifier),
                    ) {
                        val s = host.state
                        val case = host.case
                        if (host.saveFailed) androidx.compose.material3.Text(
                            "Progress could not be saved. Your last saved step is kept; keep the app open to continue.",
                            color = Palette.Caution, fontSize = 12.sp, lineHeight = 15.sp,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
                        )
                        Box(Modifier.weight(1f).fillMaxWidth()) {
                            if (homeShown) {
                                // Outside key(case.id): picking the other callout must not reset Home's scroll or close its sheet.
                                HomeScreen(host.cases, host.states, case.id, onSelect = host::select) {
                                    atHome = false
                                    if (s.phase == Phase.BRIEFING) host.dispatch(Intent.Start)
                                }
                            } else {
                                // Mission and debrief state is per callout.
                                key(case.id) {
                                    if (s.phase == Phase.DEBRIEF) DebriefScreen(case, s, { host.dispatch(Intent.Replay) }, { atHome = true })
                                    else MissionScreen(case, s, host::dispatch, onExitToHome = { atHome = true })
                                }
                            }
                        }
                    }
                    AnimatedVisibility(showLaunch, exit = fadeOut(tween(220))) { SolarLaunchScreen { showLaunch = false } }
                }
            }
        }
    }
}
