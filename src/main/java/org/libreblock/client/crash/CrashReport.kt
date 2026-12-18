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

package org.libreblock.client.crash

import org.libreblock.protocol.versions.VersionLoader
import java.io.PrintWriter
import java.io.Writer
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.CompletionException

/** A key-value section of a crash report (spec other/gaps-9 statements 2.8 and 3). */
class CrashReportSection(val title: String) {
    val entries: MutableList<Pair<String, String>> = ArrayList()
    var frames: Array<StackTraceElement> = emptyArray()

    operator fun set(key: String, value: Any?) {
        entries += key to (value?.toString() ?: NULL)
    }

    /** An entry whose value is computed now; a failure writes the error instead (statement 3). */
    fun detail(key: String, value: () -> Any?) {
        this[key] = try {
            value() ?: NULL
        } catch (error: Throwable) {
            error(error)
        }
    }

    operator fun get(key: String) = entries.firstOrNull { it.first == key }?.second

    fun write(builder: StringBuilder) {
        builder.append("-- ").append(title).append(" --\nDetails:")
        for ((key, value) in entries) builder.append("\n\t").append(key).append(": ").append(value)
        if (frames.isNotEmpty()) {
            builder.append("\nStacktrace:")
            for (frame in frames) builder.append("\n\tat ").append(frame)
        }
    }

    companion object {
        const val NULL = "~~NULL~~"

        fun error(error: Throwable) = "~~ERROR~~ ${error.javaClass.simpleName}: ${error.message}"
    }
}

/** A crash report with its title, error and sections (spec other/gaps-9 statement 2). */
class CrashReport(val title: String, val error: Throwable) {
    val sections: MutableList<CrashReportSection> = ArrayList()
    val system = CrashReportSection("System Details")
    private var head: Array<StackTraceElement>? = null
    var file: java.io.File? = null

    init {
        system["$PRODUCT Version"] = version?.first ?: UNKNOWN
        system["$PRODUCT Version ID"] = version?.second ?: UNKNOWN
    }

    /** Appends a section whose frames are the caller's frames, skipping [skip] more of them. */
    fun section(title: String, skip: Int = 0): CrashReportSection {
        val section = CrashReportSection(title)
        val trace = Thread.currentThread().stackTrace
        section.frames = trace.copyOfRange(minOf(trace.size, 2 + skip), trace.size)
        if (sections.isEmpty() && head == null) head = head(error.stackTrace, section.frames)
        sections += section
        return section
    }

    fun section(title: String): CrashReportSection = section(title, 1)

    fun headFrames(): Array<StackTraceElement> = head ?: sections.firstOrNull()?.frames?.take(1)?.toTypedArray() ?: emptyArray()

    fun text(time: LocalDateTime = LocalDateTime.now(), comment: String = comment(System.nanoTime())): String {
        val builder = StringBuilder()
        builder.append("---- ").append(PRODUCT).append(" Crash Report ----\n")
        builder.append("// ").append(comment).append("\n\n")
        builder.append("Time: ").append(TIME.format(time)).append('\n')
        builder.append("Description: ").append(title).append("\n\n")
        builder.append(stackTrace(error, title))
        builder.append("\n\nA detailed walkthrough of the error, its code path and all known details is as follows:\n")
        builder.append("-".repeat(87)).append("\n\n")
        val head = headFrames()
        if (head.isNotEmpty()) {
            builder.append("-- Head --\nThread: ").append(Thread.currentThread().name).append("\nStacktrace:\n")
            for (frame in head) builder.append("\tat ").append(frame).append('\n')
            builder.append('\n')
        }
        for (section in sections) {
            if (builder.length > MAX_TEXT) break
            section.write(builder)
            builder.append("\n\n")
        }
        system.write(builder)
        if (builder.length > MAX_TEXT) builder.setLength(MAX_TEXT)
        return builder.toString()
    }

    companion object {
        const val PRODUCT = "LibreBlock"
        const val UNKNOWN = "Unknown"
        /** The version entries every report's system section starts with. */
        const val VERSION_ENTRIES = 2
        /** Bounds of the report text in chars, so a report made when memory ran out stays small. */
        const val MAX_TRACE = 256 * 1024
        const val MAX_TEXT = 1024 * 1024
        private val TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

        /** The version pair, recorded when the bootstrap step starts (statement 6.1). */
        @Volatile var version: Pair<String, String>? = null

        fun recordVersion(name: String = VersionLoader.VANILLA) {
            version = name to name
        }

        /** Project comments, chosen by the monotonic clock (statement 2.2). */
        val COMMENTS = listOf(
            "The blocks were not supposed to do that.",
            "Somewhere a redstone torch burnt out.",
            "This one was not in the test suite.",
            "A creeper got into the code.",
            "We dug straight down. Again.",
            "The chunk loaded, the code did not.",
            "Gravel fell on the call stack.",
            "Who left the lava bucket in the render loop?",
            "Even the cobblestone is confused.",
            "Have you tried turning the world off and on again?",
            "Something ate the frame budget.",
            "The pickaxe broke before the bug did.",
            "That was a short day-night cycle.",
            "The stack overflowed like water in a cave.",
            "Not quite the build we planned.",
            "A ghost walked through the bytes.",
            "The sheep counted to infinity.",
            "The furnace ran out of fuel mid-thought.",
            "Achievement unlocked: crash report.",
            "The bedrock layer was thinner than expected.",
            "Mind the void.",
            "One block short of a bridge.",
            "An enderman moved the semicolon.",
            "The map said there was code here.",
            "All the torches were placed on the wrong side.",
            "Bugs spawn in the dark, too.",
            "The minecart left the rails.",
            "Rain is not a valid excuse, but here we are.",
            "Crafting recipe not found.",
            "The anvil fell on the scheduler.",
            "That chest was trapped.",
            "Out of saplings, out of luck.",
            "It worked in the last snapshot.",
            "Please attach this file when you report it.",
        )
        const val FALLBACK = "No comment this time."

        fun comment(nanos: Long, comments: List<String> = COMMENTS): String {
            val index = (nanos % comments.size).toInt()
            return comments.getOrNull(index) ?: FALLBACK
        }

        /** The report the error carries, else a new one titled [title] (statements 1.1 and 1.7); [unwrap] removes completion wrappers first. */
        fun of(error: Throwable, title: String, unwrap: Boolean = true): CrashReport {
            var cause = error
            if (unwrap) while (cause is CompletionException && cause.cause != null) cause = cause.cause!!
            if (cause is ReportedException) return cause.report
            return CrashReport(title, error)
        }

        fun stackTrace(error: Throwable, title: String, limit: Int = MAX_TRACE): String {
            val writer = BoundedWriter(limit)
            error.printStackTrace(PrintWriter(writer))
            var text = writer.toString()
            if (error.message == null && (error is NullPointerException || error is StackOverflowError || error is OutOfMemoryError)) {
                val name = error.toString()
                if (text.startsWith(name)) text = "$name: $title" + text.substring(name.length)
            }
            return text
        }

        /** The error's frames above the first frame they share with [section] (statement 2.7). */
        fun head(error: Array<StackTraceElement>, section: Array<StackTraceElement>): Array<StackTraceElement>? {
            if (section.isEmpty()) return null
            val index = error.indexOfFirst { it.className == section[0].className && it.methodName == section[0].methodName }
            if (index <= 0) return null
            return error.copyOfRange(0, index)
        }
    }
}

/** Keeps the first [limit] chars written and drops the rest. */
private class BoundedWriter(private val limit: Int) : Writer() {
    private val builder = StringBuilder()

    override fun write(buffer: CharArray, offset: Int, length: Int) {
        val room = limit - builder.length
        if (room > 0) builder.appendRange(buffer, offset, offset + minOf(room, length))
    }

    override fun flush() = Unit
    override fun close() = Unit
    override fun toString() = builder.toString()
}

/** An error carrying its own report (spec other/gaps-9 statement 1). */
class ReportedException(val report: CrashReport) : RuntimeException(report.title, report.error)
