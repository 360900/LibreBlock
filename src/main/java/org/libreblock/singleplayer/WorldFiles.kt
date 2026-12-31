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
import org.libreblock.config.KeptFiles
import org.libreblock.protocol.protocol.buffers.InByteBuffer
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import org.libreblock.singleplayer.server.ServerConfig
import org.libreblock.util.nbt.tag.NBTTagTypes
import java.io.ByteArrayInputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.nio.channels.FileChannel
import java.nio.channels.OverlappingFileLockException
import java.nio.file.AccessDeniedException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.BasicFileAttributes
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.imageio.ImageIO
import kotlin.math.ceil

/** The files the world list reads and writes itself (spec ui/world-list statements 2 to 6, 31, 35, 36, 43 to 50). */
object WorldFiles {
    const val LEVEL = "level.dat"
    const val LEVEL_OLD = "level.dat_old"
    const val SESSION_LOCK = "session.lock"
    const val CORRUPTED = "level.dat_corrupted_"
    const val READ_QUOTA = 104857600
    const val READ_DEPTH = 512
    private const val GZIP_MAGIC = 0x1F
    const val DELETE_PASSES = 5
    const val DELETE_WAIT_MS = 500L
    const val STEP_ATTEMPTS = 10
    const val LOW_DISK = 67108864L
    const val BACKUP_UNIT = 1048576L
    const val BACKUP_NAME = 251
    const val WORLD_PACK = "resourcepacks/resources.zip"
    private val TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss")
    private val RESERVED = charArrayOf('/', '\n', '\r', '\t', '\u0000', '\u000c', '`', '?', '*', '\\', '<', '>', '|', '"', ':', '.')

    /** True when held by anyone or access is denied, false without the file, null for any other error (the candidate is dropped). */
    fun probe(file: Path): Boolean? = WorldLock.unlessHeld(file, true) {
        try {
            FileChannel.open(file, StandardOpenOption.WRITE).use { channel ->
                val lock = try {
                    channel.tryLock()
                } catch (_: OverlappingFileLockException) {
                    return@unlessHeld true
                }
                lock?.release()
                lock == null
            }
        } catch (_: NoSuchFileException) {
            false
        } catch (_: AccessDeniedException) {
            true
        } catch (_: IOException) {
            null
        }
    }

    /** Statement 2: a save folder holding a regular `level.dat` or `level.dat_old`. */
    fun candidate(save: Path) = Files.isRegularFile(save.resolve(LEVEL)) || Files.isRegularFile(save.resolve(LEVEL_OLD))

    /**
     * Whether [save] holds a world: `level.dat` or `level.dat_old` exists, a link or an unreadable file included, unless it is level data
     * written before the first start that the server has not initialized yet.
     */
    fun initialized(save: Path) = listOf(LEVEL, LEVEL_OLD).any { world(save.resolve(it)) }

    private fun world(file: Path): Boolean {
        if (!Files.exists(file, LinkOption.NOFOLLOW_LINKS)) return false
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) return true
        return try {
            ((read(file)["Data"] as? Map<*, *>)?.get("initialized") as? Number)?.toInt() != 0
        } catch (_: Exception) {
            true
        }
    }

    /** Whether the server restructures the files of [save] at its next start; an unreadable save is not known to need it. */
    fun needsUpgrade(save: Path): Boolean {
        val file = listOf(LEVEL, LEVEL_OLD).map(save::resolve).firstOrNull { Files.isRegularFile(it) } ?: return false
        return try {
            WorldSummary.needsUpgrade(((read(file, summary = true)["Data"] as? Map<*, *>)?.get("DataVersion") as? Number)?.toInt() ?: -1)
        } catch (_: Exception) {
            false
        }
    }

    /** A store world whose level data was written before the first start and that the server has not initialized yet: listed and handled as fresh. */
    fun pending(world: SingleplayerWorld?, save: Path) = world?.creation != null && candidate(save) && !initialized(save)

    /**
     * Statement 3: the summary of one store world, null when it is dropped. The server saves commands as not allowed and grants them from the
     * store's flag (spec protocol/server-management 70 item 4), so a store world shows that flag.
     */
    fun summary(world: SingleplayerWorld?, folder: String, directory: Path, save: Path, allowList: SymlinkAllowList): WorldSummary? {
        val base = WorldSummary(world, folder, directory, save)
        // Read before the lock is probed: a client holds the lock for as long as its server runs, so with the lock free the client of this server is gone.
        val server = StaleProcesses.detect(directory).firstOrNull()
        val busy = StaleProcesses.busy(directory) != null
        val client = probe(directory.resolve(WorldLock.FILE)) ?: return null
        if (server != null && !client) StaleProcesses.requestStop(directory, server)
        val locked = (probe(save.resolve(SESSION_LOCK)) ?: return null) || client || busy
        if (!candidate(save) || pending(world, save)) return world?.let { fresh(it, base.copy(locked = locked)) }
        val level = save.resolve(LEVEL)
        if (!Files.exists(level)) return base.copy(kind = WorldSummary.Kind.BROKEN, locked = locked, lastPlayed = modified(level) ?: modified(save.resolve(LEVEL_OLD)) ?: -1)
        if (Files.isSymbolicLink(level) && !allowList.allows(Files.readSymbolicLink(level))) return base.copy(kind = WorldSummary.Kind.LINK, locked = locked)
        return try {
            parse(read(level, summary = true), base.copy(locked = locked)).let { if (world == null) it else it.copy(allowCommands = world.allowCommands) }
        } catch (_: Exception) {
            base.copy(kind = WorldSummary.Kind.BROKEN, locked = locked, lastPlayed = modified(level) ?: modified(save.resolve(LEVEL_OLD)) ?: -1)
        }
    }

    /** A store world the server has not saved yet: its stored settings at the client's version. */
    private fun fresh(world: SingleplayerWorld, base: WorldSummary) = base.copy(
        levelName = world.name,
        lastPlayed = (world.lastPlayed ?: world.created).toEpochMilliseconds(),
        dataVersion = WorldSummary.DATA_VERSION,
        versionName = WorldSummary.VERSION_NAME,
        versionId = WorldSummary.DATA_VERSION,
        gameType = WorldSummary.GAME_TYPES.indexOf(world.gameMode.lowercase()).coerceAtLeast(0),
        hardcore = world.hardcore,
        allowCommands = world.allowCommands,
        experimental = WorldSummary.experimental(WorldRecreation.features(world)),
        dataPacks = world.creation?.enabledPacks ?: listOf("vanilla"),
        fresh = true,
    )

    private fun modified(file: Path): Long? = try {
        Files.getLastModifiedTime(file).toMillis()
    } catch (_: IOException) {
        null
    }

    /**
     * Reads a gzip-compressed named NBT file with the read quota and the depth limit; the root must be a compound.
     * With [summary] the compounds `Data` → `Player` and `Data` → `WorldGenSettings` are skipped without decoding them.
     * With [plain] the file may be uncompressed, too.
     */
    fun read(file: Path, quota: Int = READ_QUOTA, summary: Boolean = false, plain: Boolean = false): Map<String, Any> {
        val bytes = Files.newInputStream(file).buffered().use { input ->
            input.mark(1)
            val compressed = !plain || input.read() == GZIP_MAGIC
            input.reset()
            Quota(if (compressed) GZIPInputStream(input) else input, quota).readAllBytes()
        }
        if (bytes.size < 3) throw IOException("$file is truncated")
        val name = ((bytes[1].toInt() and 0xFF) shl 8) or (bytes[2].toInt() and 0xFF)
        if (bytes.size < 3 + name) throw IOException("$file is truncated")
        val root = try {
            val buffer = byteArrayOf(bytes[0]) + bytes.copyOfRange(3 + name, bytes.size)
            if (summary) SummaryReader(buffer, quota).root() else InByteBuffer(buffer).readNBT(quota, READ_DEPTH)
        } catch (error: Exception) {
            throw IOException("$file is not valid level data: ${error.message}", error)
        }
        @Suppress("UNCHECKED_CAST")
        return root as? Map<String, Any> ?: throw IOException("$file has no root compound")
    }

    private class SummaryReader(data: ByteArray, private val quota: Int) : InByteBuffer(data) {

        fun root(): Any? {
            val type = NBTTagTypes[readUnsignedByte()]
            return if (type == NBTTagTypes.COMPOUND) compound(1, false) else readNBTTag(type, 1, 0, quota, READ_DEPTH)
        }

        private fun compound(depth: Int, data: Boolean): Map<String, Any> {
            check(depth <= READ_DEPTH) { "NBT depth $depth above $READ_DEPTH" }
            val out: MutableMap<String, Any> = mutableMapOf()
            while (true) {
                val type = NBTTagTypes[readUnsignedByte()]
                if (type == NBTTagTypes.END) return out
                val key = readNbtString()
                when {
                    type == NBTTagTypes.COMPOUND && !data && key == "Data" -> out[key] = compound(depth + 1, true)
                    type == NBTTagTypes.COMPOUND && data && key in SKIPPED -> skip(type, depth + 1)
                    else -> readNBTTag(type, depth + 1, 0, quota, READ_DEPTH)?.let { out[key] = it }
                }
            }
        }

        private fun skip(type: NBTTagTypes, depth: Int) {
            if (type == NBTTagTypes.LIST || type == NBTTagTypes.COMPOUND) check(depth <= READ_DEPTH) { "NBT depth $depth above $READ_DEPTH" }
            when (type) {
                NBTTagTypes.END -> Unit
                NBTTagTypes.BYTE -> readByteArray(1)
                NBTTagTypes.SHORT -> readByteArray(2)
                NBTTagTypes.INT, NBTTagTypes.FLOAT -> readByteArray(4)
                NBTTagTypes.LONG, NBTTagTypes.DOUBLE -> readByteArray(8)
                NBTTagTypes.BYTE_ARRAY -> readByteArray(readInt())
                NBTTagTypes.STRING -> readByteArray(readUnsignedShort())
                NBTTagTypes.INT_ARRAY -> readByteArray(Math.multiplyExact(readInt(), 4))
                NBTTagTypes.LONG_ARRAY -> readByteArray(Math.multiplyExact(readInt(), 8))
                NBTTagTypes.LIST -> {
                    val element = NBTTagTypes[readUnsignedByte()]
                    val count = readInt()
                    check(element != NBTTagTypes.END || count == 0) { "NBT list of end tags with $count entries" }
                    repeat(count) { skip(element, depth + 1) }
                }

                NBTTagTypes.COMPOUND -> while (true) {
                    val entry = NBTTagTypes[readUnsignedByte()]
                    if (entry == NBTTagTypes.END) break
                    readByteArray(readUnsignedShort())
                    skip(entry, depth + 1)
                }
            }
        }

        private companion object {
            val SKIPPED = setOf("Player", "WorldGenSettings")
        }
    }

    private class Quota(input: InputStream, private val limit: Int) : FilterInputStream(input) {
        private var count = 0L

        private fun count(read: Int): Int {
            if (read > 0) count += read
            if (count > limit) throw IOException("Level data above $limit bytes")
            return read
        }

        override fun read(): Int = super.read().also { if (it >= 0) count(1) }
        override fun read(b: ByteArray, off: Int, len: Int): Int = count(super.read(b, off, len))
    }

    /** Statement 4: the summary keys of `Data`; a storage version other than 19132 or 19133 is an error. */
    fun parse(root: Map<*, *>, base: WorldSummary): WorldSummary {
        val data = root["Data"] as? Map<*, *> ?: emptyMap<Any, Any>()
        val storage = (data["version"] as? Number)?.toInt() ?: 0
        if (storage != WorldSummary.STORAGE_CURRENT && storage != WorldSummary.STORAGE_CONVERT) throw IOException("Unknown storage version $storage")
        val version = data["Version"] as? Map<*, *>
        val type = (data["GameType"] as? Number)?.toInt()?.takeIf { it in WorldSummary.GAME_TYPES.indices } ?: 0
        val settings = data["difficulty_settings"] as? Map<*, *>
        val difficulty = settings?.get("difficulty") as? String
        val hardcore = settings?.get("hardcore") as? Number
        val valid = difficulty in DIFFICULTIES && hardcore != null && settings["locked"] is Number
        return base.copy(
            kind = WorldSummary.Kind.NORMAL,
            storageVersion = storage,
            dataVersion = (data["DataVersion"] as? Number)?.toInt() ?: -1,
            lastPlayed = (data["LastPlayed"] as? Number)?.toLong() ?: 0L,
            versionName = if (version == null) "" else version["Name"] as? String ?: WorldSummary.VERSION_NAME,
            versionId = if (version == null) 0 else (version["Id"] as? Number)?.toInt() ?: WorldSummary.DATA_VERSION,
            series = (version?.get("Series") as? String) ?: WorldSummary.SERIES,
            levelName = data["LevelName"] as? String ?: "",
            gameType = type,
            hardcore = valid && hardcore!!.toInt() != 0,
            allowCommands = (data["allowCommands"] as? Number)?.let { it.toInt() != 0 } ?: (type == 1),
            experimental = WorldSummary.experimental(data["enabled_features"] as? List<*>),
            dataPacks = enabledPacks((data["DataPacks"] as? Map<*, *>)?.get("Enabled") as? List<*>),
        )
    }

    /** An empty list stays empty; a missing list, or one holding no string, falls back to the vanilla pack. */
    private fun enabledPacks(list: List<*>?): List<String> = list?.filterIsInstance<String>()?.takeIf { it.isNotEmpty() || list.isEmpty() } ?: listOf("vanilla")

    private val DIFFICULTIES = listOf("peaceful", "easy", "normal", "hard")

    /** Statement 32: the first file or directory inside [save] that is a link the allow list rejects, null when all pass. */
    fun rejectedLink(save: Path, allowList: SymlinkAllowList): Path? {
        if (!Files.isDirectory(save)) return null
        var rejected: Path? = null
        Files.walkFileTree(save, object : SimpleFileVisitor<Path>() {
            fun check(path: Path): FileVisitResult {
                if (path != save && Files.isSymbolicLink(path) && !allowList.allows(Files.readSymbolicLink(path))) {
                    rejected = path
                    return FileVisitResult.TERMINATE
                }
                return FileVisitResult.CONTINUE
            }

            override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes) = check(dir)
            override fun visitFile(file: Path, attrs: BasicFileAttributes) = check(file)
        })
        return rejected
    }

    /**
     * Statement 31: takes over [release]; deletes [directory] depth first, keeping its [lockFile] until released. Five failures in total,
     * 500 ms apart. Fails rather than touch a folder or marker that is no longer the one locked, or a marker someone holds.
     */
    fun delete(directory: Path, lockFile: String, release: () -> Unit, sleep: (Long) -> Unit = Thread::sleep, remove: (Path) -> Unit = { Files.deleteIfExists(it) }): Boolean {
        var failures = 0
        fun level(directory: Path, lockFile: String, release: () -> Unit): Boolean {
            var held = true
            try {
                val link = Files.isSymbolicLink(directory)
                if (!link && !Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) return Files.notExists(directory, LinkOption.NOFOLLOW_LINKS)
                val root = id(directory)
                val marker = directory.resolve(lockFile)
                val lock = id(marker)
                // Only the save present now; one appearing later belongs to someone else.
                val save = directory.resolve(ServerConfig.WORLD).takeIf { !link && lockFile == WorldLock.FILE }
                if (save != null && Files.isDirectory(save, LinkOption.NOFOLLOW_LINKS) && !level(save, SESSION_LOCK, WorldLock.acquireSession(save)::close)) return false
                while (true) try {
                    if (id(directory) != root) return id(directory) == null
                    if (!link) {
                        if (held) {
                            if (id(marker) != lock || !deleteContents(directory, marker, save, remove)) return false
                            held = false
                            release()
                        }
                        if (!only(directory, marker) || !removeMarker(marker, lock, remove)) return false
                    }
                    remove(directory)
                    return true
                } catch (_: IOException) {
                    if (++failures >= DELETE_PASSES) return false
                    sleep(DELETE_WAIT_MS)
                }
            } catch (_: IOException) {
                return false
            } finally {
                if (held) release()
            }
        }
        return level(directory, lockFile, release)
    }

    /** Unlinks a released [marker] only while it is still [lock] and nobody holds it. */
    private fun removeMarker(marker: Path, lock: Any?, remove: (Path) -> Unit): Boolean {
        if ((id(marker) ?: return true) != lock) return false
        FileChannel.open(marker, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS).use { channel ->
            val held = try {
                channel.tryLock()
            } catch (_: OverlappingFileLockException) {
                null
            } ?: return false
            held.use { remove(marker) }
        }
        return true
    }

    private fun only(directory: Path, marker: Path) = Files.newDirectoryStream(directory).use { entries -> entries.all { it == marker } }

    private fun id(path: Path): Any? = try {
        Files.readAttributes(path, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS).let { listOf(it.isSymbolicLink, it.isDirectory, it.fileKey()) }
    } catch (_: NoSuchFileException) {
        null
    }

    private fun deleteContents(folder: Path, marker: Path, save: Path?, remove: (Path) -> Unit): Boolean {
        Files.newDirectoryStream(folder).use { entries ->
            for (entry in entries) {
                if (entry == marker) continue
                if (Files.isDirectory(entry, LinkOption.NOFOLLOW_LINKS) && (entry == save || !deleteContents(entry, marker, save, remove))) return false
                remove(entry)
            }
        }
        return true
    }

    enum class NameResult { WRITTEN, ACCESS_FAILURE, IGNORED }

    /** Statement 35: sets `Data` → `LevelName` to [name] trimmed of characters at or below U+0020 and replaces `level.dat`. */
    fun writeName(save: Path, name: String): NameResult {
        val root = try {
            read(save.resolve(LEVEL))
        } catch (_: Exception) {
            return NameResult.ACCESS_FAILURE
        }
        val data = (root["Data"] as? Map<*, *>)?.let { LinkedHashMap(it) } ?: LinkedHashMap()
        data["LevelName"] = name.trim { it <= ' ' }
        val updated = LinkedHashMap<String, Any>(root)
        updated["Data"] = data
        return if (replace(save, updated)) NameResult.WRITTEN else NameResult.IGNORED
    }

    /** Statement 36: writes [root] to a temporary file and swaps it in for `level.dat`, keeping the old file as `level.dat_old`; false on any failure. */
    fun replace(save: Path, root: Map<String, Any>, files: FileSteps = FileSteps): Boolean {
        val temporary = try {
            val buffer = OutByteBuffer()
            buffer.writeNBT(root, false, true)
            val file = Files.createTempFile(save, "level", ".dat")
            GZIPOutputStream(Files.newOutputStream(file)).use { it.write(buffer.toArray()) }
            file
        } catch (_: Exception) {
            return false
        }
        val level = save.resolve(LEVEL)
        val old = save.resolve(LEVEL_OLD)
        if (Files.exists(level)) {
            if (!files.attempt { Files.deleteIfExists(old); !Files.exists(old) }) return false
            if (!files.attempt { files.move(level, old); Files.exists(old) }) return false
        }
        if (!files.attempt { Files.deleteIfExists(level); !Files.exists(level) }) return false
        if (files.attempt { files.move(temporary, level); Files.exists(level) }) return true
        if (Files.exists(old)) files.attempt { files.move(old, level); Files.exists(level) }
        return false
    }

    /** The file steps of statement 36, each tried up to 10 times in a row. */
    open class FileSteps {
        open fun move(from: Path, to: Path) {
            Files.move(from, to)
        }

        fun attempt(step: () -> Boolean): Boolean {
            repeat(STEP_ATTEMPTS) {
                try {
                    if (step()) return true
                } catch (_: Exception) {
                }
            }
            return false
        }

        companion object : FileSteps()
    }

    /** Statement 23: the bytes of a 64 by 64 PNG icon that is a regular file, following one allowed link; null otherwise or on any error. */
    fun icon(file: Path, allowList: SymlinkAllowList): ByteArray? = try {
        if (Files.isSymbolicLink(file) && !allowList.allows(Files.readSymbolicLink(file))) null
        else if (!Files.isRegularFile(file)) null
        else Files.readAllBytes(file).takeIf { bytes ->
            bytes.size > 8 && bytes.copyOfRange(0, 8).contentEquals(PNG) && ImageIO.read(ByteArrayInputStream(bytes))?.let { it.width == ICON_SIZE && it.height == ICON_SIZE } == true
        }
    } catch (_: Exception) {
        null
    }

    private val PNG = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
    private const val ICON_SIZE = 64

    /** Statement 37: deletes `icon.png`, ignoring errors. */
    fun resetIcon(save: Path) {
        try {
            Files.deleteIfExists(save.resolve(WorldSummary.ICON))
        } catch (_: IOException) {
        }
    }

    fun timestamp(time: LocalDateTime): String = TIME.format(time)

    /** Statement 43: the backup file name in [backups] for [folder] at [time]. */
    fun backupFile(backups: Path, folder: String, time: LocalDateTime): Path {
        var name = buildString {
            for (char in timestamp(time) + "_" + folder) append(if (char in RESERVED) '_' else char)
        }
        if (name.length > BACKUP_NAME) name = name.substring(0, BACKUP_NAME)
        if (!Files.exists(backups.resolve("$name.zip"))) return backups.resolve("$name.zip")
        var index = 1
        while (true) {
            val suffix = " ($index)"
            val base = if (name.length > 255 - suffix.length) name.substring(0, 255 - suffix.length) else name
            val file = backups.resolve("$base$suffix.zip")
            if (!Files.exists(file)) return file
            index++
        }
    }

    /** Zips every non-directory entry of [save] except `session.lock` files under [folder]; returns the zip size in bytes. The zip gets the [comment]. */
    fun backup(save: Path?, folder: String, backups: Path, time: LocalDateTime, comment: String? = null): Long {
        Files.createDirectories(backups)
        lateinit var file: Path
        // Named like a backup only once nothing is written any more: a killed client must not leave half a zip that looks like one.
        val temporary = KeptFiles.temporary(backups.resolve(UUID.randomUUID().toString()))
        try {
            zip(save, folder, temporary, comment)
        } finally {
            if (Files.exists(temporary)) file = publish(temporary, backups, folder, time)
        }
        return Files.size(file)
    }

    private fun publish(temporary: Path, backups: Path, folder: String, time: LocalDateTime): Path {
        while (true) try {
            return Files.move(temporary, backupFile(backups, folder, time))
        } catch (_: FileAlreadyExistsException) { // another client was faster
        }
    }

    private fun zip(save: Path?, folder: String, target: Path, comment: String?) {
        ZipOutputStream(Files.newOutputStream(target)).use { zip ->
            zip.setComment(comment)
            if (save == null || !Files.exists(save, LinkOption.NOFOLLOW_LINKS)) return
            Files.walkFileTree(save, object : SimpleFileVisitor<Path>() {
                override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                    if (file.fileName?.toString() == SESSION_LOCK && file != save) return FileVisitResult.CONTINUE
                    val relative = save.relativize(file).joinToString("/")
                    zip.putNextEntry(ZipEntry("$folder/$relative"))
                    Files.newInputStream(file).use { it.transferTo(zip) }
                    zip.closeEntry()
                    return FileVisitResult.CONTINUE
                }

                override fun visitFileFailed(file: Path, exc: IOException): FileVisitResult = throw exc
            })
        }
    }

    /** Statement 45: the size shown in the backup toast, in mebibytes rounded up. */
    fun backupSize(bytes: Long) = ceil(bytes / BACKUP_UNIT.toDouble()).toLong()

    /** Statement 45: the failure text, the wrapper's description around the inner error's type name and message. */
    fun backupFailure(error: Throwable) = RuntimeException(error).toString()

    /** Statement 46: the error of a full read with the summary of statement 4, null when the file has no issue. */
    fun issue(file: Path): Throwable? = try {
        parse(read(file), WorldSummary(null, "", file.parent, file.parent))
        null
    } catch (error: Throwable) {
        error
    }

    fun restorable(save: Path) = issue(save.resolve(LEVEL)) != null && issue(save.resolve(LEVEL_OLD)) == null

    /** Statement 50: moves a damaged `level.dat` aside and `level.dat_old` into its place; true also when only the last rename failed. */
    fun restore(save: Path, time: LocalDateTime, files: FileSteps = FileSteps): Boolean {
        val level = save.resolve(LEVEL)
        if (Files.exists(level)) {
            val corrupted = save.resolve(CORRUPTED + timestamp(time))
            if (!files.attempt { Files.deleteIfExists(corrupted); files.move(level, corrupted); Files.exists(corrupted) }) return false
        }
        if (!files.attempt { Files.deleteIfExists(level); !Files.exists(level) }) return false
        files.attempt { files.move(save.resolve(LEVEL_OLD), level); Files.exists(level) }
        return true
    }

    /** Statement 41 step 10: below 64 MiB of usable space; unknown space counts as enough. */
    fun lowDiskSpace(usable: Long?) = usable != null && usable < LOW_DISK

    /** Statement 41 step 9: the world's `resourcepacks/resources.zip` when it exists and is not a directory. */
    fun worldPack(save: Path): Path? = save.resolve(WORLD_PACK).takeIf { Files.exists(it) && !Files.isDirectory(it) }

    fun usableSpace(path: Path): Long? = try {
        var existing = path
        while (!Files.exists(existing)) existing = existing.parent ?: return null
        Files.getFileStore(existing).usableSpace
    } catch (_: Exception) {
        null
    }
}
