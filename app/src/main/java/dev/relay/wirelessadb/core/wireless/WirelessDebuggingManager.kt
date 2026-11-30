package dev.relay.wirelessadb.core.wireless

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.provider.Settings
import dev.relay.wirelessadb.core.model.EndpointValidator
import dev.relay.wirelessadb.core.model.PairingPortSource
import dev.relay.wirelessadb.core.model.PortSource
import dev.relay.wirelessadb.core.model.WirelessDebuggingState
import dev.relay.wirelessadb.core.network.NetworkManager
import dev.relay.wirelessadb.core.root.RootManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.net.Inet4Address
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

sealed class WirelessActionResult {
    data class Success(val state: WirelessDebuggingState, val message: String) : WirelessActionResult()
    data class AwaitingNetworkTrust(val state: WirelessDebuggingState, val message: String) : WirelessActionResult()
    data class Failure(val message: String, val state: WirelessDebuggingState) : WirelessActionResult()
}

sealed class InAppPairingResult {
    data class Started(
        val pairingPort: Int?,
        val pairingCode: String,
        val message: String,
    ) : InAppPairingResult()

    data class Failure(val message: String) : InAppPairingResult()
}

/**
 * Resolves exact Binder transaction IDs on `android.debug.IAdbManager$Stub` via reflection
 * with AOSP ABI-stable fallback constants (unchanged across Android 11–17).
 */
private object AdbBinderTransactions {
    val allowWirelessDebugging: Int by lazy { resolve("TRANSACTION_allowWirelessDebugging", 4) }
    val enablePairingByQrCode: Int by lazy { resolve("TRANSACTION_enablePairingByQrCode", 9) }
    val getAdbWirelessPort: Int by lazy { resolve("TRANSACTION_getAdbWirelessPort", 10) }
    val disablePairing: Int by lazy { resolve("TRANSACTION_disablePairing", 11) }

    @SuppressLint("PrivateApi")
    private fun resolve(fieldName: String, fallback: Int): Int {
        return runCatching {
            val stubClass = Class.forName("android.debug.IAdbManager\$Stub")
            val field = stubClass.getDeclaredField(fieldName)
            field.isAccessible = true
            field.getInt(null)
        }.getOrDefault(fallback)
    }
}

/**
 * Automates Android USB Debugging, Wireless Debugging, and in-app Wireless Pairing via root
 * WITHOUT ever enabling Developer Options (`development_settings_enabled` stays untouched/0)
 * and WITHOUT requiring the user to open Android Settings.
 *
 * Layered discovery strategy (never invents ports or states):
 *  1. Official Android Settings.Global (`adb_wifi_enabled`, `adb_enabled`, `development_settings_enabled`)
 *  2. Android NsdManager mDNS discovery (`_adb-tls-connect._tcp.` and `_adb-tls-pairing._tcp.`)
 *     filtered strictly to this device's Wi-Fi IPv4, `persist.adb.wifi.guid`, or in-app pairing service name
 *  3. Root system properties (`service.adb.tls.port`, `persist.adb.tls_server.enable`, `service.adb.tcp.port`)
 *  4. Root Binder query `IAdbManager.getAdbWirelessPort()` (works across Android 11–17)
 *  5. Root `dumpsys adb` (`adb_wifi` block, `tls_port`, `connected_to_adb`, `user_keys`)
 *  6. Root `adbd` kernel socket inspection (`ss -H -t -a -p -n` with `/proc/net/tcp*` fallback)
 */
class WirelessDebuggingManager(
    context: Context,
    private val rootManager: RootManager,
    private val networkManager: NetworkManager,
) {
    private val appContext = context.applicationContext
    private val nsdManager = appContext.getSystemService(Context.NSD_SERVICE) as? NsdManager
    private val nsdExecutor = Executors.newSingleThreadExecutor()
    private val secureRandom = SecureRandom()

    private val _state = MutableStateFlow(WirelessDebuggingState())
    val state: StateFlow<WirelessDebuggingState> = _state.asStateFlow()

    private val refreshMutex = Mutex()

    @Volatile
    private var mdnsActive = false

    @Volatile
    private var mdnsConnectPort: Int? = null

    @Volatile
    private var mdnsPairingPort: Int? = null

    @Volatile
    private var inAppPairingServiceName: String? = null

    private val activeServiceCallbacks = ConcurrentHashMap<String, Any>()

    private var connectDiscoveryListener: NsdManager.DiscoveryListener? = null
    private var pairingDiscoveryListener: NsdManager.DiscoveryListener? = null

    fun startMdnsDiscovery() {
        val manager = nsdManager ?: return
        if (mdnsActive) return
        mdnsActive = true
        val connectListener = createDiscoveryListener(SERVICE_TYPE_CONNECT) { port ->
            mdnsConnectPort = port
            val current = _state.value
            if (port != null && current.tlsPort == null && current.wirelessDebuggingEnabled) {
                _state.value = current.copy(
                    tlsPort = port,
                    tlsPortSource = PortSource.MdnsNsd,
                    lastCheckedAtMillis = System.currentTimeMillis(),
                )
            }
        }
        val pairingListener = createDiscoveryListener(SERVICE_TYPE_PAIRING) { port ->
            mdnsPairingPort = port
            val current = _state.value
            val isInApp = inAppPairingServiceName != null
            _state.value = current.copy(
                activePairingPort = port,
                activePairingSource = when {
                    port == null -> PairingPortSource.None
                    isInApp -> PairingPortSource.InAppRootPairing
                    else -> PairingPortSource.MdnsNsd
                },
                inAppPairingActive = isInApp && port != null,
                lastCheckedAtMillis = System.currentTimeMillis(),
            )
        }

        connectDiscoveryListener = connectListener
        pairingDiscoveryListener = pairingListener

        runCatching {
            manager.discoverServices(SERVICE_TYPE_CONNECT, NsdManager.PROTOCOL_DNS_SD, connectListener)
        }
        runCatching {
            manager.discoverServices(SERVICE_TYPE_PAIRING, NsdManager.PROTOCOL_DNS_SD, pairingListener)
        }
    }

    fun stopMdnsDiscovery() {
        val manager = nsdManager ?: return
        if (!mdnsActive) return
        mdnsActive = false

        connectDiscoveryListener?.let { runCatching { manager.stopServiceDiscovery(it) } }
        pairingDiscoveryListener?.let { runCatching { manager.stopServiceDiscovery(it) } }
        connectDiscoveryListener = null
        pairingDiscoveryListener = null

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            activeServiceCallbacks.values.forEach { cb ->
                @Suppress("UNCHECKED_CAST")
                runCatching {
                    manager.unregisterServiceInfoCallback(cb as NsdManager.ServiceInfoCallback)
                }
            }
        }
        activeServiceCallbacks.clear()
        mdnsConnectPort = null
        mdnsPairingPort = null
    }

    suspend fun refresh(): WirelessDebuggingState = refreshMutex.withLock {
        refreshInternal()
    }

    private suspend fun refreshInternal(): WirelessDebuggingState = withContext(Dispatchers.IO) {
        val resolver = appContext.contentResolver
        val devEnabled = runCatching {
            Settings.Global.getInt(resolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1
        }.getOrDefault(false)
        val usbAdbEnabled = runCatching {
            Settings.Global.getInt(resolver, Settings.Global.ADB_ENABLED, 0) == 1
        }.getOrDefault(false)
        val settingsAdbWifiEnabled = runCatching {
            Settings.Global.getInt(resolver, ADB_WIFI_ENABLED_KEY, 0) == 1
        }.getOrDefault(false)

        val rootGranted = rootManager.rootInfo.value.isGranted

        var tlsPropPort: Int? = null
        var binderPort: Int? = null
        var tlsServerEnabledProp = false
        var legacyTcpPort: Int? = null
        var wifiGuid: String? = null
        var adbdPid: Int? = null
        var dumpsysParsed = DumpsysAdbParsed()
        var socketSnapshot = AdbdSocketSnapshot()
        var errorMsg: String? = null

        if (rootGranted) {
            val propsRes = rootManager.executeRootCommand(
                "echo PROP_TLS=$(getprop service.adb.tls.port); " +
                    "echo PROP_EN=$(getprop persist.adb.tls_server.enable); " +
                    "echo PROP_TCP=$(getprop service.adb.tcp.port); " +
                    "echo PROP_GUID=$(getprop persist.adb.wifi.guid); " +
                    "echo ADBD_PID=$(pidof adbd); " +
                    "echo SET_WIFI=$(settings get global adb_wifi_enabled); " +
                    "echo SET_USB=$(settings get global adb_enabled); " +
                    "echo SET_DEV=$(settings get global development_settings_enabled)",
                timeoutMs = 5_000L,
            )
            var rootSettingsWifi: Boolean? = null
            var rootSettingsUsb: Boolean? = null
            var rootSettingsDev: Boolean? = null
            if (propsRes.isSuccess) {
                for (line in propsRes.stdout.lines()) {
                    val key = line.substringBefore('=')
                    val value = line.substringAfter('=', "").trim()
                    when (key) {
                        "PROP_TLS" -> tlsPropPort = EndpointValidator.parseValidPort(value)
                        "PROP_EN" -> tlsServerEnabledProp = value == "1" || value.equals("true", ignoreCase = true)
                        "PROP_TCP" -> legacyTcpPort = EndpointValidator.parseValidPort(value)
                        "PROP_GUID" -> wifiGuid = value.takeIf { it.isNotBlank() }
                        "ADBD_PID" -> adbdPid = value.split(Regex("\\s+")).firstOrNull()?.toIntOrNull()
                        "SET_WIFI" -> rootSettingsWifi = value == "1"
                        "SET_USB" -> rootSettingsUsb = value == "1"
                        "SET_DEV" -> rootSettingsDev = value == "1"
                    }
                }
            } else {
                errorMsg = propsRes.stderr.ifBlank { "Unable to query ADB system properties." }
            }

            val effectiveWifiEnabled = rootSettingsWifi ?: settingsAdbWifiEnabled
            val effectiveUsbEnabled = rootSettingsUsb ?: usbAdbEnabled
            val effectiveDevEnabled = rootSettingsDev ?: devEnabled

            // Direct IAdbManager.getAdbWirelessPort() binder query if prop wasn't set (e.g. Android 17)
            if (effectiveWifiEnabled && tlsPropPort == null) {
                val binderRes = rootManager.executeRootCommand(
                    "service call adb ${AdbBinderTransactions.getAdbWirelessPort}",
                    timeoutMs = 3_000L,
                )
                if (binderRes.isSuccess) {
                    val parsed = AdbParsers.parseServiceCallIntResult(binderRes.stdout)
                    if (EndpointValidator.isValidPort(parsed)) {
                        binderPort = parsed
                    }
                }
            }

            // Query dumpsys adb for authoritative AdbService state, Android 16/17 tls_port, and user keys
            val dumpsysRes = rootManager.executeRootCommand("dumpsys adb", timeoutMs = 6_000L)
            if (dumpsysRes.isSuccess && dumpsysRes.stdout.isNotBlank()) {
                dumpsysParsed = AdbParsers.parseDumpsysAdb(dumpsysRes.stdout)
            }

            if (dumpsysParsed.authorizedKeys.isEmpty()) {
                val keysRes = rootManager.executeRootCommand(
                    "cat /data/misc/adb/adb_keys 2>/dev/null",
                    timeoutMs = 3_000L,
                )
                if (keysRes.isSuccess && keysRes.stdout.isNotBlank()) {
                    dumpsysParsed = dumpsysParsed.copy(
                        authorizedKeys = AdbParsers.parseAdbKeysText(keysRes.stdout),
                    )
                }
            }

            if (adbdPid != null) {
                socketSnapshot = inspectAdbdSockets(adbdPid)
            }

            val finalWifiEnabled = rootSettingsWifi
                ?: dumpsysParsed.adbWifiEnabled
                ?: settingsAdbWifiEnabled

            val (resolvedTlsPort, resolvedSource) = resolveBestTlsPort(
                wirelessEnabled = finalWifiEnabled || tlsServerEnabledProp,
                propPort = tlsPropPort,
                binderPort = binderPort,
                dumpsysPort = dumpsysParsed.tlsPort,
                mdnsPort = mdnsConnectPort,
                socketListeningPorts = socketSnapshot.listeningPorts,
                legacyTcpPort = legacyTcpPort,
            )

            val activePairPort = mdnsPairingPort
            val isInAppPair = inAppPairingServiceName != null && activePairPort != null

            val updated = WirelessDebuggingState(
                developerOptionsEnabled = effectiveDevEnabled,
                usbDebuggingEnabled = effectiveUsbEnabled,
                wirelessDebuggingEnabled = finalWifiEnabled,
                tlsServerEnabledProp = tlsServerEnabledProp,
                isTrustedNetwork = dumpsysParsed.isTrustedNetwork,
                trustedNetworkSsid = dumpsysParsed.networkSsid,
                tlsPort = resolvedTlsPort,
                tlsPortSource = resolvedSource,
                legacyTcpPort = legacyTcpPort,
                activePairingPort = activePairPort,
                activePairingSource = when {
                    activePairPort == null -> PairingPortSource.None
                    isInAppPair -> PairingPortSource.InAppRootPairing
                    else -> PairingPortSource.MdnsNsd
                },
                inAppPairingActive = isInAppPair,
                adbdPid = adbdPid,
                adbdRunning = adbdPid != null,
                wifiGuid = wifiGuid,
                dumpsysConnectedToAdb = dumpsysParsed.connectedToAdb,
                awaitingNetworkApproval = false,
                activePeers = socketSnapshot.establishedPeers,
                authorizedKeys = dumpsysParsed.authorizedKeys,
                lastCheckedAtMillis = System.currentTimeMillis(),
                errorMessage = errorMsg,
            )
            _state.value = updated
            return@withContext updated
        }

        // Unprivileged fallback (root unavailable or denied)
        val unprivTls = rootManager.executeUnprivileged(listOf("getprop", "service.adb.tls.port"))
        if (unprivTls.isSuccess) {
            tlsPropPort = EndpointValidator.parseValidPort(unprivTls.stdout)
        }
        val unprivTcp = rootManager.executeUnprivileged(listOf("getprop", "service.adb.tcp.port"))
        if (unprivTcp.isSuccess) {
            legacyTcpPort = EndpointValidator.parseValidPort(unprivTcp.stdout)
        }

        val (resolvedTlsPort, resolvedSource) = resolveBestTlsPort(
            wirelessEnabled = settingsAdbWifiEnabled,
            propPort = tlsPropPort,
            binderPort = null,
            dumpsysPort = null,
            mdnsPort = mdnsConnectPort,
            socketListeningPorts = emptyList(),
            legacyTcpPort = legacyTcpPort,
        )

        val updated = WirelessDebuggingState(
            developerOptionsEnabled = devEnabled,
            usbDebuggingEnabled = usbAdbEnabled,
            wirelessDebuggingEnabled = settingsAdbWifiEnabled,
            tlsServerEnabledProp = false,
            tlsPort = resolvedTlsPort,
            tlsPortSource = resolvedSource,
            legacyTcpPort = legacyTcpPort,
            activePairingPort = mdnsPairingPort,
            activePairingSource = if (mdnsPairingPort != null) PairingPortSource.MdnsNsd else PairingPortSource.None,
            inAppPairingActive = false,
            adbdPid = null,
            adbdRunning = resolvedTlsPort != null || settingsAdbWifiEnabled,
            wifiGuid = null,
            dumpsysConnectedToAdb = null,
            awaitingNetworkApproval = false,
            activePeers = emptyList(),
            authorizedKeys = emptyList(),
            lastCheckedAtMillis = System.currentTimeMillis(),
            errorMessage = null,
        )
        _state.value = updated
        updated
    }

    /**
     * Enables or disables USB Debugging directly via root (`settings put global adb_enabled`)
     * WITHOUT ever enabling Developer Options (`development_settings_enabled` remains untouched).
     */
    suspend fun setUsbDebuggingEnabled(enable: Boolean): WirelessActionResult = refreshMutex.withLock {
        if (!rootManager.rootInfo.value.isGranted) {
            return@withLock WirelessActionResult.Failure(
                message = "Root access is required to toggle USB Debugging without opening Developer Options.",
                state = _state.value,
            )
        }
        val value = if (enable) "1" else "0"
        val res = rootManager.executeRootCommand("settings put global adb_enabled $value", timeoutMs = 4_000L)
        delay(350L)
        val latest = refreshInternal()
        if (res.isSuccess && latest.usbDebuggingEnabled == enable) {
            val devNote = if (!latest.developerOptionsEnabled) " (Developer Options kept off)" else ""
            WirelessActionResult.Success(
                state = latest,
                message = if (enable) {
                    "USB Debugging enabled$devNote."
                } else {
                    "USB Debugging disabled."
                },
            )
        } else {
            WirelessActionResult.Failure(
                message = res.stderr.ifBlank { "Unable to update USB Debugging state." },
                state = latest,
            )
        }
    }

    /**
     * Turns Developer Options OFF (`development_settings_enabled=0`) without turning off active
     * USB Debugging or Wireless Debugging (`AdbService` does not require Developer Options).
     */
    suspend fun disableDeveloperOptionsKeepingAdb(): WirelessActionResult = refreshMutex.withLock {
        if (!rootManager.rootInfo.value.isGranted) {
            return@withLock WirelessActionResult.Failure(
                message = "Root access is required to toggle Developer Options.",
                state = _state.value,
            )
        }
        val res = rootManager.executeRootCommand(
            "settings put global development_settings_enabled 0",
            timeoutMs = 4_000L,
        )
        delay(250L)
        val latest = refreshInternal()
        if (res.isSuccess && !latest.developerOptionsEnabled) {
            WirelessActionResult.Success(
                state = latest,
                message = "Developer Options disabled while keeping ADB state intact.",
            )
        } else {
            WirelessActionResult.Failure(
                message = res.stderr.ifBlank { "Could not disable Developer Options." },
                state = latest,
            )
        }
    }

    /**
     * Enables Android Wireless Debugging directly via root WITHOUT enabling Developer Options
     * and WITHOUT opening Android Settings — even on a brand-new untrusted Wi-Fi network.
     *
     * Strategy:
     *  1. Never modifies `development_settings_enabled` (stays 0 if currently off).
     *  2. Resolves current Wi-Fi AP BSSID and invokes `IAdbManager.allowWirelessDebugging(true, bssid)`
     *     directly as root (`service call adb <tx> i32 1 s16 <bssid>`), which atomically trusts the AP
     *     in `AdbKeyStore`, sets `adb_wifi_enabled=1`, and starts `adbd`'s TLS server with zero UI prompts.
     *  3. Falls back cleanly to `settings put global adb_wifi_enabled 1` if BSSID is unavailable or the
     *     binder call is rejected on a custom ROM.
     */
    suspend fun enableWirelessDebugging(): WirelessActionResult = refreshMutex.withLock {
        if (!rootManager.rootInfo.value.isGranted) {
            return@withLock WirelessActionResult.Failure(
                message = "Root access is required to enable Wireless Debugging without opening Settings.",
                state = _state.value,
            )
        }
        val net = networkManager.refresh()
        if (!net.wifiConnected) {
            return@withLock WirelessActionResult.Failure(
                message = "Connect to a Wi-Fi network before enabling Wireless Debugging.",
                state = _state.value,
            )
        }

        val pre = refreshInternal()
        var binderAllowed = false

        // Primary stealth path: directly authorize current BSSID & start TLS via IAdbManager binder call.
        // Never enables Developer Options and avoids Android's untrusted-network popup completely.
        val validBssid = net.bssid?.takeIf { AdbParsers.isValidBssid(it) }
        if (validBssid != null) {
            val txCode = AdbBinderTransactions.allowWirelessDebugging
            val binderRes = rootManager.executeRootCommand(
                "service call adb $txCode i32 1 s16 $validBssid",
                timeoutMs = 5_000L,
            )
            binderAllowed = binderRes.isSuccess && AdbParsers.isServiceCallSuccess(binderRes.stdout)
        }

        // Fallback path if BSSID wasn't readable or ROM uses non-standard AIDL order
        if (!binderAllowed) {
            val putRes = rootManager.executeRootCommand("settings put global adb_wifi_enabled 1")
            if (!putRes.isSuccess) {
                val latest = refreshInternal()
                return@withLock WirelessActionResult.Failure(
                    message = "Failed to enable Wireless Debugging: ${putRes.stderr.ifBlank { "exit ${putRes.exitCode}" }}",
                    state = latest,
                )
            }
        }

        // Poll up to 4.5s for AdbService + adbd to publish its TLS port
        var sawEnabled = false
        var latest = pre
        repeat(10) { attempt ->
            delay(450L)
            latest = refreshInternal()
            if (latest.wirelessDebuggingEnabled) {
                sawEnabled = true
                if (latest.tlsPort != null) {
                    val devNote = if (!latest.developerOptionsEnabled) " (Developer Options off)" else ""
                    return@withLock WirelessActionResult.Success(
                        state = latest,
                        message = "Wireless Debugging active on port ${latest.tlsPort}$devNote.",
                    )
                }
            } else if (attempt >= 2 && !sawEnabled) {
                // If binder call didn't run and Settings.Global snapped back to 0, retry once via binder if BSSID appeared
                val retryBssid = networkManager.refresh().bssid?.takeIf { AdbParsers.isValidBssid(it) }
                if (!binderAllowed && retryBssid != null) {
                    val txCode = AdbBinderTransactions.allowWirelessDebugging
                    val retryRes = rootManager.executeRootCommand(
                        "service call adb $txCode i32 1 s16 $retryBssid",
                        timeoutMs = 4_000L,
                    )
                    if (retryRes.isSuccess && AdbParsers.isServiceCallSuccess(retryRes.stdout)) {
                        binderAllowed = true
                        return@repeat
                    }
                }
                val flagged = latest.copy(awaitingNetworkApproval = true)
                _state.value = flagged
                return@withLock WirelessActionResult.AwaitingNetworkTrust(
                    state = flagged,
                    message = "Android requires approval for this Wi-Fi network. Tap Allow on the system prompt or open Wireless Debugging settings.",
                )
            }
        }

        if (latest.wirelessDebuggingEnabled && latest.tlsPort != null) {
            val devNote = if (!latest.developerOptionsEnabled) " (Developer Options off)" else ""
            WirelessActionResult.Success(
                state = latest,
                message = "Wireless Debugging active on port ${latest.tlsPort}$devNote.",
            )
        } else if (latest.wirelessDebuggingEnabled) {
            WirelessActionResult.Success(
                state = latest,
                message = "Wireless Debugging is enabled, awaiting TLS port publication. Tap Refresh in a moment.",
            )
        } else {
            val flagged = latest.copy(awaitingNetworkApproval = true)
            _state.value = flagged
            WirelessActionResult.AwaitingNetworkTrust(
                state = flagged,
                message = "Wireless Debugging did not stay enabled on this Wi-Fi network. Approve the network prompt or tap Retry.",
            )
        }
    }

    /**
     * Starts an in-app Android TLS pairing session via root (`IAdbManager.enablePairingByQrCode`)
     * with a freshly generated ephemeral 6-digit code, eliminating any need to open Settings
     * or enable Developer Options for first-time PC pairing.
     */
    suspend fun startInAppPairingSession(): InAppPairingResult = refreshMutex.withLock {
        if (!rootManager.rootInfo.value.isGranted) {
            return@withLock InAppPairingResult.Failure(
                "Root access is required to start in-app pairing without opening Android Settings.",
            )
        }
        val net = networkManager.refresh()
        if (!net.wifiConnected) {
            return@withLock InAppPairingResult.Failure(
                "Connect to Wi-Fi before starting a Wireless Debugging pairing session.",
            )
        }

        // Cancel any lingering pairing session first
        rootManager.executeRootCommand(
            "service call adb ${AdbBinderTransactions.disablePairing}",
            timeoutMs = 3_000L,
        )
        delay(150L)

        // Ensure mDNS discovery is active to capture the ephemeral pairing port immediately
        startMdnsDiscovery()
        mdnsPairingPort = null

        val code = buildString(6) {
            repeat(6) { append(secureRandom.nextInt(10)) }
        }
        val serviceName = "relay-${secureRandom.nextInt(9000) + 1000}"
        inAppPairingServiceName = serviceName

        val txCode = AdbBinderTransactions.enablePairingByQrCode
        val res = rootManager.executeRootCommand(
            "service call adb $txCode s16 $serviceName s16 $code",
            timeoutMs = 5_000L,
        )
        if (!res.isSuccess || !AdbParsers.isServiceCallSuccess(res.stdout)) {
            inAppPairingServiceName = null
            return@withLock InAppPairingResult.Failure(
                "Device rejected direct pairing start (${res.stderr.ifBlank { "binder call failed" }}). Use manual pairing via Wireless Debugging settings.",
            )
        }

        // Wait up to 3.5s for NsdManager to resolve the newly registered `_adb-tls-pairing._tcp.` port
        var resolvedPort: Int? = null
        repeat(14) {
            delay(250L)
            val candidate = mdnsPairingPort
            if (EndpointValidator.isValidPort(candidate)) {
                resolvedPort = candidate
                return@repeat
            }
        }

        val current = _state.value
        _state.value = current.copy(
            activePairingPort = resolvedPort,
            activePairingSource = if (resolvedPort != null) PairingPortSource.InAppRootPairing else PairingPortSource.None,
            inAppPairingActive = true,
            lastCheckedAtMillis = System.currentTimeMillis(),
        )

        if (resolvedPort != null) {
            InAppPairingResult.Started(
                pairingPort = resolvedPort,
                pairingCode = code,
                message = "Pairing session active on port $resolvedPort — run `adb pair` on Windows now.",
            )
        } else {
            InAppPairingResult.Started(
                pairingPort = null,
                pairingCode = code,
                message = "Pairing server started, waiting for mDNS port discovery. You can also run `adb mdns services` on Windows to see the pairing port.",
            )
        }
    }

    /**
     * Stops an active in-app pairing session cleanly (`IAdbManager.disablePairing()`).
     */
    suspend fun stopInAppPairingSession() = refreshMutex.withLock {
        inAppPairingServiceName = null
        mdnsPairingPort = null
        if (rootManager.rootInfo.value.isGranted) {
            rootManager.executeRootCommand(
                "service call adb ${AdbBinderTransactions.disablePairing}",
                timeoutMs = 3_000L,
            )
        }
        _state.value = _state.value.copy(
            activePairingPort = null,
            activePairingSource = PairingPortSource.None,
            inAppPairingActive = false,
            lastCheckedAtMillis = System.currentTimeMillis(),
        )
    }

    /**
     * Disables Wireless Debugging via root (`settings put global adb_wifi_enabled 0`),
     * which triggers AdbService to terminate active wireless TLS transports cleanly.
     */
    suspend fun disableWirelessDebugging(): WirelessActionResult = refreshMutex.withLock {
        if (!rootManager.rootInfo.value.isGranted) {
            return@withLock WirelessActionResult.Failure(
                message = "Root access is required to disable Wireless Debugging automatically.",
                state = _state.value,
            )
        }
        inAppPairingServiceName = null
        mdnsPairingPort = null
        rootManager.executeRootCommand(
            "service call adb ${AdbBinderTransactions.disablePairing}",
            timeoutMs = 2_500L,
        )
        val res = rootManager.executeRootCommand("settings put global adb_wifi_enabled 0")
        delay(500L)
        mdnsConnectPort = null
        val latest = refreshInternal()
        if (res.isSuccess && !latest.wirelessDebuggingEnabled) {
            WirelessActionResult.Success(
                state = latest,
                message = "Wireless Debugging stopped and active wireless ADB sessions closed.",
            )
        } else {
            WirelessActionResult.Failure(
                message = res.stderr.ifBlank { "Wireless Debugging is still active." },
                state = latest,
            )
        }
    }

    /**
     * Cycles Wireless Debugging off and back on to reset stale connections and bind a fresh TLS port.
     */
    suspend fun restartWirelessDebugging(): WirelessActionResult {
        val disableResult = disableWirelessDebugging()
        if (disableResult is WirelessActionResult.Failure && !rootManager.rootInfo.value.isGranted) {
            return disableResult
        }
        delay(800L)
        return enableWirelessDebugging()
    }

    /**
     * Optional fallback: opens Android Wireless Debugging settings screen for non-rooted devices.
     */
    suspend fun openWirelessDebuggingSettings(activityContext: Context): Boolean {
        if (rootManager.rootInfo.value.isGranted) {
            val direct = rootManager.executeRootCommand(
                "am start -n com.android.settings/.Settings\\\$WirelessDebuggingActivity",
                timeoutMs = 4_000L,
            )
            if (direct.isSuccess && !direct.stderr.contains("Error", ignoreCase = true) &&
                !direct.stdout.contains("Error", ignoreCase = true)
            ) {
                return true
            }
        }
        return runCatching {
            val devIntent = Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            activityContext.startActivity(devIntent)
            true
        }.getOrElse {
            runCatching {
                val settingsIntent = Intent(Settings.ACTION_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                activityContext.startActivity(settingsIntent)
                true
            }.getOrDefault(false)
        }
    }

    fun openWifiSettings(activityContext: Context) {
        runCatching {
            val intent = Intent(Settings.ACTION_WIFI_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            activityContext.startActivity(intent)
        }
    }

    private suspend fun inspectAdbdSockets(adbdPid: Int): AdbdSocketSnapshot {
        val ssRes = rootManager.executeRootCommand("ss -H -t -a -p -n 2>/dev/null", timeoutMs = 4_000L)
        if (ssRes.isSuccess && ssRes.stdout.isNotBlank()) {
            val parsed = AdbParsers.parseSsOutput(ssRes.stdout, adbdPid)
            if (parsed.listeningPorts.isNotEmpty() || parsed.establishedPeers.isNotEmpty()) {
                return parsed
            }
        }

        val fdRes = rootManager.executeRootCommand("ls -l /proc/$adbdPid/fd 2>/dev/null", timeoutMs = 3_000L)
        val inodes = AdbParsers.parseSocketInodesFromLs(fdRes.stdout)
        if (inodes.isEmpty()) return AdbdSocketSnapshot()

        val tcpRes = rootManager.executeRootCommand("cat /proc/net/tcp 2>/dev/null", timeoutMs = 3_000L)
        val tcp6Res = rootManager.executeRootCommand("cat /proc/net/tcp6 2>/dev/null", timeoutMs = 3_000L)
        return AdbParsers.parseProcNetTcp(
            procTcpContent = tcpRes.stdout,
            procTcp6Content = tcp6Res.stdout,
            adbdSocketInodes = inodes,
        )
    }

    private fun resolveBestTlsPort(
        wirelessEnabled: Boolean,
        propPort: Int?,
        binderPort: Int?,
        dumpsysPort: Int?,
        mdnsPort: Int?,
        socketListeningPorts: List<Int>,
        legacyTcpPort: Int?,
    ): Pair<Int?, PortSource> {
        if (!wirelessEnabled) {
            return null to PortSource.None
        }
        if (propPort != null) return propPort to PortSource.SystemProperty
        if (binderPort != null) return binderPort to PortSource.BinderService
        if (dumpsysPort != null) return dumpsysPort to PortSource.DumpsysAdb
        if (mdnsPort != null) return mdnsPort to PortSource.MdnsNsd
        val socketPort = AdbParsers.selectLikelyTlsPort(socketListeningPorts, legacyTcpPort)
        if (socketPort != null) return socketPort to PortSource.AdbdSocket
        return null to PortSource.None
    }

    private fun createDiscoveryListener(
        serviceType: String,
        onPortChanged: (Int?) -> Unit,
    ): NsdManager.DiscoveryListener {
        return object : NsdManager.DiscoveryListener {
            override fun onStartDiscoveryFailed(type: String, errorCode: Int) = Unit
            override fun onStopDiscoveryFailed(type: String, errorCode: Int) = Unit
            override fun onDiscoveryStarted(regType: String) = Unit
            override fun onDiscoveryStopped(serviceType: String) = Unit

            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                resolveDiscoveredService(serviceInfo, onPortChanged)
            }

            override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                val expectedGuid = _state.value.wifiGuid
                val activeInApp = inAppPairingServiceName
                if (expectedGuid != null && serviceInfo.serviceName == expectedGuid) {
                    onPortChanged(null)
                } else if (serviceType == SERVICE_TYPE_PAIRING &&
                    (activeInApp == null || serviceInfo.serviceName == activeInApp)
                ) {
                    if (activeInApp != null && serviceInfo.serviceName == activeInApp) {
                        inAppPairingServiceName = null
                    }
                    onPortChanged(null)
                }
            }
        }
    }

    private fun resolveDiscoveredService(
        serviceInfo: NsdServiceInfo,
        onPortChanged: (Int?) -> Unit,
    ) {
        val manager = nsdManager ?: return
        val callbackKey = "${serviceInfo.serviceType}:${serviceInfo.serviceName}"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            if (activeServiceCallbacks.containsKey(callbackKey)) return
            val callback = object : NsdManager.ServiceInfoCallback {
                override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) {
                    activeServiceCallbacks.remove(callbackKey)
                }

                override fun onServiceUpdated(updated: NsdServiceInfo) {
                    if (matchesLocalDevice(updated)) {
                        val port = updated.port
                        if (port in 1..65535) {
                            onPortChanged(port)
                        }
                    }
                }

                override fun onServiceLost() {
                    activeServiceCallbacks.remove(callbackKey)
                    onPortChanged(null)
                }

                override fun onServiceInfoCallbackUnregistered() {
                    activeServiceCallbacks.remove(callbackKey)
                }
            }
            activeServiceCallbacks[callbackKey] = callback
            runCatching {
                manager.registerServiceInfoCallback(serviceInfo, nsdExecutor, callback)
            }.onFailure {
                activeServiceCallbacks.remove(callbackKey)
            }
        } else {
            @Suppress("DEPRECATION")
            runCatching {
                manager.resolveService(
                    serviceInfo,
                    object : NsdManager.ResolveListener {
                        override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) = Unit
                        override fun onServiceResolved(resolved: NsdServiceInfo) {
                            if (matchesLocalDeviceLegacy(resolved)) {
                                val port = resolved.port
                                if (port in 1..65535) {
                                    onPortChanged(port)
                                }
                            }
                        }
                    },
                )
            }
        }
    }

    private fun matchesLocalDevice(info: NsdServiceInfo): Boolean {
        val localIp = networkManager.networkInfo.value.ipv4Address
        val expectedGuid = _state.value.wifiGuid
        val activeInApp = inAppPairingServiceName
        if (!activeInApp.isNullOrBlank() && info.serviceName == activeInApp) {
            return true
        }
        if (!expectedGuid.isNullOrBlank() && info.serviceName == expectedGuid) {
            return true
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && !localIp.isNullOrBlank()) {
            val hosts = info.hostAddresses
            if (hosts.any { it is Inet4Address && it.hostAddress == localIp }) {
                return true
            }
        }
        return false
    }

    @Suppress("DEPRECATION")
    private fun matchesLocalDeviceLegacy(info: NsdServiceInfo): Boolean {
        val localIp = networkManager.networkInfo.value.ipv4Address
        val expectedGuid = _state.value.wifiGuid
        val activeInApp = inAppPairingServiceName
        if (!activeInApp.isNullOrBlank() && info.serviceName == activeInApp) {
            return true
        }
        if (!expectedGuid.isNullOrBlank() && info.serviceName == expectedGuid) {
            return true
        }
        val hostAddr = info.host?.hostAddress
        return !localIp.isNullOrBlank() && hostAddr == localIp
    }

    companion object {
        private const val ADB_WIFI_ENABLED_KEY = "adb_wifi_enabled"
        private const val SERVICE_TYPE_CONNECT = "_adb-tls-connect._tcp."
        private const val SERVICE_TYPE_PAIRING = "_adb-tls-pairing._tcp."
    }
}
