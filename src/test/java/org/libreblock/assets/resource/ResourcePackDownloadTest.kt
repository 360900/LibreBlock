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

package org.libreblock.assets.resource

import com.sun.net.httpserver.HttpServer
import de.bixilon.kutil.array.ByteArrayUtil.toHex
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.libreblock.assets.AssetsProgress
import org.libreblock.assets.util.AssetsOptions
import org.libreblock.assets.util.FileAssetsTypes
import org.libreblock.assets.util.HashTypes
import org.libreblock.assets.util.PathUtil
import org.libreblock.terminal.RunConfiguration
import org.libreblock.util.http.DownloadUtil
import org.libreblock.util.logging.LogLevels
import java.io.ByteArrayInputStream
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.SocketTimeoutException
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import java.util.concurrent.CancellationException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ResourcePackDownloadTest {
    private lateinit var previousPath: Path
    private lateinit var previousTemp: Path
    private lateinit var root: Path
    private val packA = "LibreBlock pack A".toByteArray()
    private val packB = "LibreBlock pack B".toByteArray()

    @BeforeEach
    fun setup() {
        previousPath = AssetsOptions.path
        previousTemp = RunConfiguration.temp
        root = Files.createTempDirectory("libreblock-resource-pack")
        AssetsOptions.path = root
        RunConfiguration.temp = Files.createDirectory(root.resolve("tmp"))
    }

    @AfterEach
    fun teardown() {
        AssetsOptions.path = previousPath
        RunConfiguration.temp = previousTemp
        root.toFile().deleteRecursively()
    }

    private fun sha512(data: ByteArray): String = HashTypes.SHA512.createDigest().digest(data).toHex()

    private fun assertNoFiles() {
        Files.walk(root).use { files -> assertEquals(emptyList(), files.filter { Files.isRegularFile(it) }.toList()) }
    }

    @Test
    fun `downloads and verifies a good file`() {
        val data = "good resource pack".toByteArray()
        val path = ResourcePackDownload(data.size.toLong(), sha512(data)).path { ByteArrayInputStream(data) }

        assertNotNull(path)
        assertEquals(data.toList(), Files.readAllBytes(path).toList())
    }

    @Test
    fun `a failed download names the pack and says what happens next`() {
        val messages: MutableList<Pair<LogLevels, String>> = mutableListOf()
        val download = ResourcePackDownload(packA.size.toLong(), sha512(packA), name = "the default resource pack", log = { level, message -> messages += level to message })

        assertNull(download.path { throw IOException("offline") })

        val (level, message) = messages.single()
        assertEquals(LogLevels.WARN, level)
        for (part in listOf("the default resource pack", "offline", "without it", "again")) assertTrue(part in message, message)
        assertNotNull(download.path { packA.inputStream() })
    }

    @Test
    fun `counts the downloaded bytes and completes the count on every way out`() {
        val data = ByteArray(1_000_000) { it.toByte() }
        val download = ResourcePackDownload(data.size.toLong(), sha512(data))
        fun counted(source: (AssetsProgress) -> InputStream): AssetsProgress {
            val progress = AssetsProgress()
            progress.addTotal(download.steps)
            download.path(progress) { source(progress) }
            assertEquals(progress.total, progress.done)
            return progress
        }
        counted { throw IOException("offline") }
        val seen = ArrayList<Float>()
        counted { progress ->
            object : ByteArrayInputStream(data) {
                override fun read(buffer: ByteArray, offset: Int, length: Int) = super.read(buffer, offset, length).also { seen += progress.fraction }
            }
        }
        assertTrue(seen.any { it > 0.3f && it < 0.7f }, "$seen")
        counted { throw AssertionError("stored already") }
    }

    @Test
    fun `an earlier download is found without the network, a damaged one is not used`() {
        val download = ResourcePackDownload(packA.size.toLong(), sha512(packA))
        assertNull(download.stored())
        val path = download.path { packA.inputStream() }!!
        assertEquals(path, download.stored())
        Files.write(path, packB)
        assertNull(download.stored())
        assertContentEquals(packB, Files.readAllBytes(path))
    }

    @Test
    fun `reuses a verified file`() {
        val data = "cached resource pack".toByteArray()
        val download = ResourcePackDownload(data.size.toLong(), sha512(data))
        var downloads = 0

        assertNotNull(download.path { downloads++; ByteArrayInputStream(data) })
        assertNotNull(download.path { downloads++; ByteArrayInputStream(data) })

        assertEquals(1, downloads)
    }

    @Test
    fun `reuses a verified file from disk`() {
        val data = "existing resource pack".toByteArray()
        val file = PathUtil.getAssetsPath(sha512(data), FileAssetsTypes.RESOURCE_PACK)
        Files.createDirectories(file.parent)
        Files.write(file, data)
        var downloads = 0

        val path = ResourcePackDownload(data.size.toLong(), sha512(data)).path { downloads++; ByteArrayInputStream(data) }

        assertEquals(file, path)
        assertEquals(0, downloads)
    }

    @Test
    fun `a deleted pack is unavailable offline and can be downloaded again`() {
        val download = ResourcePackDownload(packA.size.toLong(), sha512(packA))
        val file = assertNotNull(download.path { packA.inputStream() })
        Files.delete(file)

        assertNull(download.path { throw FileNotFoundException("missing release") })
        assertNoFiles()
        assertEquals(file, download.path { packA.inputStream() })
        assertContentEquals(packA, Files.readAllBytes(file))
    }

    @Test
    fun `rechecks the hash even when size and timestamp match and repairs a stale pack`() {
        val download = ResourcePackDownload(packA.size.toLong(), sha512(packA))
        val file = assertNotNull(download.path { packA.inputStream() })
        val modified = Files.getLastModifiedTime(file)
        Files.write(file, packB)
        Files.setLastModifiedTime(file, modified)

        assertNull(download.path { throw IOException("offline") })
        assertEquals(file, download.path { packA.inputStream() })
        assertContentEquals(packA, Files.readAllBytes(file))
    }

    @Test
    fun `a truncated pack is replaced only after both pins pass`() {
        val download = ResourcePackDownload(packA.size.toLong(), sha512(packA))
        val file = assertNotNull(download.path { packA.inputStream() })
        Files.write(file, ByteArray(0))

        assertNull(download.path { packB.inputStream() })
        assertEquals(file, download.path { packA.inputStream() })
        assertContentEquals(packA, Files.readAllBytes(file))
    }

    @Test
    fun `a cache directory blocked by a file is optional and recoverable`() {
        val download = ResourcePackDownload(packA.size.toLong(), sha512(packA))
        val file = PathUtil.getAssetsPath(sha512(packA), FileAssetsTypes.RESOURCE_PACK)
        Files.createDirectories(file.parent.parent)
        Files.createFile(file.parent)
        var opens = 0

        assertNull(download.path { opens++; packA.inputStream() })
        assertEquals(0, opens)
        Files.delete(file.parent)
        assertNoFiles()
        assertEquals(file, download.path { packA.inputStream() })
    }

    @Test
    fun `a directory at the cache key fails verification without deleting it or opening the source`() {
        val hash = HashTypes.SHA256.createDigest().digest(packA).toHex()
        val download = ResourcePackDownload(packA.size.toLong(), hash, "other")
        val file = PathUtil.getAssetsPath(hash, "other")
        Files.createDirectories(file)

        assertNull(download.path { throw AssertionError("cache unusable") })
        assertTrue(Files.isDirectory(file))
        Files.delete(file)
        assertEquals(file, download.path { packA.inputStream() })
        assertEquals(file, download.path { throw AssertionError("cache hit") })
    }

    @Test
    fun `uses a verified concurrent publication even if this download times out`() {
        val download = ResourcePackDownload(packA.size.toLong(), sha512(packA))
        val other = ResourcePackDownload(packA.size.toLong(), sha512(packA))
        val file = PathUtil.getAssetsPath(sha512(packA), FileAssetsTypes.RESOURCE_PACK)

        assertEquals(file, download.path {
            assertEquals(file, other.path { packA.inputStream() })
            throw SocketTimeoutException("timeout")
        })
        assertContentEquals(packA, Files.readAllBytes(file))
        assertEquals(file, download.path { error("offline") })
    }

    @Test
    fun `a successful download leaves an already published valid file in place`() {
        val download = ResourcePackDownload(packA.size.toLong(), sha512(packA))
        val file = PathUtil.getAssetsPath(sha512(packA), FileAssetsTypes.RESOURCE_PACK)
        val modified = FileTime.fromMillis(1_600_000_000_000L)

        assertEquals(file, download.path {
            Files.createDirectories(file.parent)
            Files.setLastModifiedTime(Files.write(file, packA), modified)
            packA.inputStream()
        })
        assertEquals(modified, Files.getLastModifiedTime(file))
        assertContentEquals(packA, Files.readAllBytes(file))
    }

    @Test
    fun `a file appearing during a failed download still has to match both pins`() {
        val hash = sha512(packA)
        val file = PathUtil.getAssetsPath(hash, FileAssetsTypes.RESOURCE_PACK)
        Files.createDirectories(file.parent)

        assertNull(ResourcePackDownload(packA.size.toLong(), hash).path {
            Files.write(file, packB)
            throw SocketTimeoutException("timeout")
        })
        assertNull(ResourcePackDownload(packA.size + 1L, hash).path {
            Files.write(file, packA)
            throw SocketTimeoutException("timeout")
        })
        assertContentEquals(packA, Files.readAllBytes(file))
    }

    @Test
    fun `a stale response for B preserves cached A for offline reuse and B can be retried`() {
        val hashA = sha512(packA)
        val hashB = sha512(packB)
        val fileA = PathUtil.getAssetsPath(hashA, FileAssetsTypes.RESOURCE_PACK)
        val fileB = PathUtil.getAssetsPath(hashB, FileAssetsTypes.RESOURCE_PACK)
        val downloadB = ResourcePackDownload(packB.size.toLong(), hashB)

        assertEquals(fileA, ResourcePackDownload(packA.size.toLong(), hashA).path { ByteArrayInputStream(packA) })
        assertNull(downloadB.path { ByteArrayInputStream(packA) })
        assertFalse(Files.exists(fileB))
        assertContentEquals(packA, Files.readAllBytes(fileA))
        assertEquals(fileA, ResourcePackDownload(packA.size.toLong(), hashA).path { error("offline") })

        assertEquals(fileB, downloadB.path { ByteArrayInputStream(packB) })
        assertContentEquals(packB, Files.readAllBytes(fileB))
    }

    @Test
    fun `rejects a wrong size`() {
        val data = "wrong size resource pack".toByteArray()
        val download = ResourcePackDownload(data.size + 1L, sha512(data))

        assertNull(download.path { ByteArrayInputStream(data) })
        assertFalse(Files.exists(PathUtil.getAssetsPath(sha512(data), FileAssetsTypes.RESOURCE_PACK)))
        assertNoFiles()
    }

    @Test
    fun `rejects a wrong hash`() {
        val data = "wrong hash resource pack".toByteArray()
        val wrongHash = sha512("other resource pack".toByteArray())
        val download = ResourcePackDownload(data.size.toLong(), wrongHash)

        assertNull(download.path { ByteArrayInputStream(data) })
        assertFalse(Files.exists(PathUtil.getAssetsPath(wrongHash, FileAssetsTypes.RESOURCE_PACK)))
        assertFalse(Files.exists(PathUtil.getAssetsPath(sha512(data), FileAssetsTypes.RESOURCE_PACK)))
        assertNoFiles()
    }

    @Test
    fun `an interrupted copy closes the source and removes partial files before retry`() {
        val download = ResourcePackDownload(packB.size.toLong(), sha512(packB))
        val stream = object : ByteArrayInputStream(packB, 0, packB.size / 2) {
            var closed = false

            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                if (available() == 0) throw IOException("interrupted")
                return super.read(buffer, offset, length)
            }

            override fun close() {
                closed = true
            }
        }

        assertNull(download.path { stream })
        assertEquals(0, stream.available())
        assertAll({ assertTrue(stream.closed, "Source left open") }, { assertNoFiles() })
        assertNotNull(download.path { ByteArrayInputStream(packB) })
    }

    @Test
    fun `a stalled response body times out without publishing and a later call can succeed`() {
        val release = CountDownLatch(1)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/pack.zip") { exchange ->
            exchange.use {
                it.sendResponseHeaders(200, packA.size.toLong())
                it.responseBody.write(packA, 0, 1)
                it.responseBody.flush()
                if (!release.await(5, TimeUnit.SECONDS)) it.responseBody.write(packA, 1, packA.size - 1)
            }
        }
        server.start()
        try {
            val url = URI.create("http://127.0.0.1:${server.address.port}/pack.zip").toURL()
            val logged = mutableListOf<String>()
            val download = ResourcePackDownload(packA.size.toLong(), sha512(packA), log = { _, message -> logged += message })
            var opened = false

            assertNull(download.path {
                DownloadUtil.open(url.openConnection(Proxy.NO_PROXY), connectTimeout = 1000, readTimeout = 500).also { opened = true }
            })
            assertTrue(opened, "Expected a timeout during the copy, after receiving headers")
            assertTrue(logged.single().contains("SocketTimeoutException"))
            assertNoFiles()
            assertNotNull(download.path { packA.inputStream() })
        } finally {
            release.countDown()
            server.stop(0)
        }
    }

    @Test
    fun `keeps going when the download fails`() {
        val data = "failing resource pack".toByteArray()
        val download = ResourcePackDownload(data.size.toLong(), sha512(data))

        assertNull(download.path { throw IllegalStateException("offline") })
    }

    @Test
    fun `cancellation interruptions and errors propagate after cleanup`() {
        val download = ResourcePackDownload(packA.size.toLong(), sha512(packA))
        val cancelled = object : ByteArrayInputStream(packA) {
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int = throw CancellationException()
            override fun close() = throw IOException("also failed to close")
        }

        assertFailsWith<CancellationException> { download.path { cancelled } }
        assertFailsWith<InterruptedIOException> { download.path { throw InterruptedIOException() } }
        assertFailsWith<InterruptedException> { download.path { throw InterruptedException() } }
        assertFailsWith<AssertionError> { download.path { throw AssertionError() } }
        assertNoFiles()
    }

    @Test
    fun `warns once per distinct failure and still retries`() {
        val data = "missing resource pack".toByteArray()
        val logged = mutableListOf<Pair<LogLevels, String>>()
        val download = ResourcePackDownload(data.size.toLong(), sha512(data), log = { level, message -> logged += level to message })
        var downloads = 0

        repeat(3) { assertNull(download.path { downloads++; throw FileNotFoundException("https://example.invalid/pack.zip") }) }
        assertNull(download.path { downloads++; throw IllegalStateException("offline") })

        assertEquals(4, downloads)
        val failed = "Failed to download asset, the game runs without it and tries again at the next start, join or pack reload (F3+T):"
        val notFound = "$failed java.io.FileNotFoundException: https://example.invalid/pack.zip"
        assertEquals(listOf(LogLevels.WARN to notFound, LogLevels.VERBOSE to notFound, LogLevels.VERBOSE to notFound, LogLevels.WARN to "$failed java.lang.IllegalStateException: offline"), logged)
        assertNotNull(download.path { ByteArrayInputStream(data) })
    }
}
