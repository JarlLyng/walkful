package com.iamjarl.walkful

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.iamjarl.design.DesignTokens.Palette
import com.iamjarl.design.DesignTokens.Spacing

/** What Pro holds, in iOS's words (Walkful/Features/Paywall/PaywallView.swift). */
private enum class Benefit(val icon: Int, val title: Int, val body: Int) {
    INSIGHTS(R.drawable.ic_tab_insights, R.string.insights, R.string.pro_insights),
    COACH(R.drawable.ic_tab_today, R.string.pro_coach_title, R.string.pro_coach),
    PRIVATE(R.drawable.ic_lock, R.string.pro_private_title, R.string.pro_private),
}

/**
 * Walkful Pro: what it holds and one button that buys it. The button works without a price too, and
 * then a tap asks Google Play again, so a missing connection is said out loud rather than looking
 * like a dead button (#134).
 */
@Composable
fun PaywallScreen(state: StoreState, onBuy: () -> Unit, onRestore: () -> Unit, onClose: () -> Unit) {
    // The button stays at the bottom, as on iOS, and the page scrolls when large text needs it to.
    BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .heightIn(min = maxHeight)
                .padding(Spacing.xl),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(bottom = Spacing.xl),
                verticalArrangement = Arrangement.spacedBy(Spacing.xl),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    Text(
                        stringResource(R.string.pro_name),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = Palette.Text.primary,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(stringResource(R.string.pro_subtitle), style = MaterialTheme.typography.bodyLarge, color = Palette.Text.secondary)
                }
                Benefit.entries.forEach { BenefitRow(it) }
            }
            Column(Modifier.widthIn(max = 560.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                StoreMessage(state)
                PrimaryButton(
                    state.price?.let { stringResource(R.string.pro_unlock_price, it) } ?: stringResource(R.string.pro_unlock),
                    enabled = !state.isBusy,
                    onClick = onBuy,
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = onRestore, enabled = !state.isBusy, modifier = Modifier.weight(1f, fill = false)) {
                        Text(stringResource(R.string.pro_restore), color = Palette.Text.secondary)
                    }
                    TextButton(onClick = onClose, modifier = Modifier.weight(1f, fill = false)) {
                        Text(stringResource(R.string.not_now), color = Palette.Text.secondary)
                    }
                }
            }
        }
    }
}

/** How a purchase or a restore went, read aloud when it changes. */
@Composable
fun StoreMessage(state: StoreState) {
    Box(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
        state.status.message?.let {
            Text(stringResource(it), style = MaterialTheme.typography.bodyMedium, color = Palette.Text.secondary)
        }
    }
}

@Composable
private fun BenefitRow(benefit: Benefit) {
    Row(
        Modifier.semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        Icon(painterResource(benefit.icon), contentDescription = null, tint = Palette.primary, modifier = Modifier.size(24.dp))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                stringResource(benefit.title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = Palette.Text.primary,
            )
            Text(stringResource(benefit.body), style = MaterialTheme.typography.bodyMedium, color = Palette.Text.secondary)
        }
    }
}
