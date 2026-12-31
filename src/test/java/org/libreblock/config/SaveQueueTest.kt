/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.config

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import org.libreblock.client.server.ServerData
import org.libreblock.client.server.ServerList
import org.libreblock.config.options.GameOptions
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugEntryOptions
import org.libreblock.test.FailingDisk
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SaveQueueTest {
    private val previous = SaveQueue.instance

    @AfterEach
    fun restore() {
        SaveQueue.instance = previous
    }

    /** A disk that takes a file only once [ready] is counted down. */
    private class SlowDisk : KeptFiles.Disk() {
        val asked = CountDownLatch(1)
        val ready = CountDownLatch(1)

        override fun force(file: Path, channel: FileChannel) {
            asked.countDown()
            assertTrue(ready.await(30, TimeUnit.SECONDS))
            super.force(file, channel)
        }
    }

    private fun <T> KeptFiles.Disk.use(action: () -> T): T {
        val before = KeptFiles.disk
        KeptFiles.disk = this
        try {
            return action()
        } finally {
            KeptFiles.disk = before
        }
    }

    @Test
    fun `the settings are on the disk before they replace the old ones`(@TempDir dir: Path) {
        FailingDisk(dir).use { disk ->
            fun check(file: String, action: () -> Unit) {
                disk.forced.clear()
                action()
                val size = Files.size(dir.resolve(file))
                assertEquals(listOf("force $size of $file", "move to $file", "folder"), disk.forced)
            }
            check("options.txt") { GameOptions(dir.resolve("options.txt")).save() }
            check("servers.dat") { ServerList(dir).apply { add(ServerData("A", "a.example"), false) }.save() }
            check("debug-profile.json") { DebugEntryOptions(dir.resolve("debug-profile.json").toFile()).save() }
        }
    }

    @Test
    fun `a slow disk holds nobody who saves or reads`(@TempDir dir: Path) {
        val file = dir.resolve("options.txt")
        GameOptions(file).apply { fov.set(70) }.save()
        val old = Files.readString(file)
        val queue = SaveQueue().start()
        SaveQueue.instance = queue
        val disk = SlowDisk()
        disk.use {
            try {
                val options = GameOptions(file).apply { load() }
                options.fov.set(80)
                assertTrue(options.save())
                assertTrue(disk.asked.await(10, TimeUnit.SECONDS))
                options.fov.set(90) // while the disk works on the one before
                assertTrue(options.save())
                assertEquals(90, GameOptions(file).apply { load() }.fov.value)

                val list = ServerList(dir).apply { load(); add(ServerData("A", "a.example"), false) }
                list.save()
                ServerList(dir).apply { load(); add(ServerData("B", "b.example"), false) }.save()
                list.add(ServerData("C", "c.example"), false)
                list.save()
                assertEquals(setOf("A", "B", "C"), ServerList(dir).apply { load() }.visible.map { it.name }.toSet())

                assertEquals(old, Files.readString(file))
                assertFalse(Files.exists(dir.resolve(ServerList.FILE)))
                assertFalse(queue.flush(50))
            } finally {
                disk.ready.countDown()
            }
            queue.stop()
        }
        SaveQueue.instance = previous
        assertEquals(90, GameOptions(file).apply { load() }.fov.value)
        assertEquals(setOf("A", "B", "C"), ServerList(dir).apply { load() }.visible.map { it.name }.toSet())
    }

    @Test
    fun `a failed save is told, stays readable and is tried again at the end`(@TempDir dir: Path) {
        val file = dir.resolve("file")
        val queue = SaveQueue().start()
        val reported = CompletableFuture<Throwable?>()
        var broken = true
        queue.save(file, byteArrayOf(1), reported::complete) { if (broken) throw IOException("full") else Files.write(file, byteArrayOf(1)) }
        assertTrue(queue.flush(10_000))
        assertEquals("full", reported.get(10, TimeUnit.SECONDS)?.message)
        assertEquals(listOf<Byte>(1), queue.read(file).toList())
        broken = false
        queue.stop()
        assertEquals(listOf<Byte>(1), Files.readAllBytes(file).toList())

        queue.save(file, byteArrayOf(2)) // after the end nothing is left waiting
        assertEquals(listOf<Byte>(2), Files.readAllBytes(file).toList())
    }

    @Test
    fun `the end waits for a stuck disk only so long`(@TempDir dir: Path) {
        val queue = SaveQueue().start()
        val stuck = CountDownLatch(1)
        queue.save(dir.resolve("file"), ByteArray(1)) { stuck.await() }
        try {
            val start = System.nanoTime()
            queue.stop(200)
            assertTrue(System.nanoTime() - start in 150_000_000L..10_000_000_000L)
        } finally {
            stuck.countDown()
            queue.stop()
        }
    }

    @Test
    fun `a direct save is never replaced by an older one that waits`(@TempDir dir: Path) {
        val file = dir.resolve("file")
        val queue = SaveQueue().start()
        val paused = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val released = CompletableFuture<Boolean>()
        try {
            // Pause between saves, after the preceding write has released its lock.
            queue.save(file, ByteArray(0), done = {
                paused.countDown()
                released.complete(resume.await(5, TimeUnit.SECONDS))
            })
            assertTrue(paused.await(10, TimeUnit.SECONDS))
            queue.save(file, byteArrayOf(1))
            assertEquals(listOf<Byte>(1), queue.waiting(file)?.toList())
            queue.now(file) { KeptFiles.replace(file, byteArrayOf(2)) }
        } finally {
            resume.countDown()
            queue.stop()
        }
        assertTrue(released.get(10, TimeUnit.SECONDS), "The direct save waited for the paused worker")
        assertEquals(listOf<Byte>(2), Files.readAllBytes(file).toList())
    }

    @Test
    fun `a save that comes while a direct one is written is not lost`(@TempDir dir: Path) {
        val file = dir.resolve("file")
        val queue = SaveQueue().start()
        queue.now(file) {
            queue.save(file, byteArrayOf(2))
            KeptFiles.replace(file, byteArrayOf(1))
        }
        queue.stop()
        assertEquals(listOf<Byte>(2), Files.readAllBytes(file).toList())
    }

    @Test
    fun `nothing is left only once the end of the last save is told`(@TempDir dir: Path) {
        val queue = SaveQueue().start()
        val told = CountDownLatch(1)
        val resume = CountDownLatch(1)
        queue.save(dir.resolve("file"), byteArrayOf(1), done = {
            told.countDown()
            resume.await(30, TimeUnit.SECONDS)
        })
        assertTrue(told.await(30, TimeUnit.SECONDS))
        assertFalse(queue.flush(50))
        resume.countDown()
        assertTrue(queue.flush())
        queue.stop()
    }

    @Test
    fun `without the client a save is done when it returns`(@TempDir dir: Path) {
        val file = dir.resolve("file")
        SaveQueue().save(file, byteArrayOf(3))
        assertEquals(listOf<Byte>(3), Files.readAllBytes(file).toList())
        assertThrows<IOException> { SaveQueue().save(file, ByteArray(1)) { throw IOException("full") } }
    }
}
