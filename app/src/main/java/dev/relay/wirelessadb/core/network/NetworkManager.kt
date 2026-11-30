package dev.relay.wirelessadb.core.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import dev.relay.wirelessadb.core.model.EndpointValidator
import dev.relay.wirelessadb.core.model.NetworkInfo
import dev.relay.wirelessadb.core.root.RootManager
import dev.relay.wirelessadb.core.wireless.AdbParsers
import dev.relay.wirelessadb.core.wireless.WifiStatusParsed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.NetworkInterface

/**
 * Monitors Wi-Fi state, active Wi-Fi network metadata (including AP BSSID), and local IPv4 address
 * using Android 12+ ConnectivityManager APIs with NetworkInterface fallback and
 * root-assisted `cmd wifi status` enrichment when Android redacts SSID/BSSID without location permission.
 */
class NetworkManager(
    context: Context,
    private val rootManager: RootManager,
) {
    private val appContext = context.applicationContext
    private val connectivityManager =
        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val wifiManager =
        appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager

    private val _networkInfo = MutableStateFlow(NetworkInfo())
    val networkInfo: StateFlow<NetworkInfo> = _networkInfo.asStateFlow()

    @Volatile
    private var callbackRegistered = false

    private val networkCallback = object : ConnectivityManager.NetworkCallback(
        FLAG_INCLUDE_LOCATION_INFO,
    ) {
        override fun onAvailable(network: Network) {
            refreshSnapshotSync()
        }

        override fun onCapabilitiesChanged(
            network: Network,
            networkCapabilities: NetworkCapabilities,
        ) {
            refreshSnapshotSync(network, networkCapabilities)
        }

        override fun onLinkPropertiesChanged(
            network: Network,
            linkProperties: LinkProperties,
        ) {
            refreshSnapshotSync(network, linkProperties = linkProperties)
        }

        override fun onLost(network: Network) {
            refreshSnapshotSync()
        }
    }

    fun startMonitoring() {
        if (callbackRegistered) return
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .build()
        runCatching {
            connectivityManager.registerNetworkCallback(request, networkCallback)
            callbackRegistered = true
        }
        refreshSnapshotSync()
    }

    fun stopMonitoring() {
        if (!callbackRegistered) return
        runCatching {
            connectivityManager.unregisterNetworkCallback(networkCallback)
        }
        callbackRegistered = false
    }

    suspend fun refresh(): NetworkInfo = withContext(Dispatchers.IO) {
        val base = buildSnapshot(null, null, null)
        val needsRootEnrichment = base.wifiConnected &&
            (base.ssid.isNullOrBlank() || base.bssid.isNullOrBlank()) &&
            rootManager.rootInfo.value.isGranted
        val enriched = if (needsRootEnrichment) {
            val rootMeta = readWifiMetaViaRoot()
            base.copy(
                ssid = base.ssid ?: rootMeta.ssid,
                bssid = base.bssid ?: rootMeta.bssid,
            )
        } else {
            base
        }
        _networkInfo.value = enriched
        enriched
    }

    private fun refreshSnapshotSync(
        network: Network? = null,
        capabilities: NetworkCapabilities? = null,
        linkProperties: LinkProperties? = null,
    ) {
        val snapshot = buildSnapshot(network, capabilities, linkProperties)
        val previous = _networkInfo.value
        val sameNetwork = snapshot.wifiConnected && snapshot.ipv4Address == previous.ipv4Address
        val merged = if (sameNetwork) {
            snapshot.copy(
                ssid = snapshot.ssid ?: previous.ssid,
                bssid = snapshot.bssid ?: previous.bssid,
            )
        } else {
            snapshot
        }
        _networkInfo.value = merged
    }

    private fun buildSnapshot(
        targetNetwork: Network?,
        providedCaps: NetworkCapabilities?,
        providedLinkProps: LinkProperties?,
    ): NetworkInfo {
        val wifiEnabled = runCatching { wifiManager?.isWifiEnabled == true }.getOrDefault(false)
        val activeNetwork = targetNetwork ?: findActiveWifiNetwork()
        val caps = providedCaps ?: activeNetwork?.let { connectivityManager.getNetworkCapabilities(it) }
        val isWifiConnected = activeNetwork != null &&
            caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true

        val linkProps = providedLinkProps ?: activeNetwork?.let { connectivityManager.getLinkProperties(it) }
        val wifiInfo = caps?.transportInfo as? WifiInfo

        val ipv4LinkAddress = linkProps?.linkAddresses?.firstOrNull { addr ->
            val host = addr.address
            host is Inet4Address && !host.isLoopbackAddress
        }
        val ipv4FromLink = ipv4LinkAddress?.address?.hostAddress?.takeIf { EndpointValidator.isValidIpv4(it) }
        val ipv4Fallback = if (isWifiConnected && ipv4FromLink == null) {
            findWifiIpv4FromInterfaces(linkProps?.interfaceName)
        } else {
            null
        }

        val ipv6 = linkProps?.linkAddresses
            ?.map { it.address }
            ?.filterIsInstance<Inet6Address>()
            ?.firstOrNull { !it.isLoopbackAddress && !it.isLinkLocalAddress }
            ?.hostAddress

        val gateway = linkProps?.routes
            ?.firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }
            ?.gateway
            ?.hostAddress

        val rawSsid = cleanSsid(wifiInfo?.ssid)
        val rawBssid = wifiInfo?.bssid?.lowercase()?.takeIf { AdbParsers.isValidBssid(it) }

        return NetworkInfo(
            wifiEnabled = wifiEnabled || isWifiConnected,
            wifiConnected = isWifiConnected,
            ssid = rawSsid,
            bssid = rawBssid,
            ipv4Address = ipv4FromLink ?: ipv4Fallback,
            ipv6Address = ipv6,
            interfaceName = linkProps?.interfaceName,
            linkSpeedMbps = wifiInfo?.linkSpeed?.takeIf { it > 0 },
            frequencyMhz = wifiInfo?.frequency?.takeIf { it > 0 },
            gatewayAddress = gateway,
            subnetPrefixLength = ipv4LinkAddress?.prefixLength,
            lastCheckedAtMillis = System.currentTimeMillis(),
        )
    }

    private fun findActiveWifiNetwork(): Network? {
        val active = connectivityManager.activeNetwork
        if (active != null) {
            val caps = connectivityManager.getNetworkCapabilities(active)
            if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true) {
                return active
            }
        }
        @Suppress("DEPRECATION")
        return connectivityManager.allNetworks.firstOrNull { network ->
            connectivityManager.getNetworkCapabilities(network)
                ?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        }
    }

    private fun findWifiIpv4FromInterfaces(preferredInterface: String?): String? {
        return runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            val sorted = interfaces.sortedByDescending { iface ->
                when {
                    preferredInterface != null && iface.name == preferredInterface -> 3
                    iface.name.startsWith("wlan") -> 2
                    iface.name.startsWith("swlan") || iface.name.startsWith("eth") -> 1
                    else -> 0
                }
            }
            for (iface in sorted) {
                if (!iface.isUp || iface.isLoopback) continue
                val ipv4 = iface.inetAddresses.toList()
                    .filterIsInstance<Inet4Address>()
                    .firstOrNull { !it.isLoopbackAddress && !it.isLinkLocalAddress }
                    ?.hostAddress
                if (EndpointValidator.isValidIpv4(ipv4)) {
                    return@runCatching ipv4
                }
            }
            null
        }.getOrNull()
    }

    private suspend fun readWifiMetaViaRoot(): WifiStatusParsed {
        val cmdRes = rootManager.executeRootCommand("cmd wifi status", timeoutMs = 3_500L)
        if (cmdRes.isSuccess && cmdRes.stdout.isNotBlank()) {
            val parsed = AdbParsers.parseWifiStatus(cmdRes.stdout)
            if (parsed.ssid != null || parsed.bssid != null) {
                return parsed
            }
        }
        val dumpRes = rootManager.executeRootCommand(
            "dumpsys wifi | grep -m 2 -E 'mWifiInfo SSID:|SSID:|BSSID:'",
            timeoutMs = 3_500L,
        )
        return if (dumpRes.isSuccess && dumpRes.stdout.isNotBlank()) {
            AdbParsers.parseWifiStatus(dumpRes.stdout)
        } else {
            WifiStatusParsed()
        }
    }

    companion object {
        fun cleanSsid(raw: String?): String? {
            if (raw.isNullOrBlank()) return null
            val stripped = raw.trim().removeSurrounding("\"")
            if (stripped.isBlank() ||
                stripped.equals("<unknown ssid>", ignoreCase = true) ||
                stripped.equals("0x", ignoreCase = true)
            ) {
                return null
            }
            return stripped
        }
    }
}
