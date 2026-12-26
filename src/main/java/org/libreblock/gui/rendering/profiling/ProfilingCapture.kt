/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.profiling

import de.bixilon.kutil.profiler.stack.StackedSegment
import org.libreblock.config.KeptFiles
import org.libreblock.protocol.versions.VersionLoader
import org.libreblock.terminal.RunConfiguration
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.io.File
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** The ten-second frame capture of spec other/gaps-9 Part 5; frames are counted from the start frame, 0. */
class ProfilingCapture(
    val start: Long,
    private val system: () -> List<Pair<String, String>> = { emptyList() },
    private val options: List<Pair<String, String>> = emptyList(),
    private val clock: () -> LocalDateTime = LocalDateTime::now,
    private val log: (String, Throwable) -> Unit = { name, error -> Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Can not write $name: $error" } },
    private val render: (ProfileDump) -> String = { it.text() },
) {
    class Sampler(val name: String, val category: String) {
        val values: MutableMap<Int, Double> = LinkedHashMap()
        val samples: MutableMap<Int, Int> = HashMap()
    }

    private val samplers: MutableMap<String, Sampler> = LinkedHashMap()
    private val profile = ProfileNode(ProfileNode.ROOT)
    val deviations: MutableList<Pair<String, String>> = ArrayList()
    private var previousTicktime = 0L
    var frame = 0
        private set
    private var frameStart = 0L
    @Volatile var stopRequested = false

    fun sample(name: String, category: String, value: Double) {
        if (frame < 1) return
        val sampler = samplers.getOrPut(name) { Sampler(name, category) }
        val count = sampler.samples[frame] ?: 0
        val previous = sampler.values[frame]
        sampler.values[frame] = if (previous == null) value else (previous * count + value) / (count + 1)
        sampler.samples[frame] = count + 1
    }

    fun register(name: String, category: String) {
        samplers.getOrPut(name) { Sampler(name, category) }
    }

    /** A new frame starts. */
    fun startFrame(now: Long) {
        frame++
        frameStart = now
    }

    /** The end of a frame; returns whether the capture is over (statement 32). */
    fun endFrame(now: Long, segment: StackedSegment?): Boolean {
        if (frame >= 1) {
            val ticktime = now - frameStart
            sample(TICKTIME, TICKING, ticktime.toDouble())
            segment?.let { profile.add(it) }
            if (frame > 1 && deviates(previousTicktime, ticktime)) {
                val name = "client/deviations/${sanitize(TICKTIME)}/$frame@${DEVIATION_TIME.format(clock())}.txt"
                deviations += name to dump(name) {
                    val single = segment?.let { ProfileNode.of(it) } ?: ProfileNode(ProfileNode.ROOT)
                    render(ProfileDump(single, 1, ticktime, VERSION))
                }
            }
            previousTicktime = ticktime
        }
        return stopRequested || now - start > DURATION
    }

    /** The CSV files of statement 36.3, by entry name. */
    fun metrics(): Map<String, String> = samplers.values.groupBy { it.category }.entries.associate { (category, samplers) -> "client/metrics/${sanitize(category.lowercase(Locale.ROOT))}.csv" to csv(samplers) }

    fun profile(nanos: Long) = ProfileDump(profile, frame, nanos, VERSION)

    /** The archive entries, in writing order. */
    fun entries(nanos: Long): List<Pair<String, ByteArray>> {
        val entries = ArrayList<Pair<String, ByteArray>>()
        entries += "system.txt" to system().joinToString(System.lineSeparator()) { "${it.first}: ${it.second}" }.toByteArray(StandardCharsets.UTF_8)
        entries += "client/options.txt" to options.sortedBy { it.first }.joinToString(System.lineSeparator()) { "${it.first}: ${it.second}" }.toByteArray(StandardCharsets.UTF_8)
        for ((name, text) in metrics()) entries += name to text.toByteArray(StandardCharsets.UTF_8)
        for ((name, text) in deviations) entries += name to text.toByteArray(StandardCharsets.UTF_8)
        entries += "client/profiling.txt" to dump("client/profiling.txt") { render(profile(nanos)) }.toByteArray(StandardCharsets.UTF_8)
        return entries
    }

    private fun dump(name: String, build: () -> String) = runCatching(build).getOrElse {
        log(name, it)
        ""
    }

    companion object {
        const val DURATION = 10_000_000_000L
        const val TICKTIME = "ticktime"
        const val TICKING = "ticking"
        const val CPU = "cpu"
        const val JVM = "jvm"
        const val EVENT_LOOPS = "event-loops"
        const val CONSECUTIVE_EXECUTORS = "consecutive-executors"
        const val CHUNK_RENDERING = "chunk rendering"
        const val CHUNK_DISPATCHING = "chunk rendering dispatching"
        const val GPU = "gpu"
        const val FOLDER = "debug/profiling"

        /** The archive folder in the game directory. */
        fun folder(): Path = RunConfiguration.home.resolve(FOLDER)

        const val VERSION = VersionLoader.VANILLA
        private val DEVIATION_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH.mm.ss.SSS")
        private val NAME_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH.mm.ss")
        private val RESERVED = Regex("CON|PRN|AUX|NUL|CLOCK\\$|COM[1-9]?|LPT[1-9]", RegexOption.IGNORE_CASE)

        /** The `commands.debug.stopped` arguments of statement 34: seconds, frames and frames per second. */
        fun stopped(nanos: Long, frames: Int): Array<Any> {
            val seconds = nanos / 1.0E9
            return arrayOf(String.format(Locale.ROOT, "%.2f", seconds), frames, String.format(Locale.ROOT, "%.2f", frames / seconds))
        }

        fun level(integrated: String?, server: String?) = integrated ?: server ?: "unknown"

        /** Whether [value] is at least three times [previous]. */
        fun deviates(previous: Long, value: Long) = value > previous && (value - previous).toDouble() / previous >= 2.0

        fun sanitize(name: String) = buildString { for (char in name) append(if (char in 'a'..'z' || char in '0'..'9' || char in "_-/.") char else '_') }

        fun number(value: Double) = value.toString()

        private fun field(text: String) = if (text.any { it == ',' || it == '"' || it == '\r' || it == '\n' }) "\"${text.replace("\"", "\"\"")}\"" else text

        /**
         * One row per frame between the first and last sample of the category, CRLF line ends; a category without any sample has one row at the lowest frame.
         * Deviation from the reference: a sampler without samples (a CPU whose load could never be measured) does not move the first row to the lowest frame,
         * which would write a row for each of about two billion frames; the rows only cover the frames sampled.
         */
        fun csv(samplers: List<Sampler>): String {
            val first = samplers.mapNotNull { it.values.keys.minOrNull() }.minOrNull() ?: Int.MIN_VALUE
            val last = samplers.mapNotNull { it.values.keys.maxOrNull() }.maxOrNull() ?: Int.MIN_VALUE
            val builder = StringBuilder()
            builder.append(field("@tick"))
            for (sampler in samplers) builder.append(',').append(field(sampler.name))
            builder.append("\r\n")
            var frame = first
            while (true) {
                builder.append(frame)
                for (sampler in samplers) builder.append(',').append(field(number(sampler.values[frame] ?: 0.0)))
                builder.append("\r\n")
                if (frame >= last) break
                frame++
            }
            return builder.toString()
        }

        /** Statements 27 to 29 of ui/world-create, applied to the archive base name. */
        fun sanitizeName(text: String): String {
            var name = buildString { for (char in text) append(if (char in "/\n\r\t\u0000\u000C`?*\\<>|\":") '_' else char) }.replace('.', '_')
            if (RESERVED.matches(name)) name = "_${name}_"
            return name
        }

        /** The unique archive name, with the counter before the suffix. */
        fun archiveName(time: LocalDateTime, level: String, version: String, exists: (String) -> Boolean): String {
            val base = sanitizeName("${NAME_TIME.format(time)}-$level-$version").take(251)
            var index = 0
            while (true) {
                val name = if (index == 0) "$base.zip" else " ($index)".let { base.take(251 - it.length) + it + ".zip" }
                if (!exists(name)) return name
                index++
            }
        }

        /** Writes the archive under [directory]; folder failures are thrown as they are, archive failures as [ArchiveFailure]. */
        fun write(directory: Path, name: (exists: (String) -> Boolean) -> String, entries: List<Pair<String, ByteArray>>): File {
            KeptFiles.privateFolder(directory)
            val temporary = Files.createTempDirectory("libreblock-profiling")
            try {
                for ((entry, bytes) in entries) {
                    val file = temporary.resolve(entry)
                    try {
                        Files.createDirectories(file.parent)
                        Files.write(file, bytes)
                    } catch (error: Exception) {
                        Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Can not write $entry: $error" }
                    }
                }
                try {
                    val archive = directory.resolve(name { Files.exists(directory.resolve(it)) })
                    val partial = archive.resolveSibling("${archive.fileName}_tmp")
                    ZipOutputStream(KeptFiles.privateStream(partial)).use { zip ->
                        for ((entry, _) in entries) {
                            val file = temporary.resolve(entry)
                            if (!Files.exists(file)) continue
                            zip.putNextEntry(ZipEntry(entry))
                            Files.copy(file, zip)
                            zip.closeEntry()
                        }
                    }
                    Files.move(partial, archive, StandardCopyOption.REPLACE_EXISTING)
                    return archive.toFile()
                } catch (error: Exception) {
                    throw ArchiveFailure(error)
                }
            } finally {
                if (!temporary.toFile().deleteRecursively()) Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Can not delete $temporary" }
            }
        }
    }

    class ArchiveFailure(cause: Throwable) : IOException(cause)

}
