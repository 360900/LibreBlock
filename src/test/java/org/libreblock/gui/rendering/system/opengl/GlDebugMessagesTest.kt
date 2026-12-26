/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.system.opengl

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.system.opengl.texture.OffscreenGl
import org.lwjgl.opengl.GL
import org.lwjgl.opengl.GL11.glEnable
import org.lwjgl.opengl.GL11.glGetInteger
import org.lwjgl.opengl.GL43.*

class GlDebugMessagesTest {
    private var asked = 0
    private val waiting = ArrayDeque<String>()
    private val messages = GlDebugMessages(4) { add ->
        asked++
        val count = waiting.size
        while (waiting.isNotEmpty()) add(0x8246, 0x824C, 1, 0x9146, waiting.removeFirst())
        count
    }

    private fun frames(from: Long, count: Int): Int {
        val before = asked
        for (frame in 0 until count) messages.frame(from + frame * FRAME)
        return asked - before
    }

    @Test
    fun `a quiet driver is not asked in every frame`() {
        assertEquals(1, frames(0L, 60))
        assertEquals(1, frames(GlDebugMessages.INTERVAL, 60))
    }

    @Test
    fun `the next frame asks again after a full log`() {
        repeat(4) { waiting += "a$it" }
        messages.frame(0L)
        waiting += "last"
        messages.frame(FRAME)
        assertTrue("'last' x 1" in messages.text())
        assertEquals(0, frames(2 * FRAME, 10))
    }

    @Test
    fun `a report has what came since the last frame that asked`() {
        messages.frame(0L)
        waiting += "error of the draw"
        messages.frame(FRAME)
        assertEquals(1, waiting.size)
        assertTrue("error of the draw" in messages.text())
    }

    @Test
    fun `a batch preserves the order and text of driver messages`() = OffscreenGl.use {
        val capabilities = GL.getCapabilities()
        assumeTrue(capabilities.OpenGL43 || capabilities.GL_KHR_debug)
        glEnable(GL_DEBUG_OUTPUT)
        val capacity = glGetInteger(GL_MAX_DEBUG_LOGGED_MESSAGES)
        assumeTrue(capacity >= 3)
        val messages = GlDebugMessages(capacity, DriverDebugLog(capacity))
        messages.poll()
        for ((id, message) in listOf(10 to "first", 11 to "second longer", 11 to "second longer")) {
            glDebugMessageInsert(GL_DEBUG_SOURCE_APPLICATION, GL_DEBUG_TYPE_OTHER, id, GL_DEBUG_SEVERITY_MEDIUM, message)
        }
        assertEquals(3, messages.poll())
        assertEquals(
            listOf(
                "id=10, source=APPLICATION, type=OTHER, severity=MEDIUM, message='first' x 1",
                "id=11, source=APPLICATION, type=OTHER, severity=MEDIUM, message='second longer' x 2",
            ),
            messages.text().lines(),
        )
    }

    private companion object {
        const val FRAME = GlDebugMessages.INTERVAL / 60
    }
}
