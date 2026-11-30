package dev.relay.wirelessadb.core.model

object EndpointValidator {

    private val ipv4Regex = Regex(
        "^((25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)\\.){3}(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)$",
    )

    private val sixDigitCodeRegex = Regex("^\\d{6}$")

    /**
     * Characters that can alter command semantics in PowerShell or Windows CMD.
     */
    private val forbiddenShellChars = setOf(
        '&', '|', ';', '<', '>', '^', '%', '$', '`', '"', '\'', '\n', '\r', '\t', '\\', '(', ')',
    )

    fun isValidIpv4(ip: String?): Boolean {
        if (ip.isNullOrBlank()) return false
        val trimmed = ip.trim()
        if (!ipv4Regex.matches(trimmed)) return false
        if (trimmed == "0.0.0.0" || trimmed == "255.255.255.255") return false
        return true
    }

    fun isPrivateOrLanIpv4(ip: String?): Boolean {
        if (!isValidIpv4(ip)) return false
        val octets = ip!!.trim().split('.').map { it.toInt() }
        return when {
            octets[0] == 10 -> true
            octets[0] == 172 && octets[1] in 16..31 -> true
            octets[0] == 192 && octets[1] == 168 -> true
            octets[0] == 100 && octets[1] in 64..127 -> true // CGNAT / Tailscale
            octets[0] == 169 && octets[1] == 254 -> true // Link-local
            else -> false
        }
    }

    fun parseValidPort(raw: String?): Int? {
        if (raw.isNullOrBlank()) return null
        val port = raw.trim().toIntOrNull() ?: return null
        return if (port in 1..65535) port else null
    }

    fun isValidPort(port: Int?): Boolean = port != null && port in 1..65535

    fun sanitizePairingCode(raw: String): String =
        raw.filter { it.isDigit() }.take(6)

    fun isValidPairingCode(code: String?): Boolean {
        if (code.isNullOrBlank()) return false
        return sixDigitCodeRegex.matches(code.trim())
    }

    fun isSafeShellToken(token: String): Boolean {
        if (token.isEmpty()) return false
        return token.none { ch -> ch < ' ' || ch in forbiddenShellChars }
    }

    fun validateIpv4Error(raw: String): String? {
        if (raw.isBlank()) return null
        val trimmed = raw.trim()
        return when {
            !isSafeShellToken(trimmed) -> "Contains invalid characters"
            !isValidIpv4(trimmed) -> "Enter a valid IPv4 address (e.g. 192.168.1.42)"
            else -> null
        }
    }

    fun validatePortError(raw: String): String? {
        if (raw.isBlank()) return null
        val trimmed = raw.trim()
        val parsed = trimmed.toIntOrNull()
        return when {
            parsed == null -> "Port must be numeric"
            parsed !in 1..65535 -> "Port must be between 1 and 65535"
            else -> null
        }
    }

    fun validatePairingCodeError(raw: String): String? {
        if (raw.isBlank()) return null
        val trimmed = raw.trim()
        return when {
            !trimmed.all { it.isDigit() } -> "Pairing code must contain digits only"
            trimmed.length != 6 -> "Android pairing codes are 6 digits"
            else -> null
        }
    }
}
