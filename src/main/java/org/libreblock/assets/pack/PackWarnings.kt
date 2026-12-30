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

import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.FileTime

/** Logs each warning about a pack once until its file changes: the pack screens read every pack again and again. */
object PackWarnings {
    private data class Stamp(val modified: FileTime, val size: Long)
    private class Entry(val stamps: List<Stamp?>, val messages: MutableSet<String> = HashSet())

    /** The packs warned about last: servers send any number of them */
    private const val MAX = 256
    private val entries = object : LinkedHashMap<Path, Entry>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<Path, Entry>) = size > MAX
    }

    /** Whether [message] was logged. */
    fun warn(file: Path, message: String): Boolean {
        val stamps = listOf(stamp(file), stamp(file.resolve("pack.mcmeta")))
        val fresh = synchronized(entries) {
            val path = file.toAbsolutePath().normalize()
            val entry = entries[path]?.takeIf { it.stamps == stamps } ?: Entry(stamps).also { entries[path] = it }
            entry.messages.add(message)
        }
        if (fresh) Log.log(LogMessageType.ASSETS, LogLevels.WARN) { message }
        return fresh
    }

    private fun stamp(file: Path): Stamp? = try {
        Stamp(Files.getLastModifiedTime(file), Files.size(file))
    } catch (_: IOException) {
        null
    }
}
