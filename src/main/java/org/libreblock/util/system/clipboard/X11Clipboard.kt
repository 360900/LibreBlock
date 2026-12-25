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

import com.sun.jna.Memory
import com.sun.jna.NativeLibrary
import com.sun.jna.NativeLong
import com.sun.jna.Pointer
import com.sun.jna.ptr.IntByReference
import com.sun.jna.ptr.NativeLongByReference
import com.sun.jna.ptr.PointerByReference
import java.io.ByteArrayOutputStream
import java.nio.charset.Charset

/** Reads the X11 clipboard over a connection of its own: GLFW waits on the render thread for the owner, without a limit, and AWT polls for the answer. */
object X11Clipboard : ClipboardReader {
    private const val PROPERTY_CHANGE_MASK = 1L shl 22
    private const val PROPERTY_NOTIFY = 28
    private const val SELECTION_NOTIFY = 31
    private const val NEW_VALUE = 0
    private const val EVENT_SIZE = 24L * 8L
    private const val CHUNK = 1L shl 18 // in units of 4 bytes
    private const val POLL = 1L

    private val library by lazy { NativeLibrary.getInstance("libX11.so.6") }

    override fun request() = ClipboardReader.background { read() }

    private fun call(name: String, vararg arguments: Any?) = library.getFunction(name).invokeInt(arguments)
    private fun long(name: String, vararg arguments: Any?) = (library.getFunction(name).invoke(NativeLong::class.java, arguments) as NativeLong)

    fun read(display: String? = null, timeout: Long = ClipboardReader.TIMEOUT): String? {
        val connection = library.getFunction("XOpenDisplay").invokePointer(arrayOf(display)) ?: return null
        try {
            return Request(connection, timeout).read()
        } finally {
            call("XCloseDisplay", connection)
        }
    }

    private class Request(val display: Pointer, val timeout: Long) {
        private val window = long("XCreateSimpleWindow", display, long("XDefaultRootWindow", display), 0, 0, 1, 1, 0, NativeLong(0), NativeLong(0))
        private val clipboard = atom("CLIPBOARD")
        private val property = atom("LIBREBLOCK_CLIPBOARD")
        private val incremental = atom("INCR")
        private val event = Memory(EVENT_SIZE)

        private fun atom(name: String) = long("XInternAtom", display, name, 0)

        /** A field of an event that is counted in longs. */
        private fun field(index: Int) = event.getNativeLong(index.toLong() * NativeLong.SIZE)

        fun read(): String? {
            call("XSelectInput", display, window, NativeLong(PROPERTY_CHANGE_MASK))
            return read("UTF8_STRING", Charsets.UTF_8) ?: read("STRING", Charsets.ISO_8859_1)
        }

        private fun read(target: String, charset: Charset): String? {
            val type = atom(target)
            call("XConvertSelection", display, clipboard, type, property, window, NativeLong(0))
            do await(SELECTION_NOTIFY) while (field(6) != type)
            if (field(7).toLong() == 0L) return null

            val first = take()
            if (first.type == type) return first.bytes.toString(charset)
            if (first.type != incremental) return null
            val text = ByteArrayOutputStream()
            while (true) { // the owner writes the next part once the last one is deleted
                do await(PROPERTY_NOTIFY) while (field(5) != property || event.getInt(7L * NativeLong.SIZE) != NEW_VALUE)
                val part = take()
                if (part.type.toLong() == 0L) continue // the event was for the announcement, that is taken already
                if (part.bytes.isEmpty()) return text.toString(charset)
                text.write(part.bytes)
            }
        }

        private fun await(type: Int) {
            val end = System.nanoTime() + timeout * 1_000_000L
            while (call("XCheckTypedWindowEvent", display, window, type, event) == 0) {
                if (System.nanoTime() - end >= 0) throw ClipboardTimeoutException()
                Thread.sleep(POLL)
            }
        }

        /** Reads the property and deletes it with its last piece, in one request: the owner may write the next part right after. */
        private fun take(): Part {
            val type = NativeLongByReference()
            val format = IntByReference()
            val items = NativeLongByReference()
            val left = NativeLongByReference()
            val bytes = ByteArrayOutputStream()
            var offset = 0L
            do {
                val data = PointerByReference()
                call("XGetWindowProperty", display, window, property, NativeLong(offset), NativeLong(CHUNK), 1, NativeLong(0), type, format, items, left, data)
                if (format.value == 8) data.value?.let { bytes.write(it.getByteArray(0, items.value.toInt())) }
                data.value?.let { call("XFree", it) }
                offset += CHUNK
            } while (left.value.toLong() > 0L)
            return Part(type.value, bytes.toByteArray())
        }
    }

    private class Part(val type: NativeLong, val bytes: ByteArray)
}
