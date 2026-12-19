package com.iamjarl.walkful

import android.content.Intent
import android.health.connect.HealthConnectManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.iamjarl.design.DesignTokens.Palette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The app's tabs, as on iOS. Settings comes with the features it sets (#234). */
private enum class Tab(val label: Int, val icon: Int) {
    TODAY(R.string.today, R.drawable.ic_tab_today),
    INSIGHTS(R.string.insights, R.drawable.ic_tab_insights),
}

/**
 * Walkful on Android (#234): Today and Insights so far; the rest of the agreed scope follows.
 * Colours, spacing and type come from the IAMJARL design tokens (Theme.kt).
 */
class MainActivity : ComponentActivity() {
    private val today: TodayModel by viewModels()
    private val insights: InsightsModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        ProStatus.load(this)
        setContent {
            WalkfulTheme {
                var tab by rememberSaveable { mutableStateOf(Tab.TODAY) }
                val scope = rememberCoroutineScope()
                val askHealthConnect = rememberLauncherForActivityResult(
                    PermissionController.createRequestPermissionResultContract(),
                ) {
                    today.refresh()
                    insights.refresh(force = true)
                }

                // Read while a tab is on screen. Today reads again every minute, as Health Connect
                // takes the phone's own steps about once a minute; Insights reads when it is shown
                // and its figures are older than a few minutes, or Pro has just been switched on.
                val lifecycle = LocalLifecycleOwner.current.lifecycle
                val isPro = ProStatus.isPro
                LaunchedEffect(lifecycle, tab, isPro) {
                    lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                        when (tab) {
                            Tab.TODAY -> while (true) {
                                today.refresh()
                                delay(60_000)
                            }
                            Tab.INSIGHTS -> insights.refresh()
                        }
                    }
                }

                val connect = { askHealthConnect.launch(today.health.permissions()) }
                // Each tab keeps its scroll position while the other is shown, as on iOS.
                val saved = rememberSaveableStateHolder()
                Box(Modifier.fillMaxSize().background(Aurora.backdrop())) {
                    Scaffold(
                        containerColor = Color.Transparent,
                        bottomBar = { TabBar(tab) { tab = it } },
                    ) { padding ->
                        Box(Modifier.padding(padding).consumeWindowInsets(padding)) {
                            saved.SaveableStateProvider(tab) {
                                when (tab) {
                                    Tab.TODAY -> TodayScreen(
                                        state = today.state,
                                        onConnect = connect,
                                        onOpenHealthConnect = {
                                            startActivity(
                                                Intent(HealthConnectManager.ACTION_MANAGE_HEALTH_PERMISSIONS)
                                                    .putExtra(Intent.EXTRA_PACKAGE_NAME, packageName),
                                            )
                                        },
                                        onPrivacy = { startActivity(Intent(this@MainActivity, PrivacyActivity::class.java)) },
                                        onRetry = { today.refresh() },
                                        onSample = if (SampleSteps.AVAILABLE) {
                                            {
                                                scope.launch {
                                                    val needed = SampleSteps.permissions(today.health) + today.health.permissions()
                                                    if (today.health.granted().containsAll(needed)) {
                                                        SampleSteps.write(today.health)
                                                        today.refresh()
                                                        insights.refresh(force = true)
                                                    } else {
                                                        askHealthConnect.launch(needed)
                                                    }
                                                }
                                            }
                                        } else {
                                            null
                                        },
                                    )
                                    Tab.INSIGHTS -> InsightsScreen(
                                        state = insights.state,
                                        isPro = isPro,
                                        onConnect = connect,
                                        onRetry = { insights.refresh(force = true) },
                                        onDebugPro = if (DebugPro.AVAILABLE) {
                                            { on -> ProStatus.setForDebug(this@MainActivity, on) }
                                        } else {
                                            null
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TabBar(selected: Tab, onSelect: (Tab) -> Unit) {
    NavigationBar(containerColor = Palette.Surface.raised, tonalElevation = 0.dp) {
        Tab.entries.forEach { tab ->
            NavigationBarItem(
                selected = tab == selected,
                onClick = { onSelect(tab) },
                icon = { Icon(painterResource(tab.icon), contentDescription = null) },
                label = { Text(stringResource(tab.label)) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = Palette.primary,
                    selectedTextColor = Palette.primary,
                    indicatorColor = Palette.primarySubtle,
                    unselectedIconColor = Palette.Text.tertiary,
                    unselectedTextColor = Palette.Text.tertiary,
                ),
            )
        }
    }
}
