package com.iamjarl.walkful

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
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
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.iamjarl.design.DesignTokens.Palette
import com.iamjarl.walkful.core.IntervalWalk
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The app's tabs, as on iOS. */
private enum class Tab(val label: Int, val icon: Int) {
    TODAY(R.string.today, R.drawable.ic_tab_today),
    INSIGHTS(R.string.insights, R.drawable.ic_tab_insights),
    SETTINGS(R.string.settings, R.drawable.ic_tab_settings),
}

/**
 * Walkful on Android (#234): Today, Insights, Settings, the interval-walking coach, the Home Screen
 * widgets and move reminders so far; the rest of the agreed scope follows.
 * Colours, spacing and type come from the IAMJARL design tokens (Theme.kt).
 */
class MainActivity : ComponentActivity() {
    private val today: TodayModel by viewModels()
    private val insights: InsightsModel by viewModels()
    private val settingsModel: SettingsModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        ProStatus.load(this)
        // The widgets' background refresh runs while one is on the Home Screen, and their pictures
        // in the widget picker are set once per version. The reminders' check runs while they are
        // on. Off the main thread: all of it asks the system.
        lifecycleScope.launch(Dispatchers.Default) {
            Widgets.checkRefresh(this@MainActivity)
            Widgets.publishPreviews(this@MainActivity)
            Nudges.sync(this@MainActivity)
        }
        setContent {
            WalkfulTheme {
                var tab by rememberSaveable { mutableStateOf(Tab.TODAY) }
                val scope = rememberCoroutineScope()
                val askHealthConnect = rememberLauncherForActivityResult(
                    PermissionController.createRequestPermissionResultContract(),
                ) {
                    today.refresh()
                    insights.refresh(force = true)
                    settingsModel.refresh()
                }

                // Turning reminders on asks for what they need, one thing at a time: notifications,
                // then Health Connect's background read of steps. The setting is on whatever the
                // answers; Settings says what is missing, and how to give it.
                val askReminderAccess = rememberLauncherForActivityResult(
                    PermissionController.createRequestPermissionResultContract(),
                ) { settingsModel.refresh() }
                val askNotifications = rememberLauncherForActivityResult(RequestPermission()) {
                    scope.launch {
                        if (!Nudges.status(this@MainActivity).backgroundGranted) askReminderAccess.launch(Nudges.healthPermissions)
                        settingsModel.refresh()
                    }
                }
                val turnOnReminders: () -> Unit = {
                    settingsModel.setReminders(true)
                    scope.launch {
                        val status = Nudges.status(this@MainActivity)
                        if (status.canWork) {
                            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                                askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else if (!status.backgroundGranted) {
                                askReminderAccess.launch(Nudges.healthPermissions)
                            }
                        }
                        settingsModel.refresh()
                    }
                }
                // Health Connect's own settings, where its app permissions are. Its page for one
                // app's permissions (ACTION_MANAGE_HEALTH_PERMISSIONS) is for the system only, and
                // starting it from an app crashes with a SecurityException.
                val openHealthConnect = {
                    startActivity(Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS))
                }

                // Read while a tab is on screen. Today reads again every minute, as Health Connect
                // takes the phone's own steps about once a minute; Insights reads when it is shown
                // and its figures are older than a few minutes, or Pro has just been switched on.
                val lifecycle = LocalLifecycleOwner.current.lifecycle
                val isPro = ProStatus.isPro
                LaunchedEffect(lifecycle, tab, isPro) {
                    lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                        // What reminders need can change in Android's settings while Walkful is away.
                        settingsModel.refresh()
                        when (tab) {
                            Tab.TODAY -> while (true) {
                                today.refresh()
                                delay(60_000)
                            }
                            Tab.INSIGHTS -> insights.refresh()
                            Tab.SETTINGS -> Unit
                        }
                    }
                }

                // The coach covers the tabs while it is open, and always while a walk is on, as the
                // full-screen coach on iOS. A walk goes on in the background; back leaves it be.
                val walk by Coach.walk.collectAsStateWithLifecycle()
                val cuesUnavailable by Coach.cuesUnavailable.collectAsStateWithLifecycle()
                var coachOpen by rememberSaveable { mutableStateOf(false) }
                var phaseSeconds by rememberSaveable { mutableIntStateOf(IntervalWalk.PHASE_SECONDS) }
                // Physical activity lets the walk run in a pocket, notifications show it there. The
                // walk starts whatever the answer, as on iOS.
                val askForCoach = rememberLauncherForActivityResult(RequestMultiplePermissions()) {
                    Coach.start(this@MainActivity, phaseSeconds)
                }
                if (coachOpen || walk.hasStarted) {
                    BackHandler(enabled = !walk.hasStarted) { coachOpen = false }
                    Box(Modifier.fillMaxSize().background(Aurora.backdrop())) {
                        CoachScreen(
                            walk = walk,
                            isPro = isPro,
                            cuesUnavailable = cuesUnavailable,
                            onRounds = Coach::setRounds,
                            onStart = { seconds ->
                                val missing = COACH_PERMISSIONS.filter {
                                    checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED
                                }
                                if (missing.isEmpty()) {
                                    Coach.start(this@MainActivity, seconds)
                                } else {
                                    phaseSeconds = seconds
                                    askForCoach.launch(missing.toTypedArray())
                                }
                            },
                            onTogglePause = { Coach.togglePause(this@MainActivity) },
                            onEnd = {
                                Coach.stop()
                                coachOpen = false
                            },
                            onDone = {
                                Coach.done(this@MainActivity)
                                coachOpen = false
                            },
                            onClose = { coachOpen = false },
                            onOpenSettings = {
                                startActivity(
                                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)),
                                )
                            },
                        )
                    }
                    return@WalkfulTheme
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
                                        onOpenHealthConnect = openHealthConnect,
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
                                        isPro = isPro,
                                        onCoach = { coachOpen = true },
                                    )
                                    Tab.INSIGHTS -> InsightsScreen(
                                        state = insights.state,
                                        isPro = isPro,
                                        onConnect = connect,
                                        onRetry = { insights.refresh(force = true) },
                                        onTurnOnReminders = settingsModel.state.let {
                                            if (!it.reminders && it.status?.canWork == true) turnOnReminders else null
                                        },
                                        onDebugPro = if (DebugPro.AVAILABLE) {
                                            { on -> ProStatus.setForDebug(this@MainActivity, on) }
                                        } else {
                                            null
                                        },
                                    )
                                    Tab.SETTINGS -> SettingsScreen(
                                        state = settingsModel.state,
                                        onGoal = settingsModel::setGoal,
                                        onAdaptiveGoal = settingsModel::setAdaptiveGoal,
                                        onImperial = settingsModel::setImperial,
                                        onReminders = { on -> if (on) turnOnReminders() else settingsModel.setReminders(false) },
                                        onStartHour = settingsModel::setStartHour,
                                        onEndHour = settingsModel::setEndHour,
                                        onAllowBackground = openHealthConnect,
                                        onNotificationSettings = {
                                            startActivity(
                                                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                                    .putExtra(Settings.EXTRA_APP_PACKAGE, packageName),
                                            )
                                        },
                                        onPrivacy = { startActivity(Intent(this@MainActivity, PrivacyActivity::class.java)) },
                                        onDebugCheck = if (DebugNudge.AVAILABLE) {
                                            { DebugNudge.checkSoon(this@MainActivity) }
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

private val COACH_PERMISSIONS = listOf(Manifest.permission.ACTIVITY_RECOGNITION, Manifest.permission.POST_NOTIFICATIONS)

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
