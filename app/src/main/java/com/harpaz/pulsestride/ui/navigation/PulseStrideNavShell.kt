package com.harpaz.pulsestride.ui.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import com.harpaz.pulsestride.ui.theme.PulseStrideColors
import com.harpaz.pulsestride.ui.theme.WatchSafeInset

enum class PulseStrideRoute(val route: String) {
    ActiveWalk("ActiveWalk"),
    Recovery("Recovery"),
    Summary("Summary"),
    History("History"),
}

@Composable
fun PulseStrideNavShell(
    startDestination: String = PulseStrideRoute.ActiveWalk.route,
) {
    val navController = rememberSwipeDismissableNavController()
    SwipeDismissableNavHost(
        navController = navController,
        startDestination = startDestination,
    ) {
        PulseStrideRoute.entries.forEach { destination ->
            composable(destination.route) {
                EmptyRouteScreen(name = destination.route)
            }
        }
    }
}

@Composable
private fun EmptyRouteScreen(name: String) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PulseStrideColors.background)
            .padding(WatchSafeInset),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = name,
            color = PulseStrideColors.onSurface,
            style = MaterialTheme.typography.title3,
        )
    }
}
