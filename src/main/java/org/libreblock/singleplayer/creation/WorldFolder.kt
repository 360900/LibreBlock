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

package org.libreblock.singleplayer.creation

import java.io.IOException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.Path

/** The world folder proposal of spec ui/world-create statements 25 to 31. */
object WorldFolder {
    const val MAX_LENGTH = 255
    const val FALLBACK = "World"
    private const val ILLEGAL = "/\n\r\t\u0000\u000c`?*\\<>|\":"
    private val RESERVED = Regex("CON|PRN|AUX|NUL|CLOCK\\$|COM[1-9]?|LPT[1-9]", RegexOption.IGNORE_CASE)

    /** Statement 26: the name trimmed of characters at or below U+0020, or [fallback] when that is empty. */
    fun base(name: String, fallback: String) = name.trim { it <= ' ' }.ifEmpty { fallback }

    /** Statements 27 to 29. */
    fun sanitize(text: String): String {
        var result = String(CharArray(text.length) { if (text[it] in ILLEGAL || text[it] == '.') '_' else text[it] })
        if (RESERVED.matches(result)) result = "_${result}_"
        return result.take(MAX_LENGTH)
    }

    fun candidate(text: String, n: Int) = if (n == 0) text else " ($n)".let { text.take(MAX_LENGTH - it.length) + it }

    /** Creates and deletes each candidate folder until one did not exist. [taken] folders belong to worlds even while they are missing. With [keep] the folder stays. */
    fun probe(saves: Path, text: String, taken: Collection<String> = emptySet(), keep: Boolean = false): String {
        var n = 0
        while (true) {
            val candidate = candidate(text, n)
            if (taken.any { it.equals(candidate, ignoreCase = true) }) {
                n++
                continue
            }
            val folder = saves.resolve(candidate)
            try {
                Files.createDirectory(folder)
            } catch (_: FileAlreadyExistsException) {
                n++
                continue
            }
            if (!keep) Files.delete(folder)
            return candidate
        }
    }

    /** The folder proposal, with [keep] as a new and empty folder; failures carry the crash messages of 26.4. */
    fun proposal(saves: Path, name: String, fallback: String, taken: Collection<String> = emptySet(), keep: Boolean = false): String {
        if (!Files.isDirectory(saves)) {
            try {
                Files.createDirectory(saves)
            } catch (error: Exception) {
                throw IOException("Could not create save folder", error)
            }
        }
        return try {
            probe(saves, sanitize(base(name, fallback)), taken, keep)
        } catch (_: Exception) {
            try {
                probe(saves, FALLBACK, taken, keep)
            } catch (error: Exception) {
                throw IOException("Could not create world folder", error)
            }
        }
    }
}
