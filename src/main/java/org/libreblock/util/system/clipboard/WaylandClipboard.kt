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

package org.libreblock.util.system.clipboard

import org.libreblock.gui.rendering.system.window.glfw.wayland.LibC
import org.libreblock.gui.rendering.system.window.glfw.wayland.LibWayland.pointer
import org.libreblock.gui.rendering.system.window.glfw.wayland.LibWayland.string
import org.libreblock.gui.rendering.system.window.glfw.wayland.WaylandConnection
import java.io.ByteArrayOutputStream
import java.lang.foreign.Arena
import java.lang.foreign.MemorySegment
import java.util.concurrent.CompletableFuture

/**
 * Follows the clipboard with a data device of its own: the window library reads the text on the render thread and waits for the owner without a limit.
 * Everything but the reading of the pipe runs on the render thread.
 */
class WaylandClipboard private constructor(private val connection: WaylandConnection, seat: Long, manager: Long) : ClipboardReader {
    private val device = connection.create(manager, GET_DATA_DEVICE, "data_device", DEVICE_VERSION, 0, seat)
    private val offers = HashMap<Long, MutableSet<String>>()
    private var selection = 0L
    private var dragged = 0L

    init {
        connection.listen(device, ::onDevice)
    }

    private fun onDevice(opcode: Int, arguments: MemorySegment) {
        when (opcode) {
            DATA_OFFER -> {
                val types = HashSet<String>()
                val offer = arguments.pointer(0)
                offers[offer] = types
                connection.listen(offer) { event, values -> if (event == OFFER_TYPE) types += values.string(0) }
            }
            // not at the end of a drag: letting go of an offer that was dropped tells its owner that the window library is done with it
            ENTER -> { drop(dragged); dragged = arguments.pointer(4) }
            SELECTION -> { drop(selection); selection = arguments.pointer(0) }
        }
    }

    private fun drop(offer: Long) {
        if (offers.remove(offer) == null) return
        connection.request(offer, DESTROY_OFFER)
        connection.drop(offer)
    }

    override fun request(): CompletableFuture<String?> {
        connection.dispatch()
        val type = offers[selection]?.let { types -> TYPES.firstOrNull { it in types } } ?: return CompletableFuture.completedFuture(null)
        return receive(LibC.pipe()) { writer ->
            connection.request(selection, RECEIVE, type, writer)
            connection.flush()
        }
    }

    fun close() {
        connection.request(device, RELEASE_DEVICE)
        connection.settle() // offers already on their way still need their device, else the connection breaks for the next window
        offers.keys.toList().forEach(::drop)
    }

    companion object {
        private val TYPES = listOf("text/plain;charset=utf-8", "UTF8_STRING", "text/plain")

        /** The first with a release; a drop needs no answer from this device before version 3. */
        private const val DEVICE_VERSION = 2

        private const val GET_DATA_DEVICE = 1
        private const val RELEASE_DEVICE = 2
        private const val DATA_OFFER = 0
        private const val ENTER = 1
        private const val SELECTION = 5
        private const val RECEIVE = 1
        private const val DESTROY_OFFER = 2
        private const val OFFER_TYPE = 0

        /** The one of the open window, if it is a Wayland window. */
        @Volatile
        var current: WaylandClipboard? = null

        /** Null without a seat or a clipboard that can be let go of. */
        fun open(connection: WaylandConnection): WaylandClipboard? {
            if (connection.version("wl_data_device_manager") < DEVICE_VERSION) return null
            val seat = connection.bind("wl_seat", 1)
            if (seat == 0L) return null
            return WaylandClipboard(connection, seat, connection.bind("wl_data_device_manager", DEVICE_VERSION))
        }

        /** The text that comes through [pipe] once [ask] gave its writing end to the owner; without a pipe there is none. */
        fun receive(pipe: IntArray?, ask: (writer: Int) -> Unit): CompletableFuture<String?> {
            val (reader, writer) = pipe ?: return CompletableFuture.completedFuture(null)
            try {
                ask(writer)
            } catch (error: Throwable) {
                LibC.close(reader)
                throw error
            } finally {
                LibC.close(writer)
            }
            return ClipboardReader.background { read(reader) }
        }

        /** Reads the pipe [descriptor] to its end and closes it. */
        fun read(descriptor: Int, timeout: Long = ClipboardReader.TIMEOUT): String {
            val text = ByteArrayOutputStream()
            val arena = Arena.ofConfined()
            try {
                val buffer = arena.allocate(BUFFER)
                while (true) {
                    if (!LibC.readable(descriptor, timeout.toInt())) throw ClipboardTimeoutException()
                    val count = LibC.read(descriptor, buffer).toInt()
                    if (count <= 0) return text.toString(Charsets.UTF_8)
                    text.writeBytes(LibC.bytes(buffer, count))
                }
            } finally {
                arena.close()
                LibC.close(descriptor)
            }
        }

        private const val BUFFER = 65536L
    }
}
