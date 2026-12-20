package com.iamjarl.walkful

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.iamjarl.design.DesignTokens
import com.iamjarl.design.DesignTokens.Palette
import com.iamjarl.design.DesignTokens.Spacing
import com.iamjarl.walkful.core.IntervalWalk

/**
 * The interval walk, as the iOS CoachView: the plan before it starts, the phase with a ring and the
 * time left while it runs, and a word at the end. Without Pro the plan shows what Pro holds instead
 * of the start button; Play Billing comes in its own milestone (#234).
 */
@Composable
fun CoachScreen(
    walk: IntervalWalk,
    isPro: Boolean,
    cuesUnavailable: Boolean,
    onRounds: (Int) -> Unit,
    onStart: (phaseSeconds: Int) -> Unit,
    onTogglePause: () -> Unit,
    onEnd: () -> Unit,
    onDone: () -> Unit,
    onClose: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        // While the screen is in front the finished walk shows here, not as a notification, and
        // coming back to it catches up on any time spent away at once.
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    Coach.onScreen = true
                    Coach.catchUp(context)
                }
                Lifecycle.Event.ON_PAUSE -> Coach.onScreen = false
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            Coach.onScreen = false
        }
    }

    // Centred on the screen, and scrolling when large text makes it taller than the screen.
    BoxWithConstraints(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .heightIn(min = maxHeight)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(Spacing.xl),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Column(
                Modifier.widthIn(max = 560.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(Spacing.lg),
            ) {
                when {
                    walk.isFinished -> Finished(walk, onDone)
                    walk.hasStarted -> Active(walk, cuesUnavailable, onTogglePause, onEnd, onOpenSettings)
                    else -> Intro(walk, isPro, onRounds, onStart, onClose)
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.Intro(
    walk: IntervalWalk,
    isPro: Boolean,
    onRounds: (Int) -> Unit,
    onStart: (Int) -> Unit,
    onClose: () -> Unit,
) {
    Icon(painterResource(R.drawable.ic_tab_today), contentDescription = null, tint = Palette.primary, modifier = Modifier.size(40.dp))
    Text(
        stringResource(R.string.coach_title),
        style = MaterialTheme.typography.headlineMedium,
        fontWeight = FontWeight.SemiBold,
        color = Palette.Text.primary,
        modifier = Modifier.semantics { heading() },
    )
    Text(stringResource(R.string.coach_intro), style = MaterialTheme.typography.bodyLarge, color = Palette.Text.secondary)

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            pluralStringResource(R.plurals.coach_rounds, walk.rounds, walk.rounds),
            style = MaterialTheme.typography.bodyMedium,
            color = Palette.Text.primary,
            modifier = Modifier.weight(1f),
        )
        StepButton("−", stringResource(R.string.coach_fewer_rounds), walk.rounds > IntervalWalk.MIN_ROUNDS) { onRounds(walk.rounds - 1) }
        StepButton("+", stringResource(R.string.coach_more_rounds), walk.rounds < IntervalWalk.MAX_ROUNDS) { onRounds(walk.rounds + 1) }
    }
    Text(
        pluralStringResource(R.plurals.coach_about_brisk, walk.briskMinutes, walk.briskMinutes),
        style = MaterialTheme.typography.bodySmall,
        color = Palette.Text.tertiary,
    )

    if (isPro) {
        PrimaryButton(stringResource(R.string.coach_start)) { onStart(IntervalWalk.PHASE_SECONDS) }
        if (DebugPro.AVAILABLE) {
            // Debug builds only: no translation, never in a store build.
            TextButton(onClick = { onStart(10) }, modifier = Modifier.fillMaxWidth()) {
                Text("Start with 10-second phases (debug)")
            }
        }
    } else {
        Card {
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.md), verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_lock), contentDescription = null, tint = Palette.Text.tertiary, modifier = Modifier.size(20.dp))
                Text(stringResource(R.string.coach_pro), style = MaterialTheme.typography.bodyMedium, color = Palette.Text.secondary)
            }
        }
    }
    TextButton(onClick = onClose, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.coach_not_now), color = Palette.Text.secondary)
    }
}

@Composable
private fun StepButton(symbol: String, description: String, enabled: Boolean, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(DesignTokens.Radius.md),
        modifier = Modifier.padding(start = Spacing.sm),
    ) {
        // The button reads as its description, "Fewer rounds", not as the symbol.
        Text(
            symbol,
            style = MaterialTheme.typography.titleMedium,
            color = if (enabled) Palette.Text.primary else Palette.Text.tertiary,
            modifier = Modifier.clearAndSetSemantics { contentDescription = description },
        )
    }
}

@Composable
private fun ColumnScope.Active(
    walk: IntervalWalk,
    cuesUnavailable: Boolean,
    onTogglePause: () -> Unit,
    onEnd: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Text(
        stringResource(R.string.coach_round, walk.currentRound, walk.rounds),
        style = MaterialTheme.typography.bodyMedium,
        color = Palette.Text.tertiary,
        modifier = Modifier.align(Alignment.CenterHorizontally),
    )
    Text(
        stringResource(walk.phase.title),
        style = MaterialTheme.typography.headlineLarge,
        fontWeight = FontWeight.SemiBold,
        color = if (walk.phase == IntervalWalk.Phase.BRISK) Palette.primary else Palette.Text.secondary,
        modifier = Modifier.align(Alignment.CenterHorizontally),
    )
    val ringLabel = pluralStringResource(
        R.plurals.coach_ring_label,
        walk.remaining,
        stringResource(walk.phase.title),
        walk.remaining,
        walk.currentRound,
        walk.rounds,
    )
    Box(
        Modifier
            .align(Alignment.CenterHorizontally)
            .clearAndSetSemantics { contentDescription = ringLabel },
        contentAlignment = Alignment.Center,
    ) {
        ProgressRing(walk.phaseProgress.toFloat(), Modifier.size(220.dp))
        Text(
            "%d:%02d".format(walk.remaining / 60, walk.remaining % 60),
            style = DesignTokens.Typography.numeral(DesignTokens.Typography.Numeral.md, FontWeight.SemiBold),
            color = Palette.Text.primary,
        )
    }
    if (cuesUnavailable) {
        Text(
            stringResource(R.string.coach_cues_off),
            style = MaterialTheme.typography.bodySmall,
            color = Palette.Text.tertiary,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        TextButton(onClick = onOpenSettings, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text(stringResource(R.string.coach_open_settings), color = Palette.primary)
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
        SecondaryButton(stringResource(if (walk.isRunning) R.string.coach_pause else R.string.coach_resume), Modifier.weight(1f), onTogglePause)
        SecondaryButton(stringResource(R.string.coach_end), Modifier.weight(1f), onEnd)
    }
}

@Composable
private fun ColumnScope.Finished(walk: IntervalWalk, onDone: () -> Unit) {
    Icon(
        painterResource(R.drawable.ic_check_circle),
        contentDescription = null,
        tint = Palette.primary,
        modifier = Modifier.size(48.dp).align(Alignment.CenterHorizontally),
    )
    Text(
        stringResource(R.string.coach_nice_walk),
        style = MaterialTheme.typography.headlineMedium,
        fontWeight = FontWeight.SemiBold,
        color = Palette.Text.primary,
        modifier = Modifier.align(Alignment.CenterHorizontally).semantics { heading() },
    )
    Text(
        pluralStringResource(R.plurals.coach_completed, walk.rounds, walk.rounds, walk.briskMinutes),
        style = MaterialTheme.typography.bodyLarge,
        color = Palette.Text.secondary,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
    PrimaryButton(stringResource(R.string.coach_done), onDone)
}

@Composable
private fun PrimaryButton(title: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(DesignTokens.Radius.md),
        colors = ButtonDefaults.buttonColors(containerColor = Palette.primary, contentColor = Palette.onPrimary),
    ) { Text(title, modifier = Modifier.padding(vertical = Spacing.xs)) }
}

@Composable
private fun SecondaryButton(title: String, modifier: Modifier, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = modifier, shape = RoundedCornerShape(DesignTokens.Radius.md)) {
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            color = Palette.Text.primary,
            modifier = Modifier.padding(vertical = Spacing.xs),
        )
    }
}
