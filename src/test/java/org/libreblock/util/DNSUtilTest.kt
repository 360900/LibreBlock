/*
 * LibreBlock
 * Copyright (C) 2020-2022 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.util

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.net.InetAddress

internal class DNSUtilTest {

    @Test
    fun fixInvalid1() {
        assertEquals("bixilon.de", DNSUtil.fixAddress("bixilon.de"))
    }

    @Test
    fun fixInvalid2() {
        assertEquals("bixilon.de", DNSUtil.fixAddress(" bixilon.de"))
    }

    @Test
    fun fixInvalid3() {
        assertEquals("bixilon.de", DNSUtil.fixAddress("bixilon,de"))
    }

    @Test
    fun fixInvalid4() {
        assertEquals("bixilon.de", DNSUtil.fixAddress("http://bixilon.de"))
    }

    @Test
    fun fixInvalid5() {
        assertEquals("bixilon.de", DNSUtil.fixAddress("https://bixilon.de"))
    }

    @Test
    fun fixInvalid6() {
        assertEquals("bixilon.de", DNSUtil.fixAddress("https://bixilon.de/"))
    }

    @Test
    fun fixInvalid7() {
        assertEquals("bixilon.de", DNSUtil.fixAddress("\"bixilon.de\""))
    }

    @Test
    fun fixInvalid8() {
        assertEquals("bixilon.de", DNSUtil.fixAddress(":bixilon.de"))
    }

    @Test
    fun fixInvalid9() {
        assertEquals("bixilon.de", DNSUtil.fixAddress("HTTPS://bixilon.de"))
    }

    @Test
    fun fixInvalid10() {
        assertEquals("bixilon.de", DNSUtil.fixAddress("https://bixilon,de/"))
    }

    @Test
    fun `connections keep the address cleanup`() {
        val resolved = DNSUtil.resolve(" https://Example.COM:25570/ ").single()
        assertEquals("example.com", resolved.hostname)
        assertEquals(25570, resolved.port)
        val parsed = DNSUtil.getServerAddress(" HTTPS://Bixilon,DE/ ")
        assertEquals("bixilon.de", parsed.hostname)
        assertEquals(25565, parsed.port)
        assertThrows(IllegalArgumentException::class.java) { DNSUtil.resolve("a:") }
        assertThrows(IllegalArgumentException::class.java) { DNSUtil.getServerAddress("a:") }
    }

    @Test
    fun `literal IPv4 keeps the IP for connecting and carries the reported name`() {
        val resolved = DNSUtil.resolve("127.0.0.1").single()
        assertEquals("127.0.0.1", resolved.hostname)
        assertEquals(InetAddress.getByName("127.0.0.1").hostName, resolved.reportedHostname)
    }

    @Test
    fun `literal IPv6 addresses use eight lower-case groups`() {
        assertEquals("0:0:0:0:0:0:0:1", DNSUtil.resolve("[::1]").single().hostname)
        assertEquals("0:0:0:0:0:0:0:1", DNSUtil.resolveTransfer("::1", 25566).single().hostname)
        assertEquals("2001:db8:0:0:0:0:0:1", DNSUtil.resolveTransfer("2001:0DB8::1", 25566).single().hostname)
        assertEquals("1.2.3.4", DNSUtil.resolveTransfer("1.2.3.4", 25566).single().hostname)
        assertEquals("example.com", DNSUtil.resolveTransfer("example.com", 25566).single().hostname)
    }

    @Test
    fun `transfer host is not split or decoded`() {
        assertEquals("example.com?x=1", DNSUtil.resolveTransfer("example.com?x=1", 25566).single().hostname)
        assertEquals("id@example.com", DNSUtil.resolveTransfer("id@example.com", 25566).single().hostname)
        assertEquals(25566, DNSUtil.resolveTransfer("example.com?x=1", 25566).single().port)
    }
}
