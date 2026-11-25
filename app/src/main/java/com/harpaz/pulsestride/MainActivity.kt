package com.harpaz.pulsestride

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.harpaz.pulsestride.ui.AppContainer
import com.harpaz.pulsestride.ui.navigation.PulseStrideNavShell
import com.harpaz.pulsestride.ui.theme.PulseStrideTheme

class MainActivity : ComponentActivity() {
    private val appContainer: AppContainer by lazy {
        AppContainer(applicationContext)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            PulseStrideTheme {
                PulseStrideNavShell(appContainer = appContainer)
            }
        }
    }
}
