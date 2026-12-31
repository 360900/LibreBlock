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

import org.libreblock.gui.rendering.system.window.glfw.wayland.LibWayland.string
import org.libreblock.gui.rendering.system.window.glfw.wayland.LibWayland.uint
import java.lang.foreign.Arena
import java.lang.foreign.MemorySegment

/**
 * GLFW's connection to the compositor with an event queue and objects of its own. Belongs to the window thread. Its handlers only run while that thread dispatches
 * the queue, and [close] ends every object before the queue: native code never calls a closed one, so nothing has to outlive it.
 */
class WaylandConnection(private val display: Long, private val patience: Long = PATIENCE) : AutoCloseable {
    private class Global(val type: String, val version: Int)

    private val arena = Arena.ofShared()
    private val queue = LibWayland.createQueue(display)
    private val handlers = HashMap<Long, (opcode: Int, arguments: MemorySegment) -> Unit>()
    private val dispatcher = LibWayland.dispatcher(arena) { proxy, opcode, arguments -> handlers[proxy]?.invoke(opcode, arguments) }
    private val globals = LinkedHashMap<Int, Global>()
    private val proxies = LinkedHashSet<Long>()
    private val wrappers = ArrayList<Long>()
    private val registry: Long

    /** Set once the compositor is gone; nothing is sent any more then, objects are only freed. */
    var lost = false
        private set

    /** The compositor offers another global, as when the first keyboard is plugged in. */
    var changed: () -> Unit = {}

    /** The connection is [lost]. */
    var ended: () -> Unit = {}

    init {
        registry = request(DISPLAY_GET_REGISTRY, "registry")
        listen(registry) { opcode, arguments ->
            when (opcode) {
                REGISTRY_GLOBAL -> { globals[arguments.uint(0)] = Global(arguments.string(1), arguments.uint(2)); changed() }
                REGISTRY_REMOVE -> globals -= arguments.uint(0)
            }
        }
        if (!settle()) {
            close()
            throw IllegalStateException("The compositor does not answer")
        }
    }

    /** Sends a request to the display itself that makes an object of [type]. */
    private fun request(opcode: Int, type: String): Long {
        val wrapper = LibWayland.wrap(display, queue)
        try {
            return create(wrapper, opcode, type, 1, 0)
        } finally {
            LibWayland.unwrap(wrapper)
        }
    }

    private fun find(name: String) = globals.entries.firstOrNull { it.value.type == name }

    /** The version of a global that the compositor offers, 0 for none. */
    fun version(name: String) = find(name)?.value?.version ?: 0

    /** An object for the global [name], 0 if the compositor has none; of several (seats) it is the first. */
    fun bind(name: String, type: Long, version: Int): Long {
        val (id, global) = find(name) ?: return 0L
        val bound = minOf(version, global.version)
        return create(registry, REGISTRY_BIND, type, bound, id, name, bound, 0)
    }

    fun bind(name: String, version: Int) = bind(name, LibWayland.coreInterface(name.removePrefix("wl_")), version)

    /** Sends a request to [proxy] that makes an object of [type]. */
    fun create(proxy: Long, opcode: Int, type: Long, version: Int, vararg arguments: Any) = LibWayland.create(proxy, opcode, type, version, *arguments).also { proxies += it }
    fun create(proxy: Long, opcode: Int, type: String, version: Int, vararg arguments: Any) = create(proxy, opcode, LibWayland.coreInterface(type), version, *arguments)

    /** An object of GLFW; those made through the result belong to this connection. */
    fun wrap(proxy: Long) = LibWayland.wrap(proxy, queue).also { wrappers += it }

    /** Also takes over objects the compositor made. */
    fun listen(proxy: Long, handler: (opcode: Int, arguments: MemorySegment) -> Unit) {
        proxies += proxy
        handlers[proxy] = handler
        LibWayland.listen(proxy, dispatcher)
    }

    fun request(proxy: Long, opcode: Int, vararg arguments: Any) {
        if (!lost) LibWayland.request(proxy, opcode, *arguments)
    }

    fun drop(proxy: Long) {
        handlers -= proxy
        if (proxies.remove(proxy)) LibWayland.destroy(proxy)
    }

    fun flush() = LibWayland.flush(display)

    /** Handles the events that GLFW's polling read. */
    fun dispatch() {
        if (LibWayland.dispatchPending(display, queue) < 0) lose()
    }

    private fun lose() {
        if (lost) return
        lost = true
        ended()
        LibWayland.dispatchPending(display, queue) // libwayland prints the error the compositor may have sent
    }

    /** Waits up to [timeout] ms for events and handles them; false when none came or will come. With 0 it notices a lost connection behind waiting events too. */
    fun await(timeout: Int): Boolean {
        if (lost) return false
        val count = LibWayland.waitEvents(display, queue, timeout)
        if (count < 0) lose()
        return count > 0
    }

    /** Runs [action] once the compositor handled all requests before this one; the result can be dropped until then. */
    fun sync(action: () -> Unit): Long {
        val sync = request(DISPLAY_SYNC, "callback")
        listen(sync) { _, _ ->
            drop(sync)
            action()
        }
        return sync
    }

    /** Handles all that is on its way; false if the compositor does not answer within [patience]. */
    fun settle(): Boolean {
        if (lost) return false
        var settled = false
        val sync = sync { settled = true }
        val end = System.nanoTime() + patience * 1_000_000L
        while (!settled) {
            val left = (end - System.nanoTime()) / 1_000_000L
            if (left <= 0L || !await(left.toInt())) break
        }
        if (!settled) drop(sync)
        return settled
    }

    override fun close() {
        proxies.toList().asReversed().forEach(::drop)
        wrappers.forEach(LibWayland::unwrap)
        LibWayland.destroyQueue(queue)
        arena.close()
    }

    companion object {
        // opcodes, in the order of the public protocol files
        private const val DISPLAY_SYNC = 0
        private const val DISPLAY_GET_REGISTRY = 1
        private const val REGISTRY_BIND = 0
        private const val REGISTRY_GLOBAL = 0
        private const val REGISTRY_REMOVE = 1

        /** Milliseconds: more than a busy compositor needs, and a stopped one only delays the start and the exit. */
        private const val PATIENCE = 3_000L
    }
}
