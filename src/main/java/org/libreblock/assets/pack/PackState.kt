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

package org.libreblock.assets.pack

import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes

/** The selected [packs] after [reloads] pack reloads: what is made from the packs fits as long as this is the same. */
data class PackState(val reloads: Int, val packs: List<Content>) {

    /** A pack without its [Pack] object, which every look at the pack folder makes anew: the same [id] and the same [files] are the same pack. */
    data class Content(val id: String, val source: PackSource, val files: Any?)

    /** The time and size of each file by its path, added up; [key] is the file itself, where the system names it */
    private data class Stamp(val path: Path, val count: Int, val sum: Long, val key: Any?)

    companion object {

        /** Reads the times and sizes of the files, off the render thread */
        fun of(reloads: Int, packs: List<Pack>) = PackState(reloads, packs.map { Content(it.id, it.source, it.file?.let(::files)) })

        private fun files(path: Path): Any = try {
            val root = path.toRealPath()
            val attributes = Files.readAttributes(root, BasicFileAttributes::class.java)
            var count = 0
            var sum = 0L
            Files.walkFileTree(root, object : SimpleFileVisitor<Path>() {
                override fun visitFile(file: Path, attributes: BasicFileAttributes): FileVisitResult {
                    count++
                    sum += (root.relativize(file).toString().hashCode() * 31L + attributes.lastModifiedTime().toMillis()) * 31L + attributes.size()
                    return FileVisitResult.CONTINUE
                }
            })
            Stamp(root, count, sum, attributes.fileKey())
        } catch (_: IOException) {
            Any() // gone or unreadable: never the same
        }
    }
}
