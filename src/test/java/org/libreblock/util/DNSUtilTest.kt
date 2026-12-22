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
import org.libreblock.protocol.address.AddressBuilder
import org.libreblock.protocol.address.HandshakeAddress
import org.libreblock.protocol.address.ServerAddress
import org.xbill.DNS.Cache
import org.xbill.DNS.DClass
import org.xbill.DNS.EDNSOption
import org.xbill.DNS.Flags
import org.xbill.DNS.Lookup
import org.xbill.DNS.Message
import org.xbill.DNS.Name
import org.xbill.DNS.Resolver
import org.xbill.DNS.Section
import org.xbill.DNS.SRVRecord
import org.xbill.DNS.TSIG
import java.net.InetAddress
import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionStage
import java.util.concurrent.Executor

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
        assertEquals("Example.COM", resolved.hostname)
        assertEquals(25570, resolved.port)
        val parsed = DNSUtil.getServerAddress(" HTTPS://Bixilon,DE/ ")
        assertEquals("Bixilon.DE", parsed.hostname)
        assertEquals(25565, parsed.port)
        assertThrows(IllegalArgumentException::class.java) { DNSUtil.resolve("a:") }
        assertThrows(IllegalArgumentException::class.java) { DNSUtil.getServerAddress("a:") }
    }

    @Test
    fun `typed host case is kept and adds no _o`() {
        val resolved = DNSUtil.resolve("Example.com:25566").single()
        assertEquals("Example.com", resolved.reportedHostname)
        assertEquals(HandshakeAddress("Example.com", 25566, 2), AddressBuilder.typed("Example.com:25566", resolved.reportedHostname, resolved.port))
    }

    @Test
    fun `a typed scheme is stripped for the handshake as for resolving`() {
        val plain = DNSUtil.resolve("127.0.0.1").single()
        val expected = AddressBuilder.typed("127.0.0.1", plain.reportedHostname, plain.port)
        for (typed in listOf("https://127.0.0.1", "HTTP://127.0.0.1/", " https://127.0.0.1/ ")) {
            assertThrows(IllegalArgumentException::class.java) { AddressBuilder.typed(typed, plain.reportedHostname, plain.port) }
            val resolved = DNSUtil.resolve(typed).single()
            assertEquals(expected, AddressBuilder.typed(DNSUtil.fixAddress(typed), resolved.reportedHostname, resolved.port))
        }
        for (typed in listOf("https://Example.com:25566", "HTTP://Example.com:25566/", " https://Example.com:25566/ ")) {
            val resolved = DNSUtil.resolve(typed).single()
            assertEquals(HandshakeAddress("Example.com", 25566, 2), AddressBuilder.typed(DNSUtil.fixAddress(typed), resolved.reportedHostname, resolved.port))
        }
        val withId = DNSUtil.resolve("https://Id@Example.com:25566?k=V").single()
        assertEquals(HandshakeAddress("Example.com?k=V&_id=https%3A%2F%2FId", 25566, 2), AddressBuilder.typed(DNSUtil.fixAddress("https://Id@Example.com:25566?k=V"), withId.reportedHostname, withId.port))
    }

    @Test
    fun `address cleanup leaves the connection id and query typed text alone`() {
        val typed = "my id@example.com?x=a/b"
        assertEquals(typed, DNSUtil.fixAddress(typed))
        assertEquals(
            HandshakeAddress("example.com?x=a%2Fb&_id=my+id", 25565, 2),
            AddressBuilder.typed(DNSUtil.fixAddress(typed), "example.com", 25565),
        )
        assertEquals(
            HandshakeAddress("example.com?_id=team%2Fa", 25565, 2),
            AddressBuilder.typed(DNSUtil.fixAddress("team/a@example.com"), "example.com", 25565),
        )
        assertEquals(
            HandshakeAddress("example.com?x=a+b&_id=a%2Bb%2541", 25565, 2),
            AddressBuilder.typed(DNSUtil.fixAddress("a+b%41@example.com?x=a b"), "example.com", 25565),
        )
    }

    @Test
    fun `the connection id is kept exactly as typed`() {
        val typed = "  \"'https://my id@example.com:25566"
        assertEquals(typed, DNSUtil.fixAddress(typed))
        assertEquals(
            HandshakeAddress("example.com?_id=++%22%27https%3A%2F%2Fmy+id", 25566, 2),
            AddressBuilder.typed(DNSUtil.fixAddress(typed), "example.com", 25566),
        )
        assertEquals(HandshakeAddress("example.com?_id=http%3A%2F%2Fx", 25565, 2), AddressBuilder.typed(DNSUtil.fixAddress("http://x@example.com"), "example.com", 25565))
        assertEquals(HandshakeAddress("example.com?_id=%27id", 25565, 2), AddressBuilder.typed(DNSUtil.fixAddress("'id@example.com"), "example.com", 25565))
    }

    @Test
    fun `trailing spaces and quotes after the query are trimmed`() {
        val typed = "my id@example.com?x=a \"'\t\n"
        assertEquals("my id@example.com?x=a", DNSUtil.fixAddress(typed))
        assertEquals(
            HandshakeAddress("example.com?x=a&_id=my+id", 25565, 2),
            AddressBuilder.typed(DNSUtil.fixAddress(typed), "example.com", 25565),
        )
        assertEquals("example.com?k=V", DNSUtil.fixAddress(" example.com?k=V' "))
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

    private fun assertReported(typed: String, hostname: String, text: String, original: String) {
        val resolved = DNSUtil.resolve(typed).single()
        assertEquals(hostname, resolved.hostname)
        val address = InetAddress.getByName(text)
        val reported = address.hostName.takeIf { it != address.hostAddress } ?: text
        assertEquals(reported, resolved.reportedHostname)
        assertEquals(HandshakeAddress("$reported?_o=$original%3A25566", 25566, 2), AddressBuilder.typed(typed, resolved.reportedHostname, resolved.port))
    }

    @Test
    fun `an IPv6 literal with a zone connects with it and reports eight groups`() {
        assertReported("[FE80::db8:1%eth0]:25566", "fe80:0:0:0:0:0:db8:1%eth0", "fe80:0:0:0:0:0:db8:1", "FE80%3A%3Adb8%3A1%25eth0")
        for (host in listOf("::1%", "%a:b", "1.2.3.4%a:b")) assertEquals(host, DNSUtil.resolveTransfer(host, 25566).single().hostname)
    }

    @Test
    fun `an IPv4-mapped IPv6 literal reports eight groups`() {
        assertReported("[::ffff:192.0.2.1]:25566", "0:0:0:0:0:ffff:c000:201", "0:0:0:0:0:ffff:c000:201", "%3A%3Affff%3A192.0.2.1")
    }

    @Test
    fun `transfer host is not split or decoded`() {
        assertEquals("example.com?x=1", DNSUtil.resolveTransfer("example.com?x=1", 25566).single().hostname)
        assertEquals("id@example.com", DNSUtil.resolveTransfer("id@example.com", 25566).single().hostname)
        assertEquals(25566, DNSUtil.resolveTransfer("example.com?x=1", 25566).single().port)
    }

    private class SrvResolver : Resolver {
        val queries = ArrayList<Name>()

        override fun setPort(port: Int) = Unit
        override fun setTCP(flag: Boolean) = Unit
        override fun setIgnoreTruncation(flag: Boolean) = Unit
        override fun setEDNS(version: Int, payloadSize: Int, flags: Int, options: List<EDNSOption>?) = Unit
        override fun setTSIGKey(key: TSIG?) = Unit
        override fun setTimeout(timeout: Duration) = Unit

        override fun send(query: Message): Message {
            val name = query.question.name
            queries += name
            val response = query.clone()
            response.header.setFlag(Flags.QR.toInt())
            response.addRecord(SRVRecord(name, DClass.IN, 60, 0, 0, 25566, Name.fromString("srv.example.net.")), Section.ANSWER)
            return response
        }

        override fun sendAsync(query: Message, executor: Executor): CompletionStage<Message> = CompletableFuture.completedFuture(send(query))
    }

    private fun withSrv(test: (SrvResolver) -> Unit) {
        val resolver = Lookup.getDefaultResolver()
        val search = Lookup.getDefaultSearchPath()
        val srv = SrvResolver()
        Lookup.setDefaultResolver(srv)
        Lookup.setDefaultSearchPath(emptyList<Name>())
        Lookup.setDefaultCache(Cache(DClass.IN), DClass.IN)
        try {
            test(srv)
        } finally {
            Lookup.setDefaultResolver(resolver)
            Lookup.setDefaultSearchPath(search)
            Lookup.setDefaultCache(Cache(DClass.IN), DClass.IN)
        }
    }

    @Test
    fun `an SRV redirect is looked up for every host on the default port`() = withSrv { srv ->
        assertEquals(ServerAddress("srv.example.net", 25566), DNSUtil.resolve("127.0.0.1").single())
        assertEquals(ServerAddress("srv.example.net", 25566), DNSUtil.resolve("a".repeat(64)).single())
        assertEquals(ServerAddress("srv.example.net", 25566), DNSUtil.resolveTransfer("example.com", 25565).single())
        assertEquals(listOf("_minecraft._tcp.127.0.0.1.", "_minecraft._tcp.", "_minecraft._tcp.example.com."), srv.queries.map { it.toString() })
        srv.queries.clear()
        assertEquals("127.0.0.1", DNSUtil.resolve("127.0.0.1:25566").single().hostname)
        assertEquals("example.com", DNSUtil.resolveTransfer("example.com", 25566).single().hostname)
        assertEquals(emptyList<Name>(), srv.queries)
    }
}
