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

import com.sun.jna.Memory
import com.sun.jna.NativeLibrary
import com.sun.jna.NativeLong
import com.sun.jna.Pointer
import org.junit.jupiter.api.Assumptions.assumeTrue
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.concurrent.thread

/** The other end of a Wayland connection: answers syncs and offers globals, see the public wire format. */
class FakeCompositor(vararg globals: String) : AutoCloseable {
    private val c = NativeLibrary.getInstance("c")
    private val wayland = runCatching { NativeLibrary.getInstance("libwayland-client.so.0") }.getOrNull().also { assumeTrue(it != null, "No libwayland") }!!
    private val sockets = IntArray(2).also { check(c.getFunction("socketpair").invokeInt(arrayOf(1, 1, 0, it)) == 0) }
    private val globals = globals.toMutableList()
    private val registries = LinkedHashSet<Int>()

    @Volatile
    private var seat = 0

    /** The `wl_display` of the program. */
    val display: Pointer = wayland.getFunction("wl_display_connect_to_fd").invokePointer(arrayOf(sockets[0]))

    /** Whether it still answers. */
    @Volatile
    var running = true

    /** Whether each seat has a keyboard with a keymap by itself. */
    @Volatile
    var plugged = false
    private val seats = HashSet<Int>()

    /** The globals the program uses. */
    val bound: MutableList<String> = java.util.concurrent.CopyOnWriteArrayList()

    /** The number of the object that the program made last for a global. */
    val objects = java.util.concurrent.ConcurrentHashMap<String, Int>()

    /** Requests to objects of the globals: the object, the opcode and the arguments in units of 4 bytes. */
    val requests: MutableList<List<Int>> = java.util.concurrent.CopyOnWriteArrayList()

    private val reader = thread(isDaemon = true, name = "Compositor") { while (read()) Unit }

    private fun receive(size: Int): ByteBuffer? {
        val memory = Memory(maxOf(size, 1).toLong())
        var offset = 0
        while (offset < size) {
            val count = (c.getFunction("read").invoke(NativeLong::class.java, arrayOf(sockets[1], memory.share(offset.toLong()), NativeLong((size - offset).toLong()))) as NativeLong).toInt()
            if (count <= 0) return null
            offset += count
        }
        return memory.getByteBuffer(0L, size.toLong()).order(ByteOrder.nativeOrder())
    }

    private fun read(): Boolean {
        val header = receive(8) ?: return false
        val target = header.getInt()
        val word = header.getInt()
        val arguments = receive((word ushr 16) - 8) ?: return false
        request(target, word and 0xFFFF, arguments)
        return true
    }

    @Synchronized
    private fun request(target: Int, opcode: Int, arguments: ByteBuffer) {
        if (target == 1 && opcode == 0) {
            if (!running) return
            val callback = arguments.getInt()
            send(callback, 0) { putInt(0) }
            send(1, 1) { putInt(callback) }
        } else if (target == 1) {
            val registry = arguments.getInt()
            registries += registry
            globals.indices.forEach { announce(registry, it) }
        } else if (target in registries) {
            val global = globals[arguments.getInt() - 1]
            if (global == "wl_seat") seat = arguments.getInt(arguments.limit() - 4)
            bound += global
            objects[global] = arguments.getInt(arguments.limit() - 4)
            if (global == "wl_seat" && plugged) {
                seats += seat
                capabilities(2)
            }
        } else {
            if (target in seats && opcode == 1) keymap(arguments.getInt(0))
            requests += listOf(target, opcode) + List(arguments.remaining() / 4) { arguments.getInt() }
        }
    }

    /** All globals are offered in version 3. */
    private fun announce(registry: Int, index: Int) = send(registry, 0) {
        val name = globals[index].toByteArray() + 0
        putInt(index + 1).putInt(name.size).put(name)
        position((position() + 3) / 4 * 4)
        putInt(3)
    }

    @Synchronized
    fun offer(global: String) {
        globals += global
        registries.forEach { announce(it, globals.lastIndex) }
    }

    /** Bit 0 is a pointer, bit 1 a keyboard. */
    @Synchronized
    fun capabilities(capabilities: Int) = send(seat, 0) { putInt(capabilities) }

    @Synchronized
    fun event(target: Int, opcode: Int, vararg arguments: Int) = send(target, opcode) { arguments.forEach(::putInt) }

    /** Tells the keyboard [target] of a keymap, for which there is an empty file; format 0 and size 0 are none. */
    @Synchronized
    fun keymap(target: Int, format: Int = 1, size: Int = 1) {
        val file = c.getFunction("open").invokeInt(arrayOf<Any>("/dev/null", 0))
        send(target, 0, file) { putInt(format).putInt(size) }
        c.getFunction("close").invokeInt(arrayOf(file))
    }

    private fun send(target: Int, opcode: Int, file: Int? = null, arguments: ByteBuffer.() -> Unit) {
        val buffer = ByteBuffer.allocate(256).order(ByteOrder.nativeOrder())
        buffer.position(8)
        buffer.arguments()
        val size = buffer.position()
        buffer.putInt(0, target).putInt(4, (size shl 16) or opcode)
        val memory = Memory(size.toLong()).apply { write(0L, buffer.array(), 0, size) }
        // struct iovec, cmsghdr with SCM_RIGHTS and msghdr
        val part = Memory(16L).apply { setPointer(0L, memory); setLong(8L, size.toLong()) }
        val control = Memory(24L).apply { clear(); setLong(0L, 20L); setInt(8L, 1); setInt(12L, 1); setInt(16L, file ?: 0) }
        val message = Memory(56L).apply { clear(); setPointer(16L, part); setLong(24L, 1L) }
        if (file != null) message.apply { setPointer(32L, control); setLong(40L, 24L) }
        c.getFunction("sendmsg").invoke(NativeLong::class.java, arrayOf<Any>(sockets[1], message, 0))
    }

    /** Reads all events that were sent, as the window library does. */
    fun poll() = wayland.getFunction("wl_display_roundtrip").invokeInt(arrayOf(display))

    /** The compositor crashed. */
    fun end() {
        if (sockets[1] < 0) return
        c.getFunction("shutdown").invokeInt(arrayOf(sockets[1], 2)) // also ends the reading
        reader.join()
        c.getFunction("close").invokeInt(arrayOf(sockets[1]))
        sockets[1] = -1
    }

    override fun close() {
        end()
        wayland.getFunction("wl_display_disconnect").invokeVoid(arrayOf(display))
    }
}
