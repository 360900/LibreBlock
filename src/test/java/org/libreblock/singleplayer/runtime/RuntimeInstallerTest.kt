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
import de.bixilon.kutil.file.PathUtil.div
import de.bixilon.kutil.os.OSTypes
import de.bixilon.kutil.os.PlatformInfo
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.libreblock.assets.util.AssetsOptions
import org.libreblock.assets.util.FileAssetsTypes
import org.libreblock.assets.util.HashTypes
import org.libreblock.assets.util.PathUtil
import org.libreblock.terminal.RunConfiguration
import java.net.InetSocketAddress
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RuntimeInstallerTest {
    private lateinit var previousAssets: Path
    private lateinit var previousTemp: Path
    private lateinit var root: Path
    private val servers = mutableListOf<Server>()

    @BeforeEach
    fun setup() {
        previousAssets = AssetsOptions.path
        previousTemp = RunConfiguration.temp
        root = Files.createTempDirectory("libreblock-installer")
        AssetsOptions.path = root / "assets"
        RunConfiguration.temp = root / "tmp"
        Files.createDirectories(RunConfiguration.temp)
    }

    @AfterEach
    fun teardown() {
        servers.forEach { it.close() }
        AssetsOptions.path = previousAssets
        RunConfiguration.temp = previousTemp
        root.toFile().deleteRecursively()
    }

    private fun sha256(data: ByteArray) = HashTypes.SHA256.createDigest().digest(data).toHex()

    private fun asset(payload: ByteArray, url: String, hash: String = sha256(payload)) =
        RuntimeAsset("pumpkin-X64-Linux", url, payload.size.toLong(), hash)

    private fun manifest(asset: RuntimeAsset) = RuntimeManifest(
        1,
        RuntimeManifest.Pumpkin("0.2.2+26.3-26.60", 777, "2026-11-08", mapOf(PlatformTarget.LINUX_X86_64.id to asset)),
        RuntimeManifest.ViaProxy("3.4.14", 777, "2026-09-27", emptyMap()),
    )

    private fun installer() = RuntimeInstaller(root)

    private fun server(payload: ByteArray, status: Int = 200, failures: Int = 0) = Server(payload, status, failures).also { servers += it }

    private fun runtimeFile() = root / "runtimes" / "pumpkin" / "0.2.2+26.3-26.60" / "linux-x86_64" / "pumpkin-X64-Linux"

    private fun assertNoPartialDownloads() {
        val downloads = root / "downloads"
        if (!Files.isDirectory(downloads)) return
        Files.list(downloads).use { files ->
            assertTrue(files.noneMatch { it.fileName.toString().endsWith(".part") })
        }
    }

    @Test
    fun `installs a verified runtime`() {
        val payload = "pumpkin binary".toByteArray()
        val server = server(payload)

        val file = installer().pumpkin(PlatformTarget.LINUX_X86_64, manifest(asset(payload, server.url)))

        assertEquals(runtimeFile(), file)
        assertContentEquals(payload, Files.readAllBytes(file))
        assertTrue(Files.isRegularFile(file.resolveSibling(".ok")))
        assertEquals(1, server.requests.get())
        if (PlatformInfo.OS != OSTypes.WINDOWS) assertTrue(Files.isExecutable(file))
        assertNoPartialDownloads()
    }

    @Test
    fun `reuses an installed runtime`() {
        val payload = "pumpkin binary".toByteArray()
        val server = server(payload)
        val installer = installer()
        val manifest = manifest(asset(payload, server.url))

        val first = installer.pumpkin(PlatformTarget.LINUX_X86_64, manifest)
        val second = installer.pumpkin(PlatformTarget.LINUX_X86_64, manifest)

        assertEquals(first, second)
        assertEquals(1, server.requests.get())
    }

    @Test
    fun `rejects a corrupted download`() {
        val payload = "corrupted".toByteArray()
        val expected = "expected".toByteArray()
        val server = server(payload)
        val asset = asset(payload, server.url, sha256(expected))

        assertFailsWith<RuntimeDownloadException> { installer().pumpkin(PlatformTarget.LINUX_X86_64, manifest(asset)) }

        assertEquals(1, server.requests.get())
        assertFalse(Files.exists(runtimeFile()))
        assertFalse(Files.exists(runtimeFile().resolveSibling(".ok")))
        assertFalse(Files.exists(PathUtil.getAssetsPath(asset.sha256, FileAssetsTypes.RUNTIME)))
        assertNoPartialDownloads()
    }

    @Test
    fun `retries transient http errors`() {
        val payload = "retry me".toByteArray()
        val server = server(payload, failures = 1)

        val file = installer().pumpkin(PlatformTarget.LINUX_X86_64, manifest(asset(payload, server.url)))

        assertContentEquals(payload, Files.readAllBytes(file))
        assertEquals(2, server.requests.get())
    }

    @Test
    fun `does not retry permanent http errors`() {
        val payload = "missing".toByteArray()
        val server = server(payload, status = 404)

        assertFailsWith<RuntimeDownloadException> { installer().pumpkin(PlatformTarget.LINUX_X86_64, manifest(asset(payload, server.url))) }

        assertEquals(1, server.requests.get())
        assertFalse(Files.exists(runtimeFile()))
    }

    @Test
    fun `installs the bridge jar`() {
        val payload = "jar".toByteArray()
        val server = server(payload)
        val asset = RuntimeAsset("ViaProxy-3.4.14.jar", server.url, payload.size.toLong(), sha256(payload))
        val manifest = RuntimeManifest(
            1,
            RuntimeManifest.Pumpkin("0.2.2+26.3-26.60", 777, "2026-11-08", emptyMap()),
            RuntimeManifest.ViaProxy("3.4.14", 777, "2026-09-27", mapOf("universal" to asset)),
        )

        val file = installer().bridge(manifest)

        assertContentEquals(payload, Files.readAllBytes(file))
        assertTrue(file.startsWith(root / "runtimes" / "viaproxy" / "3.4.14" / "universal"))
    }

    private class Server(payload: ByteArray, private val status: Int = 200, private val failures: Int = 0) : AutoCloseable {
        val requests = AtomicInteger()
        private val http = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/runtime") { exchange ->
                val request = requests.incrementAndGet()
                try {
                    when {
                        request <= failures -> exchange.sendResponseHeaders(503, -1)
                        status != 200 -> exchange.sendResponseHeaders(status, -1)
                        else -> {
                            exchange.sendResponseHeaders(200, payload.size.toLong())
                            exchange.responseBody.use { it.write(payload) }
                        }
                    }
                } finally {
                    exchange.close()
                }
            }
            start()
        }
        val url get() = "http://127.0.0.1:${http.address.port}/runtime"

        override fun close() = http.stop(0)
    }
}
