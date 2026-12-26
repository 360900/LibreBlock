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

import org.libreblock.config.KeptFiles
import de.bixilon.kutil.file.PathUtil.div
import de.bixilon.kutil.profiler.stack.StackedSegment
import org.libreblock.terminal.RunConfiguration
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.io.File
import java.io.IOException

/** Where the slow frames of a run go: one write at a time, none after the last one. Its path is logged once; a file that can not be written stops nothing. */
class SlowFramesFile(private val file: File = (RunConfiguration.home / "debug" / NAME).toFile()) {
    private var logged = false
    private var ended = false

    @Synchronized
    fun write(frames: List<StackedSegment>, end: Boolean = false) {
        if (ended) return
        ended = end
        try {
            KeptFiles.privateFolder(file.absoluteFile.parentFile.toPath())
            KeptFiles.privateStream(file.toPath()).bufferedWriter().use { SlowFrames.write(frames, it) }
        } catch (error: IOException) {
            if (!logged) Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Can not write the slow frames to ${file.absolutePath}: $error" }
            logged = true
            return
        }
        if (!logged) Log.log(LogMessageType.RENDERING, LogLevels.INFO) { "Slow frames are written to ${file.absolutePath}" }
        logged = true
    }

    companion object {
        const val NAME = "libreblock.perf"
    }
}
