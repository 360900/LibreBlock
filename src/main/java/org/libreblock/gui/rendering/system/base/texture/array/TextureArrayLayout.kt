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

package org.libreblock.gui.rendering.system.base.texture.array

import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.libreblock.gui.rendering.system.base.texture.TextureUnits
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import java.util.TreeSet

/**
 * Places static textures into one texture array per resolution, shared by every upload (base, atlases and session), so each array takes one texture unit.
 * Textures keep their array and layer until they are removed or a reload changes the resolution they need, freed layers are reused and arrays only grow; a new array (and unit) is only taken when one exceeds the layer limit.
 */
class TextureArrayLayout(private val units: TextureUnits) {
    private val arrays: MutableList<LayeredArray> = mutableListOf()
    private val slots: MutableMap<Texture, Slot> = HashMap()

    val indices: List<Int> get() = arrays.map { it.unit }
    val size: Int get() = arrays.size
    val textures: Set<Texture> get() = slots.keys

    operator fun get(texture: Texture): Slot? = slots[texture]

    fun add(resolution: Int, textures: Collection<Texture>, maxLayers: Int): List<Slot> {
        val added = mutableListOf<Slot>()
        for (texture in textures) {
            if (texture in slots) continue
            val array = arrays.find { it.resolution == resolution && it.hasSpace(maxLayers) } ?: create(resolution, maxLayers)
            val slot = Slot(texture, array, array.add(), resolution)
            slots[texture] = slot
            added += slot
        }
        return added
    }

    /** A new array when a texture unit is free, else the smallest larger array with room: the texture then fills only part of its layer. */
    private fun create(resolution: Int, maxLayers: Int): LayeredArray {
        if (units.available) return LayeredArray(units.allocate(), resolution).also { arrays += it }
        return arrays.filter { it.resolution > resolution && it.hasSpace(maxLayers) }.minByOrNull { it.resolution } ?: throw IllegalStateException("All ${units.limit} texture units are in use and no larger texture array has room for a ${resolution}x$resolution texture")
    }

    /** Moves every texture whose [sizes] need another resolution than it was placed for. If one does not fit, every texture keeps its previous slot. */
    fun refit(sizes: Map<Texture, Vec2i>, maxLayers: Int) {
        val moving = sizes.mapValues { (texture, size) -> resolution(size).also { check(it > 0) { "Texture $texture exceeds max resolution ($MAX_RESOLUTION): $size" } } }
            .filter { (texture, resolution) -> resolution != slots.getValue(texture).resolution }
        if (moving.isEmpty()) return
        // The previous layers stay taken until every texture is placed, so a failure can restore them.
        val previous = moving.keys.associateWith { slots.remove(it)!! }
        try {
            for ((texture, resolution) in moving) add(resolution, listOf(texture), maxLayers)
        } catch (error: IllegalStateException) {
            remove(moving.keys)
            slots += previous
            throw error
        }
        for (slot in previous.values) release(slot)
    }

    fun remove(textures: Collection<Texture>): List<LayeredArray> = textures.mapNotNull { slots.remove(it)?.let(::release) }

    private fun release(slot: Slot): LayeredArray? {
        val array = slot.array
        array.free(slot.layer)
        if (array.used > 0) return null
        arrays -= array
        units.release(array.unit)
        return array
    }

    /** [resolution] is the one the texture needs, [array] can be larger when no unit was free. */
    class Slot(val texture: Texture, val array: LayeredArray, val layer: Int, val resolution: Int)

    class LayeredArray(val unit: Int, val resolution: Int) {
        private val free = TreeSet<Int>()
        var layers = 0
            private set
        val used: Int get() = layers - free.size

        fun hasSpace(maxLayers: Int) = free.isNotEmpty() || layers < maxLayers

        fun add(): Int = free.pollFirst() ?: layers++

        fun free(layer: Int) {
            free += layer
        }
    }

    companion object {
        const val MAX_RESOLUTION = 2048
        val RESOLUTIONS = intArrayOf(16, 32, 64, 128, 256, 512, 1024, MAX_RESOLUTION) // A 12x12 texture will be saved in the 16x16 array. Animated textures get split

        fun resolution(size: Vec2i): Int {
            for (resolution in RESOLUTIONS) {
                if (size.x > resolution || size.y > resolution) continue
                return resolution
            }
            return -1
        }
    }
}
