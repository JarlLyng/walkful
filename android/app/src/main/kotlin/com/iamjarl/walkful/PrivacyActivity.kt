package com.iamjarl.walkful

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.iamjarl.design.DesignTokens.Palette
import com.iamjarl.design.DesignTokens.Spacing

/**
 * How Walkful handles health data, with a link to the full privacy policy. Health Connect opens this
 * when someone asks why Walkful wants access (the manifest's rationale and permission-usage entries),
 * and Today links to it, as Play asks of a health app (ANDROID.md §6).
 */
class PrivacyActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            WalkfulTheme {
                Column(
                    Modifier
                        .fillMaxSize()
                        .background(Palette.Background.app)
                        .verticalScroll(rememberScrollState())
                        .windowInsetsPadding(WindowInsets.safeDrawing)
                        .padding(Spacing.lg),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Column(
                        Modifier.widthIn(max = 560.dp).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(Spacing.md),
                    ) {
                        Text(
                            stringResource(R.string.privacy_title),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = Palette.Text.primary,
                            modifier = Modifier.semantics { heading() },
                        )
                        Text(stringResource(R.string.privacy_body), style = MaterialTheme.typography.bodyLarge, color = Palette.Text.secondary)
                        Text(stringResource(R.string.privacy_telemetry), style = MaterialTheme.typography.bodyLarge, color = Palette.Text.secondary)
                        TextButton(onClick = {
                            startActivity(Intent(Intent.ACTION_VIEW, PRIVACY_URL.toUri()))
                        }) {
                            Text(stringResource(R.string.privacy_policy), fontWeight = FontWeight.SemiBold, color = Palette.primary)
                        }
                    }
                }
            }
        }
    }

    companion object {
        const val PRIVACY_URL = "https://walkful.iamjarl.com/privacy.html"
    }
}
