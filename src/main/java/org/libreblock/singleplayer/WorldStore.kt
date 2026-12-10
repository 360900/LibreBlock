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

import org.libreblock.config.profile.storage.FileStorage
import org.libreblock.config.profile.storage.StorageProfileManager
import org.libreblock.terminal.RunConfiguration
import java.nio.file.Files
import java.nio.file.Path
import java.util.UUID
import kotlin.time.Clock
import kotlin.time.Instant

class WorldStore(
    val root: Path = RunConfiguration.home.resolve("singleplayer"),
    private val manager: StorageProfileManager<SingleplayerProfile> = SingleplayerProfileManager.INSTANCE,
) {
    private val profile get() = manager.selected

    val worlds: List<SingleplayerWorld> get() = profile.worlds.toList()

    fun load() = manager.load()

    fun get(id: UUID): SingleplayerWorld? = profile.worlds.firstOrNull { it.id == id }

    fun create(world: SingleplayerWorld = SingleplayerWorld()): SingleplayerWorld {
        val name = world.name.trim()
        require(name.isNotEmpty()) { "World name must not be blank" }
        require(get(world.id) == null) { "World ${world.id} already exists" }

        world.name = name
        world.directory = uniqueDirectory(name)
        profile.worlds += world
        persist()
        Files.createDirectories(directory(world))
        return world
    }

    fun rename(world: SingleplayerWorld, name: String): SingleplayerWorld {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "World name must not be blank" }
        world.name = trimmed
        save(world)
        return world
    }

    fun markPlayed(world: SingleplayerWorld, time: Instant = Clock.System.now()): SingleplayerWorld {
        world.lastPlayed = time
        save(world)
        return world
    }

    fun save(world: SingleplayerWorld) {
        require(profile.worlds.contains(world)) { "World ${world.id} is not in this store" }
        persist()
    }

    fun delete(world: SingleplayerWorld) {
        if (!profile.worlds.remove(world)) return
        persist()
        directory(world).toFile().deleteRecursively()
    }

    fun recreate(world: SingleplayerWorld): SingleplayerWorld {
        val fresh = world.copy(
            id = UUID.randomUUID(),
            created = Clock.System.now(),
            lastPlayed = null,
            lastExit = null,
            pumpkinVersion = "",
            bridgeVersion = null,
            iconPath = null,
            directory = null,
        )
        create(fresh)
        delete(world)
        return fresh
    }

    fun directory(world: SingleplayerWorld): Path = root.resolve("worlds").resolve(world.directoryName)

    fun lock(world: SingleplayerWorld): WorldLock = WorldLock.acquire(directory(world))

    private fun uniqueDirectory(name: String): String {
        val base = sanitizeDirectoryName(name)
        val taken = profile.worlds.mapNotNullTo(mutableSetOf()) { it.directory }
        var candidate = base
        var suffix = 1
        while (candidate in taken || Files.exists(root.resolve("worlds").resolve(candidate))) {
            candidate = "$base (${suffix++})"
        }
        return candidate
    }

    private fun persist() {
        val storage = profile.storage as? FileStorage ?: error("World store is not loaded")
        storage.invalid = true
        manager.save(profile)
    }

    private fun sanitizeDirectoryName(name: String): String {
        val sanitized = name.replace(INVALID_FILENAME_CHARS, "_").trim().trimEnd('.', ' ')
        return if (sanitized.isEmpty() || sanitized == "." || sanitized == "..") "world" else sanitized
    }

    private companion object {
        val INVALID_FILENAME_CHARS = Regex("[<>:\"/\\\\|?*\\x00-\\x1F\\x7F]")
    }
}
