package dev.relay.wirelessadb

import android.app.Application
import dev.relay.wirelessadb.core.adb.AdbConnectionManager
import dev.relay.wirelessadb.core.model.DeviceIdentity
import dev.relay.wirelessadb.core.model.EphemeralEndpointInput
import dev.relay.wirelessadb.core.monitor.ConnectionMonitor
import dev.relay.wirelessadb.core.network.NetworkManager
import dev.relay.wirelessadb.core.root.RootManager
import dev.relay.wirelessadb.core.settings.SettingsManager
import dev.relay.wirelessadb.core.wireless.WirelessDebuggingManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Clean, explicit dependency container owning the app's singletons with clear module boundaries.
 */
class RelayContainer(application: Application) {
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val deviceIdentity = DeviceIdentity()
    val settingsManager = SettingsManager(application)
    val rootManager = RootManager(application)
    val networkManager = NetworkManager(application, rootManager)
    val wirelessDebuggingManager = WirelessDebuggingManager(application, rootManager, networkManager)

    private val ephemeralInput = MutableStateFlow(EphemeralEndpointInput())

    val connectionMonitor = ConnectionMonitor(
        scope = applicationScope,
        rootManager = rootManager,
        networkManager = networkManager,
        wirelessManager = wirelessDebuggingManager,
        settingsManager = settingsManager,
        ephemeralInputFlow = ephemeralInput,
    )

    val adbConnectionManager = AdbConnectionManager(
        scope = applicationScope,
        rootManager = rootManager,
        networkManager = networkManager,
        wirelessManager = wirelessDebuggingManager,
        settingsManager = settingsManager,
        connectionMonitor = connectionMonitor,
        ephemeralInput = ephemeralInput,
        deviceIdentity = deviceIdentity,
    )
}

class RelayApplication : Application() {
    lateinit var container: RelayContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = RelayContainer(this)
    }
}
