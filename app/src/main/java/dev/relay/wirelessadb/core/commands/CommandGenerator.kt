package dev.relay.wirelessadb.core.commands

import dev.relay.wirelessadb.core.model.BatPairingCodePolicy
import dev.relay.wirelessadb.core.model.EndpointValidator
import dev.relay.wirelessadb.core.model.PairingWorkflowMode
import dev.relay.wirelessadb.core.model.TerminalType

enum class CommandCategory(val label: String) {
    Verification("Prerequisite"),
    Pairing("First-time Pairing"),
    Connection("Connect"),
    Check("Verify"),
    Disconnect("Disconnect"),
    Troubleshooting("Troubleshoot"),
}

data class GeneratedCommand(
    val id: String,
    val stepNumber: Int,
    val title: String,
    val description: String,
    val category: CommandCategory,
    val powerShellCommand: String,
    val cmdCommand: String,
    val requiresManualValue: Boolean = false,
    val isSensitive: Boolean = false,
    val isPrimaryFlow: Boolean = true,
) {
    fun commandFor(terminal: TerminalType): String = when (terminal) {
        TerminalType.PowerShell -> powerShellCommand
        TerminalType.Cmd -> cmdCommand
    }
}

data class CommandGenerationRequest(
    val ipAddress: String?,
    val connectPort: Int?,
    val workflowMode: PairingWorkflowMode,
    val pairingPort: Int? = null,
    val pairingCode: String? = null,
    val deviceName: String = "Android Device",
    val includePathGuidance: Boolean = true,
    val includeVerification: Boolean = true,
    val batPairingCodePolicy: BatPairingCodePolicy = BatPairingCodePolicy.PromptAtRuntime,
)

data class GeneratedCommandBundle(
    val isEndpointComplete: Boolean,
    val isPairingComplete: Boolean,
    val resolvedIp: String,
    val resolvedConnectPort: String,
    val resolvedPairingPort: String,
    val workflowMode: PairingWorkflowMode,
    val commands: List<GeneratedCommand>,
    val pathGuidancePowerShell: String,
    val pathGuidanceCmd: String,
    val validationNotes: List<String>,
) {
    fun primaryCopyAllScript(terminal: TerminalType): String {
        val newline = "\r\n"
        val primaryCommands = commands.filter { it.isPrimaryFlow }
        return when (terminal) {
            TerminalType.PowerShell -> buildString {
                append("# Relay — Windows PowerShell Wireless ADB Commands").append(newline)
                primaryCommands.forEach { cmd ->
                    append("# ${cmd.stepNumber}. ${cmd.title}").append(newline)
                    append(cmd.powerShellCommand).append(newline)
                }
            }.trimEnd()

            TerminalType.Cmd -> buildString {
                append("REM Relay - Windows CMD Wireless ADB Commands").append(newline)
                primaryCommands.forEach { cmd ->
                    append("REM ${cmd.stepNumber}. ${cmd.title}").append(newline)
                    append(cmd.cmdCommand).append(newline)
                }
            }.trimEnd()
        }
    }

    fun commandsByCategory(category: CommandCategory): List<GeneratedCommand> =
        commands.filter { it.category == category }
}

/**
 * Generates validated, Windows-executable PowerShell, CMD, and `.bat` commands from live device state.
 * Never invents ports or pairing codes; inserts explicit placeholders when data is unavailable.
 */
object CommandGenerator {

    private const val PLACEHOLDER_IP = "<DEVICE_IP>"
    private const val PLACEHOLDER_CONNECT_PORT = "<CONNECT_PORT>"
    private const val PLACEHOLDER_PAIR_PORT = "<PAIRING_PORT>"
    private const val PLACEHOLDER_PAIR_CODE = "<PAIRING_CODE>"

    private const val DEFAULT_SDK_PLATFORM_TOOLS = "%LOCALAPPDATA%\\Android\\Sdk\\platform-tools"

    fun generate(request: CommandGenerationRequest): GeneratedCommandBundle {
        val notes = mutableListOf<String>()

        val validIp = request.ipAddress?.trim()?.takeIf {
            EndpointValidator.isValidIpv4(it) && EndpointValidator.isSafeShellToken(it)
        }
        if (validIp == null) {
            notes += "Device IPv4 address not detected yet — connect to Wi-Fi or enter it manually."
        }

        val validConnectPort = request.connectPort?.takeIf { EndpointValidator.isValidPort(it) }
        if (validConnectPort == null) {
            notes += "Wireless Debugging connection port is unavailable — enable Wireless Debugging or enter the port shown in Android Developer Options."
        }

        val validPairingPort = request.pairingPort?.takeIf { EndpointValidator.isValidPort(it) }
        val validPairingCode = request.pairingCode?.trim()?.takeIf { EndpointValidator.isValidPairingCode(it) }

        if (request.workflowMode == PairingWorkflowMode.FirstTimePairing) {
            if (validPairingPort == null) {
                notes += "Enter the temporary pairing port shown in Android Settings -> Wireless Debugging -> Pair device with pairing code."
            }
            if (validPairingCode == null) {
                notes += "Enter the 6-digit pairing code shown on screen (kept only in memory and never saved)."
            }
        }

        val ipToken = validIp ?: PLACEHOLDER_IP
        val connectPortToken = validConnectPort?.toString() ?: PLACEHOLDER_CONNECT_PORT
        val pairPortToken = validPairingPort?.toString() ?: PLACEHOLDER_PAIR_PORT
        val pairCodeToken = validPairingCode ?: PLACEHOLDER_PAIR_CODE

        val connectEndpoint = "$ipToken:$connectPortToken"
        val pairEndpoint = "$ipToken:$pairPortToken"

        val commands = mutableListOf<GeneratedCommand>()
        var step = 1

        // Step 1: Verify ADB installation on Windows
        commands += GeneratedCommand(
            id = "verify_adb",
            stepNumber = step++,
            title = "Verify ADB executable",
            description = "Confirms Android Platform-Tools (adb.exe) is installed and available on Windows PATH.",
            category = CommandCategory.Verification,
            powerShellCommand = "Get-Command adb -ErrorAction Stop | Select-Object -ExpandProperty Source; adb version",
            cmdCommand = "where adb && adb version",
            requiresManualValue = false,
            isPrimaryFlow = true,
        )

        // Optional Step 2: Pair (First-time workflow only)
        if (request.workflowMode == PairingWorkflowMode.FirstTimePairing) {
            val pairNeedsManual = validIp == null || validPairingPort == null || validPairingCode == null
            commands += GeneratedCommand(
                id = "adb_pair",
                stepNumber = step++,
                title = "Pair Windows PC with device",
                description = "Authorizes this Windows PC using Android's temporary pairing port and 6-digit code. Keep Android's pairing dialog open while running this.",
                category = CommandCategory.Pairing,
                powerShellCommand = "adb pair $pairEndpoint $pairCodeToken",
                cmdCommand = "adb pair $pairEndpoint $pairCodeToken",
                requiresManualValue = pairNeedsManual,
                isSensitive = validPairingCode != null,
                isPrimaryFlow = true,
            )
        }

        // Connect command
        val connectNeedsManual = validIp == null || validConnectPort == null
        commands += GeneratedCommand(
            id = "adb_connect",
            stepNumber = step++,
            title = "Connect over Wireless Debugging",
            description = "Establishes the encrypted TLS wireless ADB session to the device's active connection port (distinct from the pairing port).",
            category = CommandCategory.Connection,
            powerShellCommand = "adb connect $connectEndpoint",
            cmdCommand = "adb connect $connectEndpoint",
            requiresManualValue = connectNeedsManual,
            isPrimaryFlow = true,
        )

        // Verify / list devices
        commands += GeneratedCommand(
            id = "adb_devices",
            stepNumber = step++,
            title = "Verify active ADB devices",
            description = "Lists attached ADB targets and confirms this device reports 'device' (not 'offline' or 'unauthorized').",
            category = CommandCategory.Check,
            powerShellCommand = "adb devices -l",
            cmdCommand = "adb devices -l",
            requiresManualValue = false,
            isPrimaryFlow = true,
        )

        // Disconnect command (reference / secondary)
        commands += GeneratedCommand(
            id = "adb_disconnect",
            stepNumber = step++,
            title = "Disconnect wireless session",
            description = "Cleanly closes this wireless ADB connection from the Windows host when finished.",
            category = CommandCategory.Disconnect,
            powerShellCommand = "adb disconnect $connectEndpoint",
            cmdCommand = "adb disconnect $connectEndpoint",
            requiresManualValue = connectNeedsManual,
            isPrimaryFlow = false,
        )

        // Troubleshooting: mDNS discovery check
        commands += GeneratedCommand(
            id = "adb_mdns",
            stepNumber = step++,
            title = "Inspect mDNS wireless endpoints",
            description = "Shows Wireless Debugging endpoints advertised on your local network if the port changed.",
            category = CommandCategory.Troubleshooting,
            powerShellCommand = "adb mdns services",
            cmdCommand = "adb mdns services",
            requiresManualValue = false,
            isPrimaryFlow = false,
        )

        // Troubleshooting: Restart ADB server on Windows
        commands += GeneratedCommand(
            id = "adb_restart_server",
            stepNumber = step++,
            title = "Reset local Windows ADB server",
            description = "Clears stale or hung Windows ADB daemon state when connections stall or show offline.",
            category = CommandCategory.Troubleshooting,
            powerShellCommand = "adb kill-server; adb start-server",
            cmdCommand = "adb kill-server && adb start-server",
            requiresManualValue = false,
            isPrimaryFlow = false,
        )

        val pathPs = buildString {
            append("# Current PowerShell session only:\r\n")
            append("\$env:Path += \";\$env:LOCALAPPDATA\\Android\\Sdk\\platform-tools\"\r\n")
            append("\r\n")
            append("# Persist for current Windows user:\r\n")
            append("\$tools = \"\$env:LOCALAPPDATA\\Android\\Sdk\\platform-tools\"\r\n")
            append("[Environment]::SetEnvironmentVariable(\"Path\", ([Environment]::GetEnvironmentVariable(\"Path\", \"User\") + \";\$tools\"), \"User\")")
        }

        val pathCmd = buildString {
            append("REM Current CMD session only:\r\n")
            append("set \"PATH=%PATH%;$DEFAULT_SDK_PLATFORM_TOOLS\"\r\n")
            append("\r\n")
            append("REM Verify adb is reachable:\r\n")
            append("where adb && adb version")
        }

        return GeneratedCommandBundle(
            isEndpointComplete = validIp != null && validConnectPort != null,
            isPairingComplete = request.workflowMode == PairingWorkflowMode.AlreadyPaired ||
                (validIp != null && validPairingPort != null && validPairingCode != null),
            resolvedIp = ipToken,
            resolvedConnectPort = connectPortToken,
            resolvedPairingPort = pairPortToken,
            workflowMode = request.workflowMode,
            commands = commands,
            pathGuidancePowerShell = pathPs,
            pathGuidanceCmd = pathCmd,
            validationNotes = notes,
        )
    }

    /**
     * Generates a self-contained Windows `.bat` script with CRLF line endings.
     *
     * Security invariant: Temporary pairing codes are NEVER written to exported `.bat` files.
     * Depending on [CommandGenerationRequest.batPairingCodePolicy], the batch script either prompts
     * interactively at runtime (`set /p`) or inserts a clearly marked placeholder.
     */
    fun generateBatScript(request: CommandGenerationRequest): String {
        val crlf = "\r\n"
        val validIp = request.ipAddress?.trim()?.takeIf {
            EndpointValidator.isValidIpv4(it) && EndpointValidator.isSafeShellToken(it)
        }
        val validConnectPort = request.connectPort?.takeIf { EndpointValidator.isValidPort(it) }
        val validPairingPort = request.pairingPort?.takeIf { EndpointValidator.isValidPort(it) }
        val safeDeviceName = request.deviceName
            .replace(Regex("[^A-Za-z0-9 ._\\-()]"), "")
            .ifBlank { "Android Device" }

        return buildString {
            append("@echo off").append(crlf)
            append("setlocal enabledelayedexpansion").append(crlf)
            append("chcp 65001 >nul 2>&1").append(crlf)
            append("title Relay - Wireless ADB Connection ($safeDeviceName)").append(crlf)
            append(crlf)
            append("echo ============================================================").append(crlf)
            append("echo   Relay - Wireless ADB Manager").append(crlf)
            append("echo   Target device : $safeDeviceName").append(crlf)
            append("echo   Workflow      : ${request.workflowMode.label}").append(crlf)
            append("echo ============================================================").append(crlf)
            append("echo.").append(crlf)

            // 1. Verify ADB executable (with automatic fallback to standard Android SDK path)
            append("where adb >nul 2>&1").append(crlf)
            append("if errorlevel 1 (").append(crlf)
            if (request.includePathGuidance) {
                append("    if exist \"%LOCALAPPDATA%\\Android\\Sdk\\platform-tools\\adb.exe\" (").append(crlf)
                append("        set \"PATH=%PATH%;%LOCALAPPDATA%\\Android\\Sdk\\platform-tools\"").append(crlf)
                append("        echo [INFO] Added Android SDK platform-tools to PATH for this session.").append(crlf)
                append("    ) else (").append(crlf)
                append("        echo [ERROR] adb.exe was not found in PATH or %LOCALAPPDATA%\\Android\\Sdk\\platform-tools.").append(crlf)
                append("        echo         Install Android SDK Platform-Tools from:").append(crlf)
                append("        echo         https://developer.android.com/tools/releases/platform-tools").append(crlf)
                append("        echo         Then add the platform-tools folder to your Windows PATH.").append(crlf)
                append("        echo.").append(crlf)
                append("        pause").append(crlf)
                append("        exit /b 1").append(crlf)
                append("    )").append(crlf)
            } else {
                append("    echo [ERROR] adb.exe not found in Windows PATH.").append(crlf)
                append("    pause").append(crlf)
                append("    exit /b 1").append(crlf)
            }
            append(")").append(crlf)
            append(crlf)
            append("echo [1/3] Checking ADB version...").append(crlf)
            append("adb version").append(crlf)
            append("echo.").append(crlf)

            // Resolve IP & Connect Port variables
            if (validIp != null) {
                append("set \"DEVICE_IP=$validIp\"").append(crlf)
            } else {
                append("set /p \"DEVICE_IP=Enter Android device IPv4 address (e.g. 192.168.1.42): \"").append(crlf)
            }

            if (validConnectPort != null) {
                append("set \"CONNECT_PORT=$validConnectPort\"").append(crlf)
            } else {
                append("set /p \"CONNECT_PORT=Enter Wireless Debugging connection port: \"").append(crlf)
            }
            append(crlf)

            // First-time pairing step (never embeds raw temporary pairing code in file!)
            if (request.workflowMode == PairingWorkflowMode.FirstTimePairing) {
                append("echo [PAIR] First-time pairing enabled.").append(crlf)
                append("echo        Open Developer Options ^> Wireless Debugging ^> Pair device with pairing code.").append(crlf)
                if (validPairingPort != null) {
                    append("set \"PAIR_PORT=$validPairingPort\"").append(crlf)
                } else {
                    append("set /p \"PAIR_PORT=Enter temporary pairing port: \"").append(crlf)
                }
                when (request.batPairingCodePolicy) {
                    BatPairingCodePolicy.PromptAtRuntime -> {
                        append("set /p \"PAIR_CODE=Enter temporary 6-digit pairing code: \"").append(crlf)
                    }
                    BatPairingCodePolicy.PlaceholderOnly -> {
                        append("set \"PAIR_CODE=$PLACEHOLDER_PAIR_CODE\"").append(crlf)
                        append("if \"%PAIR_CODE%\"==\"$PLACEHOLDER_PAIR_CODE\" (").append(crlf)
                        append("    echo [ERROR] Replace $PLACEHOLDER_PAIR_CODE or enter it when prompted.").append(crlf)
                        append("    set /p \"PAIR_CODE=Enter temporary 6-digit pairing code: \"").append(crlf)
                        append(")").append(crlf)
                    }
                }
                append("echo Running: adb pair !DEVICE_IP!:!PAIR_PORT!").append(crlf)
                append("adb pair !DEVICE_IP!:!PAIR_PORT! !PAIR_CODE!").append(crlf)
                append("set \"PAIR_CODE=\"").append(crlf)
                append("if errorlevel 1 (").append(crlf)
                append("    echo [ERROR] Pairing failed. Verify the pairing dialog stayed open and the 6-digit code matches.").append(crlf)
                append("    pause").append(crlf)
                append("    exit /b 1").append(crlf)
                append(")").append(crlf)
                append("echo.").append(crlf)
            }

            // Connect step
            append("echo [2/3] Connecting to !DEVICE_IP!:!CONNECT_PORT! ...").append(crlf)
            append("adb connect !DEVICE_IP!:!CONNECT_PORT!").append(crlf)
            append("if errorlevel 1 (").append(crlf)
            append("    echo [WARN] Connection command returned an error. Confirm PC and device are on the same Wi-Fi network.").append(crlf)
            append(")").append(crlf)
            append("echo.").append(crlf)

            if (request.includeVerification) {
                append("echo [3/3] Connected ADB devices:").append(crlf)
                append("adb devices -l").append(crlf)
                append("echo.").append(crlf)
            }

            append("echo Tip: To disconnect later, run: adb disconnect !DEVICE_IP!:!CONNECT_PORT!").append(crlf)
            append("pause").append(crlf)
            append("endlocal").append(crlf)
        }
    }

    fun suggestedBatFileName(ipAddress: String?, workflowMode: PairingWorkflowMode): String {
        val suffix = when (workflowMode) {
            PairingWorkflowMode.AlreadyPaired -> "connect"
            PairingWorkflowMode.FirstTimePairing -> "pair-connect"
        }
        val ipPart = ipAddress?.takeIf { EndpointValidator.isValidIpv4(it) }?.replace('.', '-')
        return if (ipPart != null) "relay-adb-$suffix-$ipPart.bat" else "relay-adb-$suffix.bat"
    }
}
