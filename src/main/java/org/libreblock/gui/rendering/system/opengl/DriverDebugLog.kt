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

package org.libreblock.gui.rendering.system.opengl

import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem.Companion.gl
import org.lwjgl.BufferUtils
import org.lwjgl.opengl.GL11.glGetInteger
import org.lwjgl.opengl.GL43.GL_MAX_DEBUG_MESSAGE_LENGTH
import org.lwjgl.opengl.GL43.glGetDebugMessageLog
import org.lwjgl.system.MemoryUtil.memAddress
import org.lwjgl.system.MemoryUtil.memUTF8

/** One query drains the driver log. */
class DriverDebugLog(private val capacity: Int) : GlDebugMessages.Log {
    private val source = BufferUtils.createIntBuffer(capacity)
    private val type = BufferUtils.createIntBuffer(capacity)
    private val id = BufferUtils.createIntBuffer(capacity)
    private val severity = BufferUtils.createIntBuffer(capacity)
    private val length = BufferUtils.createIntBuffer(capacity)
    private val text = BufferUtils.createByteBuffer(Math.multiplyExact(capacity, gl { glGetInteger(GL_MAX_DEBUG_MESSAGE_LENGTH) }.coerceAtLeast(1)))

    override fun poll(add: (source: Int, type: Int, id: Int, severity: Int, text: String) -> Unit): Int {
        val count = gl { glGetDebugMessageLog(capacity, source, type, id, severity, length, text) }
        var address = memAddress(text)
        for (index in 0 until count) {
            val bytes = length[index]
            add(source[index], type[index], id[index], severity[index], memUTF8(address, (bytes - 1).coerceAtLeast(0)))
            address += bytes
        }
        return count
    }
}
