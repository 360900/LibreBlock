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

import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.Files
import java.nio.file.Path
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

data class RecordedProcess(
    val component: String,
    val pid: Long,
    val port: Int,
    val command: String,
    val started: Instant,
)

object StaleProcesses {
    const val FILE = "processes"
    private const val POLL_MILLIS = 20L

    fun write(directory: Path, processes: List<RecordedProcess>) {
        val file = directory.resolve(FILE)
        if (processes.isEmpty()) {
            Files.deleteIfExists(file)
            return
        }
        Files.createDirectories(directory)
        Files.writeString(file, serialize(processes), UTF_8)
    }

    fun clear(directory: Path) {
        Files.deleteIfExists(directory.resolve(FILE))
    }

    fun read(directory: Path): List<RecordedProcess> {
        val file = directory.resolve(FILE)
        if (!Files.isRegularFile(file)) return emptyList()
        val values = try {
            Files.readString(file).lineSequence().mapNotNull { line ->
                val index = line.indexOf('=')
                if (index <= 0) null else line.substring(0, index) to line.substring(index + 1)
            }.toMap()
        } catch (_: Throwable) {
            return emptyList()
        }
        val components = values.keys.mapNotNull { it.substringBefore('.', "").takeIf(String::isNotEmpty) }.toSet()
        return components.mapNotNull { component ->
            val pid = values["$component.pid"]?.toLongOrNull() ?: return@mapNotNull null
            RecordedProcess(
                component = component,
                pid = pid,
                port = values["$component.port"]?.toIntOrNull() ?: 0,
                command = values["$component.command"] ?: return@mapNotNull null,
                started = values["$component.started"]?.toLongOrNull()?.let(Instant::fromEpochMilliseconds) ?: return@mapNotNull null,
            )
        }
    }

    fun detect(directory: Path): List<RecordedProcess> = read(directory).filter(::alive)

    fun kill(processes: List<RecordedProcess>, timeout: Duration = 5.seconds): List<RecordedProcess> {
        val handles = processes.mapNotNull { record ->
            ProcessHandle.of(record.pid).orElse(null)?.takeIf { matches(record, it) && it.isAlive }
        }
        for (handle in handles) {
            handle.descendants().forEach { if (it.isAlive) it.destroyForcibly() }
            handle.destroyForcibly()
        }
        val deadline = System.nanoTime() + timeout.inWholeNanoseconds
        while (handles.any { it.isAlive } && System.nanoTime() < deadline) Thread.sleep(POLL_MILLIS)
        return processes.filter(::alive)
    }

    fun alive(record: RecordedProcess): Boolean {
        val handle = ProcessHandle.of(record.pid).orElse(null) ?: return false
        return handle.isAlive && matches(record, handle)
    }

    private fun matches(record: RecordedProcess, handle: ProcessHandle): Boolean {
        val info = handle.info()
        val started = info.startInstant().orElse(null) ?: return false
        val command = info.command().orElse(null) ?: return false
        return started.toEpochMilli() == record.started.toEpochMilliseconds() && command == record.command
    }

    private fun serialize(processes: List<RecordedProcess>): String = buildString {
        for (process in processes) {
            append(process.component).append(".pid=").append(process.pid).append('\n')
            append(process.component).append(".port=").append(process.port).append('\n')
            append(process.component).append(".command=").append(process.command).append('\n')
            append(process.component).append(".started=").append(process.started.toEpochMilliseconds()).append('\n')
        }
    }
}
