package dev.relay.wirelessadb.core.adb

import dev.relay.wirelessadb.core.model.ConnectionSnapshot
import dev.relay.wirelessadb.core.model.DiagnosticSeverity
import dev.relay.wirelessadb.core.model.NetworkInfo
import dev.relay.wirelessadb.core.model.RootInfo
import dev.relay.wirelessadb.core.model.RootStatus
import dev.relay.wirelessadb.core.model.TroubleshootingActionType
import dev.relay.wirelessadb.core.model.TroubleshootingCategory
import dev.relay.wirelessadb.core.model.TroubleshootingItem
import dev.relay.wirelessadb.core.model.WirelessDebuggingState

/**
 * Produces live-aware, actionable troubleshooting diagnostics covering all 10 core failure modes.
 * Issues currently detected on the device are surfaced at the top with elevated severity.
 */
object TroubleshootingEngine {

    fun evaluate(
        rootInfo: RootInfo,
        networkInfo: NetworkInfo,
        wirelessState: WirelessDebuggingState,
        connectionSnapshot: ConnectionSnapshot,
    ): List<TroubleshootingItem> {
        val rootUnavailableOrDenied = rootInfo.status != RootStatus.Granted && rootInfo.status != RootStatus.Checking
        val wifiDisconnected = !networkInfo.wifiEnabled || !networkInfo.wifiConnected
        val wirelessDisabled = networkInfo.wifiConnected && !wirelessState.wirelessDebuggingEnabled
        val awaitingTrust = wirelessState.awaitingNetworkApproval
        val missingPort = wirelessState.wirelessDebuggingEnabled && connectionSnapshot.connectPort == null

        val items = listOf(
            TroubleshootingItem(
                id = "root_unavailable",
                title = "Root access unavailable or denied",
                summary = if (rootUnavailableOrDenied) {
                    rootInfo.diagnosticMessage
                } else {
                    "Root is verified (${rootInfo.provider.displayName}). Reference steps if permission is ever revoked."
                },
                severity = when {
                    rootInfo.status == RootStatus.Revoked || rootInfo.status == RootStatus.Denied ->
                        DiagnosticSeverity.Critical
                    rootInfo.status == RootStatus.Unavailable -> DiagnosticSeverity.Warning
                    else -> DiagnosticSeverity.Info
                },
                isActiveOnDevice = rootUnavailableOrDenied,
                category = TroubleshootingCategory.Device,
                causes = listOf(
                    "Superuser request was denied, ignored, or timed out in Magisk, KernelSU, or APatch.",
                    "KernelSU / APatch profiles require explicit per-app superuser opt-in before `su` executes.",
                    "Device is not rooted or `su` binary is outside standard paths.",
                ),
                steps = listOf(
                    "Open Magisk, KernelSU, or APatch -> Superuser list and enable root access for Relay.",
                    "In KernelSU or APatch, confirm Relay is not placed in an unmounted/isolated deny list.",
                    "Return to Relay and tap Retry root check.",
                    "Without root, you can still use Relay manually by entering the Wireless Debugging port in the Commands tab.",
                ),
                actionType = TroubleshootingActionType.RetryRoot,
            ),
            TroubleshootingItem(
                id = "wifi_disconnected",
                title = "Wi-Fi disconnected or IPv4 missing",
                summary = if (wifiDisconnected) {
                    if (!networkInfo.wifiEnabled) "Wi-Fi is currently turned off." else "No active Wi-Fi network connection detected."
                } else {
                    "Connected to ${networkInfo.ssid ?: "Wi-Fi"} (${networkInfo.ipv4Address ?: "checking IP"})."
                },
                severity = if (wifiDisconnected) DiagnosticSeverity.Critical else DiagnosticSeverity.Info,
                isActiveOnDevice = wifiDisconnected,
                category = TroubleshootingCategory.Network,
                causes = listOf(
                    "Android Wireless Debugging refuses to start unless the device is connected to Wi-Fi (or Ethernet).",
                    "Switching networks or toggling Airplane mode drops the active TLS server.",
                ),
                steps = listOf(
                    "Enable Wi-Fi and join the exact same local network as your Windows PC.",
                    "Wait 2–3 seconds for DHCP to assign a local IPv4 address (e.g. 192.168.x.x or 10.x.x.x).",
                    "Return to Relay and run Prepare Connection again.",
                ),
                actionType = TroubleshootingActionType.OpenWifiSettings,
            ),
            TroubleshootingItem(
                id = "wireless_debugging_disabled",
                title = "Wireless Debugging disabled or awaiting network approval",
                summary = when {
                    awaitingTrust -> "Android reset adb_wifi_enabled because this Wi-Fi network has not been trusted yet."
                    wirelessDisabled -> "Wireless Debugging is currently off in Developer Options."
                    missingPort -> "Wireless Debugging is on, but Android has not published a TLS port yet."
                    else -> "Wireless Debugging is currently active on port ${connectionSnapshot.connectPort ?: "—"}."
                },
                severity = when {
                    awaitingTrust || wirelessDisabled -> DiagnosticSeverity.Critical
                    missingPort -> DiagnosticSeverity.Warning
                    else -> DiagnosticSeverity.Info
                },
                isActiveOnDevice = awaitingTrust || wirelessDisabled || missingPort,
                category = TroubleshootingCategory.Device,
                causes = listOf(
                    "Android blocks automatic Wireless Debugging activation on untrusted Wi-Fi BSSIDs until you tap Allow on the system prompt.",
                    "Developer Options may be turned off or restricted by a work profile / MDM policy.",
                ),
                steps = listOf(
                    "Open Wireless Debugging settings and turn on the Wireless Debugging switch.",
                    "When prompted \"Allow wireless debugging on this network?\", check \"Always allow on this network\" and tap Allow.",
                    "Return to Relay — future Prepare Connection runs on this trusted Wi-Fi network will activate automatically.",
                ),
                actionType = TroubleshootingActionType.OpenWirelessDebugging,
            ),
            TroubleshootingItem(
                id = "different_networks",
                title = "Android device and Windows PC on different networks",
                summary = "Windows cannot reach ${networkInfo.ipv4Address ?: "the device IP"} if devices are isolated on separate subnets or guest Wi-Fi.",
                severity = DiagnosticSeverity.Info,
                isActiveOnDevice = false,
                category = TroubleshootingCategory.Network,
                causes = listOf(
                    "PC is on Ethernet VLAN / corporate VPN while phone is on Wi-Fi or Guest Wi-Fi with AP/Client Isolation enabled.",
                    "Windows Firewall or third-party security software blocks outbound high TCP ports (30000–65535).",
                ),
                steps = listOf(
                    "Verify both devices share the same subnet prefix (for example, both 192.168.1.x).",
                    "Disable AP/Client Isolation on router guest networks, or connect both devices to the main LAN SSID.",
                    "Temporarily disconnect strict corporate VPN split-tunnel policies that block LAN routing.",
                    "Test reachability from Windows PowerShell with: Test-NetConnection -ComputerName ${networkInfo.ipv4Address ?: "<DEVICE_IP>"} -Port ${connectionSnapshot.connectPort ?: "<CONNECT_PORT>"}",
                ),
                windowsFixCommand = "Test-NetConnection -ComputerName ${networkInfo.ipv4Address ?: "<DEVICE_IP>"} -Port ${connectionSnapshot.connectPort ?: "<CONNECT_PORT>"}",
            ),
            TroubleshootingItem(
                id = "adb_not_installed",
                title = "ADB not installed or missing from Windows PATH",
                summary = "Windows reports `'adb' is not recognized` when Android SDK Platform-Tools is missing or not in PATH.",
                severity = DiagnosticSeverity.Info,
                isActiveOnDevice = false,
                category = TroubleshootingCategory.Windows,
                causes = listOf(
                    "Android SDK Platform-Tools has not been downloaded on the Windows PC.",
                    "Android Studio installed platform-tools under %LOCALAPPDATA%\\Android\\Sdk\\platform-tools, which is not automatically added to PATH.",
                ),
                steps = listOf(
                    "Download official Android SDK Platform-Tools from developer.android.com/tools/releases/platform-tools and extract it (e.g. C:\\platform-tools).",
                    "Ensure you are using Platform-Tools 30.0.5 or newer (older adb.exe versions do not support `adb pair` TLS wireless debugging).",
                    "Add the folder containing adb.exe to Windows User PATH, or run Relay's exported .bat file which auto-detects %LOCALAPPDATA%\\Android\\Sdk\\platform-tools.",
                    "Reopen Windows Terminal after editing PATH and run `adb version`.",
                ),
                windowsFixCommand = "where adb && adb version",
            ),
            TroubleshootingItem(
                id = "invalid_pairing_code",
                title = "Invalid or expired 6-digit pairing code",
                summary = "Pairing fails with `Failed: Wrong password or connection was dropped` if the pairing dialog closed or regenerated.",
                severity = DiagnosticSeverity.Info,
                isActiveOnDevice = false,
                category = TroubleshootingCategory.Pairing,
                causes = listOf(
                    "Android closes the temporary pairing server the instant you dismiss or navigate away from the pairing dialog.",
                    "Every new pairing dialog generates both a brand-new ephemeral pairing port and a brand-new 6-digit code.",
                ),
                steps = listOf(
                    "Open Wireless Debugging -> Pair device with pairing code and keep that dialog visible on screen (or use split-screen).",
                    "Verify you are entering the Pairing Port (from inside the dialog), NOT the main Connection Port.",
                    "Run `adb pair <IP>:<PAIRING_PORT> <6_DIGIT_CODE>` while the dialog remains open.",
                    "Once paired, switch to the main Connection Port for `adb connect <IP>:<CONNECT_PORT>`.",
                ),
                actionType = TroubleshootingActionType.OpenWirelessDebugging,
            ),
            TroubleshootingItem(
                id = "pairing_port_unavailable",
                title = "Pairing port unavailable or not auto-detected",
                summary = "Android restricts starting a pairing session programmatically to system-privileged Settings.",
                severity = DiagnosticSeverity.Info,
                isActiveOnDevice = false,
                category = TroubleshootingCategory.Pairing,
                causes = listOf(
                    "Android's `AdbPairingThread` only listens on a pairing port while the Settings pairing popup is actively displayed.",
                    "Closing the popup immediately calls `disablePairing()` and tears down the port.",
                ),
                steps = listOf(
                    "Tap Open Wireless Debugging -> Pair device with pairing code.",
                    "Keep the dialog open (or split-screen Relay alongside Settings) so Relay can detect `_adb-tls-pairing._tcp.` via mDNS or let you enter the port & code manually.",
                    "Remember: pairing is only required once per Windows PC; future connections use `adb connect` directly.",
                ),
                actionType = TroubleshootingActionType.OpenWirelessDebugging,
            ),
            TroubleshootingItem(
                id = "connection_refused",
                title = "Connection refused (`cannot connect to IP:PORT`)",
                summary = "Windows reached the device IP, but nothing is listening on the specified port.",
                severity = DiagnosticSeverity.Info,
                isActiveOnDevice = false,
                category = TroubleshootingCategory.Pairing,
                causes = listOf(
                    "Wireless Debugging rotated to a new random TLS port after a toggle, Wi-Fi reconnect, or reboot.",
                    "The pairing port was passed to `adb connect` instead of the main Wireless Debugging connection port.",
                    "Wireless Debugging turned itself off when Wi-Fi briefly disconnected.",
                ),
                steps = listOf(
                    "Tap Refresh in Relay (or Restart Wireless Debugging) to fetch the current TLS connection port.",
                    "Verify the port in `adb connect IP:PORT` matches the current Wireless Debugging connection port — not the temporary pairing port.",
                    "On Windows, run `adb mdns services` to verify the port advertised by the phone.",
                ),
                windowsFixCommand = "adb mdns services",
                actionType = TroubleshootingActionType.RestartWirelessDebugging,
            ),
            TroubleshootingItem(
                id = "adb_unauthorized",
                title = "ADB shows `unauthorized` or pairing rejected",
                summary = "The Windows PC's ADB RSA key is not yet trusted by Android's Wireless Debugging keystore.",
                severity = DiagnosticSeverity.Info,
                isActiveOnDevice = false,
                category = TroubleshootingCategory.Pairing,
                causes = listOf(
                    "This Windows PC has never completed `adb pair` with this Android device, or pairing authorizations were revoked.",
                    "Stale keys under `%USERPROFILE%\\.android\\adbkey` conflict after reinstalling Windows or Platform-Tools.",
                ),
                steps = listOf(
                    "Switch Relay's Commands tab to First-time pairing and run `adb pair` before `adb connect`.",
                    "If the PC was previously paired but remains unauthorized, remove the old PC entry in Wireless Debugging -> Paired devices and pair again.",
                    "Restart the Windows ADB server (`adb kill-server && adb start-server`) before retrying.",
                ),
                windowsFixCommand = "adb kill-server && adb start-server",
                actionType = TroubleshootingActionType.CopyResetCommand,
            ),
            TroubleshootingItem(
                id = "stale_connections",
                title = "Existing stale or `offline` ADB connections",
                summary = "Windows lists the device as `offline` or keeps old IP:PORT targets after a port rotation.",
                severity = DiagnosticSeverity.Info,
                isActiveOnDevice = false,
                category = TroubleshootingCategory.Windows,
                causes = listOf(
                    "Previous wireless port expired when the phone changed Wi-Fi bands, slept, or restarted Wireless Debugging.",
                    "Windows ADB daemon cached a dead TLS socket transport.",
                ),
                steps = listOf(
                    "Run `adb disconnect` on Windows to drop all stale wireless targets.",
                    "Run `adb kill-server && adb start-server` to reset the Windows ADB daemon.",
                    "In Relay, tap Restart Wireless Debugging to bind a clean TLS port, then copy and run the new `adb connect` command.",
                ),
                windowsFixCommand = "adb disconnect && adb kill-server && adb start-server",
                actionType = TroubleshootingActionType.RestartWirelessDebugging,
            ),
        )

        // Surface active device issues first, ordered by severity
        return items.sortedWith(
            compareByDescending<TroubleshootingItem> { it.isActiveOnDevice }
                .thenBy {
                    when (it.severity) {
                        DiagnosticSeverity.Critical -> 0
                        DiagnosticSeverity.Warning -> 1
                        DiagnosticSeverity.Info -> 2
                        DiagnosticSeverity.Healthy -> 3
                    }
                },
        )
    }
}
