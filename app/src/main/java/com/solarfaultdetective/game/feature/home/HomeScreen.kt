package com.solarfaultdetective.game.feature.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.solarfaultdetective.game.core.engine.CaseDef
import com.solarfaultdetective.game.core.engine.DrillRecord
import com.solarfaultdetective.game.core.engine.MissionState
import com.solarfaultdetective.game.designsystem.SimulationNote

/**
 * Dispatch dashboard, top to bottom: brand header (Settings), the Field Record card (Profile avatar, opens Profile), the
 * active job with its callout picker, Casebook, Daily Job (quick practice before the deeper labs), Solar Lab, Solar Lab
 * Pro, Field Kit, How to play and the simulation note. Scroll position lives here (saved by the host per destination),
 * so returning from a full screen lands where the player left.
 */
@Composable
fun HomeScreen(
    cases: List<CaseDef>, states: Map<String, MissionState>, activeId: String,
    drill: DrillRecord, today: Long, onOpenDrill: () -> Unit,
    onSelect: (String) -> Unit, onStart: () -> Unit,
    onOpenCasebook: () -> Unit, onOpenLab: () -> Unit, onOpenLabPro: () -> Unit, onOpenLessons: () -> Unit, onOpenProfile: () -> Unit, onOpenGuide: () -> Unit, onOpenSettings: () -> Unit,
) {
    val case = cases.first { it.id == activeId }
    val state = states.getValue(activeId)
    val chapters = remember(cases) { roadmap(cases) }
    var toolsOpen by rememberSaveable { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        BrandHeader(onOpenSettings)
        FieldRecordCard(cases, states, drill, onOpenProfile, avatar = "profile_field_detective")
        // The active dispatch: the featured job plus the callout choice.
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            DispatchHero(case, state, Modifier.fillMaxWidth(), onStart)
            // Callout A/B exists only for C03; every other case is a single playable case. Both stay reachable in the Casebook.
            val callouts = cases.filter { caseNumber(it.id) == 3 }
            if (caseNumber(case.id) == 3 && callouts.size > 1) CalloutPicker(callouts, states, activeId, onSelect)
        }
        CasebookCard(chapters, onOpenCasebook)
        // Daily Job is the quick practice before the deeper labs.
        DailyJobCard(cases, drill, today, onOpenDrill)
        SolarLabCard(onOpenLab)
        SolarLabProCard(onOpenLabPro)
        SolarLessonsCard(cases, states, onOpenLessons)
        SectionTitle("FIELD KIT", "ui_toolbox")
        PlayerToolbox(cases, states) { toolsOpen = true }
        HowToPlayRow(onOpenGuide)
        Spacer(Modifier.height(4.dp))
        SimulationNote(case.disclaimer, Modifier.fillMaxWidth().padding(horizontal = 4.dp))
    }

    if (toolsOpen) FieldKitSheet(cases, states, case.disclaimer, onClose = { toolsOpen = false })
}
