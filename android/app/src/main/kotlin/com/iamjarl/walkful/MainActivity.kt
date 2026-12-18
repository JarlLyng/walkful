package com.iamjarl.walkful

import android.content.Intent
import android.health.connect.HealthConnectManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Walkful on Android (#234). One screen for now, Today; the rest of the agreed scope follows.
 * Colours, spacing and type come from the IAMJARL design tokens (Theme.kt).
 */
class MainActivity : ComponentActivity() {
    private val model: TodayModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            WalkfulTheme {
                val scope = rememberCoroutineScope()
                val askHealthConnect = rememberLauncherForActivityResult(
                    PermissionController.createRequestPermissionResultContract(),
                ) { model.refresh() }

                // While Today is on screen, read again every minute: Health Connect takes the phone's
                // own steps about once a minute. Coming back to the app reads at once.
                val lifecycle = LocalLifecycleOwner.current.lifecycle
                LaunchedEffect(lifecycle) {
                    lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                        while (true) {
                            model.refresh()
                            delay(60_000)
                        }
                    }
                }

                TodayScreen(
                    state = model.state,
                    onConnect = { askHealthConnect.launch(model.health.permissions()) },
                    onOpenHealthConnect = {
                        startActivity(
                            Intent(HealthConnectManager.ACTION_MANAGE_HEALTH_PERMISSIONS)
                                .putExtra(Intent.EXTRA_PACKAGE_NAME, packageName),
                        )
                    },
                    onPrivacy = { startActivity(Intent(this, PrivacyActivity::class.java)) },
                    onRetry = { model.refresh() },
                    onSample = if (SampleSteps.AVAILABLE) {
                        {
                            scope.launch {
                                val needed = SampleSteps.permissions(model.health)
                                if (model.health.granted().containsAll(needed)) {
                                    SampleSteps.write(model.health)
                                    model.refresh()
                                } else {
                                    askHealthConnect.launch(needed + model.health.permissions())
                                }
                            }
                        }
                    } else {
                        null
                    },
                )
            }
        }
    }
}
