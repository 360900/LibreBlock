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

import de.bixilon.kutil.array.ByteArrayUtil.toHex
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.libreblock.assets.util.AssetsOptions
import org.libreblock.assets.util.FileAssetsTypes
import org.libreblock.assets.util.HashTypes
import org.libreblock.assets.util.PathUtil
import org.libreblock.terminal.RunConfiguration
import org.libreblock.util.logging.LogLevels
import java.io.ByteArrayInputStream
import java.io.FileNotFoundException
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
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
    fun `keeps going when the download fails`() {
        val data = "failing resource pack".toByteArray()
        val download = ResourcePackDownload(data.size.toLong(), sha512(data))

        assertNull(download.path { throw IllegalStateException("offline") })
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
        val notFound = "Failed to download asset: java.io.FileNotFoundException: https://example.invalid/pack.zip"
        assertEquals(listOf(LogLevels.WARN to notFound, LogLevels.VERBOSE to notFound, LogLevels.VERBOSE to notFound, LogLevels.WARN to "Failed to download asset: java.lang.IllegalStateException: offline"), logged)
        assertNotNull(download.path { ByteArrayInputStream(data) })
    }
}
