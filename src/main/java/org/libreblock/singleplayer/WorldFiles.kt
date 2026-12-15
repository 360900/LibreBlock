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
import org.libreblock.protocol.protocol.buffers.InByteBuffer
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import org.libreblock.singleplayer.server.ServerConfig
import java.io.ByteArrayInputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.nio.channels.FileChannel
import java.nio.channels.OverlappingFileLockException
import java.nio.file.AccessDeniedException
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
    const val DELETE_PASSES = 5
    const val DELETE_WAIT_MS = 500L
    const val STEP_ATTEMPTS = 10
    const val LOW_DISK = 67108864L
    const val BACKUP_UNIT = 1048576L
    const val BACKUP_NAME = 251
    const val WORLD_PACK = "resourcepacks/resources.zip"
    private val TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss")
    private val RESERVED = charArrayOf('/', '\n', '\r', '\t', '\u0000', '\u000c', '`', '?', '*', '\\', '<', '>', '|', '"', ':', '.')

    /** Statement 3 step 1: true when held elsewhere or access is denied, false without the file, null for any other error (the candidate is dropped). */
    fun probe(file: Path): Boolean? = WorldLock.unlessHeld(file) {
        try {
            FileChannel.open(file, StandardOpenOption.WRITE).use { channel ->
                val lock = try {
                    channel.tryLock()
                } catch (_: OverlappingFileLockException) {
                    return@unlessHeld null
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
     * Statement 3: the summary of one store world, null when it is dropped. The server saves commands as not allowed and grants them from the
     * store's flag (spec protocol/server-management 70 item 4), so a store world shows that flag.
     */
    fun summary(world: SingleplayerWorld?, folder: String, directory: Path, save: Path, allowList: SymlinkAllowList): WorldSummary? {
        val base = WorldSummary(world, folder, directory, save)
        val client = probe(directory.resolve(WorldLock.FILE)) ?: return null
        val locked = (probe(save.resolve(SESSION_LOCK)) ?: return null) || client
        if (!candidate(save)) return world?.let { fresh(it, base.copy(locked = locked)) }
        val level = save.resolve(LEVEL)
        if (!Files.exists(level)) return base.copy(kind = WorldSummary.Kind.BROKEN, locked = locked, lastPlayed = modified(level) ?: modified(save.resolve(LEVEL_OLD)) ?: -1)
        if (Files.isSymbolicLink(level) && !allowList.allows(Files.readSymbolicLink(level))) return base.copy(kind = WorldSummary.Kind.LINK, locked = locked)
        return try {
            parse(read(level), base.copy(locked = locked)).let { if (world == null) it else it.copy(allowCommands = world.allowCommands) }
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
        fresh = true,
    )

    private fun modified(file: Path): Long? = try {
        Files.getLastModifiedTime(file).toMillis()
    } catch (_: IOException) {
        null
    }

    /** Reads a gzip-compressed named NBT file with the read quota and depth limit of statement 3; the root must be a compound. */
    fun read(file: Path, quota: Int = READ_QUOTA): Map<String, Any> {
        val bytes = GZIPInputStream(Files.newInputStream(file)).use { Quota(it, quota).readAllBytes() }
        if (bytes.size < 3) throw IOException("$file is truncated")
        val name = ((bytes[1].toInt() and 0xFF) shl 8) or (bytes[2].toInt() and 0xFF)
        if (bytes.size < 3 + name) throw IOException("$file is truncated")
        val root = try {
            InByteBuffer(byteArrayOf(bytes[0]) + bytes.copyOfRange(3 + name, bytes.size)).readNBT(quota, READ_DEPTH)
        } catch (error: Exception) {
            throw IOException("$file is not valid level data: ${error.message}", error)
        }
        @Suppress("UNCHECKED_CAST")
        return root as? Map<String, Any> ?: throw IOException("$file has no root compound")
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
        )
    }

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

    /** One retry budget for the whole delete: at most five failures total and four 500 ms waits; the fifth failure is terminal (spec ui/world-list 31). */
    private class DeleteRetries(private val sleep: (Long) -> Unit) {
        private var failures = 0

        fun failed(): Boolean {
            failures++
            if (failures >= DELETE_PASSES) return false
            sleep(DELETE_WAIT_MS)
            return true
        }
    }

    private inline fun deletePasses(retries: DeleteRetries, attempt: (Int) -> Boolean): Boolean {
        var pass = 0
        while (true) {
            pass++
            try {
                return attempt(pass)
            } catch (_: WorldLockedException) {
                return false
            } catch (_: IOException) {
                if (!retries.failed()) return false
            }
        }
    }

    /** A linked server directory has no lock of its own. Never resolve a child through it. */
    internal fun deleteLink(link: Path, sleep: (Long) -> Unit, remove: (Path) -> Unit = { Files.deleteIfExists(it) }): Boolean =
        deleteLink(link, DeleteRetries(sleep), remove)

    private fun deleteLink(link: Path, retries: DeleteRetries, remove: (Path) -> Unit): Boolean = deletePasses(retries) {
        if (!Files.isSymbolicLink(link)) return@deletePasses Files.notExists(link, LinkOption.NOFOLLOW_LINKS)
        remove(link)
        true
    }

    /** Statement 31: takes over [release] for the caller's lock, including on failure. Up to 5 depth-first passes 500 ms apart. */
    fun delete(directory: Path, lockFile: String, release: () -> Unit, sleep: (Long) -> Unit = Thread::sleep, remove: (Path) -> Unit = { Files.deleteIfExists(it) }): Boolean =
        delete(directory, lockFile, release, sleep, remove, DeleteRetries(sleep))

    private fun delete(directory: Path, lockFile: String, release: () -> Unit, sleep: (Long) -> Unit, remove: (Path) -> Unit, retries: DeleteRetries): Boolean {
        var unlock: (() -> Unit)? = release
        fun releaseLock() {
            val close = unlock ?: return
            unlock = null
            close()
        }

        try {
            val root = attributesNoFollow(directory) ?: return true
            if (!root.isDirectory) return false
            val marker = directory.resolve(lockFile)
            var locked = attributesNoFollow(marker)
            // Handle the original save once. A directory found here by any enclosing pass is a different save.
            val save = if (lockFile == WorldLock.FILE) directory.resolve(ServerConfig.WORLD) else null
            if (save != null && Files.isDirectory(save, LinkOption.NOFOLLOW_LINKS)) {
                val session = WorldLock.acquireSession(save)
                if (!delete(save, SESSION_LOCK, session::close, sleep, remove, retries)) return false
            }

            // Contents are only retried while the lock is still ours.
            var finished = false
            val deleted = deletePasses(retries) { pass ->
                // An open lock on a renamed file no longer protects the tree at this path.
                val current = attributesNoFollow(directory) ?: return@deletePasses true
                if (!current.isDirectory || current.fileKey() != root.fileKey()) return@deletePasses false
                // Renew only for a filesystem without a lock identity across a wait; content failures keep the held lock.
                val previous = locked
                if (unlock == null || (pass > 1 && previous != null && previous.fileKey() == null)) {
                    releaseLock()
                    val lock = when (lockFile) {
                        SESSION_LOCK -> WorldLock.acquireSession(directory)
                        WorldLock.FILE -> WorldLock.acquireForDelete(directory)
                        else -> return@deletePasses false
                    }
                    unlock = lock::close
                    locked = attributesNoFollow(marker) ?: return@deletePasses false
                } else if (attributesNoFollow(marker)?.fileKey() != previous?.fileKey()) return@deletePasses false

                if (!deleteContents(directory, marker, save, remove)) return@deletePasses false
                finished = true
                true
            }
            if (!deleted) return false
            if (!finished) return true

            val current = attributesNoFollow(directory) ?: return true
            if (!current.isDirectory || current.fileKey() != root.fileKey()) return false
            val expectedMarker = attributesNoFollow(marker)
            if ((locked == null) != (expectedMarker == null) || (locked != null && expectedMarker?.fileKey() != locked.fileKey())) return false

            // The reviewed release order is kept: the caller's lock is gone before the marker and directory are unlinked.
            releaseLock()
            if (expectedMarker != null && !removeMarker(directory, root.fileKey(), marker, expectedMarker.fileKey(), retries, remove)) return false
            return removeDirectory(directory, root.fileKey(), retries, remove)
        } catch (_: IOException) {
            return false
        } finally {
            releaseLock()
        }
    }

    /** Runs after release: only unlinks the same, unheld marker while the folder still holds nothing else. */
    private fun removeMarker(directory: Path, directoryKey: Any?, marker: Path, markerKey: Any?, retries: DeleteRetries, remove: (Path) -> Unit): Boolean {
        while (true) {
            try {
                val currentDirectory = attributesNoFollow(directory) ?: return true
                if (!currentDirectory.isDirectory || currentDirectory.fileKey() != directoryKey) return false
                val currentMarker = attributesNoFollow(marker) ?: return true
                if (!currentMarker.isRegularFile || (markerKey != null && currentMarker.fileKey() != markerKey)) return false
                if (!containsOnly(directory, marker)) return false
                val channel = try {
                    FileChannel.open(marker, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS)
                } catch (_: NoSuchFileException) {
                    return true
                }
                channel.use {
                    val lock = try {
                        channel.tryLock()
                    } catch (_: OverlappingFileLockException) {
                        null
                    }
                    if (lock == null) return false
                    try {
                        val latest = attributesNoFollow(marker) ?: return true
                        if (!latest.isRegularFile || (markerKey != null && latest.fileKey() != markerKey) || latest.fileKey() != currentMarker.fileKey()) return false
                        if (!containsOnly(directory, marker)) return false
                        remove(marker)
                        return true
                    } finally {
                        try {
                            lock.release()
                        } catch (_: IOException) {
                        }
                    }
                }
            } catch (_: IOException) {
                if (!retries.failed()) return false
            }
        }
    }

    /** Runs after release: retries the final folder unlink only while it is still the same empty folder. */
    private fun removeDirectory(directory: Path, directoryKey: Any?, retries: DeleteRetries, remove: (Path) -> Unit): Boolean {
        while (true) {
            try {
                val current = attributesNoFollow(directory) ?: return true
                if (!current.isDirectory || current.fileKey() != directoryKey) return false
                if (!isEmptyDirectory(directory)) return false
                val latest = attributesNoFollow(directory) ?: return true
                if (!latest.isDirectory || latest.fileKey() != directoryKey) return false
                remove(directory)
                return true
            } catch (_: IOException) {
                if (!retries.failed()) return false
            }
        }
    }

    private fun containsOnly(directory: Path, marker: Path): Boolean = Files.newDirectoryStream(directory).use { entries ->
        var found = false
        for (entry in entries) {
            if (entry.fileName != marker.fileName || found) return false
            found = true
        }
        found
    }

    private fun isEmptyDirectory(directory: Path): Boolean = Files.newDirectoryStream(directory).use { entries -> !entries.iterator().hasNext() }

    private fun attributesNoFollow(path: Path) = try {
        Files.readAttributes(path, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
    } catch (_: NoSuchFileException) {
        null
    }

    private fun deleteContents(folder: Path, marker: Path, save: Path?, remove: (Path) -> Unit): Boolean {
        Files.newDirectoryStream(folder).use { entries ->
            for (entry in entries) {
                if (entry == marker) continue
                val attributes = attributesNoFollow(entry) ?: continue
                if (attributes.isDirectory) {
                    if (entry == save || !deleteContents(entry, marker, save, remove)) return false
                }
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

    /** Statement 44: zips every non-directory entry of [save] except `session.lock` files under [folder]; returns the zip size in bytes. */
    fun backup(save: Path, folder: String, backups: Path, time: LocalDateTime): Long {
        Files.createDirectories(backups)
        val file = backupFile(backups, folder, time)
        ZipOutputStream(Files.newOutputStream(file)).use { zip ->
            if (!Files.exists(save, LinkOption.NOFOLLOW_LINKS)) return@use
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
        return Files.size(file)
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
