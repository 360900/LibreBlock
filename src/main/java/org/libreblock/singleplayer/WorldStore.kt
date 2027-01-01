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
import org.libreblock.singleplayer.server.ServerConfig
import org.libreblock.singleplayer.server.ServerFiles
import org.libreblock.terminal.RunConfiguration
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.io.IOException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.StandardOpenOption.CREATE_NEW
import java.nio.file.StandardOpenOption.WRITE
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
        for (other in worlds) if (other.directoryName == world.directoryName && other.directSave == world.directSave) profile.worlds.remove(other)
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
    fun delete(world: SingleplayerWorld, remove: (Path) -> Unit = { Files.deleteIfExists(it) }, sleep: (Long) -> Unit = Thread::sleep): Boolean = synchronized(LOCK) {
        val deleted = try {
            val directory = directory(world)
            if (!current(world)) return false
            val nested = directory.resolve(ServerConfig.WORLD)
            val shared = otherSave(world) != null
            // A linked folder is only unlinked: never lock through it.
            when {
                Files.isSymbolicLink(directory) -> {
                    val holdsBoth = WorldFiles.hasLevel(directory) && WorldFiles.hasLevel(nested)
                    !holdsBoth && WorldFiles.delete(directory, WorldLock.FILE, {}, sleep, remove = remove)
                }
                !WorldFiles.hasLevel(saveFolder(world)) && otherSave(world)?.let(WorldFiles::candidate) == true -> false
                world.directSave || shared || managedServer(nested) != null -> {
                    if (shared) checkLegacyServer(directory)
                    val save = saveFolder(world)
                    if (Files.isSymbolicLink(save)) {
                        WorldFiles.delete(save, WorldFiles.SESSION_LOCK, {}, sleep, remove = remove)
                    } else {
                        if (!Files.isDirectory(save, NOFOLLOW_LINKS)) return false
                        val server = managedServer(save)
                        val session = WorldLock.acquireSession(save)
                        WorldFiles.delete(save, WorldFiles.SESSION_LOCK, session::close, sleep, child = server, lockChild = {
                            val child = checkNotNull(server)
                            free(child, WorldLock.acquireForDelete(child))
                        }, preserve = nested.takeIf { world.directSave && shared }, remove = remove)
                    }
                }
                else -> {
                    val lock = free(directory, WorldLock.acquireForDelete(directory))
                    WorldFiles.delete(directory, WorldLock.FILE, lock::close, sleep, remove = remove)
                }
            }
        } catch (_: IOException) {
            return false
        }
        if (deleted && profile.worlds.removeIf { it.id == world.id }) persist()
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
            directSave = false,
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

    /** A copied save stays in place; the server's working files have their own directory inside it. */
    fun saveFolder(world: SingleplayerWorld): Path = directory(world).let { if (world.directSave) it else it.resolve(ServerConfig.WORLD) }

    private fun managedServerDirectory(path: Path): Boolean {
        val marker = path.resolve(SERVER_MARKER)
        if (!Files.isDirectory(path, NOFOLLOW_LINKS) || !Files.isRegularFile(marker, NOFOLLOW_LINKS)) return false
        return try {
            when (Files.size(marker)) {
                SERVER_OWNER.length.toLong() -> Files.readString(marker) == SERVER_OWNER
                0L -> WorldLock.readOwner(path) != null // the original managed directories had an empty marker
                else -> false
            }
        } catch (_: IOException) {
            false
        }
    }

    private fun serverName(index: Int) = if (index == 0) SERVER_DIRECTORY else "$SERVER_DIRECTORY-$index"

    private fun managedServer(save: Path): Path? {
        val preferred = save.resolve(SERVER_DIRECTORY)
        if (managedServerDirectory(preferred)) return preferred
        if (!Files.isDirectory(save)) return null
        return try {
            Files.newDirectoryStream(save, "$SERVER_DIRECTORY-*").use { entries ->
                entries.mapNotNull { path ->
                    val index = path.fileName.toString().removePrefix("$SERVER_DIRECTORY-").toIntOrNull() ?: return@mapNotNull null
                    (index to path).takeIf { index > 0 && path.fileName.toString() == serverName(index) && managedServerDirectory(path) }
                }.minByOrNull { it.first }?.second
            }
        } catch (_: IOException) {
            null
        }
    }

    fun serverDirectory(world: SingleplayerWorld): Path {
        val save = saveFolder(world)
        return managedServer(save) ?: if (world.directSave || WorldFiles.hasLevel(directory(world))) freeServerDirectory(save) else directory(world)
    }

    private fun freeServerDirectory(save: Path): Path =
        generateSequence(0) { it + 1 }.map { save.resolve(serverName(it)) }.first { !Files.exists(it, NOFOLLOW_LINKS) }

    private fun prepareServerDirectory(save: Path): Path {
        // Serializes choosing a name even when another client has just made the directory but not yet marked it.
        val session = WorldLock.acquireSession(save)
        try {
            managedServer(save)?.let { return it }
            while (true) {
                val path = freeServerDirectory(save)
                try {
                    Files.createDirectory(path)
                } catch (_: FileAlreadyExistsException) {
                    continue
                }
                try {
                    Files.writeString(path.resolve(SERVER_MARKER), SERVER_OWNER, CREATE_NEW, WRITE)
                } catch (error: IOException) {
                    try {
                        Files.deleteIfExists(path)
                    } catch (cleanup: IOException) {
                        error.addSuppressed(cleanup)
                    }
                    throw error
                }
                return path
            }
        } finally {
            session.close()
        }
    }

    /** The save of the other layout in the same folder, also one of the list that lost its level data. */
    private fun otherSave(world: SingleplayerWorld): Path? {
        val folder = directory(world)
        val other = if (world.directSave) folder.resolve(ServerConfig.WORLD) else folder
        if (WorldFiles.hasLevel(other)) return other
        return other.takeIf { Files.isDirectory(it) && worlds.any { it.directoryName == world.directoryName && it.directSave != world.directSave } }
    }

    private fun current(world: SingleplayerWorld) =
        get(world.id)?.let { it.directoryName == world.directoryName && it.directSave == world.directSave } == true

    private fun checkLegacyServer(directory: Path) {
        if (WorldFiles.probe(directory.resolve(WorldLock.FILE)) != false) throw WorldLockedException(WorldLock.readOwner(directory))
        StaleProcesses.busy(directory)?.let { throw WorldInUseException(it) }
    }

    /** Whether commands were allowed: our servers keep that in their operators only, a world from elsewhere in its level data. */
    private fun commands(directory: Path, level: LevelData?): Boolean {
        if (Files.exists(directory.resolve(ServerFiles.OPERATORS))) return ServerFiles.operators(directory).any { it.level >= 4 }
        return level?.allowCommands == true
    }

    /** Reconciles entries by save layout, including copies over a folder that still has a profile entry. */
    fun adopt(): Unit = synchronized(LOCK) {
        if (!Files.isDirectory(saves)) return
        val known = HashSet<Pair<String, Boolean>>()
        var changed = profile.worlds.removeIf { !known.add(it.directoryName to it.directSave) }
        val byFolder = worlds.groupBy { it.directoryName }
        val allowed by lazy(allowList)
        Files.newDirectoryStream(saves) { folder(it.fileName.toString()) == it && Files.isDirectory(it) }.use { entries ->
            for (directory in entries) {
                val name = directory.fileName.toString()
                val direct = WorldFiles.candidate(directory)
                val nested = WorldFiles.candidate(directory.resolve(ServerConfig.WORLD))
                val existing = byFolder[name].orEmpty()
                val previous = existing.singleOrNull()
                if (direct != nested && previous != null && previous.directSave != direct) {
                    val world = previous.copy(directSave = direct, creation = null, lastExit = null, iconPath = null)
                    readAdopted(world, allowed, replaced = true)
                    profile.worlds[profile.worlds.indexOf(previous)] = world
                    changed = true
                    continue
                }
                for (layout in listOf(false, true)) {
                    if (!(if (layout) direct else nested) || existing.any { it.directSave == layout }) continue
                    val world = SingleplayerWorld(directory = name, directSave = layout)
                    readAdopted(world, allowed)
                    profile.worlds += world
                    changed = true
                }
            }
        }
        if (!changed) return
        try {
            persist()
        } catch (error: IOException) {
            Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Can not save the world list: $error" }
        }
    }

    private fun readAdopted(world: SingleplayerWorld, allowed: SymlinkAllowList, replaced: Boolean = false) {
        val save = saveFolder(world)
        val level = try {
            val file = LevelData.file(save).takeIf { Files.exists(it) } ?: LevelData.old(save)
            if (Files.isSymbolicLink(file) && !allowed.allows(Files.readSymbolicLink(file))) null else LevelData.read(file)
        } catch (_: IOException) {
            null
        }
        world.name = level?.name?.trim { it <= ' ' }?.takeIf { it.isNotEmpty() } ?: world.directoryName
        world.allowCommands = if (replaced) level?.allowCommands == true else commands(serverDirectory(world), level)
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
        return named.filter { Files.isDirectory(directory(it)) }.parallelStream().map { Optional.ofNullable(summary(it, allowList)) }.toList().mapNotNull { it.orElse(null) }.sortedWith(WorldSummary.ORDER)
    }

    /** The folder as the list shows it and quick play finds it. */
    fun label(world: SingleplayerWorld): String {
        val directory = directory(world)
        val both = !world.directSave && WorldFiles.candidate(directory) && WorldFiles.candidate(directory.resolve(ServerConfig.WORLD))
        return if (both) "${world.directoryName}/${ServerConfig.WORLD}" else world.directoryName
    }

    fun summary(world: SingleplayerWorld): WorldSummary? = summary(world, allowList())

    private fun summary(world: SingleplayerWorld, allowList: SymlinkAllowList): WorldSummary? {
        val directory = directory(world)
        val save = saveFolder(world)
        if (!WorldFiles.candidate(save) && (world.directSave || WorldFiles.candidate(directory))) return null
        val server = serverDirectory(world).takeIf { it == directory || managedServerDirectory(it) } ?: directory.takeIf { !world.directSave }
        return WorldFiles.summary(world, label(world), directory, save, allowList, server)
    }

    fun icon(summary: WorldSummary): ByteArray? = WorldFiles.icon(summary.icon, allowList())

    internal fun exclusions(world: SingleplayerWorld, server: Path = serverDirectory(world)): Set<Path> = buildSet {
        if (managedServerDirectory(server)) add(server)
        if (world.directSave) otherSave(world)?.let { add(it) }
    }

    fun rejectedLink(world: SingleplayerWorld): Path? = WorldFiles.rejectedLink(saveFolder(world), allowList(), exclude = exclusions(world))

    /** Fails with a [WorldInUseException] while a server left by a client that is gone still needs the world; that server is asked to stop. */
    fun lock(world: SingleplayerWorld): WorldLock = synchronized(LOCK) {
        val directory = directory(world)
        val save = saveFolder(world)
        if ((get(world.id) != null && !current(world)) || (!WorldFiles.hasLevel(save) && otherSave(world)?.let(WorldFiles::candidate) == true)) {
            throw NoSuchFileException(save.toString())
        }
        var server = serverDirectory(world)
        if (server != directory && !managedServerDirectory(server)) {
            if (!world.directSave) checkLegacyServer(directory)
            server = prepareServerDirectory(save)
        }
        return free(server, WorldLock.acquire(server))
    }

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
            val path = save.takeIf { session != null }
            return WorldFiles.backup(path, world.directoryName, backups, time, path?.let { GenerationRepair.mark(world, it) }, exclude = exclusions(world, client.path.parent))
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
        const val SERVER_DIRECTORY = ".libreblock-server"
        const val SERVER_MARKER = ".managed"
        const val SERVER_OWNER = "LibreBlock\n"
        val NON_ASCII = Regex("[^ -~]")
        val INVALID_FILENAME_CHARS = Regex("[<>:\"/\\\\|?*\\x00-\\x1F\\x7F]")
    }
}
