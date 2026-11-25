package com.harpaz.pulsestride.ui.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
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
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import com.harpaz.pulsestride.data.WalkRanking
import com.harpaz.pulsestride.model.SettingsRepository
import com.harpaz.pulsestride.ui.AppContainer
import com.harpaz.pulsestride.ui.active.ActiveWalkScreen
import com.harpaz.pulsestride.ui.history.HistoryScreen
import com.harpaz.pulsestride.ui.recovery.RecoveryScreen
import com.harpaz.pulsestride.ui.summary.SummaryScreen
import com.harpaz.pulsestride.ui.theme.PulseStrideColors
import com.harpaz.pulsestride.ui.theme.WatchSafeInset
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
) {
    val navController = rememberSwipeDismissableNavController()
    val scope = rememberCoroutineScope()
    val workoutState by appContainer.workoutTracker.state.collectAsState()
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
            .background(PulseStrideColors.background)
            .padding(WatchSafeInset),
    ) {
        SwipeDismissableNavHost(
            navController = navController,
            startDestination = startDestination,
        ) {
            composable(PulseStrideRoute.ActiveWalk.route) {
                ActiveWalkScreen(
                    state = workoutState,
                    clockText = clockText,
                    onStart = {
                        scope.launch {
                            appContainer.markWalkStarted()
                            appContainer.workoutTracker.startWalk()
                        }
                    },
                    onPause = {
                        scope.launch {
                            appContainer.workoutTracker.pause()
                        }
                    },
                    onResume = {
                        scope.launch {
                            appContainer.workoutTracker.resume()
                        }
                    },
                    onEnd = {
                        scope.launch {
                            appContainer.workoutTracker.endWalkToRecovery()
                            navController.navigate(PulseStrideRoute.Recovery.route)
                        }
                    },
                )
            }

            composable(PulseStrideRoute.Recovery.route) {
                var draftTargetBpm by remember(workoutState.targetRestBpm) {
                    mutableIntStateOf(workoutState.targetRestBpm)
                }

                LaunchedEffect(workoutState.recoveryMet) {
                    if (workoutState.recoveryMet) {
                        appContainer.captureEndedSession(workoutState)
                        navController.navigate(PulseStrideRoute.Summary.route) {
                            launchSingleTop = true
                        }
                    }
                }

                RecoveryScreen(
                    state = workoutState,
                    draftTargetBpm = draftTargetBpm,
                    onAdjustTargetBpm = { delta ->
                        draftTargetBpm = (draftTargetBpm + delta).coerceIn(
                            SettingsRepository.MIN_TARGET_BPM,
                            SettingsRepository.MAX_TARGET_BPM,
                        )
                    },
                    onSetTarget = {
                        val target = draftTargetBpm.coerceIn(
                            SettingsRepository.MIN_TARGET_BPM,
                            SettingsRepository.MAX_TARGET_BPM,
                        )
                        scope.launch {
                            appContainer.workoutTracker.updateTargetBpm(target)
                            appContainer.settingsRepository.setTargetRestBpm(target)
                        }
                    },
                    onReplay = {
                        // WorkoutTracker has no separate replay method; replay uses endWalkToRecovery().
                        scope.launch {
                            appContainer.workoutTracker.endWalkToRecovery()
                        }
                    },
                    onOpenSummary = if (workoutState.recoveryMet) {
                        {
                            appContainer.captureEndedSession(workoutState)
                            navController.navigate(PulseStrideRoute.Summary.route) {
                                launchSingleTop = true
                            }
                        }
                    } else {
                        null
                    },
                )
            }

            composable(PulseStrideRoute.Summary.route) {
                val session = appContainer.pendingEndedSession
                    ?: appContainer.buildWalkSession(workoutState)

                SummaryScreen(
                    session = session,
                    onSave = {
                        scope.launch {
                            appContainer.walkRepository.save(session)
                            appContainer.workoutTracker.finish()
                            appContainer.clearPendingSession()
                            navController.navigate(PulseStrideRoute.History.route) {
                                launchSingleTop = true
                            }
                        }
                    },
                )
            }

            composable(PulseStrideRoute.History.route) {
                val walks by appContainer.walkRepository.observeAll()
                    .collectAsState(initial = emptyList())
                val comparison = remember(walks) {
                    walks.firstOrNull()?.let { newest ->
                        WalkRanking.compare(newest, walks)
                    }
                }

                HistoryScreen(
                    walks = walks,
                    latestComparison = comparison,
                    onStartNewWalk = {
                        navController.popBackStack(
                            PulseStrideRoute.ActiveWalk.route,
                            inclusive = false,
                        )
                    },
                )
            }
        }
    }
}

private fun formatLocalHhMm(): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
