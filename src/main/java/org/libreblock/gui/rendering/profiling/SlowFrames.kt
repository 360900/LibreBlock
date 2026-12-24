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

package org.libreblock.gui.rendering.profiling

import de.bixilon.kutil.file.PathUtil.div
import de.bixilon.kutil.profiler.stack.StackedSegment
import org.libreblock.terminal.RunConfiguration
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.io.File
import java.io.IOException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/** The [keep] slowest frames over [threshold] of a run, slowest first */
class SlowFrames(private val keep: Int = 5, private val threshold: Duration = 20.milliseconds) {
    private val frames = ArrayList<StackedSegment>(keep + 1)
    private var logged = false

    /** Whether [frame] is one of the slowest so far; it is kept under the root name [name] */
    fun add(frame: StackedSegment, name: String): Boolean {
        if (frame.duration <= threshold) return false
        if (frames.size == keep && frame.duration <= frames.last().duration) return false
        val index = frames.indexOfFirst { it.duration < frame.duration }.takeIf { it >= 0 } ?: frames.size
        frames.add(index, frame.copy(name = name))
        if (frames.size > keep) frames.removeAt(keep)
        return true
    }

    /** Writes the kept frames to [file]; its path is logged once. A file that can not be written does not end the frame. */
    fun write(file: File = (RunConfiguration.home / "debug" / FILE).toFile()) {
        try {
            file.absoluteFile.parentFile.mkdirs()
            file.writeText(perf())
        } catch (error: IOException) {
            if (!logged) Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Can not write the slow frames to ${file.absolutePath}: $error" }
            logged = true
            return
        }
        if (!logged) Log.log(LogMessageType.RENDERING, LogLevels.INFO) { "Slow frames are written to ${file.absolutePath}" }
        logged = true
    }

    /** The kept frames as folded stacks, one root per frame */
    fun perf() = frames.joinToString("") { it.toPerf() }

    companion object {
        const val FILE = "libreblock.perf"
    }
}
