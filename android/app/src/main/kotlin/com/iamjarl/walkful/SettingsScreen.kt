package com.iamjarl.walkful

import android.app.Application
import android.net.Uri
import android.provider.DocumentsContract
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.iamjarl.design.DesignTokens.Palette
import com.iamjarl.design.DesignTokens.Spacing
import com.iamjarl.walkful.core.CsvExport
import com.iamjarl.walkful.core.Feedback
import com.iamjarl.walkful.core.Nudge
import java.io.IOException
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class SettingsState(
    val goal: Int,
    val adaptiveGoal: Boolean,
    val imperial: Boolean,
    val reminders: Boolean,
    val startHour: Int,
    val endHour: Int,
    /** What reminders need on this phone; null until it has been asked. */
    val status: Nudges.Status? = null,
    /** How the last CSV export went; null before the first one, and when a setting has been changed since. */
    val export: Export? = null,
) {
    enum class Export { WORKING, SAVED, NO_STEPS, NOT_ALLOWED, FAILED }
}

/** Reads and writes [Settings], and asks what the move reminders need on this phone. */
class SettingsModel(app: Application) : AndroidViewModel(app) {
    private val settings = Settings(app)
    private val health = Health(app)

    var state by mutableStateOf(read(status = null))
        private set

    private fun read(status: Nudges.Status?, export: SettingsState.Export? = null) = SettingsState(
        goal = settings.dailyGoal,
        adaptiveGoal = settings.adaptiveGoal,
        imperial = settings.useImperial,
        reminders = settings.nudgesEnabled,
        startHour = settings.nudgeStartHour,
        endHour = settings.nudgeEndHour,
        status = status,
        export = export,
    )

    /** Reads again, and asks again what reminders need: the person may have changed it in Android's settings. */
    fun refresh() {
        state = read(state.status, state.export)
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

    /**
     * Health Connect doesn't let Walkful read steps, so there is nothing to export. Settings says so
     * and opens Health Connect; asking again shows no dialog after two refusals.
     */
    fun exportNotAllowed() {
        state = state.copy(export = SettingsState.Export.NOT_ALLOWED)
    }

    /**
     * Writes the daily steps as CSV to [uri], the file the person just named in Android's own file
     * picker. 53 weeks back, all that Walkful reads. The picker has already made the file, so an
     * export that comes to nothing takes it away again.
     */
    fun export(uri: Uri) {
        if (state.export == SettingsState.Export.WORKING) return
        state = state.copy(export = SettingsState.Export.WORKING)
        viewModelScope.launch {
            val result = try {
                val from = LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks(53)
                val days = CsvExport.fromFirstSteps(health.dailySteps(from))
                if (days.isEmpty()) {
                    SettingsState.Export.NO_STEPS
                } else {
                    write(uri, CsvExport.dailySteps(days))
                    SettingsState.Export.SAVED
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Health Connect refused the read, or the place it was to be saved did. Nothing about
                // the error is logged or sent.
                SettingsState.Export.FAILED
            }
            if (result != SettingsState.Export.SAVED) delete(uri)
            state = state.copy(export = result)
        }
    }

    private suspend fun write(uri: Uri, csv: String) = withContext(Dispatchers.IO) {
        val out = getApplication<Application>().contentResolver.openOutputStream(uri, "wt") ?: throw IOException("no file")
        out.use { it.write(csv.toByteArray()) }
    }

    private suspend fun delete(uri: Uri) = withContext(Dispatchers.IO) {
        // Not every place lets a file be deleted; then an empty one stays.
        runCatching { DocumentsContract.deleteDocument(getApplication<Application>().contentResolver, uri) }
    }
}

/**
 * Settings, as on iOS (Walkful/Features/Settings/SettingsView.swift): the daily goal, units, move
 * reminders, Walkful Pro, the CSV export, how to add a widget, feedback, and privacy. Rating and
 * sharing the app come when there is a page on Google Play to link to (#234).
 */
@Composable
fun SettingsScreen(
    state: SettingsState,
    store: StoreState,
    isPro: Boolean,
    onGoal: (Int) -> Unit,
    onAdaptiveGoal: (Boolean) -> Unit,
    onImperial: (Boolean) -> Unit,
    onReminders: (Boolean) -> Unit,
    onStartHour: (Int) -> Unit,
    onEndHour: (Int) -> Unit,
    onOpenHealthConnect: () -> Unit,
    onNotificationSettings: () -> Unit,
    onUnlock: () -> Unit,
    onRestore: () -> Unit,
    onExport: () -> Unit,
    onFeedback: () -> Unit,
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
            Reminders(state, onReminders, onStartHour, onEndHour, onOpenHealthConnect, onNotificationSettings, onDebugCheck)
        }

        Section(stringResource(R.string.pro_name)) {
            if (isPro) {
                LinkRow(stringResource(R.string.pro_unlocked), icon = R.drawable.ic_check_circle, onClick = null)
            } else {
                Column {
                    LinkRow(
                        stringResource(R.string.pro_unlock),
                        icon = R.drawable.ic_lock,
                        trailing = R.drawable.ic_chevron_right,
                        onClick = onUnlock,
                    )
                    TextButton(onClick = onRestore, enabled = !store.isBusy, contentPadding = PaddingValues(0.dp)) {
                        Text(stringResource(R.string.pro_restore), color = Palette.Text.secondary)
                    }
                }
                StoreMessage(store)
            }
        }

        Section(stringResource(R.string.your_data)) {
            val working = state.export == SettingsState.Export.WORKING
            Column {
                LinkRow(
                    stringResource(R.string.export_steps),
                    icon = R.drawable.ic_save,
                    trailing = if (isPro) null else R.drawable.ic_lock,
                    onClick = (if (isPro) onExport else onUnlock).takeIf { !working },
                )
                // How it went, under the row it belongs to, and read aloud when it changes.
                val result = when (state.export) {
                    SettingsState.Export.SAVED -> R.string.export_saved
                    SettingsState.Export.NO_STEPS -> R.string.export_no_steps
                    SettingsState.Export.FAILED -> R.string.export_failed
                    SettingsState.Export.NOT_ALLOWED, SettingsState.Export.WORKING, null -> null
                }
                Box(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                    if (result != null) {
                        Text(stringResource(result), style = MaterialTheme.typography.bodyMedium, color = Palette.Text.secondary)
                    }
                }
            }
            if (state.export == SettingsState.Export.NOT_ALLOWED) {
                Notice(stringResource(R.string.export_not_allowed), stringResource(R.string.open_health_connect), onOpenHealthConnect)
            }
            Caption(stringResource(if (isPro) R.string.export_caption else R.string.export_pro))
        }

        Section(stringResource(R.string.home_screen)) {
            Text(stringResource(R.string.add_widget), style = MaterialTheme.typography.bodyLarge, color = Palette.Text.primary)
            Caption(stringResource(R.string.add_widget_hint))
        }

        Section(stringResource(R.string.feedback)) {
            LinkRow(stringResource(R.string.send_feedback), icon = R.drawable.ic_mail, onClick = onFeedback)
            Caption(stringResource(R.string.feedback_caption, Feedback.ADDRESS))
        }

        Section(stringResource(R.string.privacy_link)) {
            LinkRow(
                stringResource(R.string.health_data_stays),
                icon = R.drawable.ic_lock,
                trailing = R.drawable.ic_chevron_right,
                onClick = onPrivacy,
            )
            Caption(stringResource(R.string.privacy_telemetry))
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
    onOpenHealthConnect: () -> Unit,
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
        Notice(stringResource(R.string.reminders_need_background), stringResource(R.string.open_health_connect), onOpenHealthConnect)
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

/** A row that does something when it's tapped. Without [onClick] it can't be, and reads as text. */
@Composable
private fun LinkRow(label: String, icon: Int, trailing: Int? = null, onClick: (() -> Unit)?) {
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(vertical = Spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = Palette.primary, modifier = Modifier.size(20.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge, color = Palette.Text.primary, modifier = Modifier.weight(1f))
        if (trailing != null) {
            Icon(painterResource(trailing), contentDescription = null, tint = Palette.Text.tertiary, modifier = Modifier.size(20.dp))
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

/** Something the phone doesn't let Walkful do yet, with the way to fix it. */
@Composable
private fun Notice(text: String, action: String, onAction: () -> Unit) {
    Column {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = Palette.Text.secondary)
        TextButton(onClick = onAction, contentPadding = PaddingValues(0.dp)) {
            Text(action, fontWeight = FontWeight.SemiBold, color = Palette.primary)
        }
    }
}
