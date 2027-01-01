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

import de.bixilon.kutil.exception.ExceptionUtil.ignoreAll
import org.libreblock.data.language.OwnText
import org.libreblock.data.language.OwnTextError
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.channels.OverlappingFileLockException
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardOpenOption.CREATE
import java.nio.file.StandardOpenOption.READ
import java.nio.file.StandardOpenOption.WRITE
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Clock
import kotlin.time.Instant

data class WorldLockOwner(
    val pid: Long,
    val started: Instant? = null,
)

open class WorldLockedException(
    val owner: WorldLockOwner?,
    override val text: OwnText = when {
        owner == null -> OwnText("singleplayer.error.locked")
        owner.started == null -> OwnText("singleplayer.error.locked.pid", owner.pid.toString())
        else -> OwnText("singleplayer.error.locked.since", owner.pid.toString(), owner.started.toString())
    },
) : IOException(text.english), OwnTextError

/** No client has the world open, but a [server] that a client which is gone left still rewrites or saves it. */
class WorldInUseException(val server: RecordedProcess) : WorldLockedException(WorldLockOwner(server.pid, server.started), OwnText("singleplayer.error.in_use", server.pid.toString()))

class WorldLock private constructor(
    val path: Path,
    val owner: WorldLockOwner,
    private val channel: FileChannel,
    private val lock: FileLock,
) : AutoCloseable {
    @Volatile
    private var closed = false

    val isHeld: Boolean get() = !closed

    override fun close() {
        synchronized(HELD) {
            if (closed) return
            closed = true
            HELD.remove(path.toAbsolutePath().normalize())
            ignoreAll { lock.release() }
            ignoreAll { channel.close() }
        }
    }

    companion object {
        const val FILE = "world.lock"
        private val HELD: MutableMap<Path, WorldLockOwner> = ConcurrentHashMap()

        /** Whether this process holds the lock file [path]: probing it would release the lock on some systems. */
        fun held(path: Path) = path.toAbsolutePath().normalize() in HELD

        /** Runs [probe] on [path], or gives [whenHeld] if this process holds it; never during an acquire or release here: a probe's own lock fails a concurrent acquire. */
        fun <T> unlessHeld(path: Path, whenHeld: T, probe: () -> T): T = synchronized(HELD) { if (held(path)) whenHeld else probe() }

        fun acquire(directory: Path, owner: WorldLockOwner = currentOwner()) = acquire(directory, owner, session = false)

        /** Deletion must not truncate the target of a linked client lock. */
        internal fun acquireForDelete(directory: Path) = acquire(directory, currentOwner(), session = false, deleting = true)

        /** The server's save lock uses a UTF-8 snowman instead of our owner record (spec ui/world-list, Data and identifiers). */
        internal fun acquireSession(save: Path) = acquire(save, currentOwner(), session = true)

        private fun acquire(directory: Path, owner: WorldLockOwner, session: Boolean, deleting: Boolean = false): WorldLock {
            val lock = lock(directory, owner, session, deleting)
            try {
                // Only the holder writes, and not while others wait for [HELD]: the write is synced to the disk.
                if (!session) lock.channel.truncate(0)
                lock.channel.writeMarker(if (session) "\u2603" else serialize(owner))
            } catch (error: Throwable) {
                lock.close()
                throw error
            }
            return lock
        }

        private fun lock(directory: Path, owner: WorldLockOwner, session: Boolean, deleting: Boolean): WorldLock = synchronized(HELD) {
            Files.createDirectories(directory)
            val path = directory.resolve(if (session) WorldFiles.SESSION_LOCK else FILE)
            val key = path.toAbsolutePath().normalize()
            HELD[key]?.let { throw WorldLockedException(it) }
            val channel = when {
                session -> FileChannel.open(path, CREATE, WRITE, NOFOLLOW_LINKS)
                deleting -> FileChannel.open(path, CREATE, READ, WRITE, NOFOLLOW_LINKS)
                else -> FileChannel.open(path, CREATE, READ, WRITE)
            }
            try {
                val lock = try {
                    channel.tryLock()
                } catch (_: OverlappingFileLockException) {
                    null
                }
                if (lock == null) throw WorldLockedException(if (session) null else readOwner(directory))
                HELD[key] = owner
                WorldLock(path, owner, channel, lock)
            } catch (error: Throwable) {
                channel.close()
                throw error
            }
        }

        private fun FileChannel.writeMarker(contents: String) {
            val buffer = ByteBuffer.wrap(contents.toByteArray(UTF_8))
            while (buffer.hasRemaining()) write(buffer)
            force(true)
        }

        fun currentOwner(): WorldLockOwner {
            return WorldLockOwner(ProcessHandle.current().pid(), Clock.System.now())
        }

        fun readOwner(directory: Path): WorldLockOwner? {
            val file = directory.resolve(FILE)
            if (!Files.isRegularFile(file)) return null
            val data = try {
                Files.readString(file)
            } catch (_: Throwable) {
                return null
            }
            val values = data.lineSequence()
                .mapNotNull { line ->
                    val index = line.indexOf('=')
                    if (index <= 0) null else line.substring(0, index) to line.substring(index + 1)
                }
                .toMap()
            val pid = values["pid"]?.toLongOrNull() ?: return null
            val seconds = values["started"]?.toLongOrNull()
            val started = seconds?.takeIf { it >= 0 }?.let { Instant.fromEpochSeconds(it) }
            return WorldLockOwner(pid, started)
        }

        private fun serialize(owner: WorldLockOwner): String {
            return "pid=${owner.pid}\nstarted=${owner.started?.epochSeconds ?: -1}\n"
        }
    }
}
