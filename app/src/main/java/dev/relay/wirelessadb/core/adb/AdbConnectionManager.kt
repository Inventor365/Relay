package dev.relay.wirelessadb.core.adb

import dev.relay.wirelessadb.core.commands.CommandGenerationRequest
import dev.relay.wirelessadb.core.commands.CommandGenerator
import dev.relay.wirelessadb.core.commands.GeneratedCommandBundle
import dev.relay.wirelessadb.core.model.AppSettings
import dev.relay.wirelessadb.core.model.DeviceIdentity
import dev.relay.wirelessadb.core.model.EndpointValidator
import dev.relay.wirelessadb.core.model.EphemeralEndpointInput
import dev.relay.wirelessadb.core.model.PairingWorkflowMode
import dev.relay.wirelessadb.core.model.RootStatus
import dev.relay.wirelessadb.core.model.SetupStepId
import dev.relay.wirelessadb.core.model.SetupStepState
import dev.relay.wirelessadb.core.model.SetupStepStatus
import dev.relay.wirelessadb.core.monitor.ConnectionMonitor
import dev.relay.wirelessadb.core.network.NetworkManager
import dev.relay.wirelessadb.core.root.RootManager
import dev.relay.wirelessadb.core.settings.SettingsManager
import dev.relay.wirelessadb.core.wireless.WirelessActionResult
import dev.relay.wirelessadb.core.wireless.WirelessDebuggingManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class PreparationState(
    val isRunning: Boolean = false,
    val hasRunOnce: Boolean = false,
    val steps: List<SetupStepState> = defaultSteps(),
    val summaryMessage: String = "Tap Prepare Connection to inspect root, Wi-Fi, Wireless Debugging, and build Windows ADB commands.",
    val needsNetworkTrustApproval: Boolean = false,
    val readyForWindowsExecution: Boolean = false,
) {
    val completedStepCount: Int
        get() = steps.count { it.status == SetupStepStatus.Success }

    val progressFraction: Float
        get() = completedStepCount.toFloat() / steps.size.coerceAtLeast(1).toFloat()

    companion object {
        fun defaultSteps(): List<SetupStepState> = listOf(
            SetupStepState(
                id = SetupStepId.RootVerification,
                stepNumber = 1,
                title = "Root verification",
                subtitle = "Confirm superuser shell execution",
            ),
            SetupStepState(
                id = SetupStepId.WifiVerification,
                stepNumber = 2,
                title = "Wi-Fi verification",
                subtitle = "Verify active Wi-Fi and local IPv4",
            ),
            SetupStepState(
                id = SetupStepId.WirelessDebuggingVerification,
                stepNumber = 3,
                title = "Wireless Debugging",
                subtitle = "Verify or enable Android Wireless Debugging",
            ),
            SetupStepState(
                id = SetupStepId.EndpointDetection,
                stepNumber = 4,
                title = "ADB endpoint detection",
                subtitle = "Retrieve active TLS connection port",
            ),
            SetupStepState(
                id = SetupStepId.CommandGeneration,
                stepNumber = 5,
                title = "Command generation",
                subtitle = "Build validated PowerShell, CMD & .bat commands",
            ),
            SetupStepState(
                id = SetupStepId.WindowsExecution,
                stepNumber = 6,
                title = "Windows execution",
                subtitle = "Run commands in Windows Terminal or CMD",
            ),
        )
    }
}

/**
 * Coordinates the end-to-end Prepare Connection workflow, pairing mode selection,
 * ephemeral in-memory endpoint/pairing inputs, and dynamic Windows command generation.
 */
class AdbConnectionManager(
    scope: CoroutineScope,
    private val rootManager: RootManager,
    private val networkManager: NetworkManager,
    private val wirelessManager: WirelessDebuggingManager,
    private val settingsManager: SettingsManager,
    private val connectionMonitor: ConnectionMonitor,
    private val ephemeralInput: MutableStateFlow<EphemeralEndpointInput>,
    private val deviceIdentity: DeviceIdentity = DeviceIdentity(),
) {
    private val _workflowMode = MutableStateFlow(PairingWorkflowMode.AlreadyPaired)
    val workflowMode: StateFlow<PairingWorkflowMode> = _workflowMode.asStateFlow()

    private val _preparationState = MutableStateFlow(PreparationState())
    val preparationState: StateFlow<PreparationState> = _preparationState.asStateFlow()

    val inputState: StateFlow<EphemeralEndpointInput> = ephemeralInput.asStateFlow()

    private val prepareMutex = Mutex()
    private var userManuallyPickedWorkflow = false

    val commandBundle: StateFlow<GeneratedCommandBundle> = combine(
        networkManager.networkInfo,
        wirelessManager.state,
        _workflowMode,
        ephemeralInput,
        settingsManager.settings,
    ) { net, wireless, mode, input, settings ->
        buildCommandBundle(net.ipv4Address, wireless.activeConnectPort, wireless.activePairingPort, mode, input, settings)
    }.stateIn(
        scope = scope,
        started = SharingStarted.Eagerly,
        initialValue = CommandGenerator.generate(
            CommandGenerationRequest(
                ipAddress = null,
                connectPort = null,
                workflowMode = PairingWorkflowMode.AlreadyPaired,
                deviceName = deviceIdentity.displayName,
            ),
        ),
    )

    fun setWorkflowMode(mode: PairingWorkflowMode) {
        userManuallyPickedWorkflow = true
        _workflowMode.value = mode
        // Clear any temporary pairing code when switching away from First-Time Pairing
        if (mode == PairingWorkflowMode.AlreadyPaired && ephemeralInput.value.pairingCode.isNotEmpty()) {
            ephemeralInput.value = ephemeralInput.value.copy(pairingCode = "")
        }
    }

    fun updateManualIpOverride(ip: String) {
        ephemeralInput.value = ephemeralInput.value.copy(manualIpOverride = ip.trim())
    }

    fun updateManualConnectPortOverride(port: String) {
        ephemeralInput.value = ephemeralInput.value.copy(
            manualConnectPortOverride = port.filter { it.isDigit() }.take(5),
        )
    }

    fun updatePairingPort(port: String) {
        ephemeralInput.value = ephemeralInput.value.copy(
            pairingPort = port.filter { it.isDigit() }.take(5),
        )
    }

    fun updatePairingCode(code: String) {
        ephemeralInput.value = ephemeralInput.value.copy(
            pairingCode = EndpointValidator.sanitizePairingCode(code),
        )
    }

    fun clearPairingCode() {
        ephemeralInput.value = ephemeralInput.value.copy(pairingCode = "")
    }

    fun clearManualOverrides() {
        ephemeralInput.value = ephemeralInput.value.copy(
            manualIpOverride = "",
            manualConnectPortOverride = "",
        )
    }

    fun buildBatScript(settings: AppSettings): String {
        val net = networkManager.networkInfo.value
        val wireless = wirelessManager.state.value
        val input = ephemeralInput.value
        val effectiveIp = input.manualIpOverride.trim().takeIf { EndpointValidator.isValidIpv4(it) }
            ?: net.ipv4Address
        val effectiveConnectPort = EndpointValidator.parseValidPort(input.manualConnectPortOverride)
            ?: wireless.activeConnectPort
        val effectivePairingPort = EndpointValidator.parseValidPort(input.pairingPort)
            ?: wireless.activePairingPort

        return CommandGenerator.generateBatScript(
            CommandGenerationRequest(
                ipAddress = effectiveIp,
                connectPort = effectiveConnectPort,
                workflowMode = _workflowMode.value,
                pairingPort = effectivePairingPort,
                pairingCode = null, // Security: never embed temporary pairing codes in .bat
                deviceName = deviceIdentity.displayName,
                includePathGuidance = settings.includePathGuidanceInExport,
                includeVerification = settings.includeVerificationInExport,
                batPairingCodePolicy = settings.batPairingCodePolicy,
            ),
        )
    }

    fun suggestedBatFilename(): String {
        val ip = ephemeralInput.value.manualIpOverride.trim().takeIf { EndpointValidator.isValidIpv4(it) }
            ?: networkManager.networkInfo.value.ipv4Address
        return CommandGenerator.suggestedBatFileName(ip, _workflowMode.value)
    }

    /**
     * Executes the guided 6-step Prepare Connection pipeline:
     * 1. Verify root access
     * 2. Verify Wi-Fi & local IPv4
     * 3. Verify / enable Wireless Debugging (using root if granted)
     * 4. Detect active ADB TLS connection port (and any active mDNS pairing port)
     * 5. Generate validated Windows commands
     * 6. Present Windows execution instructions
     */
    suspend fun prepareConnection(): PreparationState = prepareMutex.withLock {
        val steps = PreparationState.defaultSteps().toMutableList()
        fun updateStep(
            id: SetupStepId,
            status: SetupStepStatus,
            detail: String? = null,
        ) {
            val idx = steps.indexOfFirst { it.id == id }
            if (idx >= 0) {
                steps[idx] = steps[idx].copy(status = status, detail = detail)
            }
            _preparationState.value = _preparationState.value.copy(
                isRunning = true,
                hasRunOnce = true,
                steps = steps.toList(),
            )
        }

        _preparationState.value = PreparationState(
            isRunning = true,
            hasRunOnce = true,
            steps = steps.toList(),
            summaryMessage = "Preparing Wireless Debugging connection…",
        )
        connectionMonitor.recordAttempt("Started guided Wireless Debugging preparation")

        // Step 1: Root verification
        updateStep(SetupStepId.RootVerification, SetupStepStatus.InProgress, "Checking su binary and executing id -u…")
        val rootInfo = rootManager.checkRootAccess()
        when (rootInfo.status) {
            RootStatus.Granted -> updateStep(
                SetupStepId.RootVerification,
                SetupStepStatus.Success,
                "${rootInfo.provider.displayName} ${rootInfo.providerVersion.orEmpty()} verified (uid=0)".trim(),
            )
            RootStatus.Denied, RootStatus.Revoked -> updateStep(
                SetupStepId.RootVerification,
                SetupStepStatus.Warning,
                "${rootInfo.diagnosticMessage} Continuing in manual-assisted mode.",
            )
            else -> updateStep(
                SetupStepId.RootVerification,
                SetupStepStatus.Warning,
                "Root unavailable — automatic toggling and socket inspection disabled; manual mode active.",
            )
        }

        // Step 2: Wi-Fi verification
        updateStep(SetupStepId.WifiVerification, SetupStepStatus.InProgress, "Inspecting active Wi-Fi interface and IPv4…")
        val netInfo = networkManager.refresh()
        val effectiveIp = ephemeralInput.value.manualIpOverride.trim()
            .takeIf { EndpointValidator.isValidIpv4(it) } ?: netInfo.ipv4Address

        if (!netInfo.wifiEnabled || !netInfo.wifiConnected) {
            updateStep(
                SetupStepId.WifiVerification,
                SetupStepStatus.Error,
                if (!netInfo.wifiEnabled) "Wi-Fi is turned off." else "Not connected to a Wi-Fi network.",
            )
            return@withLock finishPreparation(
                steps = steps,
                summary = "Connect this device to the same Wi-Fi network as your Windows PC, then run Prepare Connection again.",
                needsTrust = false,
                ready = false,
            )
        }
        if (effectiveIp == null) {
            updateStep(
                SetupStepId.WifiVerification,
                SetupStepStatus.Error,
                "Wi-Fi is connected, but no IPv4 address was assigned yet.",
            )
            return@withLock finishPreparation(
                steps = steps,
                summary = "Waiting for an IPv4 lease from your router. You can also enter the IPv4 address manually.",
                needsTrust = false,
                ready = false,
            )
        }
        val ssidLabel = netInfo.ssid?.let { " on \"$it\"" }.orEmpty()
        updateStep(
            SetupStepId.WifiVerification,
            SetupStepStatus.Success,
            "Connected$ssidLabel · IPv4 $effectiveIp",
        )

        // Step 3: Wireless Debugging verification & automation
        updateStep(
            SetupStepId.WirelessDebuggingVerification,
            SetupStepStatus.InProgress,
            "Checking Android Wireless Debugging state…",
        )
        var wirelessState = wirelessManager.refresh()
        var needsNetworkTrust = false

        if (!wirelessState.wirelessDebuggingEnabled) {
            if (rootInfo.isGranted) {
                updateStep(
                    SetupStepId.WirelessDebuggingVerification,
                    SetupStepStatus.InProgress,
                    "Enabling Wireless Debugging via root…",
                )
                when (val result = wirelessManager.enableWirelessDebugging()) {
                    is WirelessActionResult.Success -> {
                        wirelessState = result.state
                        updateStep(
                            SetupStepId.WirelessDebuggingVerification,
                            SetupStepStatus.Success,
                            "Wireless Debugging enabled automatically.",
                        )
                    }
                    is WirelessActionResult.AwaitingNetworkTrust -> {
                        wirelessState = result.state
                        needsNetworkTrust = true
                        updateStep(
                            SetupStepId.WirelessDebuggingVerification,
                            SetupStepStatus.ActionRequired,
                            result.message,
                        )
                        return@withLock finishPreparation(
                            steps = steps,
                            summary = "Approve Android's \"Allow wireless debugging on this network?\" dialog, then tap Re-check.",
                            needsTrust = true,
                            ready = false,
                        )
                    }
                    is WirelessActionResult.Failure -> {
                        wirelessState = result.state
                        updateStep(
                            SetupStepId.WirelessDebuggingVerification,
                            SetupStepStatus.Error,
                            result.message,
                        )
                        return@withLock finishPreparation(
                            steps = steps,
                            summary = result.message,
                            needsTrust = false,
                            ready = false,
                        )
                    }
                }
            } else {
                updateStep(
                    SetupStepId.WirelessDebuggingVerification,
                    SetupStepStatus.ActionRequired,
                    "Wireless Debugging is off. Open Developer Options to enable it (or grant root for automatic activation).",
                )
                return@withLock finishPreparation(
                    steps = steps,
                    summary = "Enable Wireless Debugging in Android Developer Options, then tap Re-check.",
                    needsTrust = false,
                    ready = false,
                )
            }
        } else {
            updateStep(
                SetupStepId.WirelessDebuggingVerification,
                SetupStepStatus.Success,
                "Wireless Debugging is active.",
            )
        }

        // Auto-suggest First-Time Pairing if root sees zero previously authorized keys and user didn't pick manually
        if (!userManuallyPickedWorkflow && rootInfo.isGranted && wirelessState.authorizedKeys.isEmpty()) {
            _workflowMode.value = PairingWorkflowMode.FirstTimePairing
        }

        // Step 4: ADB endpoint detection
        updateStep(
            SetupStepId.EndpointDetection,
            SetupStepStatus.InProgress,
            "Querying TLS port via system property, dumpsys, mDNS, and adbd sockets…",
        )
        wirelessState = wirelessManager.refresh()
        val manualPort = EndpointValidator.parseValidPort(ephemeralInput.value.manualConnectPortOverride)
        val connectPort = manualPort ?: wirelessState.activeConnectPort

        if (connectPort == null) {
            updateStep(
                SetupStepId.EndpointDetection,
                SetupStepStatus.Warning,
                "Active connection port could not be read automatically. Enter the port from Wireless Debugging settings.",
            )
        } else {
            val sourceLabel = if (manualPort != null) "Manual entry" else wirelessState.tlsPortSource.label
            val peerSuffix = if (wirelessState.remoteWirelessPeers.isNotEmpty()) {
                " · ${wirelessState.remoteWirelessPeers.size} active peer(s)"
            } else {
                ""
            }
            updateStep(
                SetupStepId.EndpointDetection,
                SetupStepStatus.Success,
                "Endpoint $effectiveIp:$connectPort ($sourceLabel)$peerSuffix",
            )
        }

        // Step 5: Command generation
        updateStep(
            SetupStepId.CommandGeneration,
            SetupStepStatus.InProgress,
            "Validating endpoint and generating Windows PowerShell, CMD & .bat commands…",
        )
        val bundle = commandBundle.value
        if (bundle.isEndpointComplete) {
            val modeText = if (_workflowMode.value == PairingWorkflowMode.FirstTimePairing) {
                "First-time pairing + connect commands generated"
            } else {
                "Connect, verify & disconnect commands generated for $effectiveIp:$connectPort"
            }
            updateStep(SetupStepId.CommandGeneration, SetupStepStatus.Success, modeText)
        } else {
            updateStep(
                SetupStepId.CommandGeneration,
                SetupStepStatus.Warning,
                "Command templates created — fill in missing port details on the Commands tab.",
            )
        }

        // Step 6: Windows execution instructions
        val ready = bundle.isEndpointComplete
        updateStep(
            SetupStepId.WindowsExecution,
            if (ready) SetupStepStatus.Success else SetupStepStatus.ActionRequired,
            if (ready) {
                "Copy the Windows commands or export a .bat file and run it on your Windows PC."
            } else {
                "Complete the endpoint details above, then run the generated commands on Windows."
            },
        )

        val summary = if (ready) {
            connectionMonitor.recordAttempt("Prepared endpoint $effectiveIp:$connectPort")
            "Ready! Copy the Windows commands and execute them in Windows PowerShell or CMD."
        } else {
            connectionMonitor.recordAttempt("Prepared partial endpoint — awaiting connection port")
            "Wireless Debugging is enabled. Enter the displayed port if needed, then run the commands on Windows."
        }

        finishPreparation(
            steps = steps,
            summary = summary,
            needsTrust = needsNetworkTrust,
            ready = ready,
        )
    }

    private fun finishPreparation(
        steps: List<SetupStepState>,
        summary: String,
        needsTrust: Boolean,
        ready: Boolean,
    ): PreparationState {
        val result = PreparationState(
            isRunning = false,
            hasRunOnce = true,
            steps = steps.toList(),
            summaryMessage = summary,
            needsNetworkTrustApproval = needsTrust,
            readyForWindowsExecution = ready,
        )
        _preparationState.value = result
        return result
    }

    private fun buildCommandBundle(
        detectedIp: String?,
        detectedConnectPort: Int?,
        detectedPairingPort: Int?,
        mode: PairingWorkflowMode,
        input: EphemeralEndpointInput,
        settings: AppSettings,
    ): GeneratedCommandBundle {
        val effectiveIp = input.manualIpOverride.trim().takeIf { EndpointValidator.isValidIpv4(it) }
            ?: detectedIp
        val effectiveConnectPort = EndpointValidator.parseValidPort(input.manualConnectPortOverride)
            ?: detectedConnectPort
        val effectivePairingPort = EndpointValidator.parseValidPort(input.pairingPort)
            ?: detectedPairingPort
        val effectivePairingCode = input.pairingCode.takeIf { EndpointValidator.isValidPairingCode(it) }

        return CommandGenerator.generate(
            CommandGenerationRequest(
                ipAddress = effectiveIp,
                connectPort = effectiveConnectPort,
                workflowMode = mode,
                pairingPort = effectivePairingPort,
                pairingCode = effectivePairingCode,
                deviceName = deviceIdentity.displayName,
                includePathGuidance = settings.includePathGuidanceInExport,
                includeVerification = settings.includeVerificationInExport,
                batPairingCodePolicy = settings.batPairingCodePolicy,
            ),
        )
    }
}
