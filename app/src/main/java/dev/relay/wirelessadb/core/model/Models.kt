package dev.relay.wirelessadb.core.model

import android.os.Build

enum class RootStatus {
    Unknown,
    Checking,
    Granted,
    Denied,
    Revoked,
    Unavailable,
}

enum class RootProvider(val displayName: String) {
    Magisk("Magisk"),
    KernelSU("KernelSU"),
    KernelSUNext("KernelSU Next"),
    APatch("APatch"),
    SuperSU("SuperSU"),
    GenericSu("su binary"),
    None("None detected"),
}

data class RootInfo(
    val status: RootStatus = RootStatus.Unknown,
    val provider: RootProvider = RootProvider.None,
    val providerVersion: String? = null,
    val suBinaryPath: String? = null,
    val uidOutput: String? = null,
    val selinuxContext: String? = null,
    val diagnosticMessage: String = "Root access has not been verified yet.",
    val installedManagers: List<String> = emptyList(),
    val lastCheckedAtMillis: Long? = null,
) {
    val isGranted: Boolean get() = status == RootStatus.Granted
}

data class RootDiagnosticCheck(
    val title: String,
    val passed: Boolean,
    val detail: String,
)

data class NetworkInfo(
    val wifiEnabled: Boolean = false,
    val wifiConnected: Boolean = false,
    val ssid: String? = null,
    val bssid: String? = null,
    val ipv4Address: String? = null,
    val ipv6Address: String? = null,
    val interfaceName: String? = null,
    val linkSpeedMbps: Int? = null,
    val frequencyMhz: Int? = null,
    val gatewayAddress: String? = null,
    val subnetPrefixLength: Int? = null,
    val lastCheckedAtMillis: Long? = null,
) {
    val hasValidIpv4: Boolean get() = !ipv4Address.isNullOrBlank() && EndpointValidator.isValidIpv4(ipv4Address)
    val bandLabel: String?
        get() = when {
            frequencyMhz == null -> null
            frequencyMhz in 2400..2500 -> "2.4 GHz"
            frequencyMhz in 4900..5900 -> "5 GHz"
            frequencyMhz >= 5925 -> "6 GHz"
            else -> "$frequencyMhz MHz"
        }
}

enum class PortSource(val label: String) {
    None("Not detected"),
    SystemProperty("service.adb.tls.port"),
    BinderService("IAdbManager"),
    DumpsysAdb("dumpsys adb"),
    MdnsNsd("mDNS (_adb-tls-connect)"),
    AdbdSocket("adbd listening socket"),
    LegacyTcpProp("service.adb.tcp.port"),
    Manual("Manual entry"),
}

enum class PairingPortSource(val label: String) {
    None("Manual entry required"),
    InAppRootPairing("In-app root pairing"),
    MdnsNsd("mDNS (_adb-tls-pairing)"),
    Manual("Manual entry"),
}

enum class AdbTransportMode(val label: String) {
    WirelessTls("Wireless Debugging (TLS)"),
    LegacyTcpIp("ADB over TCP/IP (Legacy)"),
    None("Inactive"),
}

data class AdbPeerConnection(
    val remoteAddress: String,
    val remotePort: Int,
    val localPort: Int,
    val socketState: String,
    val isLoopback: Boolean,
)

data class AuthorizedAdbKey(
    val label: String,
    val keyPreview: String,
)

data class WirelessDebuggingState(
    val developerOptionsEnabled: Boolean = false,
    val usbDebuggingEnabled: Boolean = false,
    val wirelessDebuggingEnabled: Boolean = false,
    val tlsServerEnabledProp: Boolean = false,
    val isTrustedNetwork: Boolean? = null,
    val trustedNetworkSsid: String? = null,
    val tlsPort: Int? = null,
    val tlsPortSource: PortSource = PortSource.None,
    val legacyTcpPort: Int? = null,
    val activePairingPort: Int? = null,
    val activePairingSource: PairingPortSource = PairingPortSource.None,
    val inAppPairingActive: Boolean = false,
    val adbdPid: Int? = null,
    val adbdRunning: Boolean = false,
    val wifiGuid: String? = null,
    val dumpsysConnectedToAdb: Boolean? = null,
    val awaitingNetworkApproval: Boolean = false,
    val activePeers: List<AdbPeerConnection> = emptyList(),
    val authorizedKeys: List<AuthorizedAdbKey> = emptyList(),
    val lastCheckedAtMillis: Long? = null,
    val errorMessage: String? = null,
) {
    val stealthDebuggingActive: Boolean
        get() = !developerOptionsEnabled && (wirelessDebuggingEnabled || usbDebuggingEnabled)

    val activeConnectPort: Int?
        get() = tlsPort ?: legacyTcpPort

    val activeTransportMode: AdbTransportMode
        get() = when {
            tlsPort != null -> AdbTransportMode.WirelessTls
            legacyTcpPort != null -> AdbTransportMode.LegacyTcpIp
            else -> AdbTransportMode.None
        }

    val remoteWirelessPeers: List<AdbPeerConnection>
        get() = activePeers.filter { !it.isLoopback }
}

enum class ConnectionLifecycleState(val label: String) {
    Disconnected("Disconnected"),
    WifiUnavailable("Wi-Fi required"),
    Disabled("Wireless Debugging off"),
    AwaitingNetworkTrust("Approve Wi-Fi network"),
    ReadyToConnect("Ready for Windows ADB"),
    Connected("Connected"),
    Error("Attention required"),
}

data class ConnectionSnapshot(
    val state: ConnectionLifecycleState = ConnectionLifecycleState.Disconnected,
    val endpointIp: String? = null,
    val connectPort: Int? = null,
    val portSource: PortSource = PortSource.None,
    val transportMode: AdbTransportMode = AdbTransportMode.None,
    val connectedPeers: List<AdbPeerConnection> = emptyList(),
    val authorizedKeys: List<AuthorizedAdbKey> = emptyList(),
    val sessionConnectedSinceMillis: Long? = null,
    val lastAttemptAtMillis: Long? = null,
    val lastAttemptSummary: String? = null,
    val lastSuccessfulAtMillis: Long? = null,
    val lastSuccessfulEndpoint: String? = null,
    val socketInspectionAvailable: Boolean = false,
) {
    val endpointFormatted: String?
        get() = if (!endpointIp.isNullOrBlank() && connectPort != null) {
            "$endpointIp:$connectPort"
        } else {
            null
        }
}

enum class PairingWorkflowMode(val label: String) {
    AlreadyPaired("Already paired"),
    FirstTimePairing("First-time pairing"),
}

/**
 * Ephemeral in-memory user inputs for pairing or manual overrides.
 * Pairing codes are intentionally NEVER persisted to disk, logs, or DataStore.
 */
data class EphemeralEndpointInput(
    val manualIpOverride: String = "",
    val manualConnectPortOverride: String = "",
    val pairingPort: String = "",
    val pairingCode: String = "",
)

enum class TerminalType(val label: String) {
    PowerShell("PowerShell"),
    Cmd("CMD"),
}

enum class ThemeMode(val label: String) {
    System("System default"),
    Light("Light"),
    Dark("Dark"),
}

enum class BatPairingCodePolicy(val label: String, val description: String) {
    PromptAtRuntime(
        label = "Prompt at runtime (Recommended)",
        description = "Windows asks for the 6-digit code interactively; nothing sensitive is written to disk.",
    ),
    PlaceholderOnly(
        label = "Insert placeholder",
        description = "Writes <PAIRING_CODE> into the .bat file for manual replacement.",
    ),
}

data class AppSettings(
    val autoRefreshIntervalSeconds: Int = 10,
    val preferredTerminal: TerminalType = TerminalType.PowerShell,
    val includePathGuidanceInExport: Boolean = true,
    val includeVerificationInExport: Boolean = true,
    val batPairingCodePolicy: BatPairingCodePolicy = BatPairingCodePolicy.PromptAtRuntime,
    val keepScreenAwakeDuringSetup: Boolean = true,
    val hapticFeedbackEnabled: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.System,
    val dynamicColorEnabled: Boolean = true,
    val lastSuccessfulEndpoint: String? = null,
    val lastSuccessfulAtMillis: Long? = null,
)

enum class SetupStepStatus {
    Pending,
    InProgress,
    Success,
    Warning,
    Error,
    ActionRequired,
}

enum class SetupStepId {
    RootVerification,
    WifiVerification,
    WirelessDebuggingVerification,
    EndpointDetection,
    CommandGeneration,
    WindowsExecution,
}

data class SetupStepState(
    val id: SetupStepId,
    val stepNumber: Int,
    val title: String,
    val subtitle: String,
    val status: SetupStepStatus = SetupStepStatus.Pending,
    val detail: String? = null,
)

data class DeviceIdentity(
    val manufacturer: String = Build.MANUFACTURER.replaceFirstChar { it.uppercase() },
    val model: String = Build.MODEL,
    val device: String = Build.DEVICE,
    val androidVersion: String = Build.VERSION.RELEASE,
    val sdkInt: Int = Build.VERSION.SDK_INT,
    val buildId: String = Build.ID,
) {
    val displayName: String
        get() = if (model.startsWith(manufacturer, ignoreCase = true)) {
            model
        } else {
            "$manufacturer $model"
        }
}

enum class DiagnosticSeverity(val label: String) {
    Healthy("Healthy"),
    Info("Guide"),
    Warning("Attention"),
    Critical("Action needed"),
}

data class TroubleshootingItem(
    val id: String,
    val title: String,
    val summary: String,
    val severity: DiagnosticSeverity,
    val isActiveOnDevice: Boolean,
    val category: TroubleshootingCategory,
    val causes: List<String>,
    val steps: List<String>,
    val windowsFixCommand: String? = null,
    val actionType: TroubleshootingActionType? = null,
)

enum class TroubleshootingCategory(val label: String) {
    All("All"),
    Active("Detected"),
    Device("Device & Root"),
    Network("Network"),
    Pairing("Pairing & ADB"),
    Windows("Windows PC"),
}

enum class TroubleshootingActionType(val label: String) {
    RetryRoot("Retry root check"),
    OpenWifiSettings("Open Wi-Fi settings"),
    OpenWirelessDebugging("Open Wireless Debugging"),
    RestartWirelessDebugging("Restart Wireless Debugging"),
    CopyResetCommand("Copy ADB reset command"),
}
