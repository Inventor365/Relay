package dev.relay.wirelessadb.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EndpointValidatorTest {

    @Test
    fun `ipv4 validation accepts valid LAN addresses and rejects malformed or unsafe inputs`() {
        assertTrue(EndpointValidator.isValidIpv4("192.168.1.42"))
        assertTrue(EndpointValidator.isValidIpv4("10.0.0.5"))
        assertTrue(EndpointValidator.isValidIpv4("172.16.254.1"))

        assertFalse(EndpointValidator.isValidIpv4("0.0.0.0"))
        assertFalse(EndpointValidator.isValidIpv4("255.255.255.255"))
        assertFalse(EndpointValidator.isValidIpv4("256.1.1.1"))
        assertFalse(EndpointValidator.isValidIpv4("192.168.1"))
        assertFalse(EndpointValidator.isValidIpv4("192.168.1.1; rm -rf /"))
        assertFalse(EndpointValidator.isValidIpv4(""))
    }

    @Test
    fun `port validation enforces 1 to 65535 range`() {
        assertEquals(41235, EndpointValidator.parseValidPort("41235"))
        assertEquals(1, EndpointValidator.parseValidPort("1"))
        assertEquals(65535, EndpointValidator.parseValidPort("65535"))

        assertNull(EndpointValidator.parseValidPort("0"))
        assertNull(EndpointValidator.parseValidPort("-1"))
        assertNull(EndpointValidator.parseValidPort("65536"))
        assertNull(EndpointValidator.parseValidPort("abc"))
        assertNull(EndpointValidator.parseValidPort(""))
    }

    @Test
    fun `pairing code validation enforces exactly 6 ASCII digits`() {
        assertTrue(EndpointValidator.isValidPairingCode("012345"))
        assertTrue(EndpointValidator.isValidPairingCode("999999"))

        assertFalse(EndpointValidator.isValidPairingCode("12345"))
        assertFalse(EndpointValidator.isValidPairingCode("1234567"))
        assertFalse(EndpointValidator.isValidPairingCode("12ab56"))
        assertEquals("482910", EndpointValidator.sanitizePairingCode("482-91099"))
    }

    @Test
    fun `shell token check rejects Windows CMD and PowerShell metacharacters`() {
        assertTrue(EndpointValidator.isSafeShellToken("192.168.1.25"))
        assertFalse(EndpointValidator.isSafeShellToken("192.168.1.1&whoami"))
        assertFalse(EndpointValidator.isSafeShellToken("192.168.1.1|dir"))
        assertFalse(EndpointValidator.isSafeShellToken("\$(whoami)"))
        assertFalse(EndpointValidator.isSafeShellToken("%COMSPEC%"))
    }
}
