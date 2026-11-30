package dev.relay.wirelessadb.core.commands

import dev.relay.wirelessadb.core.model.BatPairingCodePolicy
import dev.relay.wirelessadb.core.model.PairingWorkflowMode
import dev.relay.wirelessadb.core.model.TerminalType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandGeneratorTest {

    @Test
    fun `already paired generates exact connect and verify commands`() {
        val bundle = CommandGenerator.generate(
            CommandGenerationRequest(
                ipAddress = "192.168.1.42",
                connectPort = 41235,
                workflowMode = PairingWorkflowMode.AlreadyPaired,
                deviceName = "Pixel 9 Pro",
            ),
        )

        assertTrue(bundle.isEndpointComplete)
        assertTrue(bundle.isPairingComplete)
        assertTrue(bundle.validationNotes.isEmpty())

        val connectCmd = bundle.commands.first { it.id == "adb_connect" }
        assertEquals("adb connect 192.168.1.42:41235", connectCmd.commandFor(TerminalType.PowerShell))
        assertEquals("adb connect 192.168.1.42:41235", connectCmd.commandFor(TerminalType.Cmd))
        assertFalse(bundle.commands.any { it.id == "adb_pair" })

        val disconnectCmd = bundle.commands.first { it.id == "adb_disconnect" }
        assertEquals("adb disconnect 192.168.1.42:41235", disconnectCmd.commandFor(TerminalType.Cmd))
    }

    @Test
    fun `first-time pairing keeps pairing port distinct from connection port`() {
        val bundle = CommandGenerator.generate(
            CommandGenerationRequest(
                ipAddress = "10.0.0.15",
                connectPort = 43819,
                workflowMode = PairingWorkflowMode.FirstTimePairing,
                pairingPort = 37211,
                pairingCode = "849201",
            ),
        )

        assertTrue(bundle.isEndpointComplete)
        assertTrue(bundle.isPairingComplete)

        val pairCmd = bundle.commands.first { it.id == "adb_pair" }
        val connectCmd = bundle.commands.first { it.id == "adb_connect" }

        assertEquals("adb pair 10.0.0.15:37211 849201", pairCmd.powerShellCommand)
        assertEquals("adb connect 10.0.0.15:43819", connectCmd.powerShellCommand)
        assertTrue(pairCmd.stepNumber < connectCmd.stepNumber)
        assertTrue(pairCmd.isSensitive)
    }

    @Test
    fun `missing port never invents fake numbers and emits explicit placeholders`() {
        val bundle = CommandGenerator.generate(
            CommandGenerationRequest(
                ipAddress = "192.168.1.50",
                connectPort = null,
                workflowMode = PairingWorkflowMode.AlreadyPaired,
            ),
        )

        assertFalse(bundle.isEndpointComplete)
        assertTrue(bundle.validationNotes.isNotEmpty())
        val connectCmd = bundle.commands.first { it.id == "adb_connect" }
        assertEquals("adb connect 192.168.1.50:<CONNECT_PORT>", connectCmd.powerShellCommand)
        assertTrue(connectCmd.requiresManualValue)
    }

    @Test
    fun `invalid shell metacharacters in ip are rejected and never emitted`() {
        val bundle = CommandGenerator.generate(
            CommandGenerationRequest(
                ipAddress = "192.168.1.1 & calc.exe",
                connectPort = 41235,
                workflowMode = PairingWorkflowMode.AlreadyPaired,
            ),
        )

        assertFalse(bundle.isEndpointComplete)
        val script = bundle.primaryCopyAllScript(TerminalType.Cmd)
        assertFalse(script.contains("calc.exe"))
        assertTrue(script.contains("<DEVICE_IP>:41235"))
    }

    @Test
    fun `generated bat script never embeds temporary pairing code and uses CRLF`() {
        val bat = CommandGenerator.generateBatScript(
            CommandGenerationRequest(
                ipAddress = "192.168.1.42",
                connectPort = 41235,
                workflowMode = PairingWorkflowMode.FirstTimePairing,
                pairingPort = 39812,
                pairingCode = "654321",
                deviceName = "Pixel 9 & Test",
                batPairingCodePolicy = BatPairingCodePolicy.PromptAtRuntime,
            ),
        )

        assertTrue(bat.contains("\r\n"))
        assertFalse("Pairing code must NEVER be written to .bat files", bat.contains("654321"))
        assertTrue(bat.contains("set \"DEVICE_IP=192.168.1.42\""))
        assertTrue(bat.contains("set \"CONNECT_PORT=41235\""))
        assertTrue(bat.contains("set \"PAIR_PORT=39812\""))
        assertTrue(bat.contains("set /p \"PAIR_CODE="))
        assertTrue(bat.contains("adb pair !DEVICE_IP!:!PAIR_PORT! !PAIR_CODE!"))
        assertTrue(bat.contains("adb connect !DEVICE_IP!:!CONNECT_PORT!"))
        assertTrue(bat.contains("adb devices -l"))
        assertFalse("Sanitized device name must not contain '&'", bat.contains("Pixel 9 & Test"))
    }

    @Test
    fun `powershell and cmd scripts use distinct terminal syntax`() {
        val bundle = CommandGenerator.generate(
            CommandGenerationRequest(
                ipAddress = "192.168.1.100",
                connectPort = 40500,
                workflowMode = PairingWorkflowMode.AlreadyPaired,
            ),
        )

        val ps = bundle.primaryCopyAllScript(TerminalType.PowerShell)
        val cmd = bundle.primaryCopyAllScript(TerminalType.Cmd)

        assertTrue(ps.contains("Get-Command adb"))
        assertTrue(ps.startsWith("# Relay"))
        assertTrue(cmd.contains("where adb && adb version"))
        assertTrue(cmd.startsWith("REM Relay"))
    }
}
