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

import de.bixilon.kutil.shutdown.ShutdownManager
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Replaces files whose content must be on the disk before it takes the place of the old one: a disk can take long for that, so the client does it on a thread of its own.
 * Whoever reads such a file in between gets the content that waits, by [read]. Not [started], or after [stop], each save is done when it returns.
 */
class SaveQueue {
    /** [done] gets the error of a failed write, or null. */
    private class Save(val bytes: ByteArray, val write: () -> Unit, val done: (Throwable?) -> Unit) {
        var failed = false
    }

    private val lock = ReentrantLock()
    private val changed = lock.newCondition()

    /** The newest content of each file until it is written, also after a failure: the next save of the file or the end replaces or repeats it. */
    private val saves = LinkedHashMap<Path, Save>()
    private var thread: Thread? = null
    private var stopping = false

    fun start(): SaveQueue {
        lock.withLock {
            if (thread != null || stopping) return this
            thread = Thread(::work, "Saves").apply { isDaemon = true; start() }
        }
        return this
    }

    private fun key(file: Path) = file.toAbsolutePath().normalize()

    /** Replaces [file] with [bytes] by [write], later if the queue runs; only the newest content of a file is written. An error goes to [done] then, and is thrown otherwise. */
    fun save(file: Path, bytes: ByteArray, done: (Throwable?) -> Unit = {}, write: () -> Unit = { KeptFiles.replace(file, bytes, sync = true) }) {
        val key = key(file)
        val queued = lock.withLock {
            (thread != null && !stopping).also { if (it) { saves[key] = Save(bytes, write, done); changed.signalAll() } }
        }
        if (queued) return
        now(file, write)
        done(null)
    }

    /** Replaces [file] by [write] before it returns; what waits for the file is older and dropped. */
    fun now(file: Path, write: () -> Unit) = KeptFiles.exclusive(file) {
        val key = key(file)
        val older = lock.withLock { saves[key] }
        write()
        if (older != null) lock.withLock { saves.remove(key, older) }
        Unit
    }

    /** The content of [file] that waits to be written, or else what the disk has. */
    fun read(file: Path, private: Boolean = false): ByteArray = waiting(file) ?: Files.readAllBytes(KeptFiles.readable(file, private))

    fun waiting(file: Path): ByteArray? = lock.withLock { saves[key(file)]?.bytes }

    private fun next() = saves.entries.firstOrNull { !it.value.failed }?.toPair()

    private fun work() {
        while (true) {
            val (key, save) = lock.withLock {
                while (next() == null) {
                    if (stopping) return
                    changed.await()
                }
                next()!!
            }
            write(key, save)
        }
    }

    private fun write(key: Path, save: Save) {
        val error = try {
            KeptFiles.exclusive(key) {
                if (lock.withLock { saves[key] !== save }) return@exclusive false // a newer one waits, or is written already
                save.write()
                true
            }.let { if (!it) return }
            null
        } catch (error: Throwable) {
            error
        }
        lock.withLock {
            if (error != null) save.failed = true else saves.remove(key, save)
            changed.signalAll()
        }
        try {
            save.done(error)
        } catch (error: Throwable) {
            error.printStackTrace()
        }
    }

    /** Waits until nothing is left to write, at most [limit] milliseconds. */
    fun flush(limit: Long = LIMIT): Boolean = lock.withLock {
        var left = TimeUnit.MILLISECONDS.toNanos(limit)
        while (thread != null && next() != null) {
            if (left <= 0L) return false
            left = changed.awaitNanos(left)
        }
        true
    }

    /** The process ends: writes what waits, and failed ones once more, within [limit] milliseconds. */
    fun stop(limit: Long = LIMIT) {
        lock.withLock {
            if (thread == null) return
            stopping = true
            for (save in saves.values) save.failed = false
            changed.signalAll()
        }
        if (!flush(limit)) Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "The disk did not take the last saves within $limit ms" }
    }

    companion object {
        private const val LIMIT = 10_000L

        /** The queue of the client; tests that want none leave it as it is. */
        @Volatile
        var instance = SaveQueue()
            internal set

        /** Only the real client saves in the background. */
        fun init() {
            instance.start()
            ShutdownManager.addHook { instance.stop() }
        }
    }
}
