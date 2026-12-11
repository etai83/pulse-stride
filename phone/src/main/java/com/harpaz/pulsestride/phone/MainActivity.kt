package com.harpaz.pulsestride.phone

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private val store by lazy { SyncedWalkStore(applicationContext) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val isRationale = intent?.action == "androidx.health.ACTION_SHOW_PERMISSIONS_RATIONALE" ||
            intent?.action == "android.intent.action.VIEW_PERMISSION_USAGE"
        setContent {
            MaterialTheme {
                if (isRationale) PrivacyScreen() else AppRoot(store)
            }
        }
    }
}

/** Two screens: the sync screen and the read-only analysis of what was last synced. */
@Composable
private fun AppRoot(store: SyncedWalkStore) {
    var onAnalysis by rememberSaveable { mutableStateOf(false) }
    if (onAnalysis) {
        BackHandler { onAnalysis = false }
        AnalysisScreen(store = store, onBack = { onAnalysis = false })
    } else {
        SyncScreen(store = store, onViewAnalysis = { onAnalysis = true })
    }
}

@Composable
private fun PrivacyScreen() {
    Scaffold { padding ->
        Column(Modifier.padding(padding).padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("PulseStride Sync privacy", style = MaterialTheme.typography.titleLarge)
            Text(
                "PulseStride Sync reads your walking sessions, steps, distance and heart rate " +
                    "from Health Connect only when you tap Sync. It summarises each walk and sends " +
                    "it to the PulseStride app on your own watch. Nothing is uploaded anywhere else.",
            )
        }
    }
}

@Composable
private fun SyncScreen(store: SyncedWalkStore, onViewAnalysis: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val zone = remember { ZoneId.of("Asia/Jerusalem") }
    val sdkStatus = remember { HealthConnectClient.getSdkStatus(context) }

    var monthsBack by remember { mutableIntStateOf(3) }
    var morningOnly by remember { mutableStateOf(true) }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var granted by remember { mutableStateOf<Set<String>>(emptySet()) }
    var lastWalks by remember { mutableStateOf<List<PhoneWalk>>(emptyList()) }

    if (sdkStatus != HealthConnectClient.SDK_AVAILABLE) {
        Scaffold { padding ->
            Column(Modifier.padding(padding).padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Health Connect is not available on this phone (status $sdkStatus).")
                Button(onClick = {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=com.google.android.apps.healthdata")),
                    )
                }) { Text("Get Health Connect") }
                OutlinedButton(onClick = onViewAnalysis) { Text("View analysis") }
            }
        }
        return
    }

    val client = remember { HealthConnectClient.getOrCreate(context) }
    val reader = remember { HealthConnectWalkReader(client) }
    val sender = remember { WatchWalkSender(context) }

    val permissionLauncher = rememberLauncherForActivityResult(
        PermissionController.createRequestPermissionResultContract(),
    ) { result -> granted = result }

    LaunchedEffect(Unit) { granted = runCatching { reader.grantedPermissions() }.getOrDefault(emptySet()) }
    var storedCount by remember { mutableIntStateOf(-1) }
    LaunchedEffect(Unit) { storedCount = withContext(Dispatchers.IO) { store.load().walks.size } }

    val hasRequired = granted.containsAll(HealthConnectWalkReader.REQUIRED_PERMISSIONS)
    val hasHistory = HealthConnectWalkReader.HISTORY_PERMISSION in granted

    Scaffold { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("PulseStride Sync", style = MaterialTheme.typography.headlineSmall)
            Text(
                if (hasRequired) {
                    "Health Connect access granted" + if (hasHistory) " (incl. past data)" else " (last 30 days only)"
                } else {
                    "Health Connect access needed"
                },
            )
            if (!hasRequired || !hasHistory) {
                Button(onClick = { permissionLauncher.launch(HealthConnectWalkReader.ALL_PERMISSIONS) }) {
                    Text("Grant Health Connect access")
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Months back: $monthsBack")
                Spacer(Modifier.width(12.dp))
                OutlinedButton(onClick = { if (monthsBack > 1) monthsBack-- }) { Text("-") }
                Spacer(Modifier.width(8.dp))
                OutlinedButton(onClick = { if (monthsBack < 60) monthsBack++ }) { Text("+") }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(checked = morningOnly, onCheckedChange = { morningOnly = it })
                Spacer(Modifier.width(12.dp))
                Text(if (morningOnly) "Morning walks only (05:00-11:00, 10+ min)" else "All walks (10+ min)")
            }

            Button(
                enabled = hasRequired && !busy,
                onClick = {
                    busy = true
                    status = "Reading Health Connect..."
                    scope.launch {
                        try {
                            val options = WalkFilterOptions(morningOnly = morningOnly, zone = zone)
                            val result = reader.readWalks(monthsBack, options)
                            lastWalks = result.walks
                            // Save what was read so the analysis works offline and after restarts.
                            withContext(Dispatchers.IO) {
                                store.replace(result.walks, SyncMeta(System.currentTimeMillis(), monthsBack, morningOnly))
                            }
                            storedCount = result.walks.size
                            val watches = sender.connectedWatchNames()
                            status = if (result.walks.isEmpty()) {
                                "No matching walks (${result.walkingSessionsFound} walking sessions since " +
                                    "${formatDate(result.effectiveStart.toEpochMilli(), zone)})."
                            } else if (watches.isEmpty()) {
                                "Found ${result.walks.size} walks, but no watch is connected. Not sent."
                            } else {
                                val batches = sender.send(result.walks)
                                "Sent ${result.walks.size} walks to ${watches.joinToString()} in $batches batch(es)." +
                                    if (!result.historyGranted) " Only the last 30 days were readable." else ""
                            }
                        } catch (t: Throwable) {
                            status = "Sync failed: ${t.message ?: t::class.java.simpleName}"
                        } finally {
                            busy = false
                        }
                    }
                },
            ) { Text("Sync walks to watch") }

            if (status.isNotEmpty()) Text(status)

            OutlinedButton(onClick = onViewAnalysis, modifier = Modifier.fillMaxWidth()) {
                Text(
                    if (storedCount > 0) "View analysis ($storedCount synced walks)" else "View analysis",
                )
            }

            LazyColumn(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(lastWalks.reversed(), key = { it.id }) { walk ->
                    Text(
                        String.format(
                            Locale.US,
                            "%s  %d min  %.2f mi  %s bpm  %s spm",
                            formatDate(walk.startMs, zone),
                            walk.activeSec / 60,
                            walk.distanceMiles,
                            if (walk.avgHrBpm > 0) walk.avgHrBpm.toString() else "--",
                            if (walk.avgCadenceSpm > 0) walk.avgCadenceSpm.toString() else "--",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}

private val DATE_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE d MMM yyyy HH:mm", Locale.US)

private fun formatDate(epochMs: Long, zone: ZoneId): String =
    DATE_FORMAT.format(Instant.ofEpochMilli(epochMs).atZone(zone))
