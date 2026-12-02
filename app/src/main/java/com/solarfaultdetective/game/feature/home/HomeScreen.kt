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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.solarfaultdetective.game.core.engine.CaseDef
import com.solarfaultdetective.game.core.engine.MissionState
import com.solarfaultdetective.game.designsystem.SimulationNote
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private enum class HomeSheet { Casebook, Tools, Guide }

/**
 * Dispatch dashboard: brand, real field record, the featured job with the callout choice, then Casebook, Field tools
 * and How to play. Scroll position and any open sheet live here, so choosing a callout changes nothing else on screen.
 */
@Composable
fun HomeScreen(
    cases: List<CaseDef>, states: Map<String, MissionState>, activeId: String,
    onSelect: (String) -> Unit, onStart: () -> Unit,
) {
    val case = cases.first { it.id == activeId }
    val state = states.getValue(activeId)
    val chapters = remember(cases) { roadmap(cases) }
    var sheet by rememberSaveable { mutableStateOf<HomeSheet?>(null) }

    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val topGap = with(LocalDensity.current) { 8.dp.roundToPx() }
    var dispatchTop by remember { mutableIntStateOf(0) }
    val goToDispatch: () -> Unit = {
        sheet = null
        scope.launch { scroll.animateScrollTo((dispatchTop - topGap).coerceAtLeast(0)) }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(scroll).padding(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        BrandHeader()
        FieldRecordCard(cases, states)
        // The current dispatch: the featured job plus the callout choice. The Casebook returns here.
        Column(
            Modifier.fillMaxWidth().onGloballyPositioned { dispatchTop = it.positionInParent().y.roundToInt() },
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DispatchHero(case, state, Modifier.fillMaxWidth(), onStart)
            CalloutPicker(cases, states, activeId, onSelect)
        }
        CasebookCard(chapters) { sheet = HomeSheet.Casebook }
        ToolsCard(case.tools) { sheet = HomeSheet.Tools }
        HowToPlayRow(howToPlaySteps(case).size) { sheet = HomeSheet.Guide }
        Spacer(Modifier.height(4.dp))
        SimulationNote(case.disclaimer, Modifier.fillMaxWidth().padding(horizontal = 4.dp))
    }

    when (sheet) {
        HomeSheet.Casebook -> CasebookSheet(chapters, onClose = { sheet = null }, onChooseCallout = goToDispatch)
        HomeSheet.Tools -> ToolsSheet(case.tools, case.disclaimer, onClose = { sheet = null })
        HomeSheet.Guide -> GuideSheet(case, cases, onClose = { sheet = null })
        null -> Unit
    }
}
