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

package org.libreblock.test

import org.libreblock.config.FolderLock
import org.libreblock.config.KeptFiles
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.CopyOption
import java.nio.file.FileSystemException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.FileAttribute

/** A disk whose steps fail for the files in [folder]. */
internal class FailingDisk(private val folder: Path) : KeptFiles.Disk() {
    /** The bytes that still fit; null for enough. */
    var left: Long? = null

    /** What the system says is free, if it says anything. */
    var free: Long? = null

    /** The file every move onto fails, like one that is mounted on its own. */
    var mounted: Path? = null

    /** So many moves fail, like those of a file a virus scanner reads. */
    var held = 0
    override var locks = true
    var atomic = true

    /** The process ends in the middle of the next write into this file: nothing after it reaches the disk. */
    var killed: Path? = null

    /** The process ends once [left] is used up. */
    var dying = false
    private var dead = false

    /** Every wait for the disk and every move in one step, in order. */
    val forced = ArrayList<String>()

    /** What was done, in order. */
    val steps = ArrayList<String>()

    private fun own(file: Path) = file.toAbsolutePath().startsWith(folder.toAbsolutePath())

    private fun alive() {
        if (dead) throw IOException("The process is gone")
    }

    override fun create(file: Path, vararg attributes: FileAttribute<*>): FileChannel {
        if (own(file)) alive()
        return super.create(file, *attributes)
    }

    override fun open(file: Path): FileChannel {
        if (own(file)) alive()
        steps += "open ${file.fileName}"
        return super.open(file)
    }

    override fun write(file: Path, channel: FileChannel, buffer: ByteBuffer, position: Long) {
        if (!own(file)) return super.write(file, channel, buffer, position)
        alive()
        val fits = if (file == killed && buffer.remaining() > 1) buffer.remaining() / 2L else left ?: Long.MAX_VALUE
        if (fits >= buffer.remaining()) {
            left = left?.minus(buffer.remaining())
            return super.write(file, channel, buffer, position)
        }
        buffer.limit(buffer.position() + fits.toInt())
        super.write(file, channel, buffer, position)
        left = left?.let { 0L }
        dead = dying || file == killed // not in the single byte that marks the file
        throw FileSystemException(file.toString(), null, "No space left on device")
    }

    override fun force(file: Path, channel: FileChannel) {
        if (own(file)) forced += "force ${channel.size()} of ${KeptFiles.target(file).fileName}"
        super.force(file, channel)
    }

    override fun forceFolder(folder: Path) {
        if (own(folder)) forced += "folder"
        super.forceFolder(folder)
    }

    override fun truncate(file: Path, channel: FileChannel, size: Long) {
        if (own(file)) {
            alive()
            left = left?.plus(maxOf(0L, channel.size() - size))
        }
        super.truncate(file, channel, size)
    }

    override fun move(source: Path, target: Path, vararg options: CopyOption) {
        if (own(target)) {
            alive()
            steps += if (StandardCopyOption.ATOMIC_MOVE in options) "atomic" else "move"
            forced += "move to ${target.fileName}"
            if (!atomic && StandardCopyOption.ATOMIC_MOVE in options) throw AtomicMoveNotSupportedException(source.toString(), target.toString(), "test")
            if (target == mounted || held > 0) {
                if (target != mounted) held--
                throw FileSystemException(target.toString(), null, "Device or resource busy")
            }
        }
        super.move(source, target, *options)
    }

    override fun space(file: Path) = if (own(file)) free else super.space(file)

    fun <T> use(action: (FailingDisk) -> T): T {
        val previous = KeptFiles.disk
        KeptFiles.disk = this
        try {
            return action(this)
        } finally {
            KeptFiles.disk = previous
        }
    }

    companion object {
        /** Everything in [folder] but the lock, which stays there. */
        fun names(folder: Path) = Files.list(folder).use { files -> files.map { it.fileName.toString() }.filter { it != FolderLock.NAME }.sorted().toList() }
    }
}
