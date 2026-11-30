package dev.relay.wirelessadb

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.relay.wirelessadb.ui.RelayApp
import dev.relay.wirelessadb.ui.RelayViewModel
import dev.relay.wirelessadb.ui.theme.RelayTheme

class MainActivity : ComponentActivity() {

    private val viewModel: RelayViewModel by viewModels {
        RelayViewModel.Factory((application as RelayApplication).container)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val settings by viewModel.settingsFlow.collectAsStateWithLifecycle()
            RelayTheme(
                themeMode = settings.themeMode,
                dynamicColor = settings.dynamicColorEnabled,
            ) {
                RelayApp(viewModel = viewModel)
            }
        }
    }
}
