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

import org.libreblock.gui.rendering.system.window.glfw.wayland.LibC
import org.libreblock.gui.rendering.system.window.glfw.wayland.LibWayland.uint
import org.libreblock.gui.rendering.system.window.glfw.wayland.WaylandConnection
import org.libreblock.util.system.clipboard.WaylandClipboard

/**
 * Offers the text by itself: GLFW does not tell when another program has the clipboard or the compositor is gone, and reads without a time limit.
 * [poll] handles the events of the window, those for this one too, for the given milliseconds.
 */
internal class WindowClipboard(display: Long, private val poll: (milliseconds: Long) -> Unit) {
    private val connection = WaylandConnection(display)
    private val seat = connection.bind("wl_seat", 1)
    private val clipboard = if (seat == 0L) null else WaylandClipboard.open(connection, seat)
    private val devices = LongArray(2)

    /** The number of the last key or button: only with one of them a program may copy. */
    private var serial = 0
    private var copies = 0
    private var held = false

    init {
        if (clipboard != null) connection.listen(seat) { opcode, arguments -> if (opcode == CAPABILITIES) follow(arguments.uint(0)) }
        connection.flush()
    }

    private fun follow(capabilities: Int) {
        for ((index, type) in DEVICES.withIndex()) {
            val present = capabilities and (1 shl index) != 0
            if (present == (devices[index] != 0L)) continue
            if (!present) {
                connection.drop(devices[index])
                devices[index] = 0L
                continue
            }
            devices[index] = connection.create(seat, index, type, 1, 0)
            connection.listen(devices[index]) { opcode, arguments ->
                if (opcode == PRESSED) serial = arguments.uint(0)
                if (type == KEYBOARD && opcode == KEYMAP) LibC.close(arguments.uint(1))
            }
        }
        connection.flush()
    }

    /** Handles what the window received for it. */
    fun events() = connection.dispatch()

    /** Throws when the text is not in the clipboard then, or can not be read back in time. */
    fun copy(text: String) {
        val clipboard = clipboard ?: throw IllegalStateException("there is no clipboard")
        val copy = ++copies
        held = true
        clipboard.offer(text, serial) { if (copy == copies) held = false }
        val end = System.nanoTime() + LIMIT_NS
        while (held && !connection.lost && System.nanoTime() < end) {
            val answer = clipboard.request()
            val late = System.nanoTime() + ANSWER_NS // the owner before may be the one that is asked, and not answer
            while (!answer.isDone && System.nanoTime() < late) poll(POLL_MS)
            if (answer.isDone && answer.handle { copied, _ -> copied }.join() == text) return
            poll(POLL_MS)
        }
        throw IllegalStateException("the text does not get there")
    }

    /** Waits until another program has the clipboard, at most [limit] milliseconds. */
    fun hold(limit: Long) {
        val end = System.nanoTime() + limit * 1_000_000L
        while (held && !connection.lost && System.nanoTime() < end) {
            connection.await(HOLD_MS)
            if (!connection.lost) poll(0L)
        }
    }

    private companion object {
        const val KEYBOARD = "keyboard"
        val DEVICES = listOf("pointer", KEYBOARD) // each at its bit of the capabilities and the opcode of its request

        // opcodes, in the order of the public protocol files
        const val CAPABILITIES = 0
        const val KEYMAP = 0
        const val PRESSED = 3

        const val LIMIT_NS = 3_000_000_000L
        const val ANSWER_NS = 500_000_000L
        const val POLL_MS = 10L
        const val HOLD_MS = 250
    }
}
