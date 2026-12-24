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

package org.libreblock.gui.rendering.system.opengl.buffer.uniform

/** The ranges of a buffer that every draw gets its own part of: no range is written twice in one storage, as the driver would have to wait for the draws that read it. */
class UniformRing(private val capacity: Int, private val block: Int, private val alignment: Int) {
    private var next = 0
    var offset = 0
        private set

    /** Moves [offset] to a free range of one block, of which [used] bytes are written; true if the buffer needs new storage first. */
    fun advance(used: Int): Boolean {
        val full = next + block > capacity
        offset = if (full) 0 else next
        next = (offset + used + alignment - 1) / alignment * alignment
        return full
    }
}
