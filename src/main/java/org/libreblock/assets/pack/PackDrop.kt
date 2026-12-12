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


package org.libreblock.assets.pack

import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path

/** Files dropped on the pack screen (spec ui/pack-selection statements 29 to 31) */
object PackDrop {
    class Result(val candidates: List<Path>, val rejected: List<Path>)

    /** The last path element; empty for a path without one */
    fun name(path: Path) = path.fileName?.toString() ?: ""

    fun names(paths: Collection<Path>) = paths.joinToString(", ") { name(it) }

    /** Tests every path in drop order; null when a disallowed symbolic link opens the warning */
    fun test(paths: List<Path>, detector: PackDetector): Result? {
        val rejected = LinkedHashSet(paths)
        val candidates = ArrayList<Path>()
        for (path in paths) {
            val pack = try {
                detector.detectOrThrow(path)
            } catch (error: SymlinkNotAllowedException) {
                return null
            } catch (error: Exception) {
                Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Can not check dropped pack $path: $error" }
                null
            } ?: continue
            candidates.add(pack)
            rejected.remove(pack)
        }
        return Result(candidates, rejected.toList())
    }

    /** Copies every candidate into [folder], top first, never overwriting; true when anything failed */
    fun copy(candidates: List<Path>, folder: Path): Boolean {
        var failed = false
        for (candidate in candidates) {
            try {
                val parent = candidate.toAbsolutePath().parent
                Files.walk(candidate.toAbsolutePath()).use { stream ->
                    for (path in stream) {
                        try {
                            val target = folder.resolve(parent.relativize(path).toString())
                            if (Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) Files.createDirectory(target) else Files.copy(path, target)
                        } catch (error: Exception) {
                            Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Can not copy $path to $folder: $error" }
                            failed = true
                        }
                    }
                }
            } catch (error: Exception) {
                Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Can not copy $candidate to $folder: $error" }
                failed = true
            }
        }
        return failed
    }
}
