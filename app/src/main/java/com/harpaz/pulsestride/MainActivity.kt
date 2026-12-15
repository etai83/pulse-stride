package com.harpaz.pulsestride

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.wear.ambient.AmbientLifecycleObserver
import com.harpaz.pulsestride.debug.DebugReplayHooks
import com.harpaz.pulsestride.ui.AppContainer
import com.harpaz.pulsestride.ui.navigation.PulseStrideNavShell
import com.harpaz.pulsestride.ui.theme.PulseStrideTheme

class MainActivity : ComponentActivity() {
    private val appContainer: AppContainer by lazy {
        AppContainer.get(applicationContext)
    }

    /** Incremented each time the cadence tile asks to start a walk. */
    private val startWalkRequests = mutableIntStateOf(0)

    /** Ambient (always-on) state for the workout screen; ticks once a minute in ambient. */
    private val ambient = mutableStateOf(false)
    private val ambientTick = mutableIntStateOf(0)

    private val ambientCallback = object : AmbientLifecycleObserver.AmbientLifecycleCallback {
        override fun onEnterAmbient(ambientDetails: AmbientLifecycleObserver.AmbientDetails) {
            ambient.value = true
            ambientTick.intValue++
        }

        override fun onExitAmbient() {
            ambient.value = false
        }

        override fun onUpdateAmbient() {
            ambientTick.intValue++
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycle.addObserver(AmbientLifecycleObserver(this, ambientCallback))
        handleIntent(intent)
        setContent {
            val debugRouteRequest by DebugReplayHooks.debugRoute.collectAsState()
            PulseStrideTheme {
                PulseStrideNavShell(
                    appContainer = appContainer,
                    startWalkRequests = startWalkRequests.intValue,
                    isAmbient = ambient.value,
                    ambientTick = ambientTick.intValue,
                    debugRouteRequest = debugRouteRequest,
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        appContainer.resumeOrphanedWalk()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_START_WALK, false) == true) {
            intent.removeExtra(EXTRA_START_WALK)
            startWalkRequests.intValue++
        }
        DebugReplayHooks.onMainActivityIntent(appContainer, intent)
    }

    companion object {
        /** Set by the cadence tile when tapped with no walk running. */
        const val EXTRA_START_WALK = "com.harpaz.pulsestride.extra.START_WALK"
    }
}
