package com.iamjarl.walkful

import android.app.Application
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.iamjarl.design.DesignTokens.Palette
import com.iamjarl.design.DesignTokens.Spacing
import com.iamjarl.walkful.core.Nudge
import java.time.LocalDate
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

data class SettingsState(
    val goal: Int,
    val adaptiveGoal: Boolean,
    val imperial: Boolean,
    val reminders: Boolean,
    val startHour: Int,
    val endHour: Int,
    /** What reminders need on this phone; null until it has been asked. */
    val status: Nudges.Status? = null,
)

/** Reads and writes [Settings], and asks what the move reminders need on this phone. */
class SettingsModel(app: Application) : AndroidViewModel(app) {
    private val settings = Settings(app)

    var state by mutableStateOf(read(status = null))
        private set

    private fun read(status: Nudges.Status?) = SettingsState(
        goal = settings.dailyGoal,
        adaptiveGoal = settings.adaptiveGoal,
        imperial = settings.useImperial,
        reminders = settings.nudgesEnabled,
        startHour = settings.nudgeStartHour,
        endHour = settings.nudgeEndHour,
        status = status,
    )

    /** Reads again, and asks again what reminders need: the person may have changed it in Android's settings. */
    fun refresh() {
        state = read(state.status)
        viewModelScope.launch { state = state.copy(status = Nudges.status(getApplication())) }
    }

    /** A goal set by hand claims today, so the adaptive goal won't override it, as on iOS. */
    fun setGoal(goal: Int) {
        settings.dailyGoal = goal.coerceIn(Settings.GOAL_RANGE)
        settings.lastGoalAdjustment = LocalDate.now()
        state = read(state.status)
    }

    fun setAdaptiveGoal(on: Boolean) {
        settings.adaptiveGoal = on
        state = read(state.status)
    }

    fun setImperial(on: Boolean) {
        settings.useImperial = on
        state = read(state.status)
    }

    fun setReminders(on: Boolean) {
        settings.nudgesEnabled = on
        state = read(state.status)
        viewModelScope.launch(Dispatchers.Default) { Nudges.sync(getApplication()) }
    }

    fun setStartHour(hour: Int) {
        settings.nudgeStartHour = hour
        state = read(state.status)
    }

    fun setEndHour(hour: Int) {
        settings.nudgeEndHour = hour
        state = read(state.status)
    }
}

/**
 * Settings, as on iOS (Walkful/Features/Settings/SettingsView.swift): the daily goal, units, move
 * reminders, how to add a widget, and privacy. Walkful Pro, the CSV export, rating, sharing and
 * feedback come with the features they belong to (#234).
 */
@Composable
fun SettingsScreen(
    state: SettingsState,
    onGoal: (Int) -> Unit,
    onAdaptiveGoal: (Boolean) -> Unit,
    onImperial: (Boolean) -> Unit,
    onReminders: (Boolean) -> Unit,
    onStartHour: (Int) -> Unit,
    onEndHour: (Int) -> Unit,
    onAllowBackground: () -> Unit,
    onNotificationSettings: () -> Unit,
    onPrivacy: () -> Unit,
    onDebugCheck: (() -> Unit)?,
) {
    ScreenColumn {
        ScreenHeader(stringResource(R.string.settings))

        Section(stringResource(R.string.daily_goal)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.steps_count, state.goal.stepsFormatted()),
                    style = MaterialTheme.typography.bodyLarge,
                    color = Palette.Text.primary,
                    modifier = Modifier.weight(1f),
                )
                StepButton("−", stringResource(R.string.goal_lower), state.goal > Settings.GOAL_RANGE.first) {
                    onGoal(state.goal - Settings.GOAL_STEP)
                }
                StepButton("+", stringResource(R.string.goal_higher), state.goal < Settings.GOAL_RANGE.last) {
                    onGoal(state.goal + Settings.GOAL_STEP)
                }
            }
            HorizontalDivider(color = Palette.Border.subtle)
            SwitchRow(stringResource(R.string.adaptive_goal), state.adaptiveGoal, onChange = onAdaptiveGoal)
            Caption(stringResource(if (state.adaptiveGoal) R.string.adaptive_goal_on else R.string.adaptive_goal_off))
        }

        Section(stringResource(R.string.units)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.distance),
                    style = MaterialTheme.typography.bodyLarge,
                    color = Palette.Text.primary,
                    modifier = Modifier.weight(1f),
                )
                SingleChoiceSegmentedButtonRow {
                    listOf(false to R.string.kilometres, true to R.string.miles).forEachIndexed { i, (imperial, label) ->
                        SegmentedButton(
                            selected = state.imperial == imperial,
                            onClick = { onImperial(imperial) },
                            shape = SegmentedButtonDefaults.itemShape(i, 2),
                            colors = SegmentedButtonDefaults.colors(
                                activeContainerColor = Palette.primarySubtle,
                                activeContentColor = Palette.primary,
                            ),
                            icon = {},
                        ) { Text(stringResource(label)) }
                    }
                }
            }
        }

        Section(stringResource(R.string.nudges)) {
            Reminders(state, onReminders, onStartHour, onEndHour, onAllowBackground, onNotificationSettings, onDebugCheck)
        }

        Section(stringResource(R.string.home_screen)) {
            Text(stringResource(R.string.add_widget), style = MaterialTheme.typography.bodyLarge, color = Palette.Text.primary)
            Caption(stringResource(R.string.add_widget_hint))
        }

        Section(stringResource(R.string.privacy_link)) {
            Row(
                Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onPrivacy).padding(vertical = Spacing.xs),
                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(painterResource(R.drawable.ic_lock), contentDescription = null, tint = Palette.primary, modifier = Modifier.size(20.dp))
                Text(
                    stringResource(R.string.health_data_stays),
                    style = MaterialTheme.typography.bodyLarge,
                    color = Palette.Text.primary,
                    modifier = Modifier.weight(1f),
                )
                Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null, tint = Palette.Text.tertiary)
            }
        }

        // The support pages tell people to read the version here, as on iOS.
        val context = LocalContext.current
        val version = remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }
        Text(
            "Walkful $version",
            style = MaterialTheme.typography.bodySmall,
            color = Palette.Text.tertiary,
            modifier = Modifier.fillMaxWidth().padding(bottom = Spacing.md),
        )
    }
}

@Composable
private fun Reminders(
    state: SettingsState,
    onReminders: (Boolean) -> Unit,
    onStartHour: (Int) -> Unit,
    onEndHour: (Int) -> Unit,
    onAllowBackground: () -> Unit,
    onNotificationSettings: () -> Unit,
    onDebugCheck: (() -> Unit)?,
) {
    val status = state.status
    // Without Health Connect's background read, a reminder can't know whether you sat still, so
    // the switch can't be turned on. Until the phone has been asked, the switch shows the setting.
    val canWork = status?.canWork ?: true
    SwitchRow(stringResource(R.string.move_reminders), state.reminders && canWork, enabled = canWork, onChange = onReminders)
    if (!canWork) {
        Caption(stringResource(R.string.reminders_unavailable))
        return
    }
    if (!state.reminders) {
        Caption(stringResource(R.string.reminders_offer))
        return
    }
    HourRow(stringResource(R.string.reminders_from), state.startHour, Nudge.START_HOURS, onStartHour)
    HourRow(stringResource(R.string.reminders_until), state.endHour, Nudge.END_HOURS, onEndHour)
    Caption(stringResource(R.string.reminders_caption))
    if (status != null && !status.backgroundGranted) {
        Notice(stringResource(R.string.reminders_need_background), stringResource(R.string.open_health_connect), onAllowBackground)
    }
    if (status != null && !status.notificationsAllowed) {
        Notice(stringResource(R.string.reminders_need_notifications), stringResource(R.string.open_notification_settings), onNotificationSettings)
    }
    if (onDebugCheck != null) {
        // Debug builds only: no translation, never in a store build.
        TextButton(onClick = onDebugCheck) { Text("Check for a reminder in 10 seconds (debug)") }
    }
}

/** A section: its title, and a card with its rows. */
@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        SectionTitle(title)
        Card {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) { content() }
        }
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            color = if (enabled) Palette.Text.primary else Palette.Text.tertiary,
            modifier = Modifier.weight(1f),
        )
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            enabled = enabled,
            colors = SwitchDefaults.colors(checkedTrackColor = Palette.primary, checkedThumbColor = Palette.onPrimary),
        )
    }
}

/** An hour on a 24-hour clock, picked from a short list, as iOS's pickers. */
@Composable
private fun HourRow(label: String, hour: Int, hours: IntRange, onPick: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = Palette.Text.primary, modifier = Modifier.weight(1f))
        Box {
            TextButton(onClick = { open = true }) {
                Text(hourLabel(hour), fontWeight = FontWeight.SemiBold, color = Palette.primary)
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                hours.forEach { h ->
                    DropdownMenuItem(
                        text = { Text(hourLabel(h)) },
                        onClick = {
                            open = false
                            onPick(h)
                        },
                    )
                }
            }
        }
    }
}

private fun hourLabel(hour: Int) = String.format(Locale.ROOT, "%02d:00", hour)

@Composable
private fun Caption(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = Palette.Text.tertiary)
}

/** Something a reminder needs that the phone doesn't give it yet, with the way to fix it. */
@Composable
private fun Notice(text: String, action: String, onAction: () -> Unit) {
    Column {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = Palette.Text.secondary)
        TextButton(onClick = onAction, contentPadding = PaddingValues(0.dp)) {
            Text(action, fontWeight = FontWeight.SemiBold, color = Palette.primary)
        }
    }
}
