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

package org.libreblock.gui.eros.window

import org.libreblock.client.crash.CrashActivity
import org.libreblock.client.crash.Restart
import org.libreblock.util.crash.ReportPrivacy
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/** What a crash window shows and does. */
data class WindowContent(
    val header: String,
    val description: String? = null,
    /** The saved report */
    val file: String? = null,
    /** [file] as it is shown */
    val place: String? = file,
    /** Null when the client can not be started again */
    val restart: Restart? = null,
    /** Whether the client waits for the window, see [WindowProcess.bound] */
    val bound: Boolean = false,
    /** The variables of the client that are different in the process of the window; null: not set */
    val environment: Map<String, String?> = emptyMap(),
) {

    private fun lines(): List<String> {
        val values = mutableListOf("header" to header, "description" to description, "file" to file, "place" to place)
        if (bound) values += "bound" to "true"
        for ((name, value) in environment) values += if (value == null) "unset" to name else "set" to "$name=$value"
        restart?.let {
            values += listOf("pid" to it.pid.toString(), "started" to it.started?.toString())
            for (option in it.options) values += "option" to option
            for (argument in it.arguments) values += "argument" to argument
            for (stream in it.streams) values += "stream" to stream
        }
        return values.mapNotNull { (key, value) -> value?.let { "$key=${URLEncoder.encode(it, StandardCharsets.UTF_8)}" } }
    }

    /**
     * Hands everything to the process of the window, through its input: other users of the computer can read the arguments of a process, and start
     * options may have secrets. Without a [report] the window reads it from [file].
     */
    fun write(output: OutputStream, report: String?) = output.use {
        it.write((lines() + "" + "").joinToString("\n").toByteArray(StandardCharsets.US_ASCII))
        if (report != null) it.write(report.toByteArray(StandardCharsets.UTF_8))
    }

    companion object {
        const val TITLE = "Fatal Crash - LibreBlock"
        /** Opened by the report button: nothing of the report goes into the address. */
        const val ISSUES = "https://github.com/360900/LibreBlock/issues/new"

        /** The other end of [write]: the content and the whole report. */
        fun read(input: InputStream): Pair<WindowContent, String> {
            val buffered = input.buffered()
            val lines = generateSequence { line(buffered) }.takeWhile { it.isNotEmpty() }.toList()
            val content = of(lines)
            val report = buffered.readBytes()
            if (report.isNotEmpty() || content.file == null) return content to report.decodeToString()
            return content to try {
                File(content.file).readText()
            } catch (error: Exception) {
                "The report can not be read: ${ReportPrivacy.hide(error.toString())}"
            }
        }

        private fun line(input: InputStream): String? {
            val line = StringBuilder()
            while (true) {
                val next = input.read()
                if (next < 0) return null
                if (next == '\n'.code) return line.toString()
                line.append(next.toChar())
            }
        }

        private fun of(lines: List<String>): WindowContent {
            val values = lines.groupBy({ it.substringBefore('=') }) { URLDecoder.decode(it.substringAfter('='), StandardCharsets.UTF_8) }
            fun one(key: String) = values[key]?.first()
            fun all(key: String) = values[key] ?: emptyList()
            val restart = one("pid")?.let { Restart(it.toLong(), one("started")?.toLong(), all("option"), all("argument"), all("stream")) }
            val environment = all("unset").associateWith { null } + all("set").associate { it.substringBefore('=') to it.substringAfter('=') }
            return WindowContent(one("header")!!, one("description"), one("file"), one("place"), restart, one("bound") != null, environment)
        }

        fun crash(activity: CrashActivity, memory: Boolean, file: String?) = WindowContent(
            header = activity.sentence,
            description = if (memory) CrashActivity.MEMORY else null,
            file = file,
            place = file?.let(ReportPrivacy::hide),
            restart = Restart.create(),
            bound = WindowProcess.bound,
        )
    }
}
