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

import org.libreblock.config.KeptFiles
import org.libreblock.data.language.OwnText
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.Files
import java.nio.file.Path
import java.util.UUID
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Instant

enum class CrashKind(val retryable: Boolean) {
    BIND_CONFLICT(true),
    OUT_OF_MEMORY(false),
    DISK_SPACE(false),
    PANIC(true),
    EXIT_WITHOUT_STOP(true),
    UNKNOWN(true),
    CONFIGURATION(false),
    DATA_PACKS(false),
    UPGRADE(false),
    ;

    /** [DISK_SPACE] is English for logs, its screen shows [DISK_SPACE_TEXT]. */
    val text = if (name == "DISK_SPACE") OwnText.plain("server ran out of disk space") else OwnText("singleplayer.crash.${name.lowercase()}")
    val hint = if (name == "DISK_SPACE") OwnText.plain("Free some space before retrying.") else OwnText("singleplayer.crash.${name.lowercase()}.hint")

    companion object {
        const val DISK_SPACE_TEXT = "selectWorld.diskSpace.failure"
    }
}

data class CrashReport(
    val world: UUID,
    val component: String,
    val kind: CrashKind,
    val exitCode: Int?,
    val uptime: Duration,
    val time: Instant,
    val logFile: Path,
    val sourceLog: Path?,
    val tail: List<String>,
) {
    val summary: OwnText get() = kind.text
    val hint: OwnText get() = kind.hint
}

class CrashHandler(
    private val clock: () -> Instant = { Clock.System.now() },
    private val retain: Int = 5,
    private val limit: Long = 50L * 1024 * 1024,
) {
    init {
        require(retain > 0) { "Retain must be positive" }
        require(limit > 0) { "Limit must be positive" }
    }

    fun capture(
        directory: Path,
        world: UUID,
        component: String,
        exitCode: Int?,
        uptime: Duration,
        sourceLog: Path?,
        lines: List<String>,
        kind: CrashKind = classify(lines, exitCode),
    ): CrashReport {
        val time = clock()
        val tail = lines.takeLast(MAX_LINES)
        val crashDirectory = directory.resolve(CRASH_DIR)
        KeptFiles.privateFolder(crashDirectory)
        val file = crashDirectory.resolve("${time.toEpochMilliseconds()}-$component.log")
        val content = buildString {
            appendLine("world=$world")
            appendLine("component=$component")
            appendLine("kind=$kind")
            appendLine("exit=${exitCode ?: "unknown"}")
            appendLine("uptimeMs=${uptime.inWholeMilliseconds}")
            appendLine("time=$time")
            appendLine("sourceLog=${sourceLog ?: "unknown"}")
            appendLine("---")
            for (line in tail) appendLine(line)
        }
        KeptFiles.privateStream(file).use { it.write(content.toByteArray(UTF_8)) }
        prune(crashDirectory)
        return CrashReport(world, component, kind, exitCode, uptime, time, file, sourceLog, tail)
    }

    private fun prune(directory: Path) {
        val files = Files.newDirectoryStream(directory, "*.log").use { it.toList() }
            .sortedBy { Files.getLastModifiedTime(it).toMillis() }
        var total = files.sumOf { Files.size(it) }
        var index = 0
        while (files.size - index > retain || total > limit) {
            val file = files[index++]
            total -= Files.size(file)
            Files.deleteIfExists(file)
        }
    }

    companion object {
        const val CRASH_DIR = "crash"
        const val MAX_LINES = 200
        private val PANIC = listOf("Exception in thread", "/FATAL]", "Crash Report")

        /** The server's warning before it ends a start whose data packs failed to load (spec ui/world-list statement 41 step 7). */
        const val DATA_PACK_FAILURE = "Failed to load datapacks, can't proceed with server load"

        fun classify(lines: List<String>, exitCode: Int?, cause: Throwable? = null): CrashKind {
            if (cause?.let(DiskSpaceFailure::causedBy) == true || lines.any(DiskSpaceFailure::inLog)) return CrashKind.DISK_SPACE
            if (lines.any { DATA_PACK_FAILURE in it }) return CrashKind.DATA_PACKS
            if (lines.any { it.contains("Address already in use", ignoreCase = true) }) return CrashKind.BIND_CONFLICT
            if (lines.any { it.contains("OutOfMemoryError", ignoreCase = true) }) return CrashKind.OUT_OF_MEMORY
            if (lines.any { line -> PANIC.any { line.contains(it) } }) return CrashKind.PANIC
            if (exitCode == 0) return CrashKind.EXIT_WITHOUT_STOP
            return CrashKind.UNKNOWN
        }
    }
}
