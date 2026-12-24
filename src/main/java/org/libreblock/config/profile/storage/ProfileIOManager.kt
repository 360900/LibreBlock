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
import de.bixilon.kutil.exception.ExceptionUtil.ignoreAll
import de.bixilon.kutil.latch.SimpleLatch
import de.bixilon.kutil.shutdown.ShutdownManager
import de.bixilon.kutil.time.TimeUtil.sleep
import org.libreblock.config.SettingsNotices
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.config.profile.ProfileOptions
import org.libreblock.config.profile.profiles.Profile
import org.libreblock.util.json.Jackson
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.nio.file.Files
import kotlin.time.Duration.Companion.milliseconds

object ProfileIOManager {
    private val lock = Lock.lock()
    private val notify = SimpleLatch(0)
    private val save: MutableSet<FileStorage> = mutableSetOf()
    /** Saves that failed, tried again with the next one and at exit. */
    private val failed: MutableSet<FileStorage> = mutableSetOf()
    private val delete: MutableSet<FileStorage> = mutableSetOf()
    private val reload: MutableSet<FileStorage> = mutableSetOf()
    private val selected: MutableSet<StorageProfileManager<*>> = mutableSetOf()


    fun init() {
        Thread({ while (true) observe() }, "ProfileIO").start()
        ShutdownManager.addHook { flush() }
    }

    private fun observe() {
        lock.lock()
        notify.count = 0
        ignoreAll { delete() }
        ignoreAll { save() }
        ignoreAll { reload() }
        ignoreAll { selected() }


        lock.unlock()
        while (notify.count == 0) {
            notify.awaitOrChange()
            sleep(50.milliseconds) // sometimes changes happen very quickly, we don't want to save 10 times while in change
        }
    }

    private fun MutableSet<FileStorage>.work(worker: (Profile, FileStorage, StorageProfileManager<Profile>) -> Unit) {
        if (isEmpty()) return
        val iterator = iterator()
        while (iterator.hasNext()) {
            val storage = iterator.next()
            iterator.remove()
            val profile = storage.profile ?: continue // deleted
            val manager = storage.manager.unsafeCast<StorageProfileManager<Profile>>()
            ignoreAll { worker.invoke(profile, storage, manager) }
        }
    }

    private fun delete() {
        delete.work { profile, storage, manager ->
            storage.path.delete()
            storage.profile = null
        }
    }

    private fun save() {
        if (save.isEmpty()) return
        val retry = failed.toList()
        for (storage in retry) storage.invalid = true
        save += retry
        failed.clear()
        save.work { profile, storage, manager ->
            try {
                manager.save(profile)
            } catch (error: Exception) {
                storage.invalid = false // or no later change would be saved
                failed += storage
                val first = storage !in retry
                Log.log(LogMessageType.PROFILES, if (first) LogLevels.WARN else LogLevels.VERBOSE) { "Can not save $storage: $error" }
                if (first && failed.size == 1) SettingsNotices += SettingsNotices.notSaved(error)
            }
        }
    }

    /** Writes what still waits, before the process ends. */
    fun flush() {
        lock.lock()
        try {
            ignoreAll { delete() }
            save += failed
            ignoreAll { save() }
            ignoreAll { selected() }
        } finally {
            lock.unlock()
        }
    }

    private fun reload() {
        reload.work { profile, storage, manager ->
            val content = synchronized(storage) { // not in the middle of a save
                val bytes = Files.readAllBytes(storage.path.toPath())
                if (bytes.contentEquals(storage.written)) return@work
                Log.log(LogMessageType.PROFILES, LogLevels.INFO) { "Reloading profile $storage" }
                Jackson.MAPPER.readTree(bytes).unsafeCast<ObjectNode>().also { storage.written = null }
            }
            GameOptionsManager.reloaded(profile) { manager.update(profile, content) }
            if (storage.locked) { // the file can be read again
                storage.invalid = false
                storage.locked = false
            }
        }
    }

    private fun selected() {
        if (selected.isEmpty()) return
        val iterator = selected.iterator()
        while (iterator.hasNext()) {
            val manager = iterator.next()
            iterator.remove()
            ignoreAll { manager.saveSelected() }
        }
    }


    fun save(storage: FileStorage) {
        if (!ProfileOptions.saving) return
        lock.lock()
        save += storage
        lock.unlock()
        notify.countUp()
    }

    fun delete(storage: FileStorage) {
        lock.lock()
        save -= storage
        failed -= storage
        reload -= storage
        delete += storage
        lock.unlock()
        notify.countUp()
    }

    fun reload(storage: FileStorage) {
        lock.lock()
        reload += storage
        lock.unlock()
        notify.countUp()
    }

    fun saveSelected(manager: StorageProfileManager<*>) {
        lock.lock()
        selected += manager
        lock.unlock()
        notify.countUp()
    }
}
