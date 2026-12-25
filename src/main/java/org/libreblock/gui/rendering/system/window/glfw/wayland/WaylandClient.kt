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

package org.libreblock.gui.rendering.system.window.glfw.wayland

import org.libreblock.gui.rendering.system.window.glfw.wayland.LibWayland.pointer
import org.libreblock.util.system.clipboard.WaylandClipboard

/** What GLFW does not offer for a window on Wayland: frame callbacks, the output it is on and a clipboard that never makes the window thread wait. */
class WaylandClient(display: Long, private val surface: Long) : AutoCloseable {
    private val connection = WaylandConnection(display)
    private val queued: Long
    private val presentation: Long
    private var callback = 0L
    private var feedback = 0L

    private var clipboard: WaylandClipboard? = null

    /** See [WaylandConnection.lost]. */
    val lost get() = connection.lost

    /** The `wl_output` objects of the screen the last frame was shown on: each library on this connection has its own. */
    var outputs = emptySet<Long>()
        private set

    private val pacer = FramePacer(::requestFrame, connection::await)
    private val query = OutputQuery()

    init {
        try {
            queued = connection.wrap(surface)
            openClipboard()
            connection.changed = ::openClipboard
            presentation = connection.bind("wp_presentation", PRESENTATION, 1)
            if (presentation != 0L) connection.listen(presentation) { _, _ -> }
            connection.flush()
        } catch (error: Throwable) {
            close()
            throw error
        }
    }

    /** The compositor may have a seat only once there is a keyboard. */
    private fun openClipboard() {
        if (clipboard != null) return
        clipboard = WaylandClipboard.open(connection)?.also { WaylandClipboard.current = it }
    }

    private fun requestFrame() {
        if (callback != 0L) connection.drop(callback)
        callback = connection.create(queued, SURFACE_FRAME, "callback", 1, 0)
        connection.listen(callback) { _, _ ->
            connection.drop(callback)
            callback = 0L
            pacer.shown()
        }
    }

    private fun requestOutputs() {
        if (presentation == 0L || !query.ask()) return
        if (feedback != 0L) connection.drop(feedback)
        feedback = connection.create(presentation, PRESENTATION_FEEDBACK, FEEDBACK, 1, surface, 0)
        val shown = HashSet<Long>()
        connection.listen(feedback) { opcode, arguments ->
            if (opcode == FEEDBACK_OUTPUT) {
                shown += arguments.pointer(0)
            } else {
                if (shown.isNotEmpty()) outputs = shown
                connection.drop(feedback)
                feedback = 0L
                query.answered(opcode == FEEDBACK_PRESENTED)
            }
        }
    }

    /** Before each buffer swap; an [interval] of 0 does not wait, see [FramePacer]. */
    fun frame(interval: Int, refreshRate: Int) {
        if (interval != 0) pacer.frame(interval, refreshRate)
        requestOutputs()
    }

    /** The window may be on the screen again. */
    fun shown() = pacer.retry()

    fun dispatch() {
        connection.dispatch()
    }

    override fun close() {
        if (WaylandClipboard.current === clipboard) WaylandClipboard.current = null
        clipboard?.close()
        connection.close()
    }

    companion object {
        // opcodes, in the order of the public protocol files
        private const val SURFACE_FRAME = 3
        private const val PRESENTATION_FEEDBACK = 1
        private const val FEEDBACK_OUTPUT = 0
        private const val FEEDBACK_PRESENTED = 1

        private val FEEDBACK = LibWayland.describe(
            "wp_presentation_feedback", 1, emptyList(), listOf(
                LibWayland.Message("sync_output", "o", LibWayland.coreInterface("output")),
                LibWayland.Message("presented", "uuuuuuu", 0L, 0L, 0L, 0L, 0L, 0L, 0L),
                LibWayland.Message("discarded", ""),
            )
        )
        private val PRESENTATION = LibWayland.describe(
            "wp_presentation", 1, listOf(
                LibWayland.Message("destroy", ""),
                LibWayland.Message("feedback", "on", LibWayland.coreInterface("surface"), FEEDBACK),
            ), listOf(LibWayland.Message("clock_id", "u", 0L))
        )
    }
}
