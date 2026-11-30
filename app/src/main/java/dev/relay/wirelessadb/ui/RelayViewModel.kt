package dev.relay.wirelessadb.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import dev.relay.wirelessadb.RelayContainer
import dev.relay.wirelessadb.core.adb.PreparationState
import dev.relay.wirelessadb.core.adb.TroubleshootingEngine
import dev.relay.wirelessadb.core.commands.GeneratedCommandBundle
import dev.relay.wirelessadb.core.model.AppSettings
import dev.relay.wirelessadb.core.model.BatPairingCodePolicy
import dev.relay.wirelessadb.core.model.ConnectionSnapshot
import dev.relay.wirelessadb.core.model.DeviceIdentity
import dev.relay.wirelessadb.core.model.EphemeralEndpointInput
import dev.relay.wirelessadb.core.model.NetworkInfo
import dev.relay.wirelessadb.core.model.PairingWorkflowMode
import dev.relay.wirelessadb.core.model.RootDiagnosticCheck
import dev.relay.wirelessadb.core.model.RootInfo
import dev.relay.wirelessadb.core.model.TerminalType
import dev.relay.wirelessadb.core.model.ThemeMode
import dev.relay.wirelessadb.core.model.TroubleshootingItem
import dev.relay.wirelessadb.core.model.WirelessDebuggingState
import dev.relay.wirelessadb.core.wireless.InAppPairingResult
import dev.relay.wirelessadb.core.wireless.WirelessActionResult
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class RelayUiState(
    val deviceIdentity: DeviceIdentity = DeviceIdentity(),
    val rootInfo: RootInfo = RootInfo(),
    val networkInfo: NetworkInfo = NetworkInfo(),
    val wirelessState: WirelessDebuggingState = WirelessDebuggingState(),
    val connectionSnapshot: ConnectionSnapshot = ConnectionSnapshot(),
    val preparationState: PreparationState = PreparationState(),
    val workflowMode: PairingWorkflowMode = PairingWorkflowMode.AlreadyPaired,
    val ephemeralInput: EphemeralEndpointInput = EphemeralEndpointInput(),
    val commandBundle: GeneratedCommandBundle,
    val settings: AppSettings = AppSettings(),
    val selectedTerminal: TerminalType = TerminalType.PowerShell,
    val isRefreshing: Boolean = false,
    val isWirelessActionRunning: Boolean = false,
    val isPairingActionRunning: Boolean = false,
    val rootDiagnostics: List<RootDiagnosticCheck> = emptyList(),
    val isRunningRootDiagnostics: Boolean = false,
    val troubleshootingItems: List<TroubleshootingItem> = emptyList(),
)

class RelayViewModel(
    private val container: RelayContainer,
) : ViewModel() {

    private val _selectedTerminal = MutableStateFlow(TerminalType.PowerShell)
    private val _isWirelessActionRunning = MutableStateFlow(false)
    private val _isPairingActionRunning = MutableStateFlow(false)
    private val _rootDiagnostics = MutableStateFlow<List<RootDiagnosticCheck>>(emptyList())
    private val _isRunningRootDiagnostics = MutableStateFlow(false)

    private val _snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val snackbarEvents = _snackbarEvents.asSharedFlow()

    val settingsFlow: StateFlow<AppSettings> = container.settingsManager.settings.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = AppSettings(),
    )

    private data class CoreSlice(
        val root: RootInfo,
        val net: NetworkInfo,
        val wireless: WirelessDebuggingState,
        val snapshot: ConnectionSnapshot,
        val prep: PreparationState,
    )

    private data class CommandSlice(
        val mode: PairingWorkflowMode,
        val input: EphemeralEndpointInput,
        val bundle: GeneratedCommandBundle,
        val settings: AppSettings,
        val terminal: TerminalType,
    )

    private data class AuxSlice(
        val isRefreshing: Boolean,
        val isWirelessActionRunning: Boolean,
        val isPairingActionRunning: Boolean,
        val diagnostics: List<RootDiagnosticCheck>,
        val isRunningDiagnostics: Boolean,
    )

    val uiState: StateFlow<RelayUiState> = combine(
        combine(
            container.rootManager.rootInfo,
            container.networkManager.networkInfo,
            container.wirelessDebuggingManager.state,
            container.connectionMonitor.snapshot,
            container.adbConnectionManager.preparationState,
        ) { root, net, wireless, snapshot, prep ->
            CoreSlice(root, net, wireless, snapshot, prep)
        },
        combine(
            container.adbConnectionManager.workflowMode,
            container.adbConnectionManager.inputState,
            container.adbConnectionManager.commandBundle,
            settingsFlow,
            _selectedTerminal,
        ) { mode, input, bundle, settings, terminal ->
            CommandSlice(mode, input, bundle, settings, terminal)
        },
        combine(
            container.connectionMonitor.isRefreshing,
            _isWirelessActionRunning,
            _isPairingActionRunning,
            _rootDiagnostics,
            _isRunningRootDiagnostics,
        ) { refreshing, actionRunning, pairingRunning, diagnostics, diagRunning ->
            AuxSlice(refreshing, actionRunning, pairingRunning, diagnostics, diagRunning)
        },
    ) { core, cmd, aux ->
        val troubleshooting = TroubleshootingEngine.evaluate(
            rootInfo = core.root,
            networkInfo = core.net,
            wirelessState = core.wireless,
            connectionSnapshot = core.snapshot,
        )
        RelayUiState(
            deviceIdentity = container.deviceIdentity,
            rootInfo = core.root,
            networkInfo = core.net,
            wirelessState = core.wireless,
            connectionSnapshot = core.snapshot,
            preparationState = core.prep,
            workflowMode = cmd.mode,
            ephemeralInput = cmd.input,
            commandBundle = cmd.bundle,
            settings = cmd.settings,
            selectedTerminal = cmd.terminal,
            isRefreshing = aux.isRefreshing,
            isWirelessActionRunning = aux.isWirelessActionRunning,
            isPairingActionRunning = aux.isPairingActionRunning,
            rootDiagnostics = aux.diagnostics,
            isRunningRootDiagnostics = aux.isRunningDiagnostics,
            troubleshootingItems = troubleshooting,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = RelayUiState(
            deviceIdentity = container.deviceIdentity,
            commandBundle = container.adbConnectionManager.commandBundle.value,
        ),
    )

    init {
        viewModelScope.launch {
            val saved = container.settingsManager.settings.first()
            _selectedTerminal.value = saved.preferredTerminal
            container.connectionMonitor.refreshAll(recheckRoot = true)
        }
    }

    fun onForegroundChanged(foreground: Boolean) {
        container.connectionMonitor.onForegroundChanged(foreground)
        if (foreground) {
            viewModelScope.launch {
                container.connectionMonitor.refreshAll(recheckRoot = false)
            }
        }
    }

    fun refreshAll(recheckRoot: Boolean = false) {
        viewModelScope.launch {
            container.connectionMonitor.refreshAll(recheckRoot = recheckRoot)
        }
    }

    fun checkRootAccess() {
        viewModelScope.launch {
            val info = container.rootManager.checkRootAccess()
            container.networkManager.refresh()
            container.wirelessDebuggingManager.refresh()
            _snackbarEvents.tryEmit(info.diagnosticMessage)
        }
    }

    fun prepareConnection() {
        viewModelScope.launch {
            container.adbConnectionManager.prepareConnection()
        }
    }

    fun toggleWirelessDebugging(enable: Boolean) {
        if (_isWirelessActionRunning.value) return
        viewModelScope.launch {
            _isWirelessActionRunning.value = true
            try {
                container.connectionMonitor.recordAttempt(
                    if (enable) "Enabling Wireless Debugging via root" else "Disabling Wireless Debugging via root",
                )
                val result = if (enable) {
                    container.wirelessDebuggingManager.enableWirelessDebugging()
                } else {
                    container.wirelessDebuggingManager.disableWirelessDebugging()
                }
                val msg = when (result) {
                    is WirelessActionResult.Success -> result.message
                    is WirelessActionResult.AwaitingNetworkTrust -> result.message
                    is WirelessActionResult.Failure -> result.message
                }
                _snackbarEvents.tryEmit(msg)
            } finally {
                _isWirelessActionRunning.value = false
            }
        }
    }

    fun restartWirelessDebugging() {
        if (_isWirelessActionRunning.value) return
        viewModelScope.launch {
            _isWirelessActionRunning.value = true
            try {
                container.connectionMonitor.recordAttempt("Restarting Wireless Debugging for a fresh TLS port")
                val result = container.wirelessDebuggingManager.restartWirelessDebugging()
                val msg = when (result) {
                    is WirelessActionResult.Success -> result.message
                    is WirelessActionResult.AwaitingNetworkTrust -> result.message
                    is WirelessActionResult.Failure -> result.message
                }
                _snackbarEvents.tryEmit(msg)
            } finally {
                _isWirelessActionRunning.value = false
            }
        }
    }

    fun toggleUsbDebugging(enable: Boolean) {
        if (_isWirelessActionRunning.value) return
        viewModelScope.launch {
            _isWirelessActionRunning.value = true
            try {
                container.connectionMonitor.recordAttempt(
                    if (enable) "Enabling USB Debugging directly via root" else "Disabling USB Debugging via root",
                )
                val result = container.wirelessDebuggingManager.setUsbDebuggingEnabled(enable)
                val msg = when (result) {
                    is WirelessActionResult.Success -> result.message
                    is WirelessActionResult.AwaitingNetworkTrust -> result.message
                    is WirelessActionResult.Failure -> result.message
                }
                _snackbarEvents.tryEmit(msg)
            } finally {
                _isWirelessActionRunning.value = false
            }
        }
    }

    fun disableDeveloperOptions() {
        if (_isWirelessActionRunning.value) return
        viewModelScope.launch {
            _isWirelessActionRunning.value = true
            try {
                val result = container.wirelessDebuggingManager.disableDeveloperOptionsKeepingAdb()
                val msg = when (result) {
                    is WirelessActionResult.Success -> result.message
                    is WirelessActionResult.AwaitingNetworkTrust -> result.message
                    is WirelessActionResult.Failure -> result.message
                }
                _snackbarEvents.tryEmit(msg)
            } finally {
                _isWirelessActionRunning.value = false
            }
        }
    }

    fun startInAppPairing() {
        if (_isPairingActionRunning.value) return
        viewModelScope.launch {
            _isPairingActionRunning.value = true
            try {
                container.adbConnectionManager.setWorkflowMode(PairingWorkflowMode.FirstTimePairing)
                when (val result = container.wirelessDebuggingManager.startInAppPairingSession()) {
                    is InAppPairingResult.Started -> {
                        if (result.pairingPort != null) {
                            container.adbConnectionManager.updatePairingPort(result.pairingPort.toString())
                        }
                        container.adbConnectionManager.updatePairingCode(result.pairingCode)
                        _snackbarEvents.tryEmit(result.message)
                    }
                    is InAppPairingResult.Failure -> {
                        _snackbarEvents.tryEmit(result.message)
                    }
                }
            } finally {
                _isPairingActionRunning.value = false
            }
        }
    }

    fun stopInAppPairing() {
        viewModelScope.launch {
            container.wirelessDebuggingManager.stopInAppPairingSession()
            container.adbConnectionManager.clearPairingCode()
            container.adbConnectionManager.updatePairingPort("")
            _snackbarEvents.tryEmit("Pairing session stopped and temporary code cleared.")
        }
    }

    fun openWirelessDebuggingSettings(context: Context) {
        viewModelScope.launch {
            val opened = container.wirelessDebuggingManager.openWirelessDebuggingSettings(context)
            if (!opened) {
                _snackbarEvents.tryEmit("Open Settings -> Developer Options -> Wireless Debugging manually.")
            }
        }
    }

    fun openWifiSettings(context: Context) {
        container.wirelessDebuggingManager.openWifiSettings(context)
    }

    fun setWorkflowMode(mode: PairingWorkflowMode) {
        container.adbConnectionManager.setWorkflowMode(mode)
    }

    fun setSelectedTerminal(terminal: TerminalType) {
        _selectedTerminal.value = terminal
    }

    fun updateManualIpOverride(ip: String) = container.adbConnectionManager.updateManualIpOverride(ip)
    fun updateManualConnectPortOverride(port: String) = container.adbConnectionManager.updateManualConnectPortOverride(port)
    fun updatePairingPort(port: String) = container.adbConnectionManager.updatePairingPort(port)
    fun updatePairingCode(code: String) = container.adbConnectionManager.updatePairingCode(code)
    fun clearPairingCode() = container.adbConnectionManager.clearPairingCode()
    fun clearManualOverrides() = container.adbConnectionManager.clearManualOverrides()

    fun copyToClipboard(
        context: Context,
        label: String,
        text: String,
        isSensitive: Boolean = false,
        confirmationMessage: String = "Copied to clipboard",
    ) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        val clip = ClipData.newPlainText(label, text).apply {
            if (isSensitive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                description.extras = PersistableBundle().apply {
                    putBoolean("android.content.extra.IS_SENSITIVE", true)
                }
            }
        }
        clipboard.setPrimaryClip(clip)
        _snackbarEvents.tryEmit(confirmationMessage)
    }

    fun buildBatScriptContent(): String =
        container.adbConnectionManager.buildBatScript(settingsFlow.value)

    fun suggestedBatFilename(): String =
        container.adbConnectionManager.suggestedBatFilename()

    fun notifyExportSuccess(displayName: String?) {
        _snackbarEvents.tryEmit("Exported ${displayName ?: "Windows .bat script"}")
    }

    fun notifyExportFailure(error: String) {
        _snackbarEvents.tryEmit("Failed to export .bat file: $error")
    }

    fun runRootDiagnostics() {
        if (_isRunningRootDiagnostics.value) return
        viewModelScope.launch {
            _isRunningRootDiagnostics.value = true
            try {
                _rootDiagnostics.value = container.rootManager.runDiagnostics()
            } finally {
                _isRunningRootDiagnostics.value = false
            }
        }
    }

    // Settings mutations
    fun setAutoRefreshInterval(seconds: Int) = viewModelScope.launch {
        container.settingsManager.setAutoRefreshInterval(seconds)
    }

    fun setPreferredTerminal(terminal: TerminalType) = viewModelScope.launch {
        container.settingsManager.setPreferredTerminal(terminal)
        _selectedTerminal.value = terminal
    }

    fun setIncludePathGuidanceInExport(enabled: Boolean) = viewModelScope.launch {
        container.settingsManager.setIncludePathGuidanceInExport(enabled)
    }

    fun setIncludeVerificationInExport(enabled: Boolean) = viewModelScope.launch {
        container.settingsManager.setIncludeVerificationInExport(enabled)
    }

    fun setBatPairingCodePolicy(policy: BatPairingCodePolicy) = viewModelScope.launch {
        container.settingsManager.setBatPairingCodePolicy(policy)
    }

    fun setKeepScreenAwakeDuringSetup(enabled: Boolean) = viewModelScope.launch {
        container.settingsManager.setKeepScreenAwakeDuringSetup(enabled)
    }

    fun setHapticFeedbackEnabled(enabled: Boolean) = viewModelScope.launch {
        container.settingsManager.setHapticFeedbackEnabled(enabled)
    }

    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch {
        container.settingsManager.setThemeMode(mode)
    }

    fun setDynamicColorEnabled(enabled: Boolean) = viewModelScope.launch {
        container.settingsManager.setDynamicColorEnabled(enabled)
    }

    class Factory(private val container: RelayContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return RelayViewModel(container) as T
        }
    }
}
