package com.harpaz.pulsestride.ui.navigation

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import com.harpaz.pulsestride.data.WalkRanking
import com.harpaz.pulsestride.health.WorkoutPermissions
import com.harpaz.pulsestride.model.SettingsRepository
import com.harpaz.pulsestride.model.WorkoutPhase
import com.harpaz.pulsestride.ui.AppContainer
import com.harpaz.pulsestride.ui.active.ActiveWalkScreen
import com.harpaz.pulsestride.ui.history.HistoryScreen
import com.harpaz.pulsestride.ui.recovery.RecoveryScreen
import com.harpaz.pulsestride.ui.summary.SummaryScreen
import com.harpaz.pulsestride.ui.theme.PulseStrideColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class PulseStrideRoute(val route: String) {
    ActiveWalk("ActiveWalk"),
    Recovery("Recovery"),
    Summary("Summary"),
    History("History"),
}

@Composable
fun PulseStrideNavShell(
    appContainer: AppContainer,
    startDestination: String = PulseStrideRoute.ActiveWalk.route,
    startWalkRequests: Int = 0,
    isAmbient: Boolean = false,
    ambientTick: Int = 0,
) {
    val navController = rememberSwipeDismissableNavController()
    val scope = rememberCoroutineScope()
    val workoutState by appContainer.workoutTracker.state.collectAsState()
    val context = LocalContext.current

    // Starts the walk; any failure (e.g. a SecurityException from the health foreground
    // service) is shown as a message instead of crashing the app.
    var isStartingWalk by remember { mutableStateOf(false) }
    val startWalkSafely: () -> Unit = {
        if (!isStartingWalk) {
            isStartingWalk = true
            scope.launch {
                try {
                    appContainer.markWalkStarted()
                    appContainer.workoutTracker.startWalk()
                } catch (e: SecurityException) {
                    Toast.makeText(
                        context,
                        "Allow Physical activity and Body sensors to start a walk",
                        Toast.LENGTH_LONG,
                    ).show()
                } catch (e: Exception) {
                    Toast.makeText(context, "Could not start walk", Toast.LENGTH_LONG).show()
                } finally {
                    isStartingWalk = false
                }
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { _ ->
        if (WorkoutPermissions.hasRequired(context)) {
            startWalkSafely()
        } else {
            Toast.makeText(
                context,
                "Permission needed: allow Physical activity and Body sensors",
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    // Tile tap with no walk running: start one (asking for permissions if needed).
    LaunchedEffect(startWalkRequests) {
        val readyToStart = workoutState.phase == WorkoutPhase.IDLE ||
            workoutState.phase == WorkoutPhase.COMPLETED
        if (startWalkRequests > 0 && readyToStart) {
            if (WorkoutPermissions.hasRequired(context)) {
                startWalkSafely()
            } else {
                permissionLauncher.launch(WorkoutPermissions.all)
            }
        }
    }

    val persistedTargetBpm by appContainer.settingsRepository.targetRestBpm
        .collectAsState(initial = SettingsRepository.DEFAULT_TARGET_BPM)

    LaunchedEffect(persistedTargetBpm) {
        appContainer.workoutTracker.updateTargetBpm(persistedTargetBpm)
    }

    var clockText by remember { mutableStateOf(formatLocalHhMm()) }
    LaunchedEffect(Unit) {
        while (true) {
            clockText = formatLocalHhMm()
            delay(15_000L)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PulseStrideColors.background),
    ) {
        SwipeDismissableNavHost(
            navController = navController,
            startDestination = startDestination,
        ) {
            composable(PulseStrideRoute.ActiveWalk.route) {
                ActiveWalkScreen(
                    state = workoutState,
                    clock = clockText,
                    isAmbient = isAmbient,
                    ambientTick = ambientTick,
                    onStart = {
                        if (WorkoutPermissions.hasRequired(context)) {
                            startWalkSafely()
                        } else {
                            permissionLauncher.launch(WorkoutPermissions.all)
                        }
                    },
                    onPauseResume = {
                        scope.launch {
                            if (workoutState.phase == WorkoutPhase.PAUSED) {
                                appContainer.workoutTracker.resume()
                            } else {
                                appContainer.workoutTracker.pause()
                            }
                        }
                    },
                    onEnd = {
                        scope.launch {
                            appContainer.workoutTracker.endWalkToRecovery()
                            navController.navigate(PulseStrideRoute.Recovery.route) {
                                launchSingleTop = true
                            }
                        }
                    },
                    onOpenRecovery = {
                        navController.navigate(PulseStrideRoute.Recovery.route) {
                            launchSingleTop = true
                        }
                    },
                    onFinishRecovery = {
                        appContainer.captureEndedSession(workoutState)
                        navController.navigate(PulseStrideRoute.Summary.route) {
                            launchSingleTop = true
                        }
                    },
                )
            }

            composable(PulseStrideRoute.Recovery.route) {
                var draftTargetBpm by remember(workoutState.targetRestBpm) {
                    mutableIntStateOf(workoutState.targetRestBpm)
                }

                // If Recovery is restored from a stale backstack after finish/process restart,
                // return cleanly to ActiveWalk instead of trapping the user on an inactive screen.
                LaunchedEffect(workoutState.phase) {
                    if (workoutState.phase == WorkoutPhase.IDLE || workoutState.phase == WorkoutPhase.COMPLETED) {
                        navController.popBackStack(PulseStrideRoute.ActiveWalk.route, inclusive = false)
                    }
                }

                LaunchedEffect(workoutState.phase, workoutState.recoveryMet) {
                    if (workoutState.phase == WorkoutPhase.RECOVERING && workoutState.recoveryMet) {
                        appContainer.captureEndedSession(workoutState)
                        navController.navigate(PulseStrideRoute.Summary.route) {
                            popUpTo(PulseStrideRoute.Recovery.route) {
                                inclusive = true
                            }
                            launchSingleTop = true
                        }
                    }
                }

                RecoveryScreen(
                    state = workoutState,
                    clock = clockText,
                    onReplay = {
                        scope.launch {
                            appContainer.workoutTracker.endWalkToRecovery()
                        }
                    },
                    onPauseStart = {
                        scope.launch {
                            when {
                                workoutState.recoveryPaused -> appContainer.workoutTracker.resume()
                                workoutState.phase == WorkoutPhase.RECOVERING -> appContainer.workoutTracker.pause()
                                else -> appContainer.workoutTracker.endWalkToRecovery()
                            }
                        }
                    },
                    onTargetDraft = { bpm ->
                        draftTargetBpm = bpm
                    },
                    onConfirmTarget = {
                        val target = draftTargetBpm.coerceIn(
                            SettingsRepository.MIN_TARGET_BPM,
                            SettingsRepository.MAX_TARGET_BPM,
                        )
                        scope.launch {
                            appContainer.workoutTracker.updateTargetBpm(target)
                            appContainer.settingsRepository.setTargetRestBpm(target)
                        }
                    },
                )
            }

            composable(PulseStrideRoute.Summary.route) {
                var isSaving by remember { mutableStateOf(false) }

                // Guard against a stale Summary entry restored from savedInstanceState after
                // process death or an already-saved walk.
                LaunchedEffect(Unit) {
                    val noPendingWalk = appContainer.pendingEndedSession == null &&
                        (workoutState.phase == WorkoutPhase.IDLE || workoutState.phase == WorkoutPhase.COMPLETED)
                    if (noPendingWalk) {
                        navController.popBackStack(PulseStrideRoute.ActiveWalk.route, inclusive = false)
                    }
                }

                val session = appContainer.pendingEndedSession
                    ?: appContainer.buildWalkSession(workoutState)
                val whenLabel = remember(session.endedAtMs) {
                    formatWhenLabel(session.endedAtMs)
                }

                SummaryScreen(
                    session = session,
                    whenLabel = whenLabel,
                    onSave = {
                        if (!isSaving) {
                            isSaving = true
                            scope.launch {
                                try {
                                    appContainer.walkRepository.save(session)
                                    appContainer.workoutTracker.finish()
                                    appContainer.clearPendingSession()
                                    navController.navigate(PulseStrideRoute.History.route) {
                                        popUpTo(PulseStrideRoute.ActiveWalk.route) {
                                            inclusive = false
                                        }
                                        launchSingleTop = true
                                    }
                                } finally {
                                    isSaving = false
                                }
                            }
                        }
                    },
                )
            }

            composable(PulseStrideRoute.History.route) {
                val walks by appContainer.walkRepository.observeAll()
                    .collectAsState(initial = emptyList())
                val latest = remember(walks) {
                    // Compare tab focuses on PulseStride-recorded walks (they have recovery);
                    // fall back to the newest imported Google walk if there are none.
                    walks.filter { !it.isImported }.maxByOrNull { it.endedAtMs }
                        ?: walks.maxByOrNull { it.endedAtMs }
                }
                val comparison = remember(latest, walks) {
                    latest?.let { WalkRanking.compare(it, walks) }
                }

                HistoryScreen(
                    latest = latest,
                    comparison = comparison,
                    walks = walks,
                )
            }
        }
    }
}

private fun formatLocalHhMm(): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())

private fun formatWhenLabel(endedAtMs: Long): String =
    SimpleDateFormat("MMM d • h:mm a", Locale.getDefault()).format(Date(endedAtMs))
