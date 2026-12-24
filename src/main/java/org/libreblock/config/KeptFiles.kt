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

import de.bixilon.kutil.exception.ExceptionUtil.ignoreAll
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.time.Duration
import java.time.Instant
import java.util.UUID

/** Keeps damaged files next to their place, under a name nothing has yet. */
object KeptFiles {
    /** The process id shows whether the writer still runs; the random part tells apart two sandboxes that count their processes alike. */
    private val TEMPORARY = ".${ProcessHandle.current().pid()}-${UUID.randomUUID().toString().substring(0, 8)}.tmp"
    private val PATTERN = Regex(".+\\.(\\d{1,18})-[0-9a-f]{8}\\.tmp")

    /** A younger file may belong to a client in another sandbox, whose process is not visible here. */
    private val LEFT_OVER = Duration.ofMinutes(10)
    private val cleaned = HashSet<Path>()

    /** Where this process writes [file] before it replaces it: another client with the same folders has its own place. */
    fun temporary(file: Path): Path {
        file.toAbsolutePath().parent?.let { if (synchronized(cleaned) { cleaned.add(it) }) ignoreAll { clean(it) } }
        return file.resolveSibling("${file.fileName}$TEMPORARY")
    }

    /** The file that [temporary] was asked for, any other [path] as it is. */
    fun target(path: Path): Path {
        val name = path.fileName?.toString() ?: return path
        return if (name.endsWith(TEMPORARY)) path.resolveSibling(name.removeSuffix(TEMPORARY)) else path
    }

    /** Removes what processes that are gone left in [folder] when they were killed during a save. */
    internal fun clean(folder: Path) {
        if (!Files.isDirectory(folder)) return
        val files = Files.newDirectoryStream(folder, "*.tmp").use { it.toList() }
        for (file in files) {
            val name = file.fileName.toString()
            val process = PATTERN.matchEntire(name)?.groupValues?.get(1)?.toLong() ?: continue
            if (name.endsWith(TEMPORARY)) continue
            ignoreAll { if (Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) && abandoned(process, Files.getLastModifiedTime(file).toInstant())) Files.delete(file) }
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

    fun move(file: Path, suffix: String): Path = Files.move(file, file.kept(suffix) { null })

    /** A file already kept with the same content is not kept again. */
    fun copy(file: Path, suffix: String): Path {
        val target = file.kept(suffix) { if (Files.isRegularFile(it) && Files.mismatch(file, it) < 0) it else null }
        if (!Files.exists(target)) Files.copy(file, target)
        return target
    }
}
