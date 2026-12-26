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

import de.bixilon.kutil.os.OSTypes
import de.bixilon.kutil.os.PlatformInfo
import java.io.IOException
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.channels.Channels
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.file.AccessDeniedException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.CopyOption
import java.nio.file.FileAlreadyExistsException
import java.nio.file.FileSystemException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.BasicFileAttributes
import java.nio.file.attribute.FileAttribute
import java.nio.file.attribute.FileTime
import java.nio.file.attribute.PosixFilePermission
import java.nio.file.attribute.PosixFilePermissions
import java.time.Duration
import java.time.Instant
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.locks.LockSupport
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlin.math.max
import kotlin.math.min

/** Replaces files without a moment in which a kill or a full disk loses them, and keeps damaged ones next to their place, under a name nothing has yet. */
object KeptFiles {
    /** The steps of [replace] that a disk may refuse. Tests replace it: a full disk, a kill or a mounted file needs root, and a file system of their own has no [java.io.File]s, which the profiles use. */
    internal open class Disk {
        /** Whether a file that another program has open can not be moved or replaced. */
        open val locks get() = PlatformInfo.OS == OSTypes.WINDOWS

        open fun create(file: Path, vararg attributes: FileAttribute<*>): FileChannel = FileChannel.open(file, setOf(StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE), *attributes)

        /** Opens the existing [file] with its content. */
        open fun open(file: Path): FileChannel = FileChannel.open(file, StandardOpenOption.WRITE)

        open fun write(file: Path, channel: FileChannel, buffer: ByteBuffer, position: Long) {
            var next = position
            while (buffer.hasRemaining()) next += channel.write(buffer, next)
        }

        /** Waits until the disk has [file] whole. */
        open fun force(file: Path, channel: FileChannel) = channel.force(true)

        /** Waits until the disk has the new names in [folder], or a power loss may bring the old file back; Windows opens no folder. */
        open fun forceFolder(folder: Path) {
            if (PlatformInfo.OS == OSTypes.WINDOWS) return
            FileChannel.open(folder, StandardOpenOption.READ).use { it.force(true) }
        }

        open fun truncate(file: Path, channel: FileChannel, size: Long) {
            channel.truncate(size)
        }

        open fun move(source: Path, target: Path, vararg options: CopyOption) {
            Files.move(source, target, *options)
        }

        /** The lock on the file of [channel]; null while another process has it. */
        open fun lock(channel: FileChannel): FileLock? = channel.tryLock()

        /** The free bytes where [file] is; null where the system does not tell. */
        open fun space(file: Path): Long? = try {
            Files.getFileStore(file).let { if (it.totalSpace > 0) it.usableSpace else null }
        } catch (_: Exception) {
            null
        }
    }

    @Volatile
    internal var disk = Disk()

    /** The process id shows whether the writer still runs; the random part tells apart two sandboxes that count their processes alike. */
    private val PROCESS = ".${ProcessHandle.current().pid()}-${UUID.randomUUID().toString().substring(0, 8)}-"
    private val PATTERN = Regex(".+\\.(\\d{1,18})-[0-9a-f]{8}(-\\d+)?\\.tmp")
    private val OWN = Regex(Regex.escape(PROCESS) + "\\d+\\.tmp$")
    private val number = AtomicLong()

    /** The complete new content of a file whose replacement did not finish. */
    private const val UNSAVED = ".unsaved"

    /** The first byte of a file while it is written in place. None of the files starts with it otherwise, so it tells a cut off one from one that something else wrote. */
    private const val TORN: Byte = 0

    /** A younger file may belong to a client in another sandbox, whose process is not visible here. */
    private val LEFT_OVER = Duration.ofMinutes(10)
    private val cleaned = HashSet<Path>()

    /** Each file has one of these for the whole process. */
    private val locks = Array(64) { ReentrantLock() }

    /** A virus scanner or an indexer opens new files for a moment, and Windows moves no open file. */
    private const val MOVES = 6
    private const val MOVE_DELAY = 20_000_000L

    /** The files that stayed held for all [MOVES]: the next save does not wait for them again. */
    private val held: MutableSet<Path> = ConcurrentHashMap.newKeySet()

    private val PRIVATE = PosixFilePermissions.fromString("rw-------")
    private val OWNER = PosixFilePermissions.fromString("rwx------")

    // mode bits of a folder
    private const val STICKY = 0b01_000_000_000
    private const val GROUP_WRITES = 0b00_000_010_000

    /** It hands on its group, or everybody writes to it. */
    private const val SHARED = 0b10_000_000_010

    /** For what may fail without harm: null then, without a word in the log. */
    private inline fun <T> quietly(action: () -> T): T? = try {
        action()
    } catch (_: Exception) {
        null
    }

    /** A new place to write [file] before it is replaced: no other call and no other client with the same folders has it. */
    fun temporary(file: Path): Path {
        file.toAbsolutePath().parent?.let { if (synchronized(cleaned) { cleaned.add(it) }) quietly { clean(it) } }
        return file.resolveSibling("${file.fileName}$PROCESS${number.incrementAndGet()}.tmp")
    }

    /** The file that a [temporary] or unfinished one is for, any other [path] as it is. */
    fun target(path: Path): Path {
        val name = path.fileName?.toString() ?: return path
        return path.resolveSibling(name.replace(OWN, "").removeSuffix(UNSAVED))
    }

    /** Removes what processes that are gone left in [folder] when they were killed during a save. */
    internal fun clean(folder: Path) {
        if (!Files.isDirectory(folder)) return
        val files = Files.newDirectoryStream(folder, "*.tmp").use { it.toList() }
        for (file in files) {
            val name = file.fileName.toString()
            val process = PATTERN.matchEntire(name)?.groupValues?.get(1)?.toLong() ?: continue
            if (OWN.containsMatchIn(name)) continue
            quietly { if (Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) && abandoned(process, Files.getLastModifiedTime(file).toInstant())) Files.delete(file) }
        }
    }

    private fun abandoned(process: Long, written: Instant): Boolean {
        if (written.isAfter(Instant.now() - LEFT_OVER)) return false
        val handle = ProcessHandle.of(process).orElse(null) ?: return true
        return handle.info().startInstant().orElse(null)?.isAfter(written) == true // the id is used again
    }

    private inline fun Path.kept(suffix: String, taken: (Path) -> Path?): Path {
        var number = 0
        while (true) {
            val target = resolveSibling("$fileName$suffix${if (number == 0) "" else ".$number"}")
            if (!Files.exists(target, LinkOption.NOFOLLOW_LINKS)) return target
            taken(target)?.let { return it }
            number++
        }
    }

    /** Sets [file] aside, or its unfinished content if that is what [readable] gives. A [private] one is closed to other users. */
    fun move(file: Path, suffix: String, private: Boolean = false): Path = exclusive(file) {
        val source = readable(file, private)
        if (private) narrow(source)
        Files.move(source, file.kept(suffix) { null })
    }

    /** Deletes [file] and what an unfinished replacement left, which would bring it back. */
    fun delete(file: Path) = exclusive(file) {
        Files.deleteIfExists(unsaved(resolve(file))) // first: a kill between the two leaves the file as it was
        Files.deleteIfExists(file)
    }

    /** Deletes the files that [move] and [copy] kept of [file] under [suffix], but for [newest], or else the one written last, and the largest: the newest may be empty. */
    fun prune(file: Path, suffix: String, newest: Path? = null) {
        val name = Regex(Regex.escape("${file.fileName}$suffix") + "(\\.\\d+)?")
        val files = Files.newDirectoryStream(file.toAbsolutePath().parent).use { it.toList() }.filter { name.matches(it.fileName.toString()) && Files.isRegularFile(it, LinkOption.NOFOLLOW_LINKS) }
            .sortedByDescending { Files.getLastModifiedTime(it) }
        val keep = setOf(newest?.fileName ?: files.firstOrNull()?.fileName, files.maxByOrNull { Files.size(it) }?.fileName)
        for (kept in files) if (kept.fileName !in keep) quietly { Files.delete(kept) }
    }

    /**
     * Takes the rights of everybody but the owner from [file]. A replacement that was cut off is finished first: a change of the rights counts as one of the content,
     * and the new content would be given up for it. Where it can not be finished, only the new content is closed.
     */
    fun restrict(file: Path) = exclusive(file) { narrow(readable(file, private = true)) }

    private fun narrow(file: Path) {
        val permissions = permissions(file) ?: return
        if (!OWNER.containsAll(permissions)) quietly { Files.setPosixFilePermissions(file, permissions intersect OWNER) }
    }

    /** Whether the owner of [folder] lets others work in it: everybody writes to it, it hands on its group, or it was given to another group, which writes to it. */
    fun shared(folder: Path): Boolean {
        val attributes = quietly { Files.readAttributes(folder, "unix:mode,gid") } ?: return false
        val mode = attributes["mode"] as Int
        if (mode and STICKY != 0) return false // each user only has files of their own there
        if (mode and SHARED != 0) return true
        return mode and GROUP_WRITES != 0 && quietly { Files.getAttribute(Path.of(System.getProperty("user.home")), "unix:gid") }?.let { it != attributes["gid"] } == true
    }

    /** Whether [file], or the one it links to, is in a [shared] folder. */
    fun inShared(file: Path) = resolve(file).toAbsolutePath().parent?.let(::shared) == true

    /** Closes [folder], into which others write, to other users; a [shared] one stays as it is, and one somewhere else that it links to. */
    fun close(folder: Path) {
        if (Files.isSymbolicLink(folder) || !Files.isDirectory(folder) || shared(folder) || inShared(folder)) return
        if (quietly { Files.getAttribute(folder, "unix:mode") as Int and STICKY != 0 } != true) restrict(folder)
    }

    /** Creates [folder] closed to other users, or [close]s the one that is there. In a [shared] one it is open to those who share it. */
    fun privateFolder(folder: Path): Path {
        if (Files.isDirectory(folder)) return folder.also(::close)
        folder.toAbsolutePath().parent?.let { Files.createDirectories(it) }
        try {
            Files.createDirectory(folder, *attributes(folder, OWNER))
        } catch (error: FileAlreadyExistsException) {
            if (!Files.isDirectory(folder)) throw error
            close(folder)
        }
        return folder
    }

    /** Opens [file] to write, created closed to other users; one that is there is closed to them, if that is possible. In a [shared] folder it is open to those who share it. */
    fun privateStream(file: Path, append: Boolean = false): OutputStream {
        if (!inShared(file)) narrow(file)
        val options = setOf(StandardOpenOption.CREATE, StandardOpenOption.WRITE, if (append) StandardOpenOption.APPEND else StandardOpenOption.TRUNCATE_EXISTING)
        return Channels.newOutputStream(Files.newByteChannel(file, options, *attributes(file, PRIVATE)))
    }

    private fun attributes(file: Path, permissions: Set<PosixFilePermission>): Array<FileAttribute<*>> =
        if (posix(file) && !inShared(file)) arrayOf(PosixFilePermissions.asFileAttribute(permissions)) else emptyArray()

    private fun posix(file: Path) = "posix" in file.fileSystem.supportedFileAttributeViews()

    /** Creates the first file [name] gives, counted from 1, that nothing has yet. */
    inline fun create(name: (number: Int) -> Path): Path = create(emptyArray(), name)

    @PublishedApi
    internal inline fun create(attributes: Array<FileAttribute<*>>, name: (number: Int) -> Path): Path {
        var number = 1
        while (true) {
            try {
                return Files.createFile(name(number++), *attributes)
            } catch (_: FileAlreadyExistsException) {
            }
        }
    }

    /** Creates `[name].txt` in [folder], with a number behind the name when another report has it. Both are closed to other users. */
    fun report(folder: Path, name: String): Path {
        privateFolder(folder)
        return create(attributes(folder.resolve(name), PRIVATE)) { folder.resolve(if (it == 1) "$name.txt" else "${name}_$it.txt") }
    }

    /** Runs [action] while nothing else in this process replaces [file]: for a save that reads the file first. */
    fun <T> exclusive(file: Path, action: () -> T): T = lock(file).withLock(action)

    private fun lock(file: Path): ReentrantLock {
        val target = resolve(file).toAbsolutePath().normalize()
        val key = quietly { target.parent?.toRealPath()?.resolve(target.fileName) } ?: target
        return locks[Math.floorMod(key.hashCode(), locks.size)]
    }

    /**
     * Like [exclusive], but also while no other client saves into the same folder: for a save that merges what the others wrote.
     *
     * The order of the locks, for everything that saves:
     * 1. storage: what guards the values in memory, like the monitors of the options, the server list, the hotbars and a profile, or the lock of the profile thread;
     * 2. folder: [FolderLock], between the clients;
     * 3. file: [exclusive];
     * 4. queue: the one inside [SaveQueue], or of the sets of profiles to save.
     *
     * While the client runs, only the thread of [SaveQueue] takes the second one, and it holds no first one then: whoever saves waits for no disk and no other client.
     * Hotbars use [tryShared] on the render thread.
     */
    internal fun <T> shared(file: Path, action: () -> T): T {
        val folder = resolve(file).toAbsolutePath().normalize().parent ?: return exclusive(file, action)
        return FolderLock.hold(folder) { exclusive(file, action) }
    }

    /** Null when either lock is still busy after [limit]. */
    internal fun <T : Any> tryShared(file: Path, limit: Duration, action: () -> T): T? {
        val end = System.nanoTime() + limit.toNanos()
        val folder = resolve(file).toAbsolutePath().normalize().parent ?: return null
        return FolderLock.hold<T?>(folder, limit, onBusy = { null }) {
            val lock = lock(file) // a slow disk may keep it, also for another file with the same one
            if (!lock.tryLock(max(end - System.nanoTime(), 0L), TimeUnit.NANOSECONDS)) return@hold null
            try {
                action()
            } finally {
                lock.unlock()
            }
        }
    }

    private fun forceFolder(file: Path) = file.toAbsolutePath().parent?.let { quietly { disk.forceFolder(it) } }

    private fun unsaved(target: Path) = target.resolveSibling("${target.fileName}$UNSAVED")

    /** The file [file] links to; also one that is gone for now, if its new content waits there. */
    private fun resolve(file: Path): Path {
        if (!Files.isSymbolicLink(file)) return file
        if (Files.exists(file)) return file.toRealPath()
        val target = quietly { file.resolveSibling(Files.readSymbolicLink(file)) } ?: return file
        return if (Files.exists(unsaved(target))) target else file
    }

    /**
     * Replaces [file] in one step: a failed or cut off write leaves the old content, a linked file stays linked and a read-only one as it is.
     * Where the system allows no such step the file is written in place, and [readable] finds the new content if that is cut off.
     * The new file has the permissions of the old one, or without one those of [like]; a [private] one is always closed to other users.
     * [sync]: waits until the content is on the disk, before it takes the place of the old one: a power loss would leave an empty file otherwise.
     */
    fun replace(file: Path, bytes: ByteArray, sync: Boolean = false, private: Boolean = false, like: Path? = null) = exclusive(file) {
        val target = resolve(file)
        if (Files.isDirectory(target)) throw FileSystemException(file.toString(), null, "Is a directory")
        if (Files.exists(target) && !Files.isWritable(target)) throw AccessDeniedException(file.toString())
        val temporary = temporary(target)
        try {
            write(temporary, bytes, if (Files.exists(target)) target else like?.takeUnless { private }, sync, private)
        } catch (error: Throwable) {
            quietly { Files.deleteIfExists(temporary) }
            if (error !is AccessDeniedException && target.toAbsolutePath().parent?.let(Files::isWritable) != false) throw error
            return@exclusive rewrite(target, bytes, sync, private) // read-only folder
        }
        if (moved(temporary, target)) {
            quietly { Files.deleteIfExists(unsaved(target)) }
            if (sync) forceFolder(target)
            return@exclusive
        }
        // Under a name that tells the next reader: from here on the old file may be damaged.
        val unsaved = unsaved(target)
        try {
            if (!sync) FileChannel.open(temporary, StandardOpenOption.WRITE).use { it.force(true) }
            if (!moved(temporary, unsaved)) disk.move(temporary, unsaved, StandardCopyOption.REPLACE_EXISTING)
        } catch (error: Throwable) {
            quietly { Files.deleteIfExists(temporary) } // the old file is as it was
            throw error
        }
        try {
            finish(unsaved, target, bytes, sync = true, private) // a power loss may keep a later block and lose the mark
            if (sync) forceFolder(target)
        } catch (error: Throwable) {
            if (Files.exists(target) && !torn(target)) quietly { Files.deleteIfExists(unsaved) } // the save failed as a whole
            throw error
        }
    }

    /** Writes the new [file] with the permissions of [like], closed to other users until it has them; a [private] one stays closed to them. */
    fun write(file: Path, bytes: ByteArray, like: Path?, sync: Boolean = false, private: Boolean = false) {
        create(file, like, private).use { channel ->
            disk.write(file, channel, ByteBuffer.wrap(bytes), 0L)
            if (sync) disk.force(file, channel)
        }
        permissions(like)?.let { quietly { Files.setPosixFilePermissions(file, if (private) it intersect OWNER else it) } }
    }

    private fun create(file: Path, like: Path?, private: Boolean): FileChannel {
        if (!private && permissions(like) == null || !posix(file)) return disk.create(file)
        return disk.create(file, PosixFilePermissions.asFileAttribute(PRIVATE))
    }

    private fun permissions(file: Path?): Set<PosixFilePermission>? = file?.let { quietly { Files.getPosixFilePermissions(it) } }

    /** Whether [source] replaced [target] in one step. */
    private fun moved(source: Path, target: Path): Boolean {
        val key = target.toAbsolutePath().normalize()
        val attempts = if (disk.locks && key !in held) MOVES else 1
        for (attempt in 1..attempts) {
            try {
                disk.move(source, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                held.remove(key)
                return true
            } catch (_: AtomicMoveNotSupportedException) {
                return false
            } catch (_: IOException) { // held for a moment, or a file mounted on its own
            }
            if (attempt < attempts) LockSupport.parkNanos(MOVE_DELAY)
        }
        held.add(key)
        return false
    }

    /** Brings [unsaved], which holds [bytes], to its place; it stays until [target] is complete. */
    private fun finish(unsaved: Path, target: Path, bytes: ByteArray, sync: Boolean, private: Boolean = false, restore: Boolean = true) {
        try {
            return disk.move(unsaved, target, StandardCopyOption.REPLACE_EXISTING)
        } catch (_: IOException) {
        }
        rewrite(target, bytes, sync, private, unsaved, restore)
        quietly { Files.deleteIfExists(unsaved) }
    }

    /**
     * Writes [bytes] into [target] itself, once the disk has the space for them.
     * With [unsaved], which has them too, the file starts with [TORN] until it is complete.
     * After a failure the old content comes back as far as the disk allows; without [restore] the file stays torn, for [unsaved] to be read.
     */
    private fun rewrite(target: Path, bytes: ByteArray, sync: Boolean, private: Boolean = false, unsaved: Path? = null, restore: Boolean = true) {
        if (!Files.exists(target)) {
            try {
                return write(target, bytes, unsaved, sync, private)
            } catch (error: Throwable) {
                quietly { Files.deleteIfExists(target) }
                throw error
            }
        }
        disk.space(target)?.let { if (it < bytes.size) throw FileSystemException(target.toString(), null, "No space left on device") }
        val old = quietly { Files.readAllBytes(target) }
        disk.open(target).use { channel ->
            val marked = if (unsaved != null && bytes.isNotEmpty()) 1 else 0
            val common = max(min(channel.size(), bytes.size.toLong()).toInt(), marked)
            var altered = marked // so much of the old content is overwritten
            try {
                if (marked > 0) {
                    disk.write(target, channel, ByteBuffer.wrap(byteArrayOf(TORN)), 0L)
                    if (sync) channel.force(true)
                }
                if (private) narrow(target)
                if (bytes.size > common) { // behind the old content, which is still whole then
                    disk.write(target, channel, ByteBuffer.wrap(bytes, common, bytes.size - common), common.toLong())
                    channel.force(true)
                }
                altered = common
                disk.write(target, channel, ByteBuffer.wrap(bytes, marked, common - marked), marked.toLong())
                altered = Int.MAX_VALUE
                disk.truncate(target, channel, bytes.size.toLong())
                if (sync) channel.force(true)
                if (marked > 0) {
                    disk.write(target, channel, ByteBuffer.wrap(bytes, 0, marked), 0L)
                    if (sync) channel.force(true)
                }
            } catch (error: Throwable) {
                if (restore && old != null) quietly {
                    if (channel.size() > old.size) disk.truncate(target, channel, old.size.toLong()) // gives the space back first
                    val first = min(marked, old.size)
                    disk.write(target, channel, ByteBuffer.wrap(old, first, min(altered, old.size) - first), first.toLong())
                    channel.force(true)
                    disk.write(target, channel, ByteBuffer.wrap(old, 0, first), 0L)
                    channel.force(true)
                }
                throw error
            }
        }
    }

    /** Whether [target] was cut off while it was written in place. */
    private fun torn(target: Path): Boolean = quietly { Files.newInputStream(target).use { it.read() } } == TORN.toInt()

    /** Whether anything happened to [target] after [time]: also a file with an old time stamp that was copied or moved there. */
    private fun changed(target: Path, time: FileTime): Boolean {
        val attributes = Files.readAttributes(target, BasicFileAttributes::class.java)
        return listOfNotNull(attributes.lastModifiedTime(), attributes.creationTime(), quietly { Files.getAttribute(target, "unix:ctime") as FileTime }).any { it > time }
    }

    private fun newer(target: Path, unfinished: Path) =
        Files.exists(target) && !torn(target) && quietly { changed(target, Files.getLastModifiedTime(unfinished)) } != false

    /** The file to read when the caller cannot finish a replacement. */
    internal fun readOnly(file: Path): Path {
        val target = resolve(file)
        val unfinished = unsaved(target)
        return if (Files.exists(unfinished) && !newer(target, unfinished)) unfinished else file
    }

    /**
     * The path to read [file] from. Finishes a replacement that was cut off first; where that fails again, the new content is read from its own place.
     * Content that something else wrote since is never replaced: the unfinished one is set aside then, or deleted if it is [private].
     */
    fun readable(file: Path, private: Boolean = false): Path {
        if (!Files.exists(unsaved(resolve(file)))) return file
        return exclusive(file) {
            val target = resolve(file)
            val unsaved = unsaved(target)
            // out of reach for now: reading it fails, which says more than defaults for a file that is gone
            val bytes = quietly { Files.readAllBytes(unsaved) } ?: return@exclusive if (Files.exists(target) && !torn(target)) file else unsaved
            if (newer(target, unsaved)) {
                quietly { if (private || Files.mismatch(target, unsaved) < 0) Files.delete(unsaved) else Files.move(unsaved, unsaved.kept(".old") { null }) }
                return@exclusive file
            }
            if (private) narrow(unsaved)
            if (Files.exists(target) && !Files.isWritable(target)) return@exclusive unsaved
            try {
                finish(unsaved, target, bytes, sync = true, private, restore = false)
                file
            } catch (_: IOException) {
                unsaved
            }
        }
    }

    /** The files in [folder] whose replacement was cut off, finished now where that is possible: one may exist only as its new content. */
    fun unfinished(folder: Path, private: Boolean = false): List<Path> {
        val files = Files.newDirectoryStream(folder, "*$UNSAVED").use { it.toList() }.map(::target)
        files.forEach { readable(it, private) }
        return files
    }

    /** Keeps a copy of what [readable] gives; a file already kept with the same content is not kept again. A [private] one and its copy are closed to other users. */
    fun copy(file: Path, suffix: String, private: Boolean = false): Path = exclusive(file) {
        val source = readable(file, private)
        if (private) narrow(source)
        val target = file.kept(suffix) { if (Files.isRegularFile(it) && Files.mismatch(source, it) < 0) it else null }
        when {
            Files.exists(target) -> if (private) narrow(target)
            private -> try {
                write(target, Files.readAllBytes(source), null, private = true) // closed also where the rights of [file] can not be changed
            } catch (error: Throwable) {
                quietly { Files.deleteIfExists(target) }
                throw error
            }
            else -> copy(source, target)
        }
        target
    }

    /** Copies [file] over [target], with its permissions. */
    fun copy(file: Path, target: Path) {
        Files.copy(file, target, StandardCopyOption.REPLACE_EXISTING) // never open to more users than the file is
        permissions(file)?.let { quietly { Files.setPosixFilePermissions(target, it) } }
    }
}
