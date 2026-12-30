package com.iamjarl.walkful

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.iamjarl.design.DesignTokens.Palette
import com.iamjarl.walkful.core.Feedback
import com.iamjarl.walkful.core.IntervalWalk
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The app's tabs, as on iOS. */
private enum class Tab(val label: Int, val icon: Int, val screen: Telemetry.Screen) {
    TODAY(R.string.today, R.drawable.ic_tab_today, Telemetry.Screen.TODAY),
    INSIGHTS(R.string.insights, R.drawable.ic_tab_insights, Telemetry.Screen.INSIGHTS),
    SETTINGS(R.string.settings, R.drawable.ic_tab_settings, Telemetry.Screen.SETTINGS),
}

/**
 * Walkful on Android (#234): Today, Insights, Settings, the interval-walking coach, the Home Screen
 * widgets, move reminders, the CSV export, the shared progress card and Walkful Pro.
 * Colours, spacing and type come from the IAMJARL design tokens (Theme.kt).
 */
class MainActivity : ComponentActivity() {
    private val today: TodayModel by viewModels()
    private val insights: InsightsModel by viewModels()
    private val settingsModel: SettingsModel by viewModels()
    private val store: StoreModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        ProStatus.load(this)
        if (savedInstanceState == null) DebugTelemetry.check(intent)
        // The widgets' background refresh runs while one is on the Home Screen, and their pictures
        // in the widget picker are set once per version. The reminders' check runs while they are
        // on. Off the main thread: all of it asks the system.
        lifecycleScope.launch(Dispatchers.Default) {
            Widgets.checkRefresh(this@MainActivity)
            Widgets.publishPreviews(this@MainActivity)
            Nudges.sync(this@MainActivity)
            Sharing.clearOld(this@MainActivity)
        }
        setContent {
            WalkfulTheme {
                var tab by rememberSaveable { mutableStateOf(Tab.TODAY) }
                val scope = rememberCoroutineScope()
                var connectRefused by rememberSaveable { mutableStateOf(false) }
                val askHealthConnect = rememberLauncherForActivityResult(
                    PermissionController.createRequestPermissionResultContract(),
                ) { granted ->
                    connectRefused = Health.STEPS !in granted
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
                    Telemetry.remindersTurnedOn()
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

                // What the account owns can change while Walkful is away: a payment that went through,
                // or a refund.
                LaunchedEffect(lifecycle) {
                    lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { store.refresh() }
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
                // Before the coach, which covers the tab: closing it doesn't open the tab again, as on iOS.
                CountOpened(tab.screen)
                if ((coachOpen && isPro) || walk.hasStarted) {
                    CountOpened(Telemetry.Screen.COACH)
                    BackHandler(enabled = !walk.hasStarted) { coachOpen = false }
                    Box(Modifier.fillMaxSize().background(Aurora.backdrop())) {
                        CoachScreen(
                            walk = walk,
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

                // The paywall covers the tabs too, and goes as soon as Pro is open.
                var paywallOpen by rememberSaveable { mutableStateOf(false) }
                LaunchedEffect(isPro) { if (isPro) paywallOpen = false }
                if (paywallOpen && !isPro) {
                    val close = {
                        paywallOpen = false
                        store.clearMessage()
                    }
                    CountOpened(Telemetry.Screen.PAYWALL)
                    BackHandler(onBack = close)
                    LaunchedEffect(Unit) { store.paywallOpened() }
                    Box(Modifier.fillMaxSize().background(Aurora.backdrop())) {
                        PaywallScreen(store.state, onBuy = { store.buy(this@MainActivity) }, onRestore = store::restore, onClose = close)
                    }
                    return@WalkfulTheme
                }
                val openPaywall = { paywallOpen = true }

                val connect = Connect(
                    refused = connectRefused,
                    ask = { askHealthConnect.launch(today.health.permissions()) },
                    openSettings = openHealthConnect,
                )
                val saveCsv = rememberLauncherForActivityResult(CreateDocument("text/csv")) { uri ->
                    if (uri != null) settingsModel.export(uri)
                }
                // Each tab keeps its scroll position while the other is shown, as on iOS.
                val saved = rememberSaveableStateHolder()
                Box(Modifier.fillMaxSize().background(Aurora.backdrop())) {
                    Scaffold(
                        containerColor = Color.Transparent,
                        bottomBar = {
                            TabBar(tab) {
                                tab = it
                                store.clearMessage()
                            }
                        },
                    ) { padding ->
                        Box(Modifier.padding(padding).consumeWindowInsets(padding)) {
                            saved.SaveableStateProvider(tab) {
                                when (tab) {
                                    Tab.TODAY -> {
                                        GoalReached(today, this@MainActivity)
                                        TodayScreen(
                                            state = today.state,
                                            connect = connect,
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
                                            onCoach = { if (isPro) coachOpen = true else openPaywall() },
                                            onShare = { today.shareCard(isPro)?.let { card -> scope.launch { share(card) } } },
                                        )
                                    }
                                    Tab.INSIGHTS -> InsightsScreen(
                                        state = insights.state,
                                        isPro = isPro,
                                        connect = connect,
                                        onRetry = { insights.refresh(force = true) },
                                        onTurnOnReminders = settingsModel.state.let {
                                            if (!it.reminders && it.status?.canWork == true) turnOnReminders else null
                                        },
                                        onUnlock = openPaywall,
                                        onDebugPro = if (DebugPro.AVAILABLE) {
                                            { on -> ProStatus.setForDebug(this@MainActivity, on) }
                                        } else {
                                            null
                                        },
                                    )
                                    Tab.SETTINGS -> SettingsScreen(
                                        state = settingsModel.state,
                                        store = store.state,
                                        isPro = isPro,
                                        onGoal = settingsModel::setGoal,
                                        onAdaptiveGoal = settingsModel::setAdaptiveGoal,
                                        onImperial = settingsModel::setImperial,
                                        onReminders = { on -> if (on) turnOnReminders() else settingsModel.setReminders(false) },
                                        onStartHour = settingsModel::setStartHour,
                                        onEndHour = settingsModel::setEndHour,
                                        onOpenHealthConnect = openHealthConnect,
                                        onNotificationSettings = {
                                            startActivity(
                                                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                                    .putExtra(Settings.EXTRA_APP_PACKAGE, packageName),
                                            )
                                        },
                                        onUnlock = openPaywall,
                                        onRestore = store::restore,
                                        onExport = {
                                            scope.launch {
                                                if (today.health.stepsNotAllowed()) {
                                                    settingsModel.exportNotAllowed()
                                                } else {
                                                    saveCsv.launch("walkful-steps.csv")
                                                }
                                            }
                                        },
                                        onFeedback = ::sendFeedback,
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

    private suspend fun share(card: ShareCard) {
        try {
            Sharing.share(this, card)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Most likely no room for the picture. Nothing about the error is logged or sent.
            Toast.makeText(this, R.string.share_failed, Toast.LENGTH_LONG).show()
        }
    }

    /** Opens the person's own mail app with the address and the versions filled in, as on iOS (#182). */
    private fun sendFeedback() {
        val info = packageManager.getPackageInfo(packageName, 0)
        val uri = Feedback.mailUri(info.versionName.orEmpty(), info.longVersionCode, Build.VERSION.RELEASE).toUri()
        try {
            startActivity(Intent(Intent.ACTION_SENDTO, uri))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, getString(R.string.feedback_no_mail, Feedback.ADDRESS), Toast.LENGTH_LONG).show()
        }
    }
}

private val COACH_PERMISSIONS = listOf(Manifest.permission.ACTIVITY_RECOGNITION, Manifest.permission.POST_NOTIFICATIONS)

/** Counts a screen each time it's opened, as on iOS. Turning the phone doesn't open it again. */
@Composable
private fun CountOpened(screen: Telemetry.Screen) {
    var counted by rememberSaveable { mutableStateOf<Telemetry.Screen?>(null) }
    LaunchedEffect(screen) {
        if (counted != screen) Telemetry.screenOpened(screen)
        counted = screen
    }
}

/**
 * Marks the goal once a day with a haptic, and at such a moment asks once ever for a review, as on
 * iOS. Only while Today itself is on screen, so never during a walk or over the paywall.
 */
@Composable
private fun GoalReached(today: TodayModel, activity: ComponentActivity) {
    val haptics = LocalHapticFeedback.current
    val state = today.state
    LaunchedEffect(state.today?.steps, state.goal, state.date) {
        if (!today.takeGoalMoment()) return@LaunchedEffect
        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        if (today.asksForReview()) {
            delay(1_500)
            if (Review.ask(activity)) today.reviewAsked()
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
