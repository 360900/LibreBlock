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

import de.bixilon.kutil.os.OSTypes
import de.bixilon.kutil.os.PlatformInfo
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.attribute.BasicFileAttributes
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile
import kotlin.io.path.isSymbolicLink
import kotlin.io.path.name

/** `allowed_symlinks.txt`: which raw link targets may be followed; null entries disallow every link */
class SymlinkAllowList(private val entries: List<(Path) -> Boolean>?) {

    fun allows(target: Path) = entries?.any { it(target) } ?: false

    companion object {
        const val FILE = "allowed_symlinks.txt"
        val NONE = SymlinkAllowList(null)

        fun parse(lines: List<String>): SymlinkAllowList {
            val entries = mutableListOf<(Path) -> Boolean>()
            for ((index, line) in lines.withIndex()) {
                if (line.isBlank() || line.startsWith("#")) continue
                var type = "prefix"
                var pattern = line
                if (line.startsWith("[")) {
                    val end = line.indexOf(']')
                    if (end < 0) return NONE
                    type = line.substring(1, end)
                    pattern = line.substring(end + 1)
                }
                entries.add(when (type) {
                    "prefix" -> { path: Path -> path.toString().startsWith(pattern) }
                    "glob", "regex" -> try {
                        FileSystems.getDefault().getPathMatcher("$type:$pattern").let { matcher -> { path: Path -> matcher.matches(path) } }
                    } catch (error: Exception) {
                        Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Invalid entry in line ${index + 1} of $FILE" }
                        return NONE
                    }

                    else -> return NONE
                })
            }
            if (entries.isEmpty()) return NONE
            return SymlinkAllowList(entries)
        }

        fun read(file: Path): SymlinkAllowList = try {
            if (!Files.isRegularFile(file)) NONE else parse(Files.readAllLines(file, Charsets.UTF_8))
        } catch (error: Exception) {
            Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Can not read $file: $error" }
            NONE
        }
    }
}

class SymlinkNotAllowedException(val link: Path, val target: Path) : Exception("Symbolic link $link -> $target is not allowed")

/** Decides which folder entries are packs; returns the path to open, or null */
class PackDetector(private val allowList: SymlinkAllowList) {

    /**
     * On Windows a reparse point that is not a symbolic link, such as a junction, a socket or a cloud placeholder.
     * The JDK reports some of them as regular files or folders, so the raw reparse point attribute is read as well.
     */
    private fun reparsePoint(path: Path): Boolean {
        if (PlatformInfo.OS != OSTypes.WINDOWS) return false
        val attributes = Files.readAttributes(path, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
        if (attributes.isSymbolicLink) return false
        if (attributes.isOther) return true
        val raw = try {
            Files.getAttribute(path, "dos:attributes", LinkOption.NOFOLLOW_LINKS) as? Int
        } catch (error: UnsupportedOperationException) {
            null
        } catch (error: IllegalArgumentException) {
            null
        } ?: return false
        return raw and FILE_ATTRIBUTE_REPARSE_POINT != 0
    }

    /** The pack test in the order of spec ui/pack-selection statement 30: a folder's links are checked before its metadata file */
    @Throws(SymlinkNotAllowedException::class)
    fun detectOrThrow(entry: Path): Path? {
        if (!Files.exists(entry, LinkOption.NOFOLLOW_LINKS)) return null
        var path = entry
        if (entry.isSymbolicLink()) {
            val target = Files.readSymbolicLink(entry)
            if (!allowList.allows(target)) throw SymlinkNotAllowedException(entry, target)
            path = target
            if (path.isSymbolicLink()) return null
        } else if (reparsePoint(entry)) {
            throw SymlinkNotAllowedException(entry, entry)
        }
        if (path.isDirectory(LinkOption.NOFOLLOW_LINKS)) {
            Files.walk(path).use { stream ->
                for (file in stream) {
                    if (reparsePoint(file)) throw SymlinkNotAllowedException(file, file)
                    if (!file.isSymbolicLink()) continue
                    val target = Files.readSymbolicLink(file)
                    if (!allowList.allows(target)) throw SymlinkNotAllowedException(file, target)
                }
            }
            return path.takeIf { it.resolve("pack.mcmeta").isRegularFile(LinkOption.NOFOLLOW_LINKS) }
        }
        if (path.isRegularFile(LinkOption.NOFOLLOW_LINKS) && path.name.endsWith(".zip")) return path
        return null
    }

    fun detect(entry: Path): Path? = try {
        detectOrThrow(entry)
    } catch (error: SymlinkNotAllowedException) {
        Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Skipping pack $entry: ${error.message}" }
        null
    } catch (error: Exception) {
        Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Can not check pack $entry: $error" }
        null
    }

    private companion object {
        /** The Win32 `FILE_ATTRIBUTE_REPARSE_POINT` bit */
        const val FILE_ATTRIBUTE_REPARSE_POINT = 0x400
    }
}
