/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.config.profile.storage

import com.fasterxml.jackson.databind.node.ObjectNode
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.concurrent.lock.Lock
import de.bixilon.kutil.concurrent.lock.LockUtil.locked
import de.bixilon.kutil.exception.ExceptionUtil.ignoreAll
import de.bixilon.kutil.latch.SimpleLatch
import de.bixilon.kutil.shutdown.ShutdownManager
import de.bixilon.kutil.time.TimeUtil.sleep
import org.libreblock.config.ParseErrors
import org.libreblock.config.SaveQueue
import org.libreblock.config.SettingsNotices
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.config.profile.ProfileOptions
import org.libreblock.config.profile.profiles.Profile
import org.libreblock.util.json.Jackson
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.io.IOException
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import kotlin.time.Duration.Companion.milliseconds

object ProfileIOManager {
    /** Held while files are read and written and while two profiles change places: neither sees the other half done. */
    private val lock = Lock.lock()
    /** Guards the sets below and is never held while anything else runs: an observer of a profile, on any thread and with any lock, may ask for a save. */
    private val queue = Lock.lock()
    private val notify = SimpleLatch(0)
    private val save: MutableSet<FileStorage> = mutableSetOf()
    /** Saves that failed, tried again with the next one and at exit. */
    private val failed: MutableSet<FileStorage> = mutableSetOf()
    /** Those whose last save failed, which the log has already. */
    private val unsaved: MutableSet<FileStorage> = mutableSetOf()
    private val delete: MutableSet<FileStorage> = mutableSetOf()
    private val reload: MutableSet<FileStorage> = mutableSetOf()
    private val selected: MutableSet<StorageProfileManager<*>> = mutableSetOf()


    fun init() {
        Thread({ while (true) observe() }, "ProfileIO").start()
        ShutdownManager.addHook { flush() }
    }

    private fun observe() {
        notify.count = 0
        work()
        notify.waitIfLess(1)
        sleep(50.milliseconds) // sometimes changes happen very quickly, we don't want to save 10 times while in change
    }

    private fun work() = exclusive {
        ignoreAll { delete() }
        ignoreAll { save() }
        ignoreAll { reload() }
        ignoreAll { selected() }
    }

    private fun MutableSet<FileStorage>.work(worker: (Profile, FileStorage, StorageProfileManager<Profile>) -> Unit) {
        for (storage in take()) {
            if (this !== delete && storage.deleting) continue
            val profile = storage.profile ?: continue // deleted
            val manager = storage.manager.unsafeCast<StorageProfileManager<Profile>>()
            ignoreAll { worker.invoke(profile, storage, manager) }
        }
    }

    private fun <T> MutableSet<T>.take(): List<T> = queue.locked { toList().also { clear() } }

    private val FileStorage.deleting get() = queue.locked { this in delete }

    /** Runs [action] while no profile is read, written or exchanged. */
    fun <T> exclusive(action: () -> T): T = lock.locked { action() }

    private fun delete() {
        delete.work { profile, storage, manager ->
            storage.profile = null
            fun deleted(error: Throwable?) {
                if (error != null) Log.log(LogMessageType.PROFILES, LogLevels.WARN) { "Can not delete $storage: $error" }
            }
            try {
                if (!manager.hides(storage.path.toPath())) SaveQueue.instance.delete(storage.path.toPath(), ::deleted)
            } catch (error: IOException) {
                deleted(error)
            }
        }
    }

    private fun save() {
        val retry = queue.locked {
            if (save.isEmpty()) return
            save += failed
            failed.toList().also { failed.clear() }
        }
        for (storage in retry) storage.invalid = true
        for (storage in queue.locked { save.filter { it.unchecked != null } }) recheck(storage)
        save.work { profile, storage, manager ->
            try {
                if (!storage.locked) storage.unchecked?.let { throw it }
                manager.save(profile)
            } catch (error: Exception) {
                storage.invalid = false // or no later change would be saved
                failed(storage, error)
            }
        }
    }

    /** [storage] is tried again with the next save and at exit. */
    internal fun failed(storage: FileStorage, error: Throwable) {
        val first = queue.locked {
            if (storage in delete || storage.profile == null) return
            failed += storage
            unsaved.add(storage)
        }
        Log.log(LogMessageType.PROFILES, if (first) LogLevels.WARN else LogLevels.VERBOSE) { "Can not save $storage: $error" }
        SettingsNotices.saved(storage.path.toPath(), error, ProfileOptions.path)
    }

    internal fun saved(storage: FileStorage) {
        queue.locked { unsaved -= storage }
        SettingsNotices.saved(storage.path.toPath(), null)
    }

    /** Writes what still waits, before the process ends. */
    fun flush() {
        exclusive {
            ignoreAll { delete() }
            queue.locked { save += failed }
            ignoreAll { save() }
            ignoreAll { selected() }
        }
    }

    private fun reload() {
        reload.work { profile, storage, manager ->
            try {
                read(profile, storage, manager)
            } catch (error: IOException) { // may be healthy
                storage.unchecked = error
                Log.log(LogMessageType.PROFILES, LogLevels.WARN) { "Can not reload $storage: $error" }
            }
        }
    }

    /** Tries again to read a file that the disk could not read, before a save replaces it. What something else wrote there wins over changes made here since; the same content as before does not. */
    private fun recheck(storage: FileStorage) {
        val profile = storage.profile ?: return
        try {
            read(profile, storage, storage.manager.unsafeCast(), saving = true)
        } catch (_: NoSuchFileException) {
            storage.unchecked = null
        } catch (error: IOException) {
            storage.unchecked = error
            if (storage.locked) storage.invalid = false // the player knows; the next change tries again
            return
        }
        if (!storage.unkept) storage.locked = false // it was locked for the disk; a damaged file is kept first
    }

    /** Updates [profile] from its file; throws when the disk can not read it, content that can not be read is kept by the next save. */
    private fun read(profile: Profile, storage: FileStorage, manager: StorageProfileManager<Profile>, saving: Boolean = false) {
        val file = storage.path.toPath()
        val bytes: ByteArray
        val written: ByteArray?
        val content = synchronized(storage) { // not in the middle of a save
            bytes = SaveQueue.instance.read(file, manager.private)
            storage.unchecked = null
            written = storage.written
            if (bytes.contentEquals(written) || saving && !storage.locked && bytes.contentEquals(storage.loaded)) return healthy(storage)
            if (!saving && storage.invalid && !storage.locked && !storage.unread && ProfileOptions.saving) { // a change made here since: its save merges both
                save(storage)
                return reload(storage)
            }
            Log.log(LogMessageType.PROFILES, LogLevels.INFO) { "Reloading profile $storage" }
            try {
                Jackson.MAPPER.readTree(bytes).unsafeCast<ObjectNode>()
            } catch (error: Exception) {
                return unread(storage, error)
            }
        }
        var updated = false
        try {
            GameOptionsManager.reloaded(profile) { updated = manager.update(profile, content, yields = !saving && !storage.locked && !storage.unread && ProfileOptions.saving) }
        } catch (error: Exception) {
            return unread(storage, error)
        }
        if (!updated) { // changed meanwhile
            save(storage)
            return reload(storage)
        }
        synchronized(storage) {
            if (storage.written === written) storage.written = null
            storage.loaded = bytes
        }
        storage.unread = false
        if (storage.locked && !storage.unkept) { // the file can be read again
            storage.invalid = false
            storage.locked = false
        }
    }

    private fun unread(storage: FileStorage, error: Exception) {
        storage.unread = true
        Log.log(LogMessageType.PROFILES, LogLevels.WARN) { "Can not reload $storage: ${ParseErrors.describe(error)}" }
    }

    /** An edit that could not be read was undone: nothing of the file is to be kept, and what a locked one did not take is saved. */
    private fun healthy(storage: FileStorage) {
        storage.unread = false
        if (!storage.locked) return
        storage.unkept = false
        storage.locked = false
        if (!storage.invalid) return
        storage.invalid = false
        storage.invalidate()
    }

    private fun selected() {
        for (manager in selected.take()) {
            ignoreAll { manager.saveSelected() }
        }
    }


    fun save(storage: FileStorage) {
        if (!ProfileOptions.saving) return
        queue.locked { save += storage }
        notify.countUp()
    }

    fun delete(storage: FileStorage) {
        queue.locked {
            save -= storage
            failed -= storage
            unsaved -= storage
            reload -= storage
            delete += storage
        }
        notify.countUp()
    }

    fun reload(storage: FileStorage) {
        queue.locked { reload += storage }
        notify.countUp()
    }

    fun saveSelected(manager: StorageProfileManager<*>) {
        queue.locked { selected += manager }
        notify.countUp()
    }
}
