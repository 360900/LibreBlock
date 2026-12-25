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

import com.sun.jna.Callback
import com.sun.jna.NativeLibrary
import com.sun.jna.Pointer
import de.bixilon.kutil.shutdown.ShutdownManager
import de.bixilon.kutil.shutdown.ShutdownReason
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The X server is gone, as at the end of a desktop session, mostly together with a signal. By itself Xlib ends the process then, on the thread that noticed it:
 * without the shutdown hooks nothing is saved, and in the middle of them both ways out can wait for each other forever.
 */
object DisplayLoss {
    const val EXIT_CODE = 1
    private val noticed = AtomicBoolean()

    /** No thread may use the display or the graphics context any more, and none waits for the render thread. */
    val lost get() = noticed.get()

    private interface Handler : Callback {
        fun invoke(display: Pointer?): Int
    }

    /** Never returns to Xlib, whose callers would go on with the dead connection: the thread stays here until the process ends. */
    private val handler = object : Handler {
        override fun invoke(display: Pointer?): Int {
            if (noticed.compareAndSet(false, true)) Thread(::close, "Display loss").start()
            while (true) {
                try {
                    Thread.sleep(Long.MAX_VALUE)
                } catch (_: InterruptedException) {
                }
            }
        }
    }

    /** Closes the client when any X11 connection of the process is lost. The handler of a single one would not do: the default of all ends the process before it. */
    fun follow() = try {
        NativeLibrary.getInstance("libX11.so.6").getFunction("XSetIOErrorHandler").invokePointer(arrayOf(handler))
        Unit
    } catch (error: Throwable) {
        Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Can not follow the X11 connection: $error" }
    }

    private fun close() {
        Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "The display is gone, closing" }
        ShutdownManager.shutdown(reason = ShutdownReason("display lost", EXIT_CODE))
    }
}
