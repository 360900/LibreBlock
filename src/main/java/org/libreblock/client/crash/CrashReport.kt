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
import org.libreblock.util.crash.ReportPrivacy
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

    fun text(time: LocalDateTime = LocalDateTime.now(), comment: String = comment(System.nanoTime()), kind: String = "Crash Report"): String {
        val timestamp = TIME.format(time)
        val primaryTrace = stackTrace(error, title)
        val errorType = error.javaClass.name.takeIf { primaryTrace.startsWith(it) }.orEmpty()
        val head = headFrames()
        val thread = Thread.currentThread().name
        val text = ReportText().build {
            heading("---- $PRODUCT $kind ----\n// ")
            detail(comment)
            heading("\n\nTime: ", timestamp, "\nDescription: ")
            detail(title)
            heading("\n\n", errorType)
            trace { limit -> appendWithin(limit, primaryTrace, errorType.length) }
            heading("\n\nA detailed walkthrough of the error, its code path and all known details is as follows:\n", SEPARATOR, "\n\n")
            if (head.isNotEmpty()) {
                heading("-- Head --\nThread: ")
                detail(thread)
                heading("\nStacktrace:")
                frames(head)
                heading("\n\n")
            }
            for (entry in sections) {
                section(entry)
                heading("\n\n")
            }
            section(system)
        }
        return ReportPrivacy.hide(text)
    }

    companion object {
        const val PRODUCT = "LibreBlock"
        const val UNKNOWN = "Unknown"
        /** The version entries every report's system section starts with. */
        const val VERSION_ENTRIES = 2
        /** Bounds in UTF-16 code units, so the report can be saved after running out of memory. */
        const val MAX_TRACE = 256 * 1024
        const val MAX_TEXT = 1024 * 1024
        private val TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
        private val SEPARATOR = "-".repeat(87)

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
            val size = limit.coerceIn(0, MAX_TRACE)
            if (size == 0) return ""
            val writer = BoundedWriter(size)
            try {
                error.printStackTrace(PrintWriter(writer))
            } catch (_: TraceLimitReached) {
            }
            val text = writer.toString()
            if (error.message == null && (error is NullPointerException || error is StackOverflowError || error is OutOfMemoryError)) {
                val name = error.toString()
                if (text.startsWith(name)) return buildString {
                    append(name)
                    appendWithin(size, ": ")
                    appendWithin(size, title)
                    appendWithin(size, text, name.length)
                }
            }
            return text
        }

        /**
         * The smallest report, for when the full one can not be made because of [failure]: the error and what can be had of its trace.
         * Never fails.
         */
        fun least(title: String, error: Throwable?, failure: Throwable? = null): String {
            fun part(text: () -> String?) = try {
                text()
            } catch (_: Throwable) {
                null
            }

            val trace = if (error == null) "No error" else part { stackTrace(error, title) } ?: part { error.toString() } ?: part { error.javaClass.name }
            val reason = part { failure.toString() }
            val text = part { "---- $PRODUCT Crash Report ----\n\nDescription: $title\n\n$trace\n\nThe full report could not be made: $reason\n" }
            return part { ReportPrivacy.hide(text ?: title) } ?: PRODUCT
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

/** Measures headings and details first. Traces use the space neither needs, at least [CrashReport.MAX_TRACE] for the main one. */
private class ReportText {
    private val builder = StringBuilder()
    private var measuring = true
    private var headings = 0
    private var details = 0
    private var traces = 0

    fun build(write: ReportText.() -> Unit): String {
        write()
        val room = CrashReport.MAX_TEXT - headings
        details = minOf(details, maxOf(room - CrashReport.MAX_TRACE, 0))
        traces = room - details
        measuring = false
        write()
        return builder.toString()
    }

    fun heading(vararg parts: String) {
        for (part in parts) {
            if (measuring) headings += minOf(part.length, CrashReport.MAX_TEXT - headings)
            else builder.appendWithin(CrashReport.MAX_TEXT, part)
        }
    }

    fun detail(vararg parts: String) {
        for (part in parts) {
            if (measuring) details += minOf(part.length, CrashReport.MAX_TEXT - details)
            else details -= builder.appendWithin(builder.length + details, part)
        }
    }

    fun trace(write: StringBuilder.(Int) -> Unit) {
        if (measuring || traces == 0) return
        val start = builder.length
        builder.write(start + minOf(traces, CrashReport.MAX_TRACE))
        traces -= builder.length - start
    }

    fun frames(frames: Array<StackTraceElement>, header: String = "") {
        if (frames.isEmpty()) return
        trace { limit ->
            appendWithin(limit, header)
            for (frame in frames) {
                if (length == limit) break
                appendWithin(limit, "\n\tat ")
                appendWithin(limit, frame.toString())
            }
        }
    }

    fun section(section: CrashReportSection) {
        heading("-- ", section.title, " --\nDetails:")
        for ((key, value) in section.entries) detail("\n\t", key, ": ", value)
        frames(section.frames, "\nStacktrace:")
    }
}

/** Appends at most [limit] total characters without leaving half of a surrogate pair at the cut. */
private fun StringBuilder.appendWithin(limit: Int, text: String, offset: Int = 0): Int {
    var end = offset + minOf(limit - length, text.length - offset)
    if (end > offset && end < text.length && text[end - 1].isHighSurrogate()) end--
    append(text, offset, end)
    return end - offset
}

/** Stops formatting once the trace fills its budget. */
private object TraceLimitReached : RuntimeException(null, null, false, false)

private class BoundedWriter(private val limit: Int) : Writer() {
    private val builder = StringBuilder()

    private inline fun write(length: Int, append: (Int) -> Unit) {
        val count = minOf(length, limit - builder.length)
        append(count)
        if (count < length) throw TraceLimitReached
    }

    override fun write(buffer: CharArray, offset: Int, length: Int) = write(length) { builder.appendRange(buffer, offset, offset + it) }
    override fun write(text: String, offset: Int, length: Int) = write(length) { builder.append(text, offset, offset + it) }

    override fun flush() = Unit
    override fun close() = Unit
    override fun toString() = if (builder.lastOrNull()?.isHighSurrogate() == true) builder.substring(0, builder.length - 1) else builder.toString()
}

/** An error carrying its own report (spec other/gaps-9 statement 1). */
class ReportedException(val report: CrashReport) : RuntimeException(report.title, report.error)
