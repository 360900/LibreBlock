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

package org.libreblock.assets.util

import de.bixilon.kutil.array.ByteArrayUtil.toHex
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class FileAssetsDownloadTest {
    private lateinit var previousPath: Path
    private lateinit var root: Path

    @BeforeEach
    fun setup() {
        previousPath = AssetsOptions.path
        root = Files.createTempDirectory("libreblock-assets-download")
        AssetsOptions.path = root
    }

    @AfterEach
    fun teardown() {
        AssetsOptions.path = previousPath
        root.toFile().deleteRecursively()
    }

    private fun sha1(data: ByteArray) = HashTypes.SHA1.createDigest().digest(data).toHex()

    /** Runs [count] callers at once and returns their errors. */
    private fun concurrently(count: Int, task: () -> Unit): List<Throwable> {
        val pool = Executors.newFixedThreadPool(count)
        val start = CountDownLatch(1)
        val futures = List(count) { pool.submit { start.await(); task() } }
        start.countDown()
        val errors = futures.mapNotNull { runCatching { it.get(30, TimeUnit.SECONDS) }.exceptionOrNull() }
        pool.shutdown()
        return errors
    }

    @Test
    fun `concurrent requests for one asset share one download`() {
        val data = ByteArray(1 shl 16) { (it * 31).toByte() }
        val hash = sha1(data)
        val opened = AtomicInteger()
        val release = CountDownLatch(1)
        val open = {
            opened.incrementAndGet()
            release.await(30, TimeUnit.SECONDS)
            ByteArrayInputStream(data) as InputStream
        }
        val threads = CopyOnWriteArrayList<Thread>()
        val pool = Executors.newFixedThreadPool(8) { task -> Thread(task).also { threads += it } }
        val futures = List(8) { pool.submit { FileAssetsUtil.download(hash, FileAssetsTypes.GAME, open = open) } }
        val end = System.nanoTime() + 20_000_000_000L
        // one downloads, the others wait for it
        while (opened.get() == 0 || threads.count { it.state == Thread.State.WAITING } < 7) {
            check(System.nanoTime() < end) { "Timed out: ${threads.map { it.state }}" }
            Thread.sleep(1)
        }
        release.countDown()
        futures.forEach { it.get(30, TimeUnit.SECONDS) }
        pool.shutdown()

        assertEquals(1, opened.get())
        assertContentEquals(data, FileAssetsUtil.read(hash, FileAssetsTypes.GAME))
    }

    @Test
    fun `a stored asset is not downloaded again`() {
        val data = "stored".toByteArray()
        val hash = sha1(data)
        FileAssetsUtil.download(hash, FileAssetsTypes.GAME) { ByteArrayInputStream(data) }
        FileAssetsUtil.download(hash, FileAssetsTypes.GAME) { throw IllegalStateException("downloaded twice") }
        assertContentEquals(data, FileAssetsUtil.read(hash, FileAssetsTypes.GAME))
    }

    @Test
    fun `a failed download fails every waiting caller and can be retried`() {
        val data = "retry".toByteArray()
        val hash = sha1(data)
        val errors = concurrently(4) { FileAssetsUtil.download(hash, FileAssetsTypes.GAME) { Thread.sleep(20); throw IOException("offline") } }
        assertEquals(4, errors.size)
        FileAssetsUtil.download(hash, FileAssetsTypes.GAME) { ByteArrayInputStream(data) }
        assertContentEquals(data, FileAssetsUtil.read(hash, FileAssetsTypes.GAME))
    }

    @Test
    fun `a download with the wrong hash is rejected`() {
        val hash = sha1("expected".toByteArray())
        val other = "other".toByteArray()
        assertFailsWith<IOException> { FileAssetsUtil.download(hash, FileAssetsTypes.GAME) { ByteArrayInputStream(other) } }
        assertTrue(!Files.exists(PathUtil.getAssetsPath(hash, FileAssetsTypes.GAME)))
        assertTrue(!Files.exists(PathUtil.getAssetsPath(sha1(other), FileAssetsTypes.GAME)))
    }

    @Test
    fun `concurrent saves of one file do not collide`() {
        val data = ByteArray(1 shl 16) { (it * 7).toByte() }
        repeat(20) {
            val errors = concurrently(8) { FileAssetsUtil.save(ByteArrayInputStream(data), FileAssetsTypes.GAME, hash = HashTypes.SHA1) }
            assertEquals(emptyList(), errors)
            PathUtil.getAssetsPath(sha1(data), FileAssetsTypes.GAME).toFile().delete()
        }
    }
}
