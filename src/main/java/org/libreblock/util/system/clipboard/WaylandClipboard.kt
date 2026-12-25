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

import com.sun.jna.Callback
import com.sun.jna.Memory
import com.sun.jna.NativeLibrary
import com.sun.jna.NativeLong
import com.sun.jna.Pointer
import java.io.ByteArrayOutputStream
import java.lang.ref.Reference
import java.util.concurrent.CompletableFuture

/**
 * Follows the clipboard with a data device of its own on the window library's connection, which dispatches its events with the window's: that library reads the text on the render thread and waits for the owner without a limit.
 * Everything but the reading of the pipe runs on the render thread.
 */
class WaylandClipboard(private val display: Pointer) : ClipboardReader {
    private val registry: Pointer
    private var seat: Pointer? = null
    private var manager: Pointer? = null
    private var device: Pointer? = null
    private val offers = HashMap<Pointer, MutableSet<String>>()
    private var selection: Pointer? = null
    private var dragged: Pointer? = null

    private fun interface Dispatcher : Callback {
        fun invoke(implementation: Pointer?, target: Pointer, opcode: Int, message: Pointer?, arguments: Pointer?): Int
    }

    // held here: native code does not keep them
    private val onRegistry = Dispatcher { _, _, opcode, _, arguments -> if (opcode == GLOBAL) onGlobal(arguments!!); 0 }
    private val onDevice = Dispatcher { _, _, opcode, _, arguments -> onDevice(opcode, arguments); 0 }
    private val onOffer = Dispatcher { _, target, opcode, _, arguments -> if (opcode == OFFER_TYPE) offers[target]?.add(arguments!!.getPointer(0).getString(0)); 0 }

    init {
        called += this
        registry = create(display, GET_REGISTRY, "wl_registry_interface", 1, arguments(1))
        listen(registry, onRegistry)
        WAYLAND.getFunction("wl_display_flush").invokeInt(arrayOf(display))
    }

    private fun arguments(count: Int) = Memory(count * ARGUMENT).apply { clear() }

    private fun marshal(proxy: Pointer, opcode: Int, type: Pointer?, version: Int, flags: Int, arguments: Pointer?): Pointer? {
        return WAYLAND.getFunction("wl_proxy_marshal_array_flags").invokePointer(arrayOf(proxy, opcode, type, version, flags, arguments))
    }

    private fun create(proxy: Pointer, opcode: Int, type: String, version: Int, arguments: Pointer): Pointer {
        return marshal(proxy, opcode, WAYLAND.getGlobalVariableAddress(type), version, 0, arguments) ?: throw IllegalStateException("Can not create $type")
    }

    private fun listen(proxy: Pointer, dispatcher: Dispatcher) {
        WAYLAND.getFunction("wl_proxy_add_dispatcher").invokeInt(arrayOf(proxy, dispatcher, null, null))
    }

    private fun onGlobal(arguments: Pointer) {
        when (arguments.getPointer(ARGUMENT).getString(0)) {
            "wl_seat" -> if (seat == null) seat = bind(arguments.getInt(0), "wl_seat_interface")
            "wl_data_device_manager" -> if (manager == null) manager = bind(arguments.getInt(0), "wl_data_device_manager_interface")
            else -> return
        }
        if (device != null) return
        val seat = seat ?: return
        val manager = manager ?: return
        device = create(manager, GET_DATA_DEVICE, "wl_data_device_interface", 1, arguments(2).apply { setPointer(ARGUMENT, seat) }).also { listen(it, onDevice) }
    }

    /** Version 1 is enough, and a drop needs no answer from this device then. */
    private fun bind(name: Int, type: String): Pointer {
        val description = WAYLAND.getGlobalVariableAddress(type)
        return create(registry, BIND, type, 1, arguments(4).apply {
            setInt(0, name)
            setPointer(ARGUMENT, description.getPointer(0))
            setInt(2 * ARGUMENT, 1)
        })
    }

    private fun onDevice(opcode: Int, arguments: Pointer?) {
        when (opcode) {
            DATA_OFFER -> arguments!!.getPointer(0)?.let { offers[it] = HashSet(); listen(it, onOffer) }
            ENTER -> { drop(dragged); dragged = arguments!!.getPointer(4 * ARGUMENT) }
            LEAVE -> { drop(dragged); dragged = null }
            SELECTION -> { drop(selection); selection = arguments!!.getPointer(0) }
        }
    }

    private fun drop(offer: Pointer?) {
        if (offer == null || offers.remove(offer) == null) return
        marshal(offer, DESTROY_OFFER, null, 1, MARSHAL_DESTROY, null)
    }

    override fun request(): CompletableFuture<String?> {
        val offer = selection
        val type = offer?.let { offers[it] }?.let { types -> TYPES.firstOrNull { it in types } } ?: return CompletableFuture.completedFuture(null)
        val pipe = IntArray(2)
        if (C.getFunction("pipe2").invokeInt(arrayOf(pipe, CLOSE_ON_EXEC)) != 0) return CompletableFuture.completedFuture(null)
        val name = Memory(type.length + 1L).apply { setString(0, type) }
        marshal(offer, RECEIVE, null, 1, 0, arguments(2).apply { setPointer(0, name); setInt(ARGUMENT, pipe[1]) })
        WAYLAND.getFunction("wl_display_flush").invokeInt(arrayOf(display))
        Reference.reachabilityFence(name)
        C.getFunction("close").invokeInt(arrayOf(pipe[1]))
        return ClipboardReader.background { read(pipe[0]) }
    }

    companion object {
        private val WAYLAND by lazy { NativeLibrary.getInstance("libwayland-client.so.0") }
        private val C by lazy { NativeLibrary.getInstance("c") }
        private val TYPES = listOf("text/plain;charset=utf-8", "UTF8_STRING", "text/plain")
        private const val ARGUMENT = 8L
        private const val MARSHAL_DESTROY = 1
        private const val CLOSE_ON_EXEC = 0x80000
        private const val POLL_IN: Short = 1

        private const val GET_REGISTRY = 1
        private const val BIND = 0
        private const val GLOBAL = 0
        private const val GET_DATA_DEVICE = 1
        private const val DATA_OFFER = 0
        private const val ENTER = 1
        private const val LEAVE = 2
        private const val SELECTION = 5
        private const val RECEIVE = 1
        private const val DESTROY_OFFER = 2
        private const val OFFER_TYPE = 0

        /** Native code may call them as long as the connection lives, longer than their window. */
        private val called = ArrayList<WaylandClipboard>()

        /** The one of the open window, if it is a Wayland window. */
        @Volatile
        var current: WaylandClipboard? = null

        /** Reads the pipe [descriptor] to its end and closes it. */
        fun read(descriptor: Int, timeout: Long = ClipboardReader.TIMEOUT): String {
            val text = ByteArrayOutputStream()
            val buffer = Memory(1 shl 16)
            val poll = Memory(8)
            try {
                while (true) {
                    poll.setInt(0, descriptor)
                    poll.setShort(4, POLL_IN)
                    poll.setShort(6, 0)
                    if (C.getFunction("poll").invokeInt(arrayOf(poll, NativeLong(1), timeout.toInt())) <= 0) throw ClipboardTimeoutException()
                    val count = (C.getFunction("read").invoke(NativeLong::class.java, arrayOf(descriptor, buffer, NativeLong(buffer.size()))) as NativeLong).toInt()
                    if (count <= 0) return text.toString(Charsets.UTF_8)
                    text.write(buffer.getByteArray(0, count))
                }
            } finally {
                C.getFunction("close").invokeInt(arrayOf(descriptor))
            }
        }
    }
}
