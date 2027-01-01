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

package org.libreblock.singleplayer

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.libreblock.assets.pack.SymlinkAllowList
import org.libreblock.config.KeptFiles
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import java.awt.image.BufferedImage
import java.io.DataOutputStream
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.time.LocalDateTime
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPOutputStream
import java.util.zip.ZipFile
import javax.imageio.ImageIO
import kotlin.io.path.div
import kotlin.random.Random
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Spec ui/world-list statements 2, 3, 31, 35, 36, 38, 41 step 10 and 43 to 50. */
class WorldFilesTest {
    private val root = Files.createTempDirectory("libreblock-world-files").toRealPath()
    private val directory = Files.createDirectories(root / "worlds" / "My.World")
    private val save = Files.createDirectories(directory / "world")
    private val backups = root / "backups"
    private val time = LocalDateTime.of(2026, 12, 12, 9, 5, 7)

    @AfterEach
    fun teardown() {
        save.toFile().setWritable(true)
        root.toFile().deleteRecursively()
    }

    private fun level(data: Map<String, Any> = mapOf("version" to 19133, "LevelName" to "Base"), file: Path = save / WorldFiles.LEVEL): Path {
        val buffer = OutByteBuffer()
        buffer.writeNBT(mapOf("Data" to data), false, true)
        GZIPOutputStream(Files.newOutputStream(file)).use { it.write(buffer.toArray()) }
        return file
    }

    private fun saved(file: String, data: Map<String, Any>) {
        val buffer = OutByteBuffer()
        buffer.writeNBT(mapOf("data" to data), false, true)
        GZIPOutputStream(Files.newOutputStream(save / file)).use { it.write(buffer.toArray()) }
    }

    private fun worldGen(seed: Long) = mapOf("seed" to seed, "dimensions" to mapOf("minecraft:overworld" to mapOf("type" to "minecraft:overworld", "generator" to mapOf("type" to "minecraft:noise"))))

    private fun name(file: Path = save / WorldFiles.LEVEL) = (WorldFiles.read(file)["Data"] as Map<*, *>)["LevelName"]

    private fun summary(allowList: SymlinkAllowList = SymlinkAllowList.NONE) = WorldFiles.summary(null, "My.World", directory, save, allowList)

    @Test
    fun `reads a world summary`() {
        level(mapOf("version" to 19133, "LevelName" to "Base", "LastPlayed" to 42L, "DataVersion" to 5136))
        val summary = assertNotNull(summary())
        assertEquals(WorldSummary.Kind.NORMAL, summary.kind)
        assertEquals("Base", summary.displayName)
        assertEquals(42L, summary.lastPlayed)
        assertFalse(summary.locked)
    }

    @Test
    fun `a store world shows the store's allow commands flag`() {
        level(mapOf("version" to 19133, "allowCommands" to 0.toByte()))
        assertFalse(assertNotNull(summary()).allowCommands)
        assertTrue(assertNotNull(WorldFiles.summary(SingleplayerWorld(allowCommands = true), "My.World", directory, save, SymlinkAllowList.NONE)).allowCommands)
    }

    @Test
    fun `folders without level data are not candidates`() {
        assertNull(summary())
        Files.createSymbolicLink(save / WorldFiles.LEVEL, root / "missing")
        assertNull(summary())
    }

    @Test
    fun `a dangling level dat link with an old file is a broken entry`() {
        Files.createSymbolicLink(save / WorldFiles.LEVEL, root / "missing")
        level(file = save / WorldFiles.LEVEL_OLD)
        val summary = assertNotNull(summary())
        assertEquals(WorldSummary.Kind.BROKEN, summary.kind)
        assertEquals(Files.getLastModifiedTime(save / WorldFiles.LEVEL_OLD).toMillis(), summary.lastPlayed)
    }

    @Test
    fun `unreadable level data and unknown storage versions are broken entries`() {
        Files.writeString(save / WorldFiles.LEVEL, "not gzip")
        assertEquals(WorldSummary.Kind.BROKEN, summary()?.kind)
        level(mapOf("LevelName" to "x"))
        assertEquals(WorldSummary.Kind.BROKEN, summary()?.kind)
        assertEquals("My.World", summary()?.displayName)
    }

    @Test
    fun `damage inside the player and world generation compounds does not break the summary`() {
        val buffer = OutByteBuffer()
        buffer.writeNBT(mapOf("Data" to mapOf("version" to 19133, "LevelName" to "Base", "Player" to mapOf("a" to "DAMAGE"), "WorldGenSettings" to mapOf("b" to "DAMAGE"))), false, true)
        val bytes = buffer.toArray()
        val damage = "DAMAGE".toByteArray()
        for (index in 0..bytes.size - damage.size) {
            if (bytes.copyOfRange(index, index + damage.size).contentEquals(damage)) bytes[index] = 0xFF.toByte()
        }
        GZIPOutputStream(Files.newOutputStream(save / WorldFiles.LEVEL)).use { it.write(bytes) }
        assertFailsWith<IOException> { WorldFiles.read(save / WorldFiles.LEVEL) }
        val summary = assertNotNull(summary())
        assertEquals(WorldSummary.Kind.NORMAL, summary.kind)
        assertEquals("Base", summary.displayName)
    }

    /** A level.dat whose skipped `Data` → `Player` compound holds a list nested [lists] deep. */
    private fun nestedPlayer(lists: Int) {
        DataOutputStream(GZIPOutputStream(Files.newOutputStream(save / WorldFiles.LEVEL))).use { out ->
            out.writeByte(10); out.writeUTF("")
            out.writeByte(10); out.writeUTF("Data")
            out.writeByte(8); out.writeUTF("LevelName"); out.writeUTF("Base")
            out.writeByte(3); out.writeUTF("version"); out.writeInt(19133)
            out.writeByte(10); out.writeUTF("Player")
            out.writeByte(9); out.writeUTF("l")
            repeat(lists - 1) { out.writeByte(9); out.writeInt(1) }
            out.writeByte(0); out.writeInt(0)
            out.writeByte(0)
            out.writeByte(0)
            out.writeByte(0)
        }
    }

    @Test
    fun `lists nested past the depth limit inside a skipped compound break the summary instead of the stack`() {
        nestedPlayer(100_000)
        assertEquals(WorldSummary.Kind.BROKEN, assertNotNull(summary()).kind)
        nestedPlayer(WorldFiles.READ_DEPTH - 3)
        assertEquals(WorldSummary.Kind.NORMAL, assertNotNull(summary()).kind)
        nestedPlayer(WorldFiles.READ_DEPTH - 2)
        assertEquals(WorldSummary.Kind.BROKEN, assertNotNull(summary()).kind)
    }

    /** A level.dat whose skipped `Data` → `Player` compound holds a list of end tags claiming [count] entries. */
    private fun endListPlayer(count: Int) {
        DataOutputStream(GZIPOutputStream(Files.newOutputStream(save / WorldFiles.LEVEL))).use { out ->
            out.writeByte(10); out.writeUTF("")
            out.writeByte(10); out.writeUTF("Data")
            out.writeByte(8); out.writeUTF("LevelName"); out.writeUTF("Base")
            out.writeByte(3); out.writeUTF("version"); out.writeInt(19133)
            out.writeByte(10); out.writeUTF("Player")
            out.writeByte(9); out.writeUTF("l"); out.writeByte(0); out.writeInt(count)
            out.writeByte(0)
            out.writeByte(0)
            out.writeByte(0)
        }
    }

    @Test
    fun `a list of end tags with entries inside a skipped compound breaks the summary`() {
        endListPlayer(Int.MAX_VALUE)
        assertEquals(WorldSummary.Kind.BROKEN, assertNotNull(summary()).kind)
        endListPlayer(1)
        assertEquals(WorldSummary.Kind.BROKEN, assertNotNull(summary()).kind)
        endListPlayer(-1)
        assertEquals(WorldSummary.Kind.BROKEN, assertNotNull(summary()).kind)
        endListPlayer(0)
        assertEquals(WorldSummary.Kind.NORMAL, assertNotNull(summary()).kind)
    }

    @Test
    fun `a level dat link the allow list rejects is a link entry`() {
        val target = level(file = root / "outside.dat")
        Files.createSymbolicLink(save / WorldFiles.LEVEL, target)
        assertEquals(WorldSummary.Kind.LINK, summary()?.kind)
        assertEquals(-1L, summary()?.lastPlayed)
        assertEquals(WorldSummary.Kind.NORMAL, summary(SymlinkAllowList.parse(listOf(root.toString())))?.kind)
    }

    @Test
    fun `a world locked by this process is listed as locked`() {
        level()
        WorldLock.acquire(directory).use {
            val summary = assertNotNull(summary())
            assertTrue(summary.locked)
            assertEquals(WorldSummary.State.LOCKED, summary.state)
        }
        val unlocked = assertNotNull(summary())
        assertFalse(unlocked.locked)
        assertEquals(WorldSummary.State.NORMAL, unlocked.state)
    }

    @Test
    fun `a world whose save lock is held by this process is listed as locked`() {
        level()
        WorldLock.acquireSession(save).use {
            val summary = assertNotNull(summary())
            assertTrue(summary.locked)
            assertEquals(WorldSummary.State.LOCKED, summary.state)
        }
        assertFalse(assertNotNull(summary()).locked)
    }

    @Test
    fun `the lock probe of a missing file is not locked`() {
        assertEquals(false, WorldFiles.probe(save / WorldFiles.SESSION_LOCK))
    }

    @Test
    fun `saving trims the name`() {
        level()
        assertEquals(WorldFiles.NameResult.WRITTEN, WorldFiles.writeName(save, "  New  "))
        assertEquals("New", name())
        assertEquals("Base", name(save / WorldFiles.LEVEL_OLD))
        assertEquals(listOf("level.dat", "level.dat_old"), Files.list(save).use { it.map { file -> file.fileName.toString() }.sorted().toList() })
    }

    @Test
    fun `blank names are written empty, a no-break space is kept`() {
        level()
        WorldFiles.writeName(save, "   ")
        assertEquals("", name())
        WorldFiles.writeName(save, " ")
        assertEquals(" ", name())
    }

    @Test
    fun `a read-only folder ignores the write`() {
        val file = level()
        val before = Files.readAllBytes(file)
        save.toFile().setWritable(false)
        assertEquals(WorldFiles.NameResult.IGNORED, WorldFiles.writeName(save, "New"))
        assertContentEquals(before, Files.readAllBytes(file))
    }

    @Test
    fun `a failing final rename moves the old file back and leaves the temporary file`() {
        level()
        var attempts = 0
        val steps = object : WorldFiles.FileSteps() {
            override fun move(from: Path, to: Path) {
                if (from.fileName.toString().matches(Regex("level\\d+\\.dat"))) {
                    attempts++
                    throw IOException("busy")
                }
                super.move(from, to)
            }
        }
        val data = WorldFiles.read(save / WorldFiles.LEVEL)
        assertFalse(WorldFiles.replace(save, data + ("x" to 1), steps))
        assertEquals(10, attempts)
        assertEquals("Base", name())
        assertFalse(Files.exists(save / WorldFiles.LEVEL_OLD))
        assertEquals(1, Files.list(save).use { it.filter { file -> file.fileName.toString().matches(Regex("level\\d+\\.dat")) }.count() })
    }

    @Test
    fun `unreadable level data is an access failure and nothing is written`() {
        Files.writeString(save / WorldFiles.LEVEL, "bad")
        assertEquals(WorldFiles.NameResult.ACCESS_FAILURE, WorldFiles.writeName(save, "New"))
        assertEquals("bad", Files.readString(save / WorldFiles.LEVEL))
        assertEquals(1L, Files.list(save).use { it.count() })
    }

    @Test
    fun `delete walks depth first and removes the root lock last`() {
        Files.createDirectories(directory / "region")
        Files.writeString(directory / "region" / "session.lock", "")
        Files.writeString(directory / WorldLock.FILE, "")
        val removed = ArrayList<String>()
        var releasedAt = -1
        assertTrue(WorldFiles.delete(directory, WorldLock.FILE, { releasedAt = removed.size }, remove = { removed.add(directory.relativize(it).toString()); Files.deleteIfExists(it) }))
        assertTrue(removed.indexOf("region/session.lock") < removed.indexOf("region"))
        assertEquals(listOf(WorldLock.FILE, ""), removed.takeLast(2))
        assertEquals(removed.size - 2, releasedAt)
        assertFalse(Files.exists(directory))
    }

    @Test
    fun `delete retries whole passes 500 ms apart`() {
        Files.writeString(directory / "a", "")
        var failures = 0
        val waits = ArrayList<Long>()
        assertTrue(WorldFiles.delete(directory, WorldLock.FILE, {}, { waits.add(it) }) {
            if (it.fileName.toString() == "a" && failures < 4) {
                failures++
                throw IOException("busy")
            }
            Files.deleteIfExists(it)
        })
        assertEquals(listOf(500L, 500L, 500L, 500L), waits)
        assertFalse(Files.exists(directory))
        assertFalse(WorldFiles.delete(Files.createDirectories(directory), WorldLock.FILE, {}, {}) { throw IOException("busy") })
    }

    @Test
    fun `delete shares one retry budget across content and the final marker unlink`() {
        val session = WorldLock.acquireSession(save)
        level()
        var contentFailures = 0
        var markerFailures = 0
        var releases = 0
        val waits = ArrayList<Long>()
        assertTrue(WorldFiles.delete(save, WorldFiles.SESSION_LOCK, {
            releases++
            session.close()
        }, { waits.add(it) }) { path ->
            if (path == save / WorldFiles.LEVEL && contentFailures < 3) {
                contentFailures++
                throw IOException("busy")
            }
            if (path == save / WorldFiles.SESSION_LOCK && markerFailures < 1) {
                markerFailures++
                throw IOException("busy")
            }
            Files.deleteIfExists(path)
        })
        // ui/world-list 31: four failures total, four 500 ms waits, then success.
        assertEquals(3, contentFailures)
        assertEquals(1, markerFailures)
        assertEquals(1, releases)
        assertEquals(listOf(500L, 500L, 500L, 500L), waits)
        assertFalse(Files.exists(save))
    }

    @Test
    fun `delete fails terminally on the fifth shared failure at the final marker unlink`() {
        val session = WorldLock.acquireSession(save)
        level()
        var contentFailures = 0
        var markerFailures = 0
        var releases = 0
        val waits = ArrayList<Long>()
        assertFalse(WorldFiles.delete(save, WorldFiles.SESSION_LOCK, {
            releases++
            session.close()
        }, { waits.add(it) }) { path ->
            if (path == save / WorldFiles.LEVEL && contentFailures < 4) {
                contentFailures++
                throw IOException("busy")
            }
            if (path == save / WorldFiles.SESSION_LOCK && markerFailures < 1) {
                markerFailures++
                throw IOException("busy")
            }
            Files.deleteIfExists(path)
        })
        // ui/world-list 31: the fifth failure is terminal, with exactly four 500 ms waits and no retry into the next phase.
        assertEquals(4, contentFailures)
        assertEquals(1, markerFailures)
        assertEquals(1, releases)
        assertEquals(listOf(500L, 500L, 500L, 500L), waits)
        assertTrue(Files.exists(save / WorldFiles.SESSION_LOCK))
        assertEquals("\u2603", Files.readString(save / WorldFiles.SESSION_LOCK))
        assertTrue(Files.isDirectory(save))
    }

    @Test
    fun `delete fails terminally on the fifth shared failure at the final directory unlink`() {
        val session = WorldLock.acquireSession(save)
        level()
        var contentFailures = 0
        var markerFailures = 0
        var directoryFailures = 0
        val waits = ArrayList<Long>()
        assertFalse(WorldFiles.delete(save, WorldFiles.SESSION_LOCK, session::close, { waits.add(it) }) { path ->
            if (path == save / WorldFiles.LEVEL && contentFailures < 3) {
                contentFailures++
                throw IOException("busy")
            }
            if (path == save / WorldFiles.SESSION_LOCK && markerFailures < 1) {
                markerFailures++
                throw IOException("busy")
            }
            if (path == save && directoryFailures < 1) {
                directoryFailures++
                throw IOException("busy")
            }
            Files.deleteIfExists(path)
        })
        // ui/world-list 31: three content, one marker and one directory failure; the fifth is terminal with exactly four waits.
        assertEquals(3, contentFailures)
        assertEquals(1, markerFailures)
        assertEquals(1, directoryFailures)
        assertEquals(listOf(500L, 500L, 500L, 500L), waits)
        assertTrue(Files.isDirectory(save))
        assertFalse(Files.exists(save / WorldFiles.SESSION_LOCK))
    }

    @Test
    fun `delete aborts intact when the released marker alone is held exclusively`() {
        val session = WorldLock.acquireSession(save)
        val holder = java.nio.channels.FileChannel.open(session.path, java.nio.file.StandardOpenOption.WRITE)
        var held: java.nio.channels.FileLock? = null
        val waits = ArrayList<Long>()
        try {
            assertFalse(WorldFiles.delete(save, WorldFiles.SESSION_LOCK, {
                session.close()
                held = assertNotNull(holder.tryLock())
            }, { waits.add(it) }) { path ->
                Files.deleteIfExists(path)
            })
            assertTrue(waits.isEmpty())
            assertTrue(Files.exists(save))
            assertEquals("\u2603", Files.readString(session.path))
            assertTrue(held!!.isValid)
        } finally {
            holder.close()
        }
    }

    @Test
    fun `delete keeps fresh contents and a recreated session lock after release`() {
        val session = WorldLock.acquireSession(save)
        var failed = false
        val waits = ArrayList<Long>()
        assertFalse(WorldFiles.delete(save, WorldFiles.SESSION_LOCK, session::close, { delay ->
            waits.add(delay)
            Files.writeString(save / WorldFiles.SESSION_LOCK, "\u2603")
            Files.writeString(save / WorldFiles.LEVEL, "fresh save")
        }) { path ->
            if (path == save && !failed) {
                failed = true
                throw IOException("busy")
            }
            Files.deleteIfExists(path)
        })
        assertEquals(listOf(500L), waits)
        assertEquals("\u2603", Files.readString(save / WorldFiles.SESSION_LOCK))
        assertEquals("fresh save", Files.readString(save / WorldFiles.LEVEL))
        assertFalse(WorldLock.held(session.path))
    }

    @Test
    fun `delete does not remove a replacement lock after release`() {
        val session = WorldLock.acquireSession(save)
        val waits = ArrayList<Long>()
        assertFalse(WorldFiles.delete(save, WorldFiles.SESSION_LOCK, session::close, { delay ->
            waits.add(delay)
            Files.writeString(save / WorldFiles.SESSION_LOCK, "\u2603")
        }) { path ->
            if (path == save) throw IOException("busy")
            Files.deleteIfExists(path)
        })
        assertEquals(listOf(500L), waits)
        assertEquals("\u2603", Files.readString(save / WorldFiles.SESSION_LOCK))
        assertFalse(WorldLock.held(session.path))
    }

    @Test
    fun `delete refuses to unlink a lock another process takes before release returns`() {
        val session = WorldLock.acquireSession(save)
        val fresh = Files.createDirectories(save / "region") / "data"
        var channel: java.nio.channels.FileChannel? = null
        var held: java.nio.channels.FileLock? = null
        try {
            val waits = ArrayList<Long>()
            assertFalse(WorldFiles.delete(save, WorldFiles.SESSION_LOCK, {
                session.close()
                channel = java.nio.channels.FileChannel.open(session.path, java.nio.file.StandardOpenOption.WRITE)
                held = assertNotNull(channel!!.tryLock())
                Files.createDirectories(fresh.parent)
                Files.writeString(fresh, "new data")
            }, { waits.add(it) }) { path ->
                Files.deleteIfExists(path)
            })
            assertTrue(waits.isEmpty())
            assertTrue(Files.exists(session.path))
            assertEquals("new data", Files.readString(fresh))
            assertTrue(held!!.isValid)
            assertFalse(WorldLock.held(session.path))
        } finally {
            channel?.close()
        }
    }

    @Test
    fun `delete does not unlink a replacement directory's lock after release`() {
        val session = WorldLock.acquireSession(save)
        val moved = root / "old-save"
        val waits = ArrayList<Long>()
        assertFalse(WorldFiles.delete(save, WorldFiles.SESSION_LOCK, {
            session.close()
            Files.move(save, moved)
            Files.createDirectories(save)
            Files.writeString(save / WorldFiles.SESSION_LOCK, "\u2603")
            Files.writeString(save / WorldFiles.LEVEL, "replacement save")
        }, { waits.add(it) }) { path ->
            Files.deleteIfExists(path)
        })
        assertTrue(waits.isEmpty())
        assertFalse(Files.isSymbolicLink(save / WorldFiles.SESSION_LOCK))
        assertEquals("\u2603", Files.readString(save / WorldFiles.SESSION_LOCK))
        assertEquals("replacement save", Files.readString(save / WorldFiles.LEVEL))
        assertFalse(WorldLock.held(session.path))
    }

    @Test
    fun `delete retries the final marker unlink while it stays unchanged and alone`() {
        val session = WorldLock.acquireSession(save)
        val removed = ArrayList<Path>()
        val waits = ArrayList<Long>()
        var releases = 0
        var failed = false
        assertTrue(WorldFiles.delete(save, WorldFiles.SESSION_LOCK, {
            releases++
            session.close()
        }, { waits.add(it) }) { path ->
            if (path == session.path && !failed) {
                failed = true
                throw IOException("busy")
            }
            removed.add(path)
            Files.deleteIfExists(path)
        })
        assertEquals(listOf(500L), waits)
        assertEquals(1, releases)
        assertEquals(listOf(session.path, save), removed)
        assertFalse(Files.exists(save))
    }

    @Test
    fun `delete does not follow a lock replaced by a symlink after release`() {
        val session = WorldLock.acquireSession(save)
        val target = Files.writeString(root / "target", "outside")
        val waits = ArrayList<Long>()
        assertFalse(WorldFiles.delete(save, WorldFiles.SESSION_LOCK, {
            session.close()
            Files.delete(session.path)
            Files.createSymbolicLink(session.path, target)
        }, { waits.add(it) }) { path ->
            Files.deleteIfExists(path)
        })
        assertTrue(waits.isEmpty())
        assertTrue(Files.isSymbolicLink(session.path))
        assertEquals("outside", Files.readString(target))
        assertFalse(WorldLock.held(session.path))
    }

    @Test
    fun `delete retries the final directory unlink only while the folder stays empty`() {
        val session = WorldLock.acquireSession(save)
        val removed = ArrayList<Path>()
        val waits = ArrayList<Long>()
        var releases = 0
        var failures = 0
        assertTrue(WorldFiles.delete(save, WorldFiles.SESSION_LOCK, {
            releases++
            session.close()
        }, { waits.add(it) }) { path ->
            removed.add(path)
            if (path == save && failures < 4) {
                failures++
                throw IOException("busy")
            }
            Files.deleteIfExists(path)
        })
        assertEquals(listOf(500L, 500L, 500L, 500L), waits)
        assertEquals(1, releases)
        assertEquals(1, removed.count { it == session.path })
        assertEquals(5, removed.count { it == save })
        assertEquals(session.path, removed.first())
        assertFalse(Files.exists(save))
    }

    @Test
    fun `delete never revisits the tree when another client takes the lock during a retry`() {
        Files.delete(save)
        val client = WorldLock.acquire(directory)
        val properties = directory / "server.properties"
        var holder: WorldLock? = null
        var releases = 0
        val removed = ArrayList<Path>()
        try {
            assertFalse(WorldFiles.delete(directory, WorldLock.FILE, {
                releases++
                client.close()
            }, { delay ->
                assertEquals(500L, delay)
                holder = WorldLock.acquire(directory)
                Files.writeString(properties, "new settings")
            }) { path ->
                removed.add(path)
                if (path == directory) throw IOException("busy")
                Files.delete(path)
            })
            assertEquals(listOf(client.path, directory), removed)
            assertEquals("new settings", Files.readString(properties))
            assertTrue(Files.exists(client.path))
            assertTrue(WorldLock.held(client.path))
            assertEquals(1, releases)
        } finally {
            holder?.close()
        }
    }

    @Test
    fun `the enclosing pass never tries to remove a new save even before it is locked`() {
        Files.delete(save)
        val client = WorldLock.acquire(directory)
        val log = Files.writeString(directory / "log", "busy")
        assertFalse(WorldFiles.delete(directory, WorldLock.FILE, client::close, {
            assertTrue(client.isHeld)
            Files.createDirectory(save)
        }) {
            assertFalse(it.startsWith(save))
            if (it == log && !Files.exists(save)) throw IOException("busy")
            Files.delete(it)
        })
        assertTrue(Files.isDirectory(save))
        assertFalse(client.isHeld)
    }

    @Test
    fun `delete releases once when a locked pass exhausts retries or the wait is interrupted`() {
        val entry = Files.writeString(save / WorldFiles.LEVEL, "save data")
        var releases = 0
        val waits = ArrayList<Long>()
        val session = WorldLock.acquireSession(save)
        assertFalse(WorldFiles.delete(save, WorldFiles.SESSION_LOCK, {
            releases++
            session.close()
        }, { delay ->
            assertTrue(session.isHeld)
            waits.add(delay)
        }) {
            assertEquals(entry, it)
            throw IOException("busy")
        })
        assertEquals(1, releases)
        assertEquals(listOf(500L, 500L, 500L, 500L), waits)
        assertFailsWith<InterruptedException> {
            WorldFiles.delete(save, WorldFiles.SESSION_LOCK, { releases++ }, { throw InterruptedException() }) { throw IOException("busy") }
        }
        assertEquals(2, releases)
        assertEquals("save data", Files.readString(entry))
    }

    @Test
    fun `backup names`() {
        assertEquals("2026-12-12_09-05-07_My_World.zip", WorldFiles.backupFile(backups, "My.World", time).fileName.toString())
        Files.createDirectories(backups)
        Files.writeString(backups / "2026-12-12_09-05-07_My_World.zip", "")
        assertEquals("2026-12-12_09-05-07_My_World (1).zip", WorldFiles.backupFile(backups, "My.World", time).fileName.toString())
        assertEquals("2026-12-12_09-05-07_a_b_c_d.zip", WorldFiles.backupFile(backups, "a/b:c*d", time).fileName.toString())
        assertEquals(251 + 4, WorldFiles.backupFile(backups, "x".repeat(300), time).fileName.toString().length)
    }

    @Test
    fun `backup sizes round up to mebibytes`() {
        assertEquals(listOf(1L, 1L, 2L, 1L), listOf(1L, 1048576L, 1048577L, 22L).map(WorldFiles::backupSize))
    }

    @Test
    fun `backups hold every file but session locks and follow allowed file links`() {
        level()
        Files.writeString(save / WorldFiles.SESSION_LOCK, "")
        Files.createDirectories(save / "region")
        Files.writeString(save / "region" / WorldFiles.SESSION_LOCK, "")
        Files.writeString(root / "outside.txt", "x")
        Files.createSymbolicLink(save / "a.txt", root / "outside.txt")
        val size = WorldFiles.backup(save, "My.World", backups, time)
        val file = backups / "2026-12-12_09-05-07_My_World.zip"
        assertEquals(Files.size(file), size)
        ZipFile(file.toFile()).use { zip ->
            assertEquals(setOf("My.World/level.dat", "My.World/a.txt"), zip.entries().asSequence().map { it.name }.toSet())
            assertEquals("x", zip.getInputStream(zip.getEntry("My.World/a.txt")).readAllBytes().decodeToString())
        }
    }

    @Test
    fun `a link to a directory fails the backup and leaves the partial zip`() {
        level()
        Files.createDirectories(root / "dir")
        Files.createSymbolicLink(save / "d", root / "dir")
        assertTrue(runCatching { WorldFiles.backup(save, "My.World", backups, time) }.isFailure)
        assertTrue(Files.exists(backups / "2026-12-12_09-05-07_My_World.zip"))
    }

    @Test
    fun `cancelling in the middle of a complete backup discards the archive`() {
        val bytes = Random(73).nextBytes(128 * 1024)
        val region = Files.write(save / "region-test", bytes)
        assertFailsWith<SingleplayerCancelledException> {
            WorldFiles.backup(save, "My.World", backups, time, complete = true) {
                if (!Files.isDirectory(backups)) return@backup
                val stored = Files.list(backups).use { files -> files.mapToLong(Files::size).sum() }
                if (stored > 8192) {
                    assertTrue(stored < bytes.size)
                    throw SingleplayerCancelledException()
                }
            }
        }
        assertTrue(Files.list(backups).use { it.findAny().isEmpty })
        assertContentEquals(bytes, Files.readAllBytes(region))
    }

    @Test
    fun `a complete backup is read back against the save after syncing the zip`() {
        val source = Files.writeString(save / "region-test", "old terrain")
        val disk = KeptFiles.disk
        KeptFiles.disk = object : KeptFiles.Disk() {
            override fun force(file: Path, channel: FileChannel) {
                super.force(file, channel)
                if (file.parent == backups) Files.writeString(source, "new terrain")
            }
        }
        try {
            assertTrue(assertFailsWith<IOException> {
                WorldFiles.backup(save, "My.World", backups, time, complete = true)
            }.message!!.contains("Backup differs from the save at My.World/region-test"))
            assertTrue(Files.list(backups).use { it.findAny().isEmpty })
        } finally {
            KeptFiles.disk = disk
        }
    }

    @Test
    fun `a failure syncing the backup directory discards the verified archive`() {
        level()
        val disk = KeptFiles.disk
        KeptFiles.disk = object : KeptFiles.Disk() {
            override fun forceFolder(folder: Path) {
                if (folder == backups) throw IOException("could not sync the backup folder")
                super.forceFolder(folder)
            }
        }
        try {
            assertEquals("could not sync the backup folder", assertFailsWith<IOException> {
                WorldFiles.backup(save, "My.World", backups, time, complete = true)
            }.message)
            assertTrue(Files.list(backups).use { it.findAny().isEmpty })
        } finally {
            KeptFiles.disk = disk
        }
    }

    @Test
    fun `a world folder that is a link can not be backed up`() {
        level()
        val link = Files.createSymbolicLink(root / "linked", save)
        assertTrue(runCatching { WorldFiles.backup(link, "linked", backups, time) }.isFailure)
        assertTrue(Files.exists(backups / "2026-12-12_09-05-07_linked.zip"))
    }

    @Test
    fun `the backup failure text nests the inner error`() {
        assertEquals("java.lang.RuntimeException: java.io.IOException: boom", WorldFiles.backupFailure(IOException("boom")))
    }

    @Test
    fun `recovery offers a restore only with a good old file`() {
        Files.writeString(save / WorldFiles.LEVEL, "bad")
        level(file = save / WorldFiles.LEVEL_OLD)
        assertTrue(WorldFiles.restorable(save))
        level()
        assertFalse(WorldFiles.restorable(save))
        Files.writeString(save / WorldFiles.LEVEL, "bad")
        Files.writeString(save / WorldFiles.LEVEL_OLD, "bad")
        assertFalse(WorldFiles.restorable(save))
        Files.delete(save / WorldFiles.LEVEL_OLD)
        assertIs<NoSuchFileException>(WorldFiles.issue(save / WorldFiles.LEVEL_OLD))
        assertFalse(WorldFiles.restorable(save))
    }

    @Test
    fun `restoring swaps in the old file and keeps the damaged one`() {
        Files.writeString(save / WorldFiles.LEVEL, "bad")
        level(file = save / WorldFiles.LEVEL_OLD)
        assertTrue(WorldFiles.restore(save, time))
        assertEquals("bad", Files.readString(save / "level.dat_corrupted_2026-12-12_09-05-07"))
        assertEquals("Base", name())
        assertFalse(Files.exists(save / WorldFiles.LEVEL_OLD))
    }

    @Test
    fun `low disk space below 64 MiB`() {
        assertEquals(listOf(true, false, false), listOf(67108863L, 67108864L, null).map(WorldFiles::lowDiskSpace))
    }

    @Test
    fun `re-create maps the game mode and takes the saved name`() {
        assertEquals("survival", WorldRecreation.gameMode(false, 2))
        assertNull(WorldRecreation.gameMode(false, 3))
        assertEquals("hardcore", WorldRecreation.gameMode(true, 1))
        level(mapOf("version" to 19133))
        Files.createDirectories(save / "datapacks" / "pack")
        Files.writeString(save / "datapacks" / "pack" / "pack.mcmeta", "{}")
        Files.createDirectories(save / "data" / "minecraft")
        saved(WorldGenSettings.FILE, worldGen(1L))
        val unnamed = WorldRecreation.read(save) { error("copied") }
        assertEquals("", unnamed.name)
        val copy = assertNotNull(unnamed.dataPacks)
        assertTrue(copy.fileName.toString().startsWith(WorldRecreation.TEMPORARY))
        assertEquals("{}", Files.readString(copy / "pack" / "pack.mcmeta"))
        copy.toFile().deleteRecursively()
        assertEquals("1", unnamed.seed)
        assertEquals(emptyMap(), unnamed.gameRules)
        level(mapOf("version" to 19133, "LevelName" to "Base"))
        saved(WorldGenSettings.FILE, worldGen(-42L))
        saved(WorldRecreation.GAME_RULES, mapOf("minecraft:fall_damage" to 0.toByte()))
        val named = WorldRecreation.read(save) {}
        assertEquals("Base", named.name)
        assertEquals("-42", named.seed)
        assertEquals(mapOf<String, Any>("minecraft:fall_damage" to 0.toByte()), named.gameRules)
        assertEquals(worldGen(-42L)["dimensions"], named.dimensions)
        named.dataPacks?.toFile()?.deleteRecursively()
    }

    @Test
    fun `re-create reads game rules above the level data quota`() {
        level()
        Files.createDirectories(save / "data" / "minecraft")
        saved(WorldGenSettings.FILE, worldGen(1L))
        val buffer = OutByteBuffer()
        buffer.writeNBT(mapOf("data" to mapOf("minecraft:fall_damage" to 0.toByte()), "padding" to ByteArray(WorldFiles.READ_QUOTA)), false, true)
        GZIPOutputStream(Files.newOutputStream(save / WorldRecreation.GAME_RULES)).use { it.write(buffer.toArray()) }
        val recreation = WorldRecreation.read(save) {}
        assertEquals(mapOf<String, Any>("minecraft:fall_damage" to 0.toByte()), recreation.gameRules)
        recreation.dataPacks?.toFile()?.deleteRecursively()
    }

    @Test
    fun `re-create without a datapacks folder reports the copy failure`() {
        level()
        Files.createDirectories(save / "data" / "minecraft")
        saved(WorldGenSettings.FILE, worldGen(1L))
        val failures = ArrayList<Path>()
        assertNull(WorldRecreation.read(save) { failures.add(it) }.dataPacks)
        assertEquals(listOf(save / "datapacks"), failures)
    }

    @Test
    fun `a failed data pack copy reports the source and leaves the temporary folder`() {
        val source = Files.createDirectories(save / "datapacks")
        val marker = "pack-" + UUID.randomUUID()
        Files.createSymbolicLink(Files.createDirectories(source / marker) / "pack.zip", root / "missing.zip")
        val temporary = Path.of(System.getProperty("java.io.tmpdir"))
        fun copies() = Files.list(temporary).use { files -> files.filter { it.fileName.toString().startsWith(WorldRecreation.TEMPORARY) && Files.isDirectory(it / marker) }.toList() }
        val failures = ArrayList<Path>()
        assertNull(WorldRecreation.copyDataPacks(source) { failures.add(it) })
        assertEquals(listOf(source), failures)
        val left = copies()
        assertEquals(1, left.size)
        left.forEach { it.toFile().deleteRecursively() }
    }

    @Test
    fun `icons must be 64 by 64 png files`() {
        assertNull(WorldFiles.icon(save / "icon.png", SymlinkAllowList.NONE))
        Files.writeString(save / "icon.png", "not a png")
        assertNull(WorldFiles.icon(save / "icon.png", SymlinkAllowList.NONE))
        val image = BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB)
        ImageIO.write(image, "png", (save / "icon.png").toFile())
        assertNotNull(WorldFiles.icon(save / "icon.png", SymlinkAllowList.NONE))
        val link = Files.createSymbolicLink(root / "icon.png", save / "icon.png")
        assertNull(WorldFiles.icon(link, SymlinkAllowList.NONE))
        WorldFiles.resetIcon(save)
        assertFalse(Files.exists(save / "icon.png"))
    }

    @Test
    fun `the world pack is resources zip when it is not a directory`() {
        assertNull(WorldFiles.worldPack(save))
        val pack = Files.createDirectories(save / "resourcepacks") / "resources.zip"
        Files.createDirectories(pack)
        assertNull(WorldFiles.worldPack(save))
        Files.delete(pack)
        Files.writeString(pack, "zip")
        assertEquals(pack, WorldFiles.worldPack(save))
    }

    @Test
    fun `an unfinished backup does not have the name of a backup`() {
        level()
        val pipe = save / "pipe"
        assumeTrue(runCatching { ProcessBuilder("mkfifo", pipe.toString()).start().waitFor() == 0 }.getOrDefault(false))
        val backup = CompletableFuture.supplyAsync { WorldFiles.backup(save, "My.World", backups, time) }
        Files.newOutputStream(pipe).use { // opens once the backup reads it
            assertEquals(emptyList(), Files.list(backups).use { files -> files.map { it.fileName.toString() }.filter { it.endsWith(".zip") }.toList() })
            it.write(1)
        }
        backup.get(10, TimeUnit.SECONDS)
        assertEquals(listOf("2026-12-12_09-05-07_My_World.zip"), Files.list(backups).use { files -> files.map { it.fileName.toString() }.toList() })
    }
}
