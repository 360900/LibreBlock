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

package org.libreblock.gui.rendering.system.opengl.texture

import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTextureIds

/** Counts the writes to the layers of the texture arrays, by texture unit, so copies of a layer know when they are old; on the render thread */
class LayerRevisions {
    private val units = IntArray(ShaderTextureIds.MAX_ARRAYS)
    private val layers = arrayOfNulls<IntArray>(ShaderTextureIds.MAX_ARRAYS)

    /** The number of all changes */
    var count = 0
        private set

    /** One [layer] of the array on [unit] changed */
    fun changed(unit: Int, layer: Int) {
        val layers = layers[unit] ?: IntArray(ShaderTextureIds.MAX_LAYERS).also { layers[unit] = it }
        layers[layer]++
        count++
    }

    /** Any layer of the array on [unit] can have changed */
    fun changed(unit: Int) {
        units[unit]++
        count++
    }

    /** Another number after every change of the [layer] */
    operator fun get(unit: Int, layer: Int): Long = (units[unit].toLong() shl 32) or ((layers[unit]?.get(layer) ?: 0).toLong() and 0xFFFFFFFFL)
}
