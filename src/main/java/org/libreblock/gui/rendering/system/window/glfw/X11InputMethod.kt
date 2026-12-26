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

package org.libreblock.gui.rendering.system.window.glfw

import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.NativeLibrary
import com.sun.jna.NativeLong
import com.sun.jna.Pointer
import com.sun.jna.ptr.IntByReference
import com.sun.jna.ptr.NativeLongByReference
import com.sun.jna.ptr.PointerByReference
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

/** Asks X11 about the input method: GLFW uses none at all if it is told to take a style that the input method lacks. */
object X11InputMethod {
    private const val PREEDIT_CALLBACKS = 0x0002L
    private const val STATUS_CALLBACKS = 0x0200L
    private const val LC_CTYPE = 0

    /** Whether the input method that runs now leaves showing its text to the program. */
    internal fun hasCallbacks(display: String? = null): Boolean = try {
        PREEDIT_CALLBACKS or STATUS_CALLBACKS in styles(display)
    } catch (error: Throwable) {
        Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Can not ask the input method: $error" }
        false
    }

    private val library by lazy { NativeLibrary.getInstance("libX11.so.6") }
    private fun call(function: String, vararg arguments: Any?) = library.getFunction(function).invokeInt(arguments)
    private fun pointer(function: String, vararg arguments: Any?): Pointer? = library.getFunction(function).invokePointer(arguments)
    private fun long(function: String, vararg arguments: Any?) = (library.getFunction(function).invoke(NativeLong::class.java, arguments) as NativeLong).toLong()

    /** The window of the input method [name], 0 when it does not run. */
    fun server(display: Long, name: String): Long = try {
        val x11 = Pointer(display)
        long("XGetSelectionOwner", x11, NativeLong(long("XInternAtom", x11, "@server=$name", 0)))
    } catch (error: Throwable) {
        Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Can not find the input method: $error" }
        0L
    }

    /** Whether the key [scancode], with the modifiers and the layout of now, is a dead key or Compose. */
    fun startsSequence(display: Long, scancode: Int): Boolean = try {
        val x11 = Pointer(display)
        val state = Memory(KEYBOARD_STATE_SIZE)
        val symbol = NativeLongByReference()
        call("XkbGetState", x11, CORE_KEYBOARD, state) == 0 &&
            call("XkbLookupKeySym", x11, scancode, lookupState(state.getByte(0L).toInt(), state.getByte(LOOKUP_MODIFIERS).toInt()), IntByReference(), symbol) != 0 &&
            startsSequence(symbol.value.toLong())
    } catch (error: Throwable) {
        Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Can not look up a key: $error" }
        false
    }

    /** The state of a key event: the modifiers, with the layout in bits 13 and 14. */
    internal fun lookupState(group: Int, modifiers: Int) = ((group and 3) shl 13) or (modifiers and 0xFF)

    fun startsSequence(symbol: Long) = symbol == COMPOSE || symbol in DEAD_KEYS

    private const val KEYBOARD_STATE_SIZE = 18L
    private const val LOOKUP_MODIFIERS = 13L
    private const val CORE_KEYBOARD = 0x100
    private const val COMPOSE = 0xFF20L
    private val DEAD_KEYS = 0xFE50L..0xFE93L

    private fun styles(name: String?): List<Long> {
        val c = NativeLibrary.getInstance("c")
        if (c.getFunction("setlocale").invokeString(arrayOf<Any?>(LC_CTYPE, null), false) == "C") c.getFunction("setlocale").invokePointer(arrayOf<Any?>(LC_CTYPE, "")) // as GLFW does

        if (call("XSupportsLocale") == 0) return emptyList()
        pointer("XSetLocaleModifiers", "")
        val display = pointer("XOpenDisplay", name) ?: return emptyList()
        try {
            val method = pointer("XOpenIM", display, null, null, null) ?: return emptyList()
            try {
                val result = PointerByReference()
                if (pointer("XGetIMValues", method, "queryInputStyle", result, null) != null) return emptyList()
                val styles = result.value ?: return emptyList()
                try {
                    val values = styles.getPointer(Native.POINTER_SIZE.toLong()) ?: return emptyList()
                    return List(styles.getShort(0L).toInt() and 0xFFFF) { values.getNativeLong(it.toLong() * NativeLong.SIZE).toLong() }
                } finally {
                    call("XFree", styles)
                }
            } finally {
                call("XCloseIM", method)
            }
        } finally {
            call("XCloseDisplay", display)
        }
    }
}
