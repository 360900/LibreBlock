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

import org.libreblock.assets.pack.SymlinkAllowList
import org.libreblock.config.profile.storage.FileStorage
import org.libreblock.config.profile.storage.StorageProfileManager
import org.libreblock.data.language.OwnFileError
import org.libreblock.data.language.OwnText
import org.libreblock.singleplayer.creation.GenerationRepair
import org.libreblock.singleplayer.server.LevelData
import org.libreblock.singleplayer.server.ServerFiles
import org.libreblock.singleplayer.server.ServerConfig
import org.libreblock.terminal.RunConfiguration
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.io.IOException
import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.time.LocalDateTime
import java.util.Optional
import java.util.UUID
import kotlin.time.Clock
import kotlin.time.Instant

class WorldStore(
    val root: Path = RunConfiguration.home.resolve("singleplayer"),
    private val manager: StorageProfileManager<SingleplayerProfile> = SingleplayerProfileManager.INSTANCE,
    private val allowList: () -> SymlinkAllowList = { SymlinkAllowList.read(RunConfiguration.home.resolve(SymlinkAllowList.FILE)) },
) {
    private val profile get() = manager.selected

    val worlds: List<SingleplayerWorld> get() = profile.worlds.toList()

    fun load() = manager.load()

    fun get(id: UUID): SingleplayerWorld? = profile.worlds.firstOrNull { it.id == id }

    /** A world with a [SingleplayerWorld.directory] (the folder proposal of spec ui/world-create statement 79) gets that folder and may have an empty name. */
    fun create(world: SingleplayerWorld = SingleplayerWorld()): SingleplayerWorld = synchronized(LOCK) {
        val name = world.name.trim { it <= ' ' }
        require(name.isNotEmpty() || world.directory != null) { "World name must not be blank" }
        require(get(world.id) == null) { "World ${world.id} already exists" }

        world.name = name
        world.directory = world.directory ?: uniqueDirectory(name)
        Files.createDirectories(directory(world))
        // a scan may have found the new folder first
        for (other in worlds) if (other.directoryName == world.directoryName) profile.worlds.remove(other)
        profile.worlds += world
        persist()
        return world
    }

    /** Writes the name into a [saved] save (spec ui/world-list statement 35) and, when not blank, into the store entry. */
    private fun rename(world: SingleplayerWorld, name: String, saved: Boolean): WorldFiles.NameResult {
        val result = if (saved) WorldFiles.writeName(saveFolder(world), name) else WorldFiles.NameResult.WRITTEN
        val trimmed = name.trim { it <= ' ' }
        if (result != WorldFiles.NameResult.ACCESS_FAILURE && trimmed.isNotEmpty()) {
            world.name = trimmed
            save(world)
        }
        return result
    }

    fun markPlayed(world: SingleplayerWorld, time: Instant = Clock.System.now()): SingleplayerWorld {
        world.lastPlayed = time
        if (get(world.id) != null) save(world)
        return world
    }

    /** A reload of the profile replaces its entries with new objects: [world] takes the place of the one with its id. */
    fun save(world: SingleplayerWorld): Unit = synchronized(LOCK) {
        val index = profile.worlds.indexOfFirst { it.id == world.id }
        require(index >= 0) { "World ${world.id} is not in this store" }
        if (profile.worlds[index] !== world) profile.worlds[index] = world
        persist()
    }

    /** Delete the save under the server's session lock, then its enclosing server directory under our lock (spec ui/world-list statement 31). */
    fun delete(world: SingleplayerWorld, remove: (Path) -> Unit = { Files.deleteIfExists(it) }, sleep: (Long) -> Unit = Thread::sleep): Boolean {
        val deleted = try {
            val directory = directory(world)
            if (worlds.firstOrNull { it.directoryName == world.directoryName }?.id != world.id) return false // the folder of another world by now
            // A linked folder is only unlinked: never lock through it.
            val lock = if (Files.isSymbolicLink(directory)) null else free(directory, WorldLock.acquireForDelete(directory))
            WorldFiles.delete(directory, WorldLock.FILE, { lock?.close() }, sleep, remove)
        } catch (_: IOException) {
            return false
        }
        if (deleted) synchronized(LOCK) { if (profile.worlds.removeIf { it.id == world.id }) persist() }
        return deleted
    }

    fun recreate(world: SingleplayerWorld): SingleplayerWorld {
        val fresh = world.copy(
            id = UUID.randomUUID(),
            created = Clock.System.now(),
            lastPlayed = null,
            lastExit = null,
            serverVersion = "",
            iconPath = null,
            directory = null,
        )
        create(fresh)
        delete(world)
        return fresh
    }

    val saves: Path get() = root.resolve("worlds")
    val backups: Path get() = root.resolve("backups")

    /** The folder [name] directly in [saves]; null where the system would look elsewhere, or can not name it, as an umlaut without a UTF-8 locale. */
    fun folder(name: String): Path? {
        if (!SingleplayerWorld.isFolderName(name)) return null
        return try {
            saves.resolve(name).takeIf { it.parent == saves && it.fileName.toString() == name }
        } catch (_: InvalidPathException) {
            null
        }
    }

    fun directory(world: SingleplayerWorld): Path = folder(world.directoryName) ?: throw OwnFileError(OwnText("singleplayer.error.folder.unreachable", world.directoryName))

    /** The save folder the server keeps the world in. */
    fun saveFolder(world: SingleplayerWorld): Path = directory(world).resolve(ServerConfig.WORLD)

    /** Whether commands were allowed: our servers keep that in their operators only, a world from elsewhere in its level data. */
    private fun commands(directory: Path, level: LevelData?): Boolean {
        if (Files.exists(directory.resolve(ServerFiles.OPERATORS))) return ServerFiles.operators(directory).any { it.level >= 4 }
        return level?.allowCommands == true
    }

    /** Gives every world folder without an entry one, as after a damaged or lost profile, and leaves one entry for each folder. */
    fun adopt(): Unit = synchronized(LOCK) {
        if (!Files.isDirectory(saves)) return
        val known = HashSet<String>()
        val twice = worlds.filter { !known.add(it.directoryName) }
        val found = Files.newDirectoryStream(saves) { it.fileName.toString() !in known && folder(it.fileName.toString()) == it && Files.isDirectory(it) }.use { it.map { folder -> SingleplayerWorld(directory = folder.fileName.toString()) } }
            .filter { WorldFiles.candidate(saveFolder(it)) }
        if (found.isEmpty() && twice.isEmpty()) return
        for (world in twice) profile.worlds.removeAt(profile.worlds.indexOfLast { it === world })
        for (world in found) {
            val level = try {
                LevelData.read(LevelData.file(saveFolder(world)))
            } catch (_: IOException) {
                null
            }
            world.name = level?.name?.trim { it <= ' ' }?.takeIf { it.isNotEmpty() } ?: world.directoryName
            world.allowCommands = commands(directory(world), level)
        }
        profile.worlds += found
        try {
            persist()
        } catch (error: IOException) {
            Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Can not save the world list: $error" }
        }
    }

    /**
     * The sorted summaries of every store world, read in parallel; fails when the folder can not be listed.
     * A world without its folder is left out but keeps its entry: its drive may only be unplugged, or the locale of this start can not name it.
     */
    fun summaries(): List<WorldSummary> {
        if (Files.exists(saves) && !Files.isDirectory(saves)) throw OwnFileError(OwnText("singleplayer.error.folder.no_folder", saves.toString()))
        Files.createDirectories(saves)
        val allowList = allowList()
        val (named, unnamed) = worlds.partition { folder(it.directoryName) != null }
        if (unnamed.isNotEmpty()) Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Skipping worlds whose folders can not be named with the encoding ${System.getProperty("sun.jnu.encoding")}: ${unnamed.joinToString { it.directoryName }}" }
        return named.filter { Files.isDirectory(directory(it)) }.parallelStream().map { Optional.ofNullable(WorldFiles.summary(it, it.directoryName, directory(it), saveFolder(it), allowList)) }.toList().mapNotNull { it.orElse(null) }.sortedWith(WorldSummary.ORDER)
    }

    fun summary(world: SingleplayerWorld): WorldSummary? = WorldFiles.summary(world, world.directoryName, directory(world), saveFolder(world), allowList())

    fun icon(summary: WorldSummary): ByteArray? = WorldFiles.icon(summary.icon, allowList())

    fun rejectedLink(world: SingleplayerWorld): Path? = WorldFiles.rejectedLink(saveFolder(world), allowList())

    /** Fails with a [WorldInUseException] while a server left by a client that is gone still needs the world; that server is asked to stop. */
    fun lock(world: SingleplayerWorld): WorldLock = directory(world).let { free(it, WorldLock.acquire(it)) }

    private fun free(directory: Path, lock: WorldLock): WorldLock {
        val server = StaleProcesses.busy(directory) ?: return lock
        StaleProcesses.requestStop(directory, server)
        lock.close()
        throw WorldInUseException(server)
    }

    /** The locks of Edit, Re-Create and Open; without [create] an absent save stays uncreated. */
    fun access(world: SingleplayerWorld, create: Boolean = true) = Access(world, create)

    /** The client lock and the save's `session.lock`, the latter once the save exists. */
    inner class Access internal constructor(private val world: SingleplayerWorld, create: Boolean) : AutoCloseable {
        private val client = lock(world)
        private var session: WorldLock? = null
        val save = saveFolder(world)

        init {
            try {
                if (create || Files.exists(save, NOFOLLOW_LINKS)) session = WorldLock.acquireSession(save)
            } catch (error: Throwable) {
                client.close()
                throw error
            }
        }

        /** Whether the save has been written by the server and is held here. */
        val saved get() = session != null && WorldFiles.candidate(save) && !WorldFiles.pending(world, save)

        /** Takes the lock of a save written since, after its link check; false when another process holds it or a link is rejected. */
        fun owns(): Boolean {
            if (session != null || !Files.exists(save, NOFOLLOW_LINKS)) return true
            if (rejectedLink(world) != null) return false
            session = try {
                WorldLock.acquireSession(save)
            } catch (_: IOException) {
                return false
            }
            return true
        }

        fun rename(name: String): WorldFiles.NameResult = if (owns()) this@WorldStore.rename(world, name, saved) else WorldFiles.NameResult.ACCESS_FAILURE

        /** False when the save is held elsewhere. */
        fun resetIcon(): Boolean {
            if (!owns()) return false
            if (session != null) WorldFiles.resetIcon(save)
            return true
        }

        /** Zips the save into the backups folder, empty while it does not exist; returns the zip size. */
        fun backup(time: LocalDateTime = LocalDateTime.now()): Long {
            if (!owns()) throw WorldLockedException(null)
            return WorldFiles.backup(save.takeIf { session != null }, world.directoryName, backups, time, if (session != null) GenerationRepair.mark(world, save) else null)
        }

        override fun close() {
            try {
                session?.close()
            } finally {
                client.close()
            }
        }
    }

    private fun uniqueDirectory(name: String): String {
        val base = sanitizeDirectoryName(name).let { if (folder(it) == null) it.replace(NON_ASCII, "_") else it }
        val taken = profile.worlds.mapNotNullTo(mutableSetOf()) { it.directory }
        var candidate = base
        var suffix = 1
        while (candidate in taken || Files.exists(saves.resolve(candidate))) {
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
        /** Every screen has its own store, but they all share the profile and the folders. */
        val LOCK = Any()
        val NON_ASCII = Regex("[^ -~]")
        val INVALID_FILENAME_CHARS = Regex("[<>:\"/\\\\|?*\\x00-\\x1F\\x7F]")
    }
}
