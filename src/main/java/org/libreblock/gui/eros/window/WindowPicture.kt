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
import org.libreblock.gui.rendering.system.window.glfw.wayland.WaylandConnection
import java.awt.image.BufferedImage
import java.awt.image.DataBufferInt
import java.util.concurrent.TimeUnit

/**
 * Brings painted pictures into a window. The pixels go to the Wayland compositor in shared memory, see the public core protocol: no driver of a
 * graphics card is loaded, which may be what failed and would keep the card busy as long as the process stays. The compositor has [patience]
 * milliseconds for each answer.
 */
internal class WindowPicture(display: Long, surface: Long, patience: Long) {
    private val connection = WaylandConnection(display, patience)
    private val surface = connection.wrap(surface)
    private val memory = connection.bind("wl_shm", 1)

    /** Whether the compositor drew a picture. */
    private var drawn = false

    init {
        if (memory == 0L) {
            connection.close()
            throw IllegalStateException("The compositor takes no pictures from memory")
        }
        connection.listen(memory) { _, _ -> } // the formats: the one used here is always there
    }

    fun show(image: BufferedImage) {
        connection.dispatch()
        check(!connection.lost) { "The compositor is gone" }
        val pixels = (image.raster.dataBuffer as DataBufferInt).data
        val file = LibC.memory("libreblock-crash-window", pixels) ?: throw IllegalStateException("No shared memory for ${pixels.size} pixels")
        try {
            val pool = connection.create(memory, CREATE_POOL, "shm_pool", 1, 0, file, pixels.size * 4)
            val buffer = connection.create(pool, CREATE_BUFFER, "buffer", 1, 0, 0, image.width, image.height, image.width * 4, XRGB)
            connection.listen(buffer) { _, _ -> // the compositor is done with it
                connection.request(buffer, DESTROY_BUFFER)
                connection.drop(buffer)
            }
            connection.request(pool, DESTROY_POOL)
            connection.drop(pool)
            connection.request(surface, ATTACH, buffer, 0, 0)
            connection.request(surface, DAMAGE, 0, 0, Int.MAX_VALUE, Int.MAX_VALUE)
            if (!drawn) {
                val frame = connection.create(surface, FRAME, "callback", 1, 0)
                connection.listen(frame) { _, _ ->
                    drawn = true
                    connection.drop(frame)
                }
            }
            connection.request(surface, COMMIT)
            connection.flush()
        } finally {
            LibC.close(file)
        }
    }

    /**
     * Throws unless the compositor took the picture. Then waits until it drew it, which it may never tell: the window can be on another desktop. False
     * without that in time.
     */
    fun confirm(): Boolean {
        check(connection.settle() && !connection.lost) { "The compositor does not take the picture" }
        val end = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(DRAW_MS)
        while (!drawn && !connection.lost) {
            val left = TimeUnit.NANOSECONDS.toMillis(end - System.nanoTime())
            if (left <= 0) break
            connection.await(left.toInt())
        }
        check(!connection.lost) { "The compositor is gone" }
        return drawn
    }

    /** Whether it did meanwhile. */
    fun drawn(): Boolean {
        connection.dispatch()
        return drawn
    }

    fun close() = connection.close()

    private companion object {
        // opcodes, in the order of the public protocol files
        const val CREATE_POOL = 0
        const val CREATE_BUFFER = 0
        const val DESTROY_POOL = 1
        const val DESTROY_BUFFER = 0
        const val ATTACH = 1
        const val DAMAGE = 2
        const val FRAME = 3
        const val COMMIT = 6

        const val XRGB = 1

        const val DRAW_MS = 1_000L
    }
}
