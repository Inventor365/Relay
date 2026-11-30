package dev.relay.wirelessadb.core.wireless

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdbParsersTest {

    @Test
    fun `parseDumpsysAdb extracts tls_port, wifi state, and authorized user keys`() {
        val sample = """
            ADB MANAGER STATE (dumpsys adb):
            {
              debugging_manager={
                connected_to_adb=true
                user_keys=QAAAAPH0JKDvg6g21Ruo6ZhiD3jaEBYX5lE9JoCcOYx0MiBwrTDF1zlQ7w4sNi76J6PLCXHkvJz2s1Odg7OHap1kVobKypMzBUuNnjD7dHpVdpFfOKL15JJFVwOJqzUYl47/aPCZIp2QcYYh3aaaBktjfRcDtAP4JRGbhojSrzSA/p1PEpJooUTigOrHNZw+Cjwr/QBwS6nhm3hZnREQxkQOlcpbYYqqeWnpvKLt+U7Q3+lH3/4SySVsfuZj7i9vPqbx3HX2DHWmCgMFNR9qiVOvxkxzzLUT6pcP1DVHPGfYno+KVNk0dArEup2Ypq5Cm0mtHtXpa6NpvRLrZ5h8DscirfuAS8OWB6KqDLvfZIReiMQOwLhqGC6XtzXTNib+7jjTP8DJ3jg7io0d2ufP/hexlYzqBJaTEJA5kU529X/j2bcH75jwNvWUZfk2ZpjkKAN/Crx91AmXOK3r3OOtCTpyJ15889fzPGTk4Zy+BV9I0S78zHEsy+CVrjL7pvm2VpM/qc+HDqI7rNxZogkvo1fDdf4Mx6FM1e1YLyb2cZfT38o9AT5T+lG1aulgOiokK4+3BkKd2U+x6Y8k2pZRk4qy2ssFi/LeUu3zr0N7DKI9p7NsTYhDTY1DS2hXb16xwuAolvO/eUWlJRGCA/nV6ETfMN/86k8tmuQfmnn6SJ39+Jw8qk35FQEAAQA= dev@WORKSTATION-WIN11
                adb_wifi={
                  enabled=true
                  network_bssid=aa:bb:cc:dd:ee:ff
                  network_ssid="StudioWiFi_5G"
                  is_trusted_network=true
                  tls_port=41827
                }
              }
            }
        """.trimIndent()

        val parsed = AdbParsers.parseDumpsysAdb(sample)
        assertEquals(true, parsed.connectedToAdb)
        assertEquals(true, parsed.adbWifiEnabled)
        assertEquals(41827, parsed.tlsPort)
        assertEquals("StudioWiFi_5G", parsed.networkSsid)
        assertEquals(true, parsed.isTrustedNetwork)
        assertEquals(1, parsed.authorizedKeys.size)
        assertEquals("dev@WORKSTATION-WIN11", parsed.authorizedKeys[0].label)
    }

    @Test
    fun `parseSsOutput extracts adbd listening ports and real remote peers while ignoring other processes`() {
        val sample = """
            LISTEN 0 4 *:42193 *:* users:(("adbd",pid=2144,fd=15))
            LISTEN 0 4 127.0.0.1:5037 *:* users:(("adbd",pid=2144,fd=9))
            ESTAB 0 0 [::ffff:192.168.1.42]:42193 [::ffff:192.168.1.10]:53912 users:(("adbd",pid=2144,fd=22))
            ESTAB 0 0 127.0.0.1:42193 127.0.0.1:49012 users:(("adbd",pid=2144,fd=25))
            LISTEN 0 128 *:8080 *:* users:(("other_app",pid=9999,fd=4))
        """.trimIndent()

        val snapshot = AdbParsers.parseSsOutput(sample, adbdPid = 2144)
        assertEquals(listOf(5037, 42193), snapshot.listeningPorts)
        assertEquals(42193, AdbParsers.selectLikelyTlsPort(snapshot.listeningPorts, legacyTcpPort = null))
        assertEquals(2, snapshot.establishedPeers.size)

        val remote = snapshot.establishedPeers.first { !it.isLoopback }
        assertEquals("192.168.1.10", remote.remoteAddress)
        assertEquals(53912, remote.remotePort)
        assertEquals(42193, remote.localPort)
    }

    @Test
    fun `parseProcNetTcp decodes little-endian ipv4 and ipv4-mapped ipv6 sockets`() {
        // 192.168.1.10 in little-endian hex = 0A01A8C0; port 53912 = D298; local port 41235 = A113
        val procTcp6 = """
              sl  local_address                         remote_address                        st tx_queue rx_queue tr tm->when retrnsmt   uid  timeout inode
               0: 00000000000000000000000000000000:A113 00000000000000000000000000000000:0000 0A 00000000:00000000 00:00000000 00000000  2000        0 88412 1 0 100 0 0 10 0
               1: 0000000000000000FFFF00002A01A8C0:A113 0000000000000000FFFF00000A01A8C0:D298 01 00000000:00000000 00:00000000 00000000  2000        0 88419 1 0 100 0 0 10 0
        """.trimIndent()

        val snapshot = AdbParsers.parseProcNetTcp(
            procTcpContent = "",
            procTcp6Content = procTcp6,
            adbdSocketInodes = setOf("88412", "88419"),
        )

        assertEquals(listOf(41235), snapshot.listeningPorts)
        assertEquals(1, snapshot.establishedPeers.size)
        val peer = snapshot.establishedPeers[0]
        assertEquals("192.168.1.10", peer.remoteAddress)
        assertEquals(53912, peer.remotePort)
        assertEquals(41235, peer.localPort)
        assertFalse(peer.isLoopback)
    }

    @Test
    fun `parseServiceCallIntResult and parseWifiStatus parse Android binder and wifi output`() {
        val binderOutput = "Result: Parcel(00000000 0000a1b2   '........')"
        assertEquals(41394, AdbParsers.parseServiceCallIntResult(binderOutput))
        assertTrue(AdbParsers.isServiceCallSuccess(binderOutput))

        val binderError = "Result: Parcel(ffffffff 00000010 '........')"
        assertNull(AdbParsers.parseServiceCallIntResult(binderError))
        assertFalse(AdbParsers.isServiceCallSuccess(binderError))

        val wifiStatus = """
            Wifi is connected to "localhost_5G"
            WifiInfo: SSID: "localhost_5G", BSSID: b8:fb:b3:e5:bb:a5, MAC: b6:e6:0f:5b:04:57, IP: /192.168.1.201
        """.trimIndent()
        val parsedWifi = AdbParsers.parseWifiStatus(wifiStatus)
        assertEquals("localhost_5G", parsedWifi.ssid)
        assertEquals("b8:fb:b3:e5:bb:a5", parsedWifi.bssid)

        assertTrue(AdbParsers.isValidBssid("b8:fb:b3:e5:bb:a5"))
        assertFalse(AdbParsers.isValidBssid("02:00:00:00:00:00"))
        assertFalse(AdbParsers.isValidBssid("not-a-mac"))
    }
}
