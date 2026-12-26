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

package org.libreblock.singleplayer.process

import java.io.IOException
import java.io.OutputStream
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption.CREATE
import java.nio.file.StandardOpenOption.TRUNCATE_EXISTING
import java.nio.file.StandardOpenOption.WRITE

class LogTail internal constructor(
    private val name: String,
    file: Path,
    private val capacity: Int,
    open: (Path) -> OutputStream,
) : AutoCloseable {
    constructor(name: String, file: Path, capacity: Int = 200) : this(name, file, capacity, {
        Files.newOutputStream(it, CREATE, TRUNCATE_EXISTING, WRITE)
    })

    private val lines = ArrayDeque<String>()
    private val writer: OutputStream
    private var closed = false

    init {
        require(capacity > 0) { "Log capacity must be positive" }
        file.parent?.let { parent -> Files.createDirectories(parent) }
        writer = open(file)
    }

    @Synchronized
    fun append(line: String) {
        val formatted = "[$name] $line"
        lines.addLast(formatted)
        while (lines.size > capacity) lines.removeFirst()
        if (closed) return
        try {
            writer.write((formatted + System.lineSeparator()).toByteArray(UTF_8))
        } catch (_: IOException) {
            // Keep draining server output even when the log cannot be written.
        }
    }

    @Synchronized
    fun lines(): List<String> = lines.toList()

    @Synchronized
    override fun close() {
        if (closed) return
        closed = true
        writer.close()
    }
}
