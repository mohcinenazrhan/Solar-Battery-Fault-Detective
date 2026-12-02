package com.solarfaultdetective.game.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.solarfaultdetective.game.core.engine.ToolDef
import com.solarfaultdetective.game.designsystem.HomePalette
import com.solarfaultdetective.game.designsystem.IconKind
import com.solarfaultdetective.game.designsystem.Palette
import com.solarfaultdetective.game.designsystem.Radius
import com.solarfaultdetective.game.designsystem.SheetTitle
import com.solarfaultdetective.game.designsystem.SimulationNote
import com.solarfaultdetective.game.designsystem.SolarIcon
import com.solarfaultdetective.game.designsystem.SolarSheet
import com.solarfaultdetective.game.designsystem.panel

/** 48dp close target for a sheet header. Tapping outside or going back closes the sheet too. */
@Composable
private fun SheetClose(description: String, onClose: () -> Unit) {
    Box(
        Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = description, onClick = onClose)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) { SolarIcon(IconKind.Close, Palette.Muted, 18.dp) }
}
