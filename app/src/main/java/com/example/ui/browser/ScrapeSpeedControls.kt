package com.example.ui.browser

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.ReaderSettings
import com.example.engine.ScrapeSpeedConfig

/**
 * Reusable compact panel for controlling scraping speed (No Delay, Randomize, Min/Max delay)
 * and background scraping when the app is closed (with runtime notification permission on Android 13+).
 */
@Composable
fun ScrapeSpeedControlPanel(
    settings: ReaderSettings,
    onUpdateSettings: ((ReaderSettings) -> ReaderSettings) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val notifPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ ->
        onUpdateSettings { it.copy(scrapeInBackground = true) }
    }

    val currentConfig = ScrapeSpeedConfig(
        noDelay = settings.scrapeNoDelay,
        randomDelay = settings.scrapeRandomDelay,
        minDelayMs = settings.scrapeMinDelayMs,
        maxDelayMs = settings.scrapeMaxDelayMs
    )

    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Speed, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    "Speed & Background",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    currentConfig.summaryLabel(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            // Background scraping toggle
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Run in background if app closes", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                    Text("Shows a live notification with Stop & Save", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(
                    checked = settings.scrapeInBackground,
                    onCheckedChange = { enable ->
                        if (enable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            val granted = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.POST_NOTIFICATIONS
                            ) == PackageManager.PERMISSION_GRANTED
                            if (!granted) {
                                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                onUpdateSettings { it.copy(scrapeInBackground = true) }
                            }
                        } else {
                            onUpdateSettings { it.copy(scrapeInBackground = enable) }
                        }
                    },
                    modifier = Modifier.testTag("scrape_background_switch")
                )
            }

            // Quick speed presets
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = settings.scrapeNoDelay,
                    onClick = { onUpdateSettings { it.copy(scrapeNoDelay = true) } },
                    label = { Text("No Delay") },
                    modifier = Modifier.testTag("scrape_preset_nodelay")
                )
                FilterChip(
                    selected = !settings.scrapeNoDelay && settings.scrapeMinDelayMs == 100 && settings.scrapeMaxDelayMs == 400,
                    onClick = {
                        onUpdateSettings {
                            it.copy(scrapeNoDelay = false, scrapeMinDelayMs = 100, scrapeMaxDelayMs = 400, scrapeRandomDelay = true)
                        }
                    },
                    label = { Text("Fast") }
                )
                FilterChip(
                    selected = !settings.scrapeNoDelay && settings.scrapeMinDelayMs == 400 && settings.scrapeMaxDelayMs == 1400,
                    onClick = {
                        onUpdateSettings {
                            it.copy(scrapeNoDelay = false, scrapeMinDelayMs = 400, scrapeMaxDelayMs = 1400, scrapeRandomDelay = true)
                        }
                    },
                    label = { Text("Normal") }
                )
                FilterChip(
                    selected = !settings.scrapeNoDelay && settings.scrapeMinDelayMs == 1200 && settings.scrapeMaxDelayMs == 3000,
                    onClick = {
                        onUpdateSettings {
                            it.copy(scrapeNoDelay = false, scrapeMinDelayMs = 1200, scrapeMaxDelayMs = 3000, scrapeRandomDelay = true)
                        }
                    },
                    label = { Text("Gentle") }
                )
            }

            AnimatedVisibility(visible = !settings.scrapeNoDelay) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "Randomize delay between Min & Max",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = settings.scrapeRandomDelay,
                            onCheckedChange = { r -> onUpdateSettings { it.copy(scrapeRandomDelay = r) } },
                            modifier = Modifier.testTag("scrape_random_delay_switch")
                        )
                    }

                    val minVal = settings.scrapeMinDelayMs.coerceIn(0, 5000).toFloat()
                    val maxVal = settings.scrapeMaxDelayMs.coerceIn(minVal.toInt(), 10000).toFloat()

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Min delay", style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                        Text("${settings.scrapeMinDelayMs} ms", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                    Slider(
                        value = minVal,
                        onValueChange = { v ->
                            val newMin = (v / 50f).toInt() * 50
                            onUpdateSettings {
                                it.copy(
                                    scrapeMinDelayMs = newMin,
                                    scrapeMaxDelayMs = maxOf(it.scrapeMaxDelayMs, newMin)
                                )
                            }
                        },
                        valueRange = 0f..5000f
                    )

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Max delay", style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                        Text("${maxVal.toInt()} ms", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                    Slider(
                        value = maxVal,
                        onValueChange = { v ->
                            val newMax = maxOf(((v / 50f).toInt() * 50), settings.scrapeMinDelayMs)
                            onUpdateSettings { it.copy(scrapeMaxDelayMs = newMax) }
                        },
                        valueRange = 0f..10000f
                    )
                }
            }
        }
    }
}
