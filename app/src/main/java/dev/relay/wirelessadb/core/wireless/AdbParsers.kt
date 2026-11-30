package dev.relay.wirelessadb.core.wireless

import dev.relay.wirelessadb.core.model.AdbPeerConnection
import dev.relay.wirelessadb.core.model.AuthorizedAdbKey
import dev.relay.wirelessadb.core.model.EndpointValidator

data class DumpsysAdbParsed(
    val connectedToAdb: Boolean? = null,
    val adbWifiEnabled: Boolean? = null,
    val tlsPort: Int? = null,
    val networkSsid: String? = null,
    val isTrustedNetwork: Boolean? = null,
    val authorizedKeys: List<AuthorizedAdbKey> = emptyList(),
)

data class AdbdSocketSnapshot(
    val listeningPorts: List<Int> = emptyList(),
    val establishedPeers: List<AdbPeerConnection> = emptyList(),
)

data class WifiStatusParsed(
    val ssid: String? = null,
    val bssid: String? = null,
)

/**
 * Pure parsers for Android `dumpsys adb`, `service call adb`, `cmd wifi status`, `ss`, and `/proc/net/tcp*`.
 * Extracted into pure functions for deterministic unit testing.
 */
object AdbParsers {

    private val connectedToAdbRegex = Regex("connected_to_adb\\s*=\\s*(true|false)", RegexOption.IGNORE_CASE)
    private val wifiBlockRegex = Regex("adb_wifi\\s*=\\s*\\{([^}]*)\\}", setOf(RegexOption.DOT_MATCHES_ALL))
    private val enabledRegex = Regex("enabled\\s*=\\s*(true|false)", RegexOption.IGNORE_CASE)
    private val tlsPortRegex = Regex("tls_port\\s*=\\s*(\\d+)", RegexOption.IGNORE_CASE)
    private val networkSsidRegex = Regex("network_ssid\\s*=\\s*([^\\r\\n}]*)")
    private val trustedNetworkRegex = Regex("is_trusted_network\\s*=\\s*(true|false)", RegexOption.IGNORE_CASE)

    fun parseDumpsysAdb(output: String): DumpsysAdbParsed {
        if (output.isBlank()) return DumpsysAdbParsed()

        val connectedToAdb = connectedToAdbRegex.find(output)?.groupValues?.getOrNull(1)?.toBooleanStrictOrNull()

        val wifiSection = wifiBlockRegex.find(output)?.groupValues?.getOrNull(1)
        val adbWifiEnabled = wifiSection?.let {
            enabledRegex.find(it)?.groupValues?.getOrNull(1)?.toBooleanStrictOrNull()
        }
        val tlsPort = wifiSection?.let {
            val parsed = tlsPortRegex.find(it)?.groupValues?.getOrNull(1)?.toIntOrNull()
            parsed?.takeIf { port -> port in 1..65535 }
        }
        val networkSsid = wifiSection?.let {
            val raw = networkSsidRegex.find(it)?.groupValues?.getOrNull(1)?.trim()
                ?.removeSurrounding("\"")
            raw?.takeIf { s -> s.isNotBlank() && !s.equals("<unknown ssid>", ignoreCase = true) }
        }
        val isTrustedNetwork = wifiSection?.let {
            trustedNetworkRegex.find(it)?.groupValues?.getOrNull(1)?.toBooleanStrictOrNull()
        }

        val authorizedKeys = parseUserKeysFromDumpsys(output)

        return DumpsysAdbParsed(
            connectedToAdb = connectedToAdb,
            adbWifiEnabled = adbWifiEnabled,
            tlsPort = tlsPort,
            networkSsid = networkSsid,
            isTrustedNetwork = isTrustedNetwork,
            authorizedKeys = authorizedKeys,
        )
    }

    fun parseUserKeysFromDumpsys(output: String): List<AuthorizedAdbKey> {
        val marker = "user_keys="
        val startIdx = output.indexOf(marker)
        if (startIdx < 0) return emptyList()
        val afterMarker = output.substring(startIdx + marker.length)
        val endIdx = listOf("system_keys=", "keystore=", "adb_wifi=", "}")
            .map { afterMarker.indexOf(it) }
            .filter { it >= 0 }
            .minOrNull() ?: afterMarker.length
        return parseAdbKeysText(afterMarker.substring(0, endIdx))
    }

    fun parseAdbKeysText(text: String): List<AuthorizedAdbKey> {
        if (text.isBlank()) return emptyList()
        val keys = mutableListOf<AuthorizedAdbKey>()
        val seen = mutableSetOf<String>()
        for (rawLine in text.lines()) {
            val line = rawLine.trim()
            if (line.length < 32 || line.contains("=") && !line.contains(" ")) continue
            val parts = line.split(Regex("\\s+"), limit = 2)
            val keyMaterial = parts.getOrNull(0) ?: continue
            // Android ADB RSA public keys in base64 typically start with QAAA and are >100 chars
            if (keyMaterial.length < 64) continue
            val label = parts.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() } ?: "Authorized host"
            val preview = "${keyMaterial.take(8)}…${keyMaterial.takeLast(6)}"
            val dedupeKey = "$label|$preview"
            if (seen.add(dedupeKey)) {
                keys += AuthorizedAdbKey(label = label, keyPreview = preview)
            }
        }
        return keys
    }

    /**
     * Parses `ss -H -tpn` or `ss -H -tlpn` output filtered for `adbd`.
     * Example lines:
     *   LISTEN 0 4 *:41235 *:* users:(("adbd",pid=1842,fd=15))
     *   ESTAB  0 0 [::ffff:192.168.1.42]:41235 [::ffff:192.168.1.10]:53912 users:(("adbd",pid=1842,fd=22))
     */
    fun parseSsOutput(output: String, adbdPid: Int?): AdbdSocketSnapshot {
        if (output.isBlank()) return AdbdSocketSnapshot()
        val listening = mutableSetOf<Int>()
        val peers = mutableListOf<AdbPeerConnection>()

        for (rawLine in output.lines()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            val matchesAdbd = line.contains("\"adbd\"") ||
                (adbdPid != null && line.contains("pid=$adbdPid"))
            if (!matchesAdbd) continue

            val cols = line.split(Regex("\\s+"))
            if (cols.size < 5) continue
            val state = cols[0].uppercase()
            val localEndpoint = cols[3]
            val peerEndpoint = cols[4]

            val (_, localPort) = splitHostAndPort(localEndpoint) ?: continue
            if (state == "LISTEN") {
                if (localPort in 1..65535) {
                    listening += localPort
                }
            } else if (state == "ESTAB" || state == "ESTABLISHED") {
                val (rawPeerIp, peerPort) = splitHostAndPort(peerEndpoint) ?: continue
                val cleanPeerIp = normalizeSocketAddress(rawPeerIp)
                if (cleanPeerIp.isBlank() || peerPort !in 1..65535) continue
                val isLoopback = cleanPeerIp == "127.0.0.1" || cleanPeerIp == "::1"
                peers += AdbPeerConnection(
                    remoteAddress = cleanPeerIp,
                    remotePort = peerPort,
                    localPort = localPort,
                    socketState = "ESTABLISHED",
                    isLoopback = isLoopback,
                )
            }
        }

        return AdbdSocketSnapshot(
            listeningPorts = listening.sorted(),
            establishedPeers = peers.distinctBy { "${it.remoteAddress}:${it.remotePort}->${it.localPort}" },
        )
    }

    /**
     * Parses `/proc/net/tcp` and `/proc/net/tcp6` filtered by the socket inodes owned by `adbd`.
     */
    fun parseProcNetTcp(
        procTcpContent: String,
        procTcp6Content: String,
        adbdSocketInodes: Set<String>,
    ): AdbdSocketSnapshot {
        if (adbdSocketInodes.isEmpty()) return AdbdSocketSnapshot()
        val listening = mutableSetOf<Int>()
        val peers = mutableListOf<AdbPeerConnection>()

        fun processTable(content: String, isIpv6: Boolean) {
            for (line in content.lines().drop(1)) {
                val cols = line.trim().split(Regex("\\s+"))
                if (cols.size < 10) continue
                val inode = cols[9]
                if (inode !in adbdSocketInodes) continue

                val localParts = cols[1].split(':')
                val remoteParts = cols[2].split(':')
                if (localParts.size != 2 || remoteParts.size != 2) continue

                val localPort = localParts[1].toIntOrNull(16) ?: continue
                val remotePort = remoteParts[1].toIntOrNull(16) ?: continue
                val stateCode = cols[3].uppercase()

                if (stateCode == "0A") { // TCP_LISTEN
                    if (localPort in 1..65535) listening += localPort
                } else if (stateCode == "01") { // TCP_ESTABLISHED
                    val remoteIp = if (isIpv6) {
                        decodeProcIpv6(remoteParts[0])
                    } else {
                        decodeProcIpv4(remoteParts[0])
                    } ?: continue
                    val isLoopback = remoteIp == "127.0.0.1" || remoteIp == "::1"
                    peers += AdbPeerConnection(
                        remoteAddress = remoteIp,
                        remotePort = remotePort,
                        localPort = localPort,
                        socketState = "ESTABLISHED",
                        isLoopback = isLoopback,
                    )
                }
            }
        }

        processTable(procTcpContent, isIpv6 = false)
        processTable(procTcp6Content, isIpv6 = true)

        return AdbdSocketSnapshot(
            listeningPorts = listening.sorted(),
            establishedPeers = peers.distinctBy { "${it.remoteAddress}:${it.remotePort}->${it.localPort}" },
        )
    }

    fun parseSocketInodesFromLs(lsOutput: String): Set<String> {
        val regex = Regex("socket:\\[(\\d+)\\]")
        return regex.findAll(lsOutput).map { it.groupValues[1] }.toSet()
    }

    /**
     * Selects the most likely Wireless Debugging TLS port from a list of `adbd` listening ports,
     * excluding well-known loopback/legacy ports such as 5037 or the legacy TCP port (e.g. 5555).
     */
    fun selectLikelyTlsPort(listeningPorts: List<Int>, legacyTcpPort: Int?): Int? {
        val candidates = listeningPorts.filter { port ->
            port in 1025..65535 &&
                port != 5037 &&
                port != legacyTcpPort &&
                port != 5555
        }
        // Android adbd binds TLS on ephemeral ports (typically >= 30000); prefer higher port if multiple
        return candidates.maxOrNull()
    }

    private fun splitHostAndPort(endpoint: String): Pair<String, Int>? {
        val lastColon = endpoint.lastIndexOf(':')
        if (lastColon <= 0 || lastColon == endpoint.lastIndex) return null
        val host = endpoint.substring(0, lastColon)
        val port = endpoint.substring(lastColon + 1).toIntOrNull() ?: return null
        return host to port
    }

    private fun normalizeSocketAddress(rawHost: String): String {
        val unwrapped = rawHost.trim().removePrefix("[").removeSuffix("]")
        val strippedZone = unwrapped.substringBefore('%')
        return if (strippedZone.startsWith("::ffff:", ignoreCase = true)) {
            strippedZone.substring(7)
        } else {
            strippedZone
        }
    }

    /**
     * Decodes a little-endian 8-hex-char IPv4 string from `/proc/net/tcp`.
     */
    internal fun decodeProcIpv4(hex: String): String? {
        if (hex.length != 8) return null
        val bytes = (0 until 4).map { idx ->
            hex.substring(idx * 2, idx * 2 + 2).toIntOrNull(16) ?: return null
        }
        val ip = "${bytes[3]}.${bytes[2]}.${bytes[1]}.${bytes[0]}"
        return ip.takeIf { EndpointValidator.isValidIpv4(it) || it == "127.0.0.1" }
    }

    /**
     * Decodes a 32-hex-char `/proc/net/tcp6` address (4 little-endian 32-bit words).
     * Extracts IPv4 directly for IPv4-mapped IPv6 addresses (`::ffff:a.b.c.d`).
     */
    internal fun decodeProcIpv6(hex: String): String? {
        if (hex.length != 32) return null
        val words = (0 until 4).map { idx ->
            hex.substring(idx * 8, idx * 8 + 8).uppercase()
        }
        // IPv4-mapped IPv6: 00000000 00000000 FFFF0000 <little-endian ipv4>
        if (words[0] == "00000000" && words[1] == "00000000" && words[2] == "FFFF0000") {
            return decodeProcIpv4(words[3])
        }
        // Loopback ::1 -> 00000000 00000000 00000000 01000000
        if (words[0] == "00000000" && words[1] == "00000000" && words[2] == "00000000" && words[3] == "01000000") {
            return "::1"
        }
        // Format canonical IPv6 groups
        val groups = mutableListOf<String>()
        for (word in words) {
            val b0 = word.substring(6, 8)
            val b1 = word.substring(4, 6)
            val b2 = word.substring(2, 4)
            val b3 = word.substring(0, 2)
            groups += "$b0$b1".trimStart('0').ifEmpty { "0" }
            groups += "$b2$b3".trimStart('0').ifEmpty { "0" }
        }
        return groups.joinToString(":").lowercase()
    }

    private val serviceCallParcelRegex = Regex(
        "Result:\\s*Parcel\\(\\s*([0-9a-fA-F]{8})\\s+([0-9a-fA-F]{8})",
    )
    private val serviceCallStatusRegex = Regex("Result:\\s*Parcel\\(\\s*([0-9a-fA-F]{8})")
    private val wifiStatusSsidRegex = Regex("SSID:\\s*\"?([^\",\\r\\n]+)\"?")
    private val wifiStatusBssidRegex = Regex("BSSID:\\s*([0-9a-fA-F]{2}(?::[0-9a-fA-F]{2}){5})")
    private val bssidRegex = Regex("^([0-9a-fA-F]{2}:){5}[0-9a-fA-F]{2}$")

    /**
     * Parses a 32-bit integer return value from `service call adb <tx>` output.
     * Example: `Result: Parcel(00000000 0000a1b2   '........')` -> `41394`.
     */
    fun parseServiceCallIntResult(output: String): Int? {
        val match = serviceCallParcelRegex.find(output) ?: return null
        val exceptionWord = match.groupValues[1].toLongOrNull(16) ?: return null
        if (exceptionWord != 0L) return null
        val value = match.groupValues[2].toLongOrNull(16) ?: return null
        return value.toInt()
    }

    fun isServiceCallSuccess(output: String): Boolean {
        val match = serviceCallStatusRegex.find(output) ?: return false
        return match.groupValues[1] == "00000000"
    }

    fun parseWifiStatus(output: String): WifiStatusParsed {
        if (output.isBlank()) return WifiStatusParsed()
        val ssid = wifiStatusSsidRegex.find(output)?.groupValues?.getOrNull(1)?.trim()
            ?.removeSurrounding("\"")
            ?.takeIf {
                it.isNotBlank() &&
                    !it.equals("<unknown ssid>", ignoreCase = true) &&
                    !it.equals("<none>", ignoreCase = true)
            }
        val bssid = wifiStatusBssidRegex.find(output)?.groupValues?.getOrNull(1)?.lowercase()
            ?.takeIf { isValidBssid(it) }
        return WifiStatusParsed(ssid = ssid, bssid = bssid)
    }

    fun isValidBssid(bssid: String?): Boolean {
        if (bssid.isNullOrBlank()) return false
        val normalized = bssid.trim().lowercase()
        if (normalized == "02:00:00:00:00:00" || normalized == "00:00:00:00:00:00") return false
        return bssidRegex.matches(normalized)
    }
}
