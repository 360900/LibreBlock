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

import com.sun.jna.Memory
import com.sun.jna.NativeLibrary
import com.sun.jna.NativeLong
import org.libreblock.gui.rendering.system.window.glfw.wayland.LibC
import org.libreblock.util.system.clipboard.WaylandClipboard
import java.awt.image.BufferedImage
import java.io.File
import java.lang.ref.Reference
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** A Wayland compositor for the window of one program at a time, with its user: has just what GLFW needs, see the public protocol files. */
class WindowCompositor(folder: File) : WindowDesktop(folder) {
    private val c = NativeLibrary.getInstance("c")

    // the address of a socket is short
    private val run = folder.resolve("run").apply { mkdirs() }.absoluteFile.relativeTo(File("").absoluteFile)
    private val listener = call("socket", STREAM_SOCKET, 1 or CLOEXEC, 0)

    /** False: a window finds no shared memory for its pictures. */
    @Volatile
    var memory = true

    /** So long a program waits until it is let in. */
    @Volatile
    var delay = 0L

    /** So long the compositor does nothing before it takes the first picture of a window. */
    @Volatile
    var stall = 0L

    /** The symbols of the keyboard, null: it sends no keymap. */
    @Volatile
    var layout: String? = "us"

    /** Whether there is a keyboard when a program starts, see [keyboard]. */
    @Volatile
    var plugged = true

    /** False: a program gets no answer when it asks for the text of the clipboard. */
    @Volatile
    var pastes = true

    /** So long the compositor needs to draw a picture; null: it never does. */
    @Volatile
    var drawing: Long? = 0L

    enum class Answers { ALL, ERROR, NONE }

    /** What comes back for the first picture of a window. */
    @Volatile
    var answers = Answers.ALL

    @Volatile
    private var client: Client? = null

    @Volatile
    private var ended = false

    /** What went wrong here. */
    @Volatile
    private var failure: Throwable? = null

    private val server: Thread

    init {
        val path = "${run.path}/$SOCKET".toByteArray()
        val address = Memory(ADDRESS_SIZE).apply { clear(); setShort(0, STREAM_SOCKET.toShort()); write(2L, path, 0, path.size) }
        check(path.size < ADDRESS_SIZE - 2 && call("bind", listener, address, ADDRESS_SIZE.toInt()) == 0 && call("listen", listener, 4) == 0) { "No socket at $run" }
        server = thread(isDaemon = true, name = "Compositor") {
            while (!ended) {
                val socket = call("accept4", listener, null, null, CLOEXEC)
                if (socket < 0) continue // closed, or a signal
                try {
                    Thread.sleep(delay)
                    Client(socket).also { client = it; programs++ }.use(Client::run)
                } catch (error: Throwable) { // the next program has to get in
                    failure = error
                }
            }
        }
    }

    /** How many programs were let in so far. */
    @Volatile
    var programs = 0
        private set

    override val variables = mapOf(
        "WAYLAND_DISPLAY" to SOCKET, "XDG_RUNTIME_DIR" to "/proc/${ProcessHandle.current().pid()}/cwd/${run.path}", "XDG_SESSION_TYPE" to "wayland",
        "LIBDECOR_PLUGIN_DIR" to folder.resolve("bin").path, // draws no frame
    )

    private fun call(name: String, vararg arguments: Any?) = c.getFunction(name).invokeInt(arguments)

    private inner class Buffer(val pool: Int, val offset: Int, val width: Int, val height: Int, val stride: Int)

    /** A connection of a program. */
    private inner class Client(private val socket: Int) : AutoCloseable {
        private val types = HashMap<Int, String>().apply { put(1, "wl_display") }
        private val files = ArrayDeque<Int>()
        private val pools = HashMap<Int, Int>()
        private val buffers = HashMap<Int, Buffer>()
        private val pending = HashMap<Int, Int>()
        private val frames = ArrayList<Int>()
        private val offers = HashMap<Int, MutableList<String>>()
        private var input = ByteArray(0)
        private var surface = 0
        private var frame = 0
        private var toplevel = 0
        private val seats = LinkedHashSet<Int>()
        private val keyboards = LinkedHashSet<Int>()
        private var focused = false
        private var silent = false
        private var over = false
        private var selection = 0
        private var pinging = false
        private var serial = 100
        private var made = SERVER_IDS

        /** What the window shows; null without one. */
        @Volatile
        var image: BufferedImage? = null
            private set

        @Volatile
        var title: String? = null
            private set

        @Volatile
        var pictures = 0
            private set

        @Volatile
        var pongs = 0
            private set

        // region wire

        private fun send(target: Int, opcode: Int, file: Int? = null, arguments: ByteBuffer.() -> Unit = {}) {
            if (over) return // another one may have the number of the socket
            val buffer = ByteBuffer.allocate(1024).order(ByteOrder.nativeOrder())
            buffer.position(8)
            buffer.arguments()
            val size = buffer.position()
            buffer.putInt(0, target).putInt(4, (size shl 16) or opcode)
            val message = Message(size.toLong(), if (file == null) 0 else 1)
            message.data.write(0L, buffer.array(), 0, size)
            if (file != null) message.control.apply { setLong(0, CONTROL_HEADER + 4L); setInt(8, 1); setInt(12, 1); setInt(CONTROL_HEADER, file) }
            c.getFunction("sendmsg").invoke(NativeLong::class.java, arrayOf(socket, message.header, NO_SIGNAL))
            Reference.reachabilityFence(message)
        }

        private inner class Message(size: Long, files: Int) {
            val data = Memory(size)
            val control = Memory(CONTROL_HEADER + 4L * maxOf(files, 2)).apply { clear() }
            private val vector = Memory(16).apply { setPointer(0, data); setLong(8, size) }
            val header = Memory(HEADER_SIZE).apply {
                clear()
                setPointer(16, vector)
                setLong(24, 1)
                if (files > 0) {
                    setPointer(32, control)
                    setLong(40, if (files == 1) CONTROL_HEADER + 8L else control.size())
                }
            }
        }

        private fun ByteBuffer.string(text: String) = apply {
            val bytes = text.toByteArray() + 0
            putInt(bytes.size).put(bytes)
            position((position() + 3) / 4 * 4)
        }

        private fun ByteBuffer.string(): String {
            val bytes = ByteArray(getInt()).also(::get)
            position((position() + 3) / 4 * 4)
            return bytes.decodeToString(0, bytes.size - 1)
        }

        /** Handles requests until the program ends. */
        fun run() {
            while (true) {
                val message = Message(65536, FILES)
                val count = (c.getFunction("recvmsg").invoke(NativeLong::class.java, arrayOf(socket, message.header, CLOEXEC_FILES)) as NativeLong).toInt()
                if (count <= 0) return
                synchronized(this) {
                    if (message.header.getLong(40) > 0) {
                        val size = message.control.getLong(0) - CONTROL_HEADER
                        for (index in 0 until size / 4) files += message.control.getInt(CONTROL_HEADER + index * 4)
                    }
                    input += message.data.getByteArray(0, count)
                    val data = ByteBuffer.wrap(input).order(ByteOrder.nativeOrder())
                    while (data.remaining() >= 8) {
                        val word = data.getInt(data.position() + 4)
                        val size = word ushr 16
                        if (data.remaining() < size) break
                        val target = data.getInt(data.position())
                        val arguments = data.slice(data.position() + 8, size - 8).order(ByteOrder.nativeOrder())
                        request(target, word and 0xFFFF, arguments)
                        data.position(data.position() + size)
                    }
                    input = input.copyOfRange(data.position(), input.size)
                }
            }
        }

        override fun close() = synchronized(this) {
            over = true
            image = null
            call("close", socket)
            (pools.values + files).forEach { call("close", it) }
        }

        // endregion

        private fun request(target: Int, opcode: Int, arguments: ByteBuffer) {
            if (silent) return
            fun make(type: String) = arguments.getInt().also { types[it] = type }
            when (types[target] to opcode) {
                "wl_display" to 0 -> done(make("wl_callback"))
                "wl_display" to 1 -> announce(make("wl_registry"))
                "wl_registry" to 0 -> bind(arguments)
                "wl_compositor" to 0 -> make("wl_surface")
                "wl_compositor" to 1 -> make("wl_region")
                "wl_surface" to 1 -> pending[target] = arguments.getInt()
                "wl_surface" to 3 -> frames += make("wl_callback")
                "wl_surface" to 6 -> commit(target)
                "wl_shm" to 0 -> pools[make("wl_shm_pool")] = files.removeFirst()
                "wl_shm_pool" to 0 -> buffers[make("wl_buffer")] =
                    Buffer(pools.getValue(target), arguments.getInt(), arguments.getInt(), arguments.getInt(), arguments.getInt())
                "xdg_wm_base" to 2 -> { frame = make("xdg_surface"); surface = arguments.getInt() }
                "xdg_wm_base" to 3 -> if (pinging) {
                    pongs++
                    ping(target)
                }
                "xdg_surface" to 1 -> toplevel = make("xdg_toplevel")
                "xdg_toplevel" to 2 -> title = arguments.string()
                "xdg_toplevel" to 0 -> { toplevel = 0; image = null; focused = false }
                "wl_seat" to 0 -> make("wl_pointer")
                "wl_seat" to 1 -> {
                    val keyboard = make("wl_keyboard")
                    keyboards += keyboard
                    keymap(keyboard)
                }
                "wl_keyboard" to 0 -> {
                    keyboards -= target
                    types -= target
                }
                "wl_data_device_manager" to 0 -> offers[make("wl_data_source")] = ArrayList()
                "wl_data_device_manager" to 1 -> make("wl_data_device")
                "wl_data_source" to 0 -> offers.getValue(target) += arguments.string()
                "wl_data_device" to 1 -> select(arguments.getInt())
                "wl_data_offer" to 1 -> {
                    val type = arguments.string()
                    val file = files.removeFirst()
                    if (pastes) {
                        if (selection != 0) send(selection, 1, file) { string(type) }
                        call("close", file)
                    }
                }
            }
        }

        private fun done(callback: Int) {
            send(callback, 0) { putInt(time()) }
            send(1, 1) { putInt(callback) }
        }

        /** The picture is committed: it is drawn after the time that needs. */
        private fun draw() {
            val frames = frames.toList()
            this.frames.clear()
            val drawing = drawing
            if (drawing == 0L) frames.forEach(::done) else if (drawing != null) thread(isDaemon = true) {
                Thread.sleep(drawing)
                synchronized(this) { frames.forEach(::done) }
            }
        }

        private fun announce(registry: Int) {
            for ((index, global) in GLOBALS.withIndex()) {
                if (global == "wl_shm" && toplevel != 0 && !memory) continue // GLFW has it before there is a window
                send(registry, 0) { putInt(index).string(global).putInt(if (global == "wl_seat") 4 else 3) }
            }
        }

        private fun bind(arguments: ByteBuffer) {
            arguments.getInt()
            val type = arguments.string()
            arguments.getInt()
            val id = arguments.getInt()
            types[id] = type
            if (type == "wl_seat") {
                seats += id
                send(id, 0) { putInt(if (plugged) 3 else 1) } // a pointer and a keyboard
            }
            if (type == "wl_shm") for (format in 0..1) send(id, 0) { putInt(format) }
        }

        private fun keymap(keyboard: Int) {
            val text = KEYMAP.replace("LAYOUT", layout ?: return).toByteArray() + 0
            val file = call("memfd_create", "keymap", 1)
            val memory = Memory(text.size.toLong()).apply { write(0L, text, 0, text.size) }
            call("write", file, memory, NativeLong(text.size.toLong()))
            send(keyboard, 0, file) { putInt(1).putInt(text.size) }
            call("close", file)
            send(keyboard, 5) { putInt(25).putInt(500) }
            if (focused) focus(keyboard)
        }

        private fun focus(keyboard: Int) {
            send(keyboard, 1) { putInt(++serial).putInt(surface).putInt(0) }
        }

        private fun commit(surface: Int) {
            val attached = pending.remove(surface)
            if (surface != this.surface || toplevel == 0) return
            if (attached == null) {
                if (image != null) return
                send(toplevel, 0) { putInt(0).putInt(0).putInt(0) }
                send(frame, 0) { putInt(++serial) }
                return
            }
            if (answers == Answers.ERROR) send(1, 0) { putInt(surface).putInt(0).string("no picture") }
            if (answers != Answers.ALL) {
                silent = true
                return
            }
            if (image == null) Thread.sleep(stall)
            val buffer = buffers[attached]
            image = buffer?.let(::read)
            if (buffer == null) return
            pictures++
            send(attached, 0)
            draw()
            if (focused) return
            focused = true
            keyboards.forEach(::focus)
        }

        private fun read(buffer: Buffer): BufferedImage {
            val memory = Memory(buffer.stride.toLong() * buffer.height)
            c.getFunction("pread").invoke(NativeLong::class.java, arrayOf(buffer.pool, memory, NativeLong(memory.size()), NativeLong(buffer.offset.toLong())))
            val image = BufferedImage(buffer.width, buffer.height, BufferedImage.TYPE_INT_RGB)
            image.setRGB(0, 0, buffer.width, buffer.height, memory.getIntArray(0, buffer.stride / 4 * buffer.height), 0, buffer.stride / 4)
            return image
        }

        private fun each(type: String, action: (Int) -> Unit) = types.filterValues { it == type }.keys.forEach(action)

        private fun ping(base: Int) = send(base, 0) { putInt(++serial) }

        /** One event for each answer, like a compositor and a client in a protocol feedback loop. */
        @Synchronized
        fun startPings() {
            pinging = true
            ping(types.entries.first { it.value == "xdg_wm_base" }.key)
        }

        // region clipboard

        private fun select(source: Int) {
            if (selection != 0) send(selection, 2)
            selection = source
            each("wl_data_device") { device ->
                if (source == 0) return@each send(device, 5) { putInt(0) }
                val offer = made++
                types[offer] = "wl_data_offer"
                send(device, 0) { putInt(offer) }
                for (type in offers.getValue(source)) send(offer, 0) { string(type) }
                send(device, 5) { putInt(offer) }
            }
        }

        /** Another program has the clipboard. */
        @Synchronized
        fun take() = select(0)

        fun clipboard(): String {
            val (reader, writer) = LibC.pipe()!!
            synchronized(this) { if (selection != 0) send(selection, 1, writer) { string("text/plain;charset=utf-8") } }
            LibC.close(writer)
            return WaylandClipboard.read(reader)
        }

        // endregion

        // region input

        private var entered = false

        @Synchronized
        fun move(x: Int, y: Int) {
            each("wl_pointer") { pointer ->
                if (!entered) send(pointer, 0) { putInt(++serial).putInt(surface).putInt(x * 256).putInt(y * 256) }
                send(pointer, 2) { putInt(time()).putInt(x * 256).putInt(y * 256) }
            }
            entered = true
        }

        @Synchronized
        fun button(pressed: Boolean) = each("wl_pointer") { send(it, 3) { putInt(++serial).putInt(time()).putInt(LEFT).putInt(if (pressed) 1 else 0) } }

        @Synchronized
        fun key(key: Int, pressed: Boolean, modifiers: Int) = keyboards.toList().forEach {
            send(it, 3) { putInt(++serial).putInt(time()).putInt(key).putInt(if (pressed) 1 else 0) }
            send(it, 4) { putInt(serial).putInt(modifiers).putInt(0).putInt(0).putInt(0) }
        }

        @Synchronized
        fun capabilities(present: Boolean, leave: Boolean) {
            if (leave) keyboards.forEach { send(it, 2) { putInt(++serial).putInt(surface) } }
            for (seat in seats.toList()) send(seat, 0) { putInt(if (present) 3 else 1) }
            if (!present) keyboards.clear()
        }

        /** The compositor crashed. */
        @Synchronized
        fun end() = if (over) 0 else call("shutdown", socket, 2)

        @Synchronized
        fun keyboardReady() = keyboards.isNotEmpty()

        // endregion
    }

    /** The keyboard goes away (or comes back), optionally after a leave event first. */
    @Synchronized
    fun keyboard(present: Boolean, leave: Boolean = false) {
        client?.capabilities(present, leave)
    }

    /** The connection of the program ends, as when the compositor crashed. */
    fun end() {
        client!!.end()
    }

    fun keyboardReady() = synchronized(this) { client?.keyboardReady() == true }

    /** A key of the keyboard: a Linux key code and whether it went down. */
    @Synchronized
    fun keyboardKey(key: Int, pressed: Boolean, modifiers: Int = 0) {
        client?.key(key, pressed, modifiers)
    }

    private fun time() = (System.nanoTime() / 1_000_000).toInt()

    // region user

    private fun window() = client?.image

    val title get() = client?.title
    val pictures get() = client!!.pictures
    val pongs get() = client!!.pongs

    fun startPings() = client!!.startPings()

    private fun until(what: String, condition: () -> Boolean) {
        val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(30)
        while (!condition()) {
            check(System.nanoTime() < end) { "$what\n${failure?.stackTraceToString() ?: ""}\n${state()}" }
            Thread.sleep(10)
        }
    }

    private fun type(key: Int, modifier: Int = 0) {
        val client = client!!
        val mask = if (modifier == SHIFT) 1 else 4
        if (modifier != 0) client.key(modifier, true, mask)
        for (pressed in listOf(true, false)) {
            client.key(key, pressed, if (modifier != 0) mask else 0)
            Thread.sleep(STEP_MS)
        }
        if (modifier != 0) client.key(modifier, false, 0)
        Thread.sleep(STEP_MS)
    }

    private fun move(x: Int, y: Int) {
        client!!.move(x, y)
        Thread.sleep(STEP_MS)
    }

    private fun press(pressed: Boolean) {
        client!!.button(pressed)
        Thread.sleep(STEP_MS)
    }

    private fun click() {
        press(true)
        press(false)
    }

    override fun user(vararg steps: String): String {
        val output = StringBuilder()
        for (step in steps) when (val name = step.substringBefore(':')) {
            "wait" -> {
                until("no window") {
                    check(window?.isAlive != false || window() != null) { "the window ended\n${state()}" }
                    window() != null
                }
                Thread.sleep(300)
            }
            "gone" -> until("the window is still there") { window() == null }
            "enter" -> type(ENTER)
            "escape" -> type(ESCAPE)
            "tab" -> type(TAB)
            "back" -> repeat(step.substringAfter(':').toInt()) { type(TAB, SHIFT) }
            "all" -> type(A, CONTROL)
            "copy" -> type(C, CONTROL)
            "take" -> client!!.take()
            "pause" -> Thread.sleep(400)
            "button" -> {
                move(window()!!.width / 2, 8)
                Thread.sleep(300)
                val target = button(window()!!, step.substringAfter(':').toInt())
                move(target.x, target.y)
                click()
            }
            "size" -> output.appendLine(window()?.let { "${it.width}x${it.height}" })
            "drag" -> {
                move(100, 300)
                click()
                press(true)
                move(150, 380)
                press(false)
            }
            else -> error(name)
        }
        return output.toString().trim()
    }

    // endregion

    override fun clipboard() = client?.clipboard() ?: ""

    override fun close() {
        ended = true
        call("shutdown", listener, 2)
        client?.end()
        server.interrupt()
        server.join(TimeUnit.SECONDS.toMillis(10))
        check(!server.isAlive) { "The compositor does not end" }
        call("close", listener) // not before: the next one may get its number, and this thread would take the programs of that one
    }

    companion object {
        private const val SOCKET = "wayland"
        private const val STREAM_SOCKET = 1 // also the family of local sockets
        private const val CLOEXEC = 0x80000
        private const val CLOEXEC_FILES = 0x40000000
        private const val NO_SIGNAL = 0x4000
        private const val ADDRESS_SIZE = 110L
        private const val HEADER_SIZE = 56L
        private const val CONTROL_HEADER = 16L
        private const val FILES = 28
        private const val SERVER_IDS = 0xFF000000.toInt()
        private const val STEP_MS = 40L

        private val GLOBALS = listOf("wl_compositor", "wl_shm", "xdg_wm_base", "wl_seat", "wl_data_device_manager")
        private const val KEYMAP = """xkb_keymap {
            xkb_keycodes { include "evdev+aliases(qwerty)" };
            xkb_types { include "complete" };
            xkb_compatibility { include "complete" };
            xkb_symbols { include "pc+LAYOUT+inet(evdev)" };
        };"""

        // see linux/input-event-codes.h
        private const val LEFT = 0x110
        private const val ESCAPE = 1
        private const val TAB = 15
        private const val ENTER = 28
        private const val CONTROL = 29
        private const val A = 30
        private const val SHIFT = 42
        private const val C = 46

        /** Whether GLFW finds what it needs from the system. */
        val available get() = listOf("libwayland-client.so.0", "libwayland-cursor.so.0", "libwayland-egl.so.1", "libxkbcommon.so.0").all { name ->
            runCatching { NativeLibrary.getInstance(name) }.isSuccess
        }
    }
}
