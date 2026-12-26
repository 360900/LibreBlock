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

import de.bixilon.kutil.exception.ExceptionUtil.ignoreAll
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.channels.OverlappingFileLockException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.BasicFileAttributes
import java.time.Duration
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.LockSupport
import java.util.concurrent.locks.ReentrantLock

/** Lets one client at a time read, merge and write the files of a folder that several clients use. */
internal object FolderLock {
    /** Stays in the folder, empty: a client that waits for a deleted file and one that creates it anew would both hold the lock. */
    const val NAME = ".libreblock.lock"
    private const val DELAY = 500_000L

    /** A client that was stopped in the middle of a save must not hang the others. */
    private val LIMIT = Duration.ofSeconds(2)

    /** By the identity of the folder: closing the file a second time in this process, also under another path, would end the lock on Linux. */
    private val threads = ConcurrentHashMap<Any, ReentrantLock>()

    /** The folders whose lock another client kept for the whole [LIMIT]: the next save does not wait for it again. */
    private val kept: MutableSet<Path> = ConcurrentHashMap.newKeySet()
    private val logged: MutableSet<Path> = ConcurrentHashMap.newKeySet()

    /** Runs [action] while no other client does so for the same [folder]; where the lock can not be had, also not within a shorter [limit], without it. */
    fun <T> hold(folder: Path, limit: Duration? = null, onBusy: (() -> T)? = null, action: () -> T): T {
        val path = try {
            Files.createDirectories(folder).toRealPath()
        } catch (_: IOException) {
            folder.toAbsolutePath().normalize()
        }
        val identity = try {
            Files.readAttributes(path, BasicFileAttributes::class.java).fileKey()
        } catch (_: IOException) {
            null
        }
        val lock = threads.computeIfAbsent(identity ?: path) { ReentrantLock() }
        val start = System.nanoTime()
        if (limit == null) lock.lock() else if (!lock.tryLock(limit.toNanos(), TimeUnit.NANOSECONDS)) return (onBusy ?: action)()
        try {
            var busy = false
            val channel = if (lock.holdCount > 1) null else acquire(path, start, limit) { busy = true }
            try {
                return if (busy && onBusy != null) onBusy() else action()
            } finally {
                if (channel != null) ignoreAll { channel.close() }
            }
        } finally {
            lock.unlock()
        }
    }

    private fun acquire(folder: Path, called: Long, limit: Duration?, busy: () -> Unit): FileChannel? {
        val end = if (limit == null) System.nanoTime() + LIMIT.toNanos() else called + limit.toNanos()
        try {
            val channel = FileChannel.open(folder.resolve(NAME), StandardOpenOption.CREATE, StandardOpenOption.WRITE)
            var locked = false
            try {
                while (true) {
                    locked = tryLock(channel)
                    if (locked) {
                        kept.remove(folder)
                        return channel
                    }
                    if (folder in kept) {
                        busy()
                        return null
                    }
                    if (System.nanoTime() - end > 0) break
                    LockSupport.parkNanos(DELAY)
                }
            } finally {
                if (!locked) channel.close()
            }
        } catch (error: IOException) {
            warn(folder, "$error")
            return null
        }
        busy()
        if (limit != null) return null
        kept.add(folder)
        warn(folder, "another client keeps it for more than ${LIMIT.toSeconds()} seconds")
        return null
    }

    private fun tryLock(channel: FileChannel) = try {
        KeptFiles.disk.lock(channel) != null
    } catch (_: OverlappingFileLockException) {
        false
    }

    /** Once for each folder: it would come back with every save. */
    private fun warn(folder: Path, reason: String) {
        if (!logged.add(folder)) return
        Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Can not lock $folder, changes other clients save there at the same time can get lost: $reason" }
    }
}
