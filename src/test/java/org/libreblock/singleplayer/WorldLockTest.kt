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

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.StandardOpenOption
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WorldLockTest {
    @Test
    fun `acquires and publishes the owner`() {
        val directory = Files.createTempDirectory("libreblock-world-lock")
        try {
            val lock = WorldLock.acquire(directory, WorldLockOwner(42, started = kotlin.time.Instant.fromEpochSeconds(123)))
            try {
                assertTrue(lock.isHeld)
                assertEquals(42, lock.owner.pid)

                val owner = WorldLock.readOwner(directory)
                assertNotNull(owner)
                assertEquals(42, owner.pid)
                assertEquals(123, owner.started?.epochSeconds)
            } finally {
                lock.close()
            }
        } finally {
            directory.toFile().deleteRecursively()
        }
    }

    @Test
    fun `refuses a concurrent open`() {
        val directory = Files.createTempDirectory("libreblock-world-lock")
        try {
            WorldLock.acquire(directory, WorldLockOwner(42)).use {
                val error = assertThrows<WorldLockedException> { WorldLock.acquire(directory, WorldLockOwner(43)) }

                assertEquals(42, error.owner?.pid)
                assertTrue(error.message!!.contains("42"))
            }
        } finally {
            directory.toFile().deleteRecursively()
        }
    }

    @Test
    fun `releases the lock on close`() {
        val directory = Files.createTempDirectory("libreblock-world-lock")
        try {
            WorldLock.acquire(directory, WorldLockOwner(42)).close()

            val lock = WorldLock.acquire(directory, WorldLockOwner(43))
            try {
                assertEquals(43, WorldLock.readOwner(directory)?.pid)
            } finally {
                lock.close()
            }
        } finally {
            directory.toFile().deleteRecursively()
        }
    }

    @Test
    fun `a list probe never fails an acquire in the same process`() {
        val directory = Files.createTempDirectory("libreblock-world-lock")
        val file = directory.resolve(WorldLock.FILE)
        val probing = AtomicBoolean(true)
        val prober = Thread { while (probing.get()) WorldFiles.probe(file) }.apply { start() }
        try {
            repeat(500) {
                WorldLock.acquire(directory, WorldLockOwner(42)).use { assertEquals(true, WorldFiles.probe(file)) }
            }
            probing.set(false)
            prober.join()
            assertEquals(false, WorldFiles.probe(file))
        } finally {
            probing.set(false)
            prober.join()
            directory.toFile().deleteRecursively()
        }
    }

    @Test
    fun `a session lock keeps the server marker and excludes list probes until released`() {
        val save = Files.createTempDirectory("libreblock-session-lock")
        try {
            val file = save.resolve(WorldFiles.SESSION_LOCK)
            WorldLock.acquireSession(save).use {
                assertEquals(true, WorldFiles.probe(file))
                assertThrows<WorldLockedException> { WorldLock.acquireSession(save) }
            }
            assertEquals("\u2603", Files.readString(file))
            assertEquals(false, WorldFiles.probe(file))
        } finally {
            save.toFile().deleteRecursively()
        }
    }

    /** A lock held elsewhere is only tried: its file is neither written nor synced. */
    @Test
    fun `a failed session lock leaves the holder's file alone`() {
        val save = Files.createTempDirectory("libreblock-session-lock")
        try {
            val file = save.resolve(WorldFiles.SESSION_LOCK)
            FileChannel.open(file, StandardOpenOption.CREATE, StandardOpenOption.WRITE).use { holder ->
                holder.tryLock().use {
                    assertThrows<WorldLockedException> { WorldLock.acquireSession(save) }
                    assertEquals(0, Files.size(file))
                }
            }
            WorldLock.acquireSession(save).close()
            assertEquals("\u2603", Files.readString(file))
        } finally {
            save.toFile().deleteRecursively()
        }
    }

    @Test
    fun `overwrites a stale diagnostic file`() {
        val directory = Files.createTempDirectory("libreblock-world-lock")
        try {
            Files.writeString(directory.resolve(WorldLock.FILE), "pid=999\nstarted=1\n")
            assertEquals(999, WorldLock.readOwner(directory)?.pid)

            val lock = WorldLock.acquire(directory, WorldLockOwner(42))
            try {
                assertEquals(42, WorldLock.readOwner(directory)?.pid)
            } finally {
                lock.close()
            }
        } finally {
            directory.toFile().deleteRecursively()
        }
    }

    @Test
    fun `malformed owner data is diagnostic only`() {
        val directory = Files.createTempDirectory("libreblock-world-lock")
        try {
            Files.writeString(directory.resolve(WorldLock.FILE), "not a lock file")
            assertNull(WorldLock.readOwner(directory))

            val lock = WorldLock.acquire(directory, WorldLockOwner(42))
            assertTrue(lock.isHeld)
            lock.close()
            assertFalse(lock.isHeld)
            lock.close()
        } finally {
            directory.toFile().deleteRecursively()
        }
    }
}
