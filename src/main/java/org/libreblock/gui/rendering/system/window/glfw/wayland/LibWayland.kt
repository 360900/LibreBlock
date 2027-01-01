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

import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.lang.foreign.Arena
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.MemorySegment
import java.lang.foreign.SymbolLookup
import java.lang.foreign.ValueLayout.ADDRESS
import java.lang.foreign.ValueLayout.JAVA_INT
import java.lang.foreign.ValueLayout.JAVA_LONG
import java.lang.invoke.MethodHandle
import java.lang.invoke.MethodHandles
import java.lang.invoke.MethodType

/** The functions of libwayland-client that [WaylandConnection] uses. Fails to load where the system has no libwayland. */
internal object LibWayland {
    private val arena = Arena.global()
    private val linker = Linker.nativeLinker()
    private val wayland = SymbolLookup.libraryLookup("libwayland-client.so.0", arena)

    private fun SymbolLookup.function(name: String, descriptor: FunctionDescriptor): MethodHandle = linker.downcallHandle(find(name).orElseThrow { UnsatisfiedLinkError(name) }, descriptor)
    private fun int(vararg arguments: java.lang.foreign.MemoryLayout) = FunctionDescriptor.of(JAVA_INT, *arguments)
    private fun pointer(vararg arguments: java.lang.foreign.MemoryLayout) = FunctionDescriptor.of(JAVA_LONG, *arguments)
    private fun void(vararg arguments: java.lang.foreign.MemoryLayout) = FunctionDescriptor.ofVoid(*arguments)

    // pointers are plain longs, as in LWJGL
    private val createQueue = wayland.function("wl_display_create_queue", pointer(JAVA_LONG))
    private val destroyQueue = wayland.function("wl_event_queue_destroy", void(JAVA_LONG))
    private val dispatchPending = wayland.function("wl_display_dispatch_queue_pending", int(JAVA_LONG, JAVA_LONG))
    private val prepareRead = wayland.function("wl_display_prepare_read_queue", int(JAVA_LONG, JAVA_LONG))
    private val cancelRead = wayland.function("wl_display_cancel_read", void(JAVA_LONG))
    private val readEvents = wayland.function("wl_display_read_events", int(JAVA_LONG))
    private val flush = wayland.function("wl_display_flush", int(JAVA_LONG))
    private val displayFd = wayland.function("wl_display_get_fd", int(JAVA_LONG))
    private val displayError = wayland.function("wl_display_get_error", int(JAVA_LONG))
    private val createWrapper = wayland.function("wl_proxy_create_wrapper", pointer(JAVA_LONG))
    private val destroyWrapper = wayland.function("wl_proxy_wrapper_destroy", void(JAVA_LONG))
    private val setQueue = wayland.function("wl_proxy_set_queue", void(JAVA_LONG, JAVA_LONG))
    private val addDispatcher = wayland.function("wl_proxy_add_dispatcher", int(JAVA_LONG, ADDRESS, JAVA_LONG, JAVA_LONG))
    private val destroyProxy = wayland.function("wl_proxy_destroy", void(JAVA_LONG))
    private val marshal = wayland.function("wl_proxy_marshal_array", void(JAVA_LONG, JAVA_INT, ADDRESS))
    private val construct = wayland.function("wl_proxy_marshal_array_constructor_versioned", pointer(JAVA_LONG, JAVA_INT, ADDRESS, JAVA_LONG, JAVA_INT))

    /** The description of a core protocol interface. */
    fun coreInterface(name: String) = wayland.find("wl_${name}_interface").orElseThrow { UnsatisfiedLinkError(name) }.address()

    fun createQueue(display: Long) = (createQueue.invokeWithArguments(display) as Long).also { check(it != 0L) { "No event queue" } }
    fun destroyQueue(queue: Long) = destroyQueue.invokeWithArguments(queue)

    /** The number of events, below 0 when the connection is lost. */
    fun dispatchPending(display: Long, queue: Long) = dispatchPending.invokeWithArguments(display, queue) as Int
    fun flush(display: Long) = flush.invokeWithArguments(display) as Int
    fun wrap(proxy: Long, queue: Long): Long {
        val wrapper = createWrapper.invokeWithArguments(proxy) as Long
        check(wrapper != 0L) { "No proxy wrapper" }
        setQueue.invokeWithArguments(wrapper, queue)
        return wrapper
    }

    fun unwrap(wrapper: Long) = destroyWrapper.invokeWithArguments(wrapper)
    fun destroy(proxy: Long) = destroyProxy.invokeWithArguments(proxy)

    /** Waits without reading any events. False when only the window's queue of work woke it. */
    fun awaitInput(display: Long, wake: Int): Boolean {
        val fd = displayFd.invokeWithArguments(display) as Int
        while (flush(display) < 0) {
            if (displayError.invokeWithArguments(display) as Int != 0) return true
            val ready = LibC.poll(fd, -1, wake, LibC.READABLE or LibC.WRITABLE)
            if (ready != LibC.WRITABLE) return ready != 0
        }
        return LibC.poll(fd, -1, wake) != 0
    }

    /**
     * Waits up to [timeout] ms for events and dispatches those of [queue]; 0 when none came, below 0 when the connection is lost: then what was read last is not
     * dispatched yet. A [timeout] of 0 looks at the connection even if events were waiting already.
     */
    fun waitEvents(display: Long, queue: Long, timeout: Int): Int {
        var waiting = 0
        while ((prepareRead.invokeWithArguments(display, queue) as Int) != 0) {
            val count = dispatchPending(display, queue)
            if (count < 0 || count > 0 && timeout > 0) return count
            waiting += count
        }
        flush(display)
        val state = LibC.poll(displayFd.invokeWithArguments(display) as Int, timeout)
        if (state == 0) {
            cancelRead.invokeWithArguments(display)
            return waiting
        }
        if ((readEvents.invokeWithArguments(display) as Int) < 0 || state and LibC.CLOSED != 0) return -1
        return if (dispatchPending(display, queue) < 0) -1 else 1
    }

    /** Sends a request; a string or number per argument, 0 for a new object. */
    fun request(proxy: Long, opcode: Int, vararg arguments: Any) = Arena.ofConfined().use { marshal.invokeWithArguments(proxy, opcode, it.arguments(arguments)) }

    /** Sends a request that makes an object of [type]. */
    fun create(proxy: Long, opcode: Int, type: Long, version: Int, vararg arguments: Any): Long = Arena.ofConfined().use {
        (construct.invokeWithArguments(proxy, opcode, it.arguments(arguments), type, version) as Long).also { created -> check(created != 0L) { "No object for request $opcode" } }
    }

    private fun Arena.arguments(values: Array<out Any>): MemorySegment {
        val segment = allocate(maxOf(1, values.size) * 8L, 8L)
        for ((index, value) in values.withIndex()) {
            segment.set(JAVA_LONG, index * 8L, if (value is String) allocateFrom(value).address() else (value as Number).toLong())
        }
        return segment
    }

    fun interface Events {
        fun event(proxy: Long, opcode: Int, arguments: MemorySegment)
    }

    /** A native function that hands the events of all proxies it is set for to [events]. */
    fun dispatcher(arena: Arena, events: Events): MemorySegment {
        val type = MethodType.methodType(Int::class.java, Events::class.java, MemorySegment::class.java, Long::class.java, Int::class.java, MemorySegment::class.java, MemorySegment::class.java)
        val handle = MethodHandles.lookup().findStatic(LibWayland::class.java, "dispatch", type).bindTo(events)
        return linker.upcallStub(handle, int(ADDRESS, JAVA_LONG, JAVA_INT, ADDRESS, ADDRESS), arena)
    }

    @JvmStatic
    @Suppress("UNUSED_PARAMETER")
    fun dispatch(events: Events, implementation: MemorySegment, proxy: Long, opcode: Int, message: MemorySegment, arguments: MemorySegment): Int {
        try {
            events.event(proxy, opcode, arguments.reinterpret(MAX_ARGUMENTS * 8L))
        } catch (error: Throwable) { // must not reach native code
            Log.log(LogMessageType.RENDERING, LogLevels.WARN) { error }
        }
        return 0
    }

    fun listen(proxy: Long, dispatcher: MemorySegment) = addDispatcher.invokeWithArguments(proxy, dispatcher, 0L, 0L) as Int

    fun MemorySegment.uint(index: Int) = get(JAVA_INT, index * 8L)
    fun MemorySegment.pointer(index: Int) = get(JAVA_LONG, index * 8L)
    fun MemorySegment.string(index: Int): String = MemorySegment.ofAddress(pointer(index)).reinterpret(Long.MAX_VALUE).getString(0L)

    /** A message of a protocol that libwayland does not know: its signature and the interface of each argument, 0 for none. */
    class Message(val name: String, val signature: String, vararg val types: Long)

    /** The native description of an interface, see `struct wl_interface`. */
    fun describe(name: String, version: Int, requests: List<Message>, events: List<Message>): Long {
        fun messages(messages: List<Message>): Long {
            val segment = arena.allocate(maxOf(1, messages.size) * 24L, 8L)
            for ((index, message) in messages.withIndex()) {
                val types = arena.allocate(maxOf(1, message.types.size) * 8L, 8L)
                message.types.forEachIndexed { argument, type -> types.set(JAVA_LONG, argument * 8L, type) }
                segment.set(JAVA_LONG, index * 24L, arena.allocateFrom(message.name).address())
                segment.set(JAVA_LONG, index * 24L + 8L, arena.allocateFrom(message.signature).address())
                segment.set(JAVA_LONG, index * 24L + 16L, types.address())
            }
            return segment.address()
        }

        val segment = arena.allocate(40L, 8L)
        segment.set(JAVA_LONG, 0L, arena.allocateFrom(name).address())
        segment.set(JAVA_INT, 8L, version)
        segment.set(JAVA_INT, 12L, requests.size)
        segment.set(JAVA_LONG, 16L, messages(requests))
        segment.set(JAVA_INT, 24L, events.size)
        segment.set(JAVA_LONG, 32L, messages(events))
        return segment.address()
    }

    private const val MAX_ARGUMENTS = 20
}
