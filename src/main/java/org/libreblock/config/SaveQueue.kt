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
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Replaces files whose content must be on the disk before it takes the place of the old one: a disk can take long for that, so the client does it on a thread of its own.
 * Whoever reads such a file in between gets the content that waits, by [read]. Not [started][start], or after [stop], each save is done when it returns.
 *
 * Other clients write the same files. A save therefore says which content its own one was made from, and only when it is written, under the lock of the folder, what others changed since is merged in.
 */
class SaveQueue {
    /**
     * Brings the own content, made from the base, together with the other one the file has now: null without any, like the base. Null leaves the file as it is.
     * It runs under the locks of the folder and the file, so it takes none of the values in memory.
     */
    fun interface Merge {
        fun merge(base: ByteArray?, own: ByteArray, other: ByteArray?): ByteArray?
    }

    /**
     * [own]: what this client wants in the file; null to delete it.
     * [base]: the content others may have changed since, null if there was none.
     * [emptied]: this client deleted the file before, but that is not written yet: nothing in it counts.
     * [done] gets the error of a failed write, or null.
     */
    private class Save(
        val own: ByteArray?,
        @Volatile var base: ByteArray?,
        val merge: Merge?,
        val private: Boolean,
        val write: (ByteArray) -> Unit,
        val done: (Throwable?) -> Unit,
        @Volatile var emptied: Boolean = false,
    ) {
        var failed = false

        /** This one with the changes of [waiting], which it replaces before those are written. */
        fun replacing(waiting: Save): Save {
            if (merge == null || own == null) return this
            if (waiting.own == null) return Save(own, null, merge, private, write, done, true)
            val all = if (base.contentEquals(waiting.own)) own else merge.merge(base, own, waiting.own) ?: own
            return Save(all, waiting.base, merge, private, write, done, waiting.emptied)
        }

        /** [replaced], whose changes this one has too, is in the file now. */
        fun follow(replaced: Save) {
            base = replaced.own
            emptied = false
        }

        /** Runs [action] under the locks of [file]; the one of the folder is only for files that other clients change too. */
        fun <T> exclusive(file: Path, action: () -> T): T = if (merge == null && own != null) KeptFiles.exclusive(file, action) else KeptFiles.shared(file, action = action)

        fun write(file: Path) {
            if (own == null) {
                KeptFiles.delete(file)
                return
            }
            if (merge == null || emptied) return write(own)
            val other = try {
                Files.readAllBytes(KeptFiles.readable(file, private))
            } catch (_: NoSuchFileException) {
                null
            }
            val base = base
            write((if (other.contentEquals(base)) own else merge.merge(base, own, other)) ?: return)
        }
    }

    private val lock = ReentrantLock()
    private val changed = lock.newCondition()

    /** The newest content of each file until it is written, also after a failure: the next save of the file or the end replaces or repeats it. */
    private val saves = LinkedHashMap<Path, Save>()
    private var thread: Thread? = null
    private var stopping = false

    /** The thread has a save whose end is not told yet. */
    private var busy = false

    fun start(): SaveQueue {
        lock.withLock {
            if (thread != null || stopping) return this
            thread = Thread(::work, "Saves").apply { isDaemon = true; start() }
        }
        return this
    }

    private fun key(file: Path) = file.toAbsolutePath().normalize()

    /** Replaces [file], which no other client changes, with [bytes] by [write], later if the queue runs; only the newest content of a file is written. An error goes to [done] then, and is thrown otherwise. */
    fun save(file: Path, bytes: ByteArray, done: (Throwable?) -> Unit = {}, write: () -> Unit = { KeptFiles.replace(file, bytes, sync = true) }) =
        save(file, Save(bytes, null, null, false, { write() }, done))

    /** Like the other one, for a file that other clients [merge] their changes into as well: [bytes] were made from [base], the content this client read or saved last. */
    fun save(
        file: Path,
        bytes: ByteArray,
        base: ByteArray?,
        merge: Merge,
        private: Boolean = false,
        done: (Throwable?) -> Unit = {},
        write: (ByteArray) -> Unit = { KeptFiles.replace(file, it, sync = true, private = private) },
    ) = save(file, Save(bytes, base, merge, private, write, done))

    /** Deletes [file] like a save replaces it: another client that saves it at the same time sees that it is gone. */
    fun delete(file: Path, done: (Throwable?) -> Unit = {}) = save(file, Save(null, null, null, false, {}, done))

    private fun save(file: Path, save: Save) {
        val key = key(file)
        val queued = lock.withLock {
            (thread != null && !stopping).also { if (it) { saves[key] = saves[key]?.let(save::replacing) ?: save; changed.signalAll() } }
        }
        if (queued) return
        direct(key, save)
        save.done(null)
    }

    /** Replaces [file] by [write] before it returns; what waits for the file is older and dropped. */
    fun now(file: Path, write: () -> Unit) = direct(key(file), Save(ByteArray(0), null, null, false, { write() }, {}))

    private fun direct(key: Path, save: Save) = save.exclusive(key) {
        val older = lock.withLock { saves[key] }
        (older?.let(save::replacing) ?: save).write(key)
        if (older != null) lock.withLock { if (!saves.remove(key, older)) saves[key]?.follow(older) }
    }

    /** The content of [file] that waits to be written, or else what the disk has. */
    fun read(file: Path, private: Boolean = false): ByteArray {
        val save = lock.withLock { saves[key(file)] } ?: return Files.readAllBytes(KeptFiles.readable(file, private))
        return save.own ?: throw NoSuchFileException(file.toString())
    }

    fun waiting(file: Path): ByteArray? = lock.withLock { saves[key(file)]?.own }

    private fun next() = saves.entries.firstOrNull { !it.value.failed }?.toPair()

    private fun work() {
        while (true) {
            val (key, save) = lock.withLock {
                while (next() == null) {
                    if (stopping) return
                    changed.await()
                }
                busy = true
                next()!!
            }
            write(key, save)
            lock.withLock { busy = false; changed.signalAll() }
        }
    }

    private fun write(key: Path, save: Save) {
        val error = try {
            save.exclusive(key) {
                if (lock.withLock { saves[key] !== save }) return@exclusive false // a newer one waits, or is written already
                save.write(key)
                true
            }.let { if (!it) return }
            null
        } catch (error: Throwable) {
            error
        }
        lock.withLock {
            if (error != null) save.failed = true else if (!saves.remove(key, save)) saves[key]?.follow(save)
            changed.signalAll()
        }
        try {
            save.done(error)
        } catch (error: Throwable) {
            error.printStackTrace()
        }
    }

    /** Waits until nothing is left to write and the end of each save is told, which may save more; at most [limit] milliseconds. */
    fun flush(limit: Long = LIMIT): Boolean = lock.withLock {
        var left = TimeUnit.MILLISECONDS.toNanos(limit)
        while (thread != null && (busy || next() != null)) {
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
