package com.solarfaultdetective.game.feature.settings

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.solarfaultdetective.game.R
import com.solarfaultdetective.game.designsystem.Emblem
import com.solarfaultdetective.game.designsystem.IconKind
import com.solarfaultdetective.game.designsystem.Palette
import com.solarfaultdetective.game.designsystem.Radius
import com.solarfaultdetective.game.designsystem.SectionHeading
import com.solarfaultdetective.game.designsystem.SimulationNote
import com.solarfaultdetective.game.designsystem.SolarIcon
import com.solarfaultdetective.game.designsystem.SolarScreen
import com.solarfaultdetective.game.designsystem.panel

/** Current preference values plus the two device conditions that change how some rows read. */
data class SettingsValues(
    val sound: Boolean, val captions: Boolean, val haptics: Boolean,
    val reduceMotion: Boolean, val highContrast: Boolean,
    val systemHapticsOff: Boolean, val systemAnimationsOff: Boolean,
)

/** Full-screen Settings. Every switch writes through immediately; there is nothing to confirm or save. */
@Composable
fun SettingsScreen(
    values: SettingsValues, versionName: String, scroll: ScrollState,
    onSound: (Boolean) -> Unit, onCaptions: (Boolean) -> Unit, onHaptics: (Boolean) -> Unit,
    onReduceMotion: (Boolean) -> Unit, onHighContrast: (Boolean) -> Unit,
    onOpenGuide: () -> Unit, onOpenAbout: () -> Unit, onOpenPrivacy: () -> Unit, onBack: () -> Unit,
) {
    SolarScreen(stringResource(R.string.settings_title), onBack, scroll = scroll) {
        SectionHeading(stringResource(R.string.settings_section_feedback))
        SettingsCard {
            SwitchRow(stringResource(R.string.settings_sound_title), stringResource(R.string.settings_sound_body), values.sound, onSound)
            Divider()
            SwitchRow(stringResource(R.string.settings_captions_title), stringResource(R.string.settings_captions_body), values.captions, onCaptions)
            Divider()
            SwitchRow(
                stringResource(R.string.settings_haptics_title),
                stringResource(if (values.systemHapticsOff) R.string.settings_haptics_body_system else R.string.settings_haptics_body),
                values.haptics, onHaptics,
            )
        }
        SectionHeading(stringResource(R.string.settings_section_accessibility))
        SettingsCard {
            SwitchRow(
                stringResource(R.string.settings_reduce_motion_title),
                stringResource(if (values.systemAnimationsOff) R.string.settings_reduce_motion_body_system else R.string.settings_reduce_motion_body),
                values.reduceMotion, onReduceMotion,
            )
            Divider()
            SwitchRow(stringResource(R.string.settings_high_contrast_title), stringResource(R.string.settings_high_contrast_body), values.highContrast, onHighContrast)
        }
        SectionHeading(stringResource(R.string.settings_section_help))
        SettingsCard {
            NavRow(stringResource(R.string.settings_howto_title), stringResource(R.string.settings_howto_body), onOpenGuide)
        }
        SectionHeading(stringResource(R.string.settings_section_about))
        SettingsCard {
            NavRow(stringResource(R.string.settings_about_title), stringResource(R.string.settings_about_body, versionName), onOpenAbout)
            Divider()
            NavRow(stringResource(R.string.settings_privacy_title), stringResource(R.string.settings_privacy_body), onOpenPrivacy)
        }
        Text(stringResource(R.string.settings_saved_note), color = Palette.Muted, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(horizontal = 4.dp))
    }
}

/** About: installed version and a brief, specific virtual-training notice. No links. */
@Composable
fun AboutScreen(versionName: String, versionCode: Long, scroll: ScrollState, onBack: () -> Unit) {
    SolarScreen(stringResource(R.string.about_title), onBack, scroll = scroll) {
        Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
            Emblem(72)
            Spacer(Modifier.width(14.dp))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.app_name), color = Palette.Text, fontSize = 18.sp, lineHeight = 23.sp, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.about_version, versionName), color = Palette.Text, fontSize = 15.sp, lineHeight = 20.sp)
                Text(stringResource(R.string.about_build, versionCode.toString()), color = Palette.Muted, fontSize = 13.sp, lineHeight = 18.sp)
            }
        }
        Text(stringResource(R.string.about_scope), color = Palette.Text, fontSize = 15.sp, lineHeight = 22.sp)
        InfoPanel(stringResource(R.string.about_notice_title), stringResource(R.string.about_notice_body))
    }
}

/** Privacy: plain-language statement of what this build stores and requests (checked against the merged manifest). */
@Composable
fun PrivacyScreen(scroll: ScrollState, onBack: () -> Unit) {
    SolarScreen(stringResource(R.string.privacy_title), onBack, scroll = scroll) {
        Text(stringResource(R.string.privacy_lead), color = Palette.Text, fontSize = 17.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold)
        InfoPanel(stringResource(R.string.privacy_stored_title), stringResource(R.string.privacy_stored_body))
        InfoPanel(stringResource(R.string.privacy_never_title), stringResource(R.string.privacy_never_body))
        InfoPanel(stringResource(R.string.privacy_system_title), stringResource(R.string.privacy_system_body))
        InfoPanel(stringResource(R.string.privacy_backup_title), stringResource(R.string.privacy_backup_body))
        InfoPanel(stringResource(R.string.privacy_clear_title), stringResource(R.string.privacy_clear_body))
        InfoPanel(stringResource(R.string.privacy_permission_title), stringResource(R.string.privacy_permission_body))
        SimulationNote(stringResource(R.string.about_notice_body), Modifier.fillMaxWidth().padding(horizontal = 4.dp))
    }
}

@Composable
private fun InfoPanel(title: String, body: String) {
    Column(Modifier.fillMaxWidth().panel(Radius.Large).padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, color = Palette.Text, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.semantics { heading() })
        Text(body, color = Palette.Muted, fontSize = 14.sp, lineHeight = 21.sp)
    }
}

@Composable
private fun SettingsCard(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().panel(Radius.Large), content = content)
}

@Composable
private fun Divider() {
    Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp).height(1.dp).background(Palette.LineSoft))
}

@Composable
private fun RowText(title: String, hint: String, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, color = Palette.Text, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold)
        Text(hint, color = Palette.Muted, fontSize = 13.sp, lineHeight = 18.sp)
    }
}

/** Whole row toggles (48dp+ target, Switch role, state spoken by the platform); the Switch is a visual only. */
@Composable
private fun SwitchRow(title: String, hint: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowText(title, hint, Modifier.weight(1f))
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked, onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Palette.OnAccent, checkedTrackColor = Palette.Gold, checkedBorderColor = Palette.Gold,
                uncheckedThumbColor = Palette.Text, uncheckedTrackColor = Palette.NavyDeep, uncheckedBorderColor = Palette.Line,
            ),
        )
    }
}

@Composable
private fun NavRow(title: String, hint: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowText(title, hint, Modifier.weight(1f))
        Spacer(Modifier.width(12.dp))
        SolarIcon(IconKind.Chevron, Palette.Steel, 18.dp)
    }
}
