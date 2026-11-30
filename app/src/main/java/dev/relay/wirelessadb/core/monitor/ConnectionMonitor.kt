package dev.relay.wirelessadb.core.monitor

import dev.relay.wirelessadb.core.model.AdbTransportMode
import dev.relay.wirelessadb.core.model.AppSettings
import dev.relay.wirelessadb.core.model.ConnectionLifecycleState
import dev.relay.wirelessadb.core.model.ConnectionSnapshot
import dev.relay.wirelessadb.core.model.EndpointValidator
import dev.relay.wirelessadb.core.model.EphemeralEndpointInput
import dev.relay.wirelessadb.core.model.NetworkInfo
import dev.relay.wirelessadb.core.model.PortSource
import dev.relay.wirelessadb.core.model.RootInfo
import dev.relay.wirelessadb.core.model.RootStatus
import dev.relay.wirelessadb.core.model.WirelessDebuggingState
import dev.relay.wirelessadb.core.network.NetworkManager
import dev.relay.wirelessadb.core.root.RootManager
import dev.relay.wirelessadb.core.settings.SettingsManager
import dev.relay.wirelessadb.core.wireless.WirelessDebuggingManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.launch

/**
 * Combines live Root, Network, Wireless Debugging, and Settings state into a real-time
 * [ConnectionSnapshot] with accurate uptime tracking, real `adbd` socket peers, and
 * lifecycle-managed foreground auto-refresh (no background service).
 */
class ConnectionMonitor(
    private val scope: CoroutineScope,
    private val rootManager: RootManager,
    private val networkManager: NetworkManager,
    private val wirelessManager: WirelessDebuggingManager,
    private val settingsManager: SettingsManager,
    private val ephemeralInputFlow: StateFlow<EphemeralEndpointInput>,
) {
    private val _snapshot = MutableStateFlow(ConnectionSnapshot())
    val snapshot: StateFlow<ConnectionSnapshot> = _snapshot.asStateFlow()

    private val _lastAttemptAtMillis = MutableStateFlow<Long?>(null)
    private val _lastAttemptSummary = MutableStateFlow<String?>(null)
    private val _connectedSinceMillis = MutableStateFlow<Long?>(null)
    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()
    private val refreshMutex = Mutex()

    private var autoRefreshJob: Job? = null
    private var activeRefreshIntervalSec = 10
    private var isForeground = false
    private var lastRecordedEndpoint: String? = null

    init {
        observeCombinedState()
        observeRefreshInterval()
    }

    fun recordAttempt(summary: String) {
        _lastAttemptAtMillis.value = System.currentTimeMillis()
        _lastAttemptSummary.value = summary
    }

    fun onForegroundChanged(foreground: Boolean) {
        isForeground = foreground
        if (foreground) {
            networkManager.startMonitoring()
            wirelessManager.startMdnsDiscovery()
            restartAutoRefreshLoop()
        } else {
            autoRefreshJob?.cancel()
            autoRefreshJob = null
            wirelessManager.stopMdnsDiscovery()
            networkManager.stopMonitoring()
        }
    }

    suspend fun refreshAll(recheckRoot: Boolean = false) = refreshMutex.withLock {
        _isRefreshing.value = true
        try {
            if (recheckRoot || rootManager.rootInfo.value.status == RootStatus.Unknown) {
                rootManager.checkRootAccess()
            }
            networkManager.refresh()
            wirelessManager.refresh()
        } finally {
            _isRefreshing.value = false
        }
    }

    private fun observeRefreshInterval() {
        scope.launch {
            settingsManager.settings.collect { settings ->
                if (settings.autoRefreshIntervalSeconds != activeRefreshIntervalSec) {
                    activeRefreshIntervalSec = settings.autoRefreshIntervalSeconds
                    if (isForeground) {
                        restartAutoRefreshLoop()
                    }
                }
            }
        }
    }

    private fun restartAutoRefreshLoop() {
        autoRefreshJob?.cancel()
        val interval = activeRefreshIntervalSec
        if (interval <= 0 || !isForeground) {
            autoRefreshJob = null
            return
        }
        autoRefreshJob = scope.launch {
            while (isActive) {
                delay(interval * 1_000L)
                if (isForeground) {
                    refreshAll(recheckRoot = false)
                }
            }
        }
    }

    private fun observeCombinedState() {
        scope.launch {
            combine(
                combine(
                    rootManager.rootInfo,
                    networkManager.networkInfo,
                    wirelessManager.state,
                    ephemeralInputFlow,
                    settingsManager.settings,
                ) { root, net, wireless, input, settings ->
                    CoreInputs(root, net, wireless, input, settings)
                },
                _lastAttemptAtMillis,
                _lastAttemptSummary,
            ) { core, attemptTime, attemptSummary ->
                buildSnapshot(core, attemptTime, attemptSummary)
            }.collect { next ->
                _snapshot.value = next
            }
        }
    }

    private fun buildSnapshot(
        core: CoreInputs,
        attemptTime: Long?,
        attemptSummary: String?,
    ): ConnectionSnapshot {
        val manualIp = core.input.manualIpOverride.trim().takeIf { EndpointValidator.isValidIpv4(it) }
        val effectiveIp = manualIp ?: core.network.ipv4Address

        val manualPort = EndpointValidator.parseValidPort(core.input.manualConnectPortOverride)
        val detectedPort = core.wireless.activeConnectPort
        val effectivePort = manualPort ?: detectedPort
        val effectivePortSource = when {
            manualPort != null -> PortSource.Manual
            core.wireless.tlsPort != null -> core.wireless.tlsPortSource
            core.wireless.legacyTcpPort != null -> PortSource.LegacyTcpProp
            else -> PortSource.None
        }
        val transportMode = when {
            core.wireless.tlsPort != null -> AdbTransportMode.WirelessTls
            core.wireless.legacyTcpPort != null -> AdbTransportMode.LegacyTcpIp
            manualPort != null && core.wireless.wirelessDebuggingEnabled -> AdbTransportMode.WirelessTls
            else -> AdbTransportMode.None
        }

        val remotePeers = core.wireless.remoteWirelessPeers
        val hasActiveWirelessPeer = remotePeers.isNotEmpty()

        val lifecycleState = when {
            !core.network.wifiConnected -> ConnectionLifecycleState.WifiUnavailable
            core.wireless.awaitingNetworkApproval -> ConnectionLifecycleState.AwaitingNetworkTrust
            !core.wireless.wirelessDebuggingEnabled && core.wireless.legacyTcpPort == null ->
                ConnectionLifecycleState.Disabled
            hasActiveWirelessPeer -> ConnectionLifecycleState.Connected
            effectiveIp != null && effectivePort != null -> ConnectionLifecycleState.ReadyToConnect
            !core.wireless.errorMessage.isNullOrBlank() -> ConnectionLifecycleState.Error
            else -> ConnectionLifecycleState.Disconnected
        }

        val now = System.currentTimeMillis()
        if (lifecycleState == ConnectionLifecycleState.Connected) {
            if (_connectedSinceMillis.value == null) {
                _connectedSinceMillis.value = now
            }
            val endpoint = if (effectiveIp != null && effectivePort != null) {
                "$effectiveIp:$effectivePort"
            } else {
                null
            }
            if (endpoint != null && endpoint != lastRecordedEndpoint) {
                lastRecordedEndpoint = endpoint
                scope.launch {
                    settingsManager.recordSuccessfulConnection(endpoint, now)
                }
            }
        } else {
            if (_connectedSinceMillis.value != null) {
                _connectedSinceMillis.value = null
            }
            if (lifecycleState != ConnectionLifecycleState.ReadyToConnect) {
                lastRecordedEndpoint = null
            }
        }

        return ConnectionSnapshot(
            state = lifecycleState,
            endpointIp = effectiveIp,
            connectPort = effectivePort,
            portSource = effectivePortSource,
            transportMode = transportMode,
            connectedPeers = remotePeers,
            authorizedKeys = core.wireless.authorizedKeys,
            sessionConnectedSinceMillis = _connectedSinceMillis.value,
            lastAttemptAtMillis = attemptTime,
            lastAttemptSummary = attemptSummary,
            lastSuccessfulAtMillis = core.settings.lastSuccessfulAtMillis,
            lastSuccessfulEndpoint = core.settings.lastSuccessfulEndpoint,
            socketInspectionAvailable = core.root.isGranted && core.wireless.adbdRunning,
        )
    }

    private data class CoreInputs(
        val root: RootInfo,
        val network: NetworkInfo,
        val wireless: WirelessDebuggingState,
        val input: EphemeralEndpointInput,
        val settings: AppSettings,
    )
}
