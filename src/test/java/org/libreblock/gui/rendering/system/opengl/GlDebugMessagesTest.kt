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
import org.junit.jupiter.api.Test

class GlDebugMessagesTest {
    private var asked = 0
    private val waiting = ArrayDeque<String>()
    private val messages = GlDebugMessages(4) { add ->
        asked++
        waiting.removeFirstOrNull()?.let { add(0x8246, 0x824C, 1, 0x9146, it) } != null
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

    private companion object {
        const val FRAME = GlDebugMessages.INTERVAL / 60
    }
}
