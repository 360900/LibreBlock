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
import org.libreblock.gui.rendering.system.window.glfw.wayland.LibWayland.uint
import org.libreblock.util.system.clipboard.WaylandClipboard

/** What GLFW does not offer for a window on Wayland: frame callbacks, the output it is on and a clipboard that never makes the window thread wait. */
class WaylandClient(
    display: Long,
    private val surface: Long,
    private val pointer: (present: Boolean) -> Unit,
    private val keyboard: (present: Boolean) -> Unit = {},
    private val realKey: (scancode: Int, pressed: Boolean) -> Unit = { _, _ -> },
) : AutoCloseable {
    private val connection = WaylandConnection(display)
    private val queued: Long
    private val presentation: Long
    private var callback = 0L
    private var feedback = 0L

    private var seat = 0L
    private var pointerPresent = false
    private var pointerLost = false
    private var pointerReported = true
    private var keyboardPresent = false
    private var keyboardLost = false
    private var keyboardReported = true
    private var keyboardDevice = 0L
    private var keymap = false
    private var answer = 0L
    private var answers = 0
    private var clipboard: WaylandClipboard? = null

    /** Whether GLFW has a keymap, which it keeps then: it ends the process when it is asked for the name of a key before. */
    var named = false
        private set

    /** See [WaylandConnection.lost]. GLFW must not look for events then: it can do so for ever. */
    val lost get() = connection.lost

    /** The `wl_output` objects of the screen the last frame was shown on: each library on this connection has its own. */
    var outputs = emptySet<Long>()
        private set

    private val pacer = FramePacer(::requestFrame, connection::await)
    private val query = OutputQuery()

    init {
        try {
            WaylandClipboard.lost = false
            connection.ended = { WaylandClipboard.lost = true }
            queued = connection.wrap(surface)
            openSeat()
            connection.changed = ::openSeat
            presentation = connection.bind("wp_presentation", PRESENTATION, 1)
            if (presentation != 0L) connection.listen(presentation) { _, _ -> }
            connection.flush()
            reportPointer(false)
            reportKeyboard(false)
        } catch (error: Throwable) {
            close()
            throw error
        }
    }

    /** The compositor may have a seat only once there is a keyboard. */
    private fun openSeat() {
        if (lost) return
        if (seat == 0L) {
            seat = connection.bind("wl_seat", 1)
            if (seat == 0L) return
            connection.listen(seat) { opcode, arguments ->
                if (opcode == SEAT_CAPABILITIES) {
                    val capabilities = arguments.uint(0)
                    pointerPresent = capabilities and POINTER != 0
                    if (!pointerPresent) pointerLost = true
                    keyboardPresent = capabilities and KEYBOARD != 0
                    if (!keyboardPresent) keyboardLost = true
                    followKeyboard()
                }
            }
        }
        if (clipboard != null) return
        clipboard = WaylandClipboard.open(connection, seat)?.also { WaylandClipboard.current = it }
    }

    /** Watches the real key events of the seat, which tell a new press from a repeat the library still has from a keyboard that went. */
    private fun followKeyboard() {
        if (lost || seat == 0L) return
        if (!keyboardPresent) {
            if (keyboardDevice != 0L) {
                connection.drop(keyboardDevice)
                keyboardDevice = 0L
                if (answer != 0L) connection.drop(answer)
                answer = 0L
                answers = 0
                keymap = false
            }
            return
        }
        if (keyboardDevice != 0L) return
        keyboardDevice = connection.create(seat, SEAT_GET_KEYBOARD, "keyboard", 1, 0)
        connection.listen(keyboardDevice) { opcode, arguments ->
            when (opcode) {
                KEYBOARD_KEYMAP -> {
                    LibC.close(arguments.uint(1))
                    if (arguments.uint(0) == KEYMAP_XKB && arguments.uint(2) > 0) keymap = true
                }
                KEYBOARD_KEY -> realKey(arguments.uint(2), arguments.uint(3) == KEY_PRESSED)
            }
        }
        connection.flush()
    }

    /**
     * After each time that GLFW handled its events. GLFW tells nobody that it has a keymap, and asking for a name is what fails without one, so this
     * follows from the order: the compositor answers one request after the other, and GLFW handles all that came before an answer.
     * It may be behind with a seat that came later, as waiting for a frame only handles the events here. By now it has asked for the seat, after the
     * first answer it asks for the keyboard, and after the second one it has the keymap.
     */
    private fun followKeymap() {
        if (named || !keymap || lost) return
        if (answers == ANSWERS) {
            named = true
        } else if (answer == 0L) {
            answer = connection.sync {
                answer = 0L
                answers++
            }
            connection.flush()
        }
    }

    private fun reportPointer(present: Boolean) {
        if (present == pointerReported) return
        pointerReported = present
        pointer(present)
    }

    private fun reportKeyboard(present: Boolean) {
        if (present == keyboardReported) return
        keyboardReported = present
        keyboard(present)
    }

    private fun reportLoss() {
        if (pointerLost) {
            pointerLost = false
            reportPointer(false)
        }
        if (keyboardLost) {
            keyboardLost = false
            reportKeyboard(false)
        }
    }

    private fun requestFrame() {
        if (lost) return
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
        if (lost) return
        if (interval != 0) pacer.frame(interval, refreshRate)
        if (!lost) requestOutputs()
    }

    /** The window may be on the screen again. */
    fun shown() = pacer.retry()

    /**
     * GLFW can return after dispatching pending events without reaching its timers, so poll twice.
     * Clear a lost cursor before the next poll, even if the pointer came back in the same batch.
     */
    fun poll(library: () -> Unit) {
        repeat(2) {
            connection.await(0)
            if (lost) return
            reportLoss()
            library()
            followKeymap()
        }
        connection.dispatch()
        if (lost) return
        reportLoss()
        reportPointer(pointerPresent)
        reportKeyboard(keyboardPresent)
    }

    override fun close() {
        if (WaylandClipboard.current === clipboard) WaylandClipboard.current = null
        clipboard?.close()
        connection.close()
    }

    companion object {
        // opcodes, in the order of the public protocol files
        private const val SURFACE_FRAME = 3
        private const val SEAT_CAPABILITIES = 0
        private const val SEAT_GET_KEYBOARD = 1
        private const val POINTER = 1
        private const val KEYBOARD = 2
        private const val KEYBOARD_KEYMAP = 0
        private const val KEYMAP_XKB = 1

        /** See [followKeymap]. */
        private const val ANSWERS = 2
        private const val KEYBOARD_KEY = 3
        private const val KEY_PRESSED = 1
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
