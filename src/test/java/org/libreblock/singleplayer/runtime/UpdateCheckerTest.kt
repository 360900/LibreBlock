/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.singleplayer.runtime

import com.sun.net.httpserver.HttpServer
import de.bixilon.kutil.array.ByteArrayUtil.toHex
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.libreblock.assets.util.HashTypes
import java.net.InetSocketAddress
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UpdateCheckerTest {
    private lateinit var root: Path
    private lateinit var server: Server
    private var now = 1_000L

    @BeforeEach
    fun setup() {
        root = Files.createTempDirectory("libreblock-updates")
        server = Server()
    }

    @AfterEach
    fun teardown() {
        server.close()
        root.toFile().deleteRecursively()
    }

    private fun sha256(data: ByteArray) = HashTypes.SHA256.createDigest().digest(data).toHex()

    private fun fixture(name: String, payload: ByteArray, checksums: String? = null): ByteArray {
        var text = checkNotNull(javaClass.getResource("/singleplayer/releases/$name")).readText()
        text = text.replace("{{base}}", server.base)
            .replace("{{size}}", payload.size.toString())
            .replace("{{sha}}", sha256(payload))
        if (checksums != null) text = text.replace("{{checksumSize}}", checksums.toByteArray().size.toString())
        return text.toByteArray()
    }

    private fun checker() = UpdateChecker(
        root = root,
        pumpkinUrl = URI.create("${server.base}/pumpkin-release"),
        viaProxyUrl = URI.create("${server.base}/viaproxy-release"),
        clock = { now },
    )

    private fun check() = checker().check(true, RuntimeManifest.PINNED, PlatformTarget.LINUX_X86_64, 778)

    private fun requests(path: String) = server.requests[path]?.get() ?: 0

    @Test
    fun `newer stable release is downloaded next to the old one`() {
        val payload = "new pumpkin".toByteArray()
        val old = root.resolve("runtimes/pumpkin/0.2.2+26.4-26.70/linux-x86_64/pumpkin-X64-Linux")
        Files.createDirectories(old.parent)
        Files.writeString(old, "old pumpkin")

        server.routes["/pumpkin-release"] = fixture("newer-stable.json", payload)
        server.routes["/viaproxy-release"] = fixture("viaproxy-same.json", payload)
        server.routes["/pumpkin"] = payload

        val updates = check() ?: error("expected an update")
        assertTrue(updates.pumpkinChanged)
        assertFalse(updates.bridgeChanged)
        assertTrue(updates.compatibility.isSupported)
        assertFalse(updates.compatibility.requiresBridge)
        assertEquals("26.4", updates.compatibility.pumpkinVersion)

        val manifest = checker().install(updates, PlatformTarget.LINUX_X86_64)

        assertEquals("0.2.3+26.4-26.70", manifest.pumpkin.version)
        val installed = root.resolve("runtimes/pumpkin/0.2.3+26.4-26.70/linux-x86_64/pumpkin-X64-Linux")
        assertContentEquals(payload, Files.readAllBytes(installed))
        assertEquals("old pumpkin", Files.readString(old))
        assertEquals(1, requests("/pumpkin"))
        assertEquals(manifest, RuntimeManifest.installed(root))
        assertTrue(RuntimeCompatibility.check(778, RuntimeManifest.installed(root)).isSupported)
    }

    @Test
    fun `same version is not downloaded`() {
        val payload = "pumpkin".toByteArray()
        server.routes["/pumpkin-release"] = fixture("same-version.json", payload)
        server.routes["/viaproxy-release"] = fixture("viaproxy-same.json", payload)

        assertNull(check())
        assertEquals(0, requests("/pumpkin"))
    }

    @Test
    fun `prerelease is ignored`() {
        val payload = "pumpkin".toByteArray()
        server.routes["/pumpkin-release"] = fixture("prerelease.json", payload)
        server.routes["/viaproxy-release"] = fixture("viaproxy-same.json", payload)

        assertNull(check())
        assertEquals(0, requests("/pumpkin"))
    }

    @Test
    fun `malformed release json is ignored`() {
        server.routes["/pumpkin-release"] = "{not json".toByteArray()
        server.routes["/viaproxy-release"] = "{not json".toByteArray()

        assertNull(check())
        assertEquals(0, requests("/pumpkin"))
    }

    @Test
    fun `release without a supported protocol is ignored`() {
        val payload = "pumpkin".toByteArray()
        server.routes["/pumpkin-release"] = fixture("newer-stable-old-protocol.json", payload)
        server.routes["/viaproxy-release"] = fixture("viaproxy-same.json", payload)

        assertNull(check())
        assertEquals(0, requests("/pumpkin"))
    }

    @Test
    fun `older release is not downloaded`() {
        val payload = "pumpkin".toByteArray()
        server.routes["/pumpkin-release"] = fixture("older-stable.json", payload)
        server.routes["/viaproxy-release"] = fixture("viaproxy-same.json", payload)

        assertNull(check())
        assertEquals(0, requests("/pumpkin"))
    }

    @Test
    fun `no check without consent`() {
        assertNull(checker().check(false, RuntimeManifest.PINNED, PlatformTarget.LINUX_X86_64, 778))
        assertTrue(server.requests.isEmpty())
    }

    @Test
    fun `checks at most once per day`() {
        val payload = "pumpkin".toByteArray()
        server.routes["/pumpkin-release"] = fixture("same-version.json", payload)
        server.routes["/viaproxy-release"] = fixture("viaproxy-same.json", payload)
        val checker = checker()

        assertNull(checker.check(true, RuntimeManifest.PINNED, PlatformTarget.LINUX_X86_64, 778))
        assertEquals(1, requests("/pumpkin-release"))
        assertNull(checker.check(true, RuntimeManifest.PINNED, PlatformTarget.LINUX_X86_64, 778))
        assertEquals(1, requests("/pumpkin-release"))

        now += 24L * 60 * 60 * 1000
        assertNull(checker.check(true, RuntimeManifest.PINNED, PlatformTarget.LINUX_X86_64, 778))
        assertEquals(2, requests("/pumpkin-release"))
    }

    @Test
    fun `uses the published checksums when the asset has no digest`() {
        val payload = "pumpkin from checksums".toByteArray()
        val checksums = "${sha256(payload)}  pumpkin-X64-Linux\n"
        server.routes["/pumpkin-release"] = fixture("checksums.json", payload, checksums)
        server.routes["/viaproxy-release"] = fixture("viaproxy-same.json", payload)
        server.routes["/pumpkin"] = payload
        server.routes["/checksums"] = checksums.toByteArray()

        val updates = check() ?: error("expected an update")
        val manifest = checker().install(updates, PlatformTarget.LINUX_X86_64)

        val installed = root.resolve("runtimes/pumpkin/${manifest.pumpkin.version}/linux-x86_64/pumpkin-X64-Linux")
        assertContentEquals(payload, Files.readAllBytes(installed))
    }

    private class Server : AutoCloseable {
        val routes = mutableMapOf<String, ByteArray>()
        val requests = mutableMapOf<String, AtomicInteger>()
        private val http = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { exchange ->
                val path = exchange.requestURI.path
                requests.getOrPut(path) { AtomicInteger() }.incrementAndGet()
                val body = routes[path]
                try {
                    if (body == null) {
                        exchange.sendResponseHeaders(404, -1)
                    } else {
                        exchange.sendResponseHeaders(200, body.size.toLong())
                        exchange.responseBody.use { it.write(body) }
                    }
                } finally {
                    exchange.close()
                }
            }
            start()
        }
        val base get() = "http://127.0.0.1:${http.address.port}"

        override fun close() = http.stop(0)
    }
}
