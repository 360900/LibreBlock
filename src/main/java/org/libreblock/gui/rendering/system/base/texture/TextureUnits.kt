/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.system.base.texture

import java.util.TreeSet

class TextureUnits(val limit: Int = MAX) {
    private val free = TreeSet<Int>()
    private var next = 0

    val used: Int get() = next - free.size

    fun allocate(): Int {
        val index = free.pollFirst() ?: next
        check(index < limit) { "Texture unit array overflow: $index >= $limit" }
        if (index == next) next++
        return index
    }

    fun release(index: Int) {
        free += index
    }

    companion object {
        /** Size of the shaders' uTextures array and of the 4 bit array index in shader texture ids, also the minimum fragment texture units of OpenGL 3.3. */
        const val MAX = 16
    }
}
