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

package org.libreblock.singleplayer.process

import org.libreblock.data.language.OwnText
import org.libreblock.data.language.OwnTextError
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.time.Duration
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.locks.ReentrantLock

class DownloadLock private constructor(
    private val local: ReentrantLock,
    private val channel: FileChannel,
    private val lock: FileLock,
) : AutoCloseable {
    override fun close() {
        try {
            lock.release()
        } finally {
            channel.close()
            local.unlock()
        }
    }

    companion object {
        private const val POLL_MILLIS = 50L
        private val LOCKS = ConcurrentHashMap<Path, ReentrantLock>()

        fun acquire(path: Path, timeout: Duration = Duration.ofMinutes(10)): DownloadLock {
            val key = path.toAbsolutePath().normalize()
            val local = LOCKS.computeIfAbsent(key) { ReentrantLock() }
            if (!local.tryLock(timeout.toMillis(), TimeUnit.MILLISECONDS)) throw DownloadLockTimeout(OwnText("singleplayer.error.download.waiting", key.toString()))
            try {
                Files.createDirectories(key.parent)
                val channel = FileChannel.open(key, StandardOpenOption.CREATE, StandardOpenOption.WRITE)
                try {
                    return DownloadLock(local, channel, channel.lockBefore(key, System.nanoTime() + timeout.toNanos()))
                } catch (error: Throwable) {
                    channel.close()
                    throw error
                }
            } catch (error: Throwable) {
                local.unlock()
                throw error
            }
        }

        private fun FileChannel.lockBefore(path: Path, deadline: Long): FileLock {
            while (true) {
                tryLock()?.let { return it }
                if (System.nanoTime() - deadline > 0) throw DownloadLockTimeout(OwnText("singleplayer.error.download.locking", path.toString()))
                Thread.sleep(POLL_MILLIS)
            }
        }
    }
}

class DownloadLockTimeout(override val text: OwnText) : TimeoutException(text.english), OwnTextError
