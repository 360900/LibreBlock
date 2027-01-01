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
 * Textures keep their array and layer until they are removed or a reload changes the resolution they need, freed layers are reused, those at the end are given back; a new array (and unit) is only taken when one exceeds the layer limit.
 */
class TextureArrayLayout(private val units: TextureUnits) {
    private val arrays: MutableList<LayeredArray> = mutableListOf()
    private val slots: MutableMap<Texture, Slot> = HashMap()

    val indices: List<Int> get() = arrays.map { it.unit }
    val size: Int get() = arrays.size
    val textures: Set<Texture> get() = slots.keys

    operator fun get(texture: Texture): Slot? = slots[texture]

    fun add(resolution: Int, textures: Collection<Texture>, maxLayers: Int, allowMissing: Boolean = false, sizeOf: (Texture) -> Vec2i = Texture::size): List<Slot> {
        require(resolution in MIN_RESOLUTION..MAX_RESOLUTION)
        val added = mutableListOf<Slot>()
        for (texture in textures) {
            if (texture in slots) continue
            val levels = texture.ownLevels
            val array = if (resolution > SHARED_RESOLUTION) {
                if (units.available) newArray(resolution, levels, sizeOf(texture), dedicated = true) else null
            } else {
                arrays.find { !it.dedicated && it.resolution == resolution && it.levels == levels && it.hasSpace(maxLayers) }
                    ?: sharedArray(resolution, levels, maxLayers)
            }
            if (array == null) {
                if (allowMissing) continue
                throw IllegalStateException("All ${units.limit} texture units are in use and no texture array has room for a $resolution x $resolution texture")
            }
            val slot = Slot(texture, array, array.add(), resolution, levels)
            slots[texture] = slot
            added += slot
        }
        return added
    }

    /** A new array when a texture unit is free, else the smallest shared array with room: the texture then fills only part of its layer and has no levels of its own. */
    private fun sharedArray(resolution: Int, levels: Int, maxLayers: Int): LayeredArray? {
        if (units.available) return newArray(resolution, levels)
        return arrays.filter { !it.dedicated && it.levels == 0 && it.resolution >= resolution && it.hasSpace(maxLayers) }.minByOrNull { it.resolution }
    }

    private fun newArray(resolution: Int, levels: Int, size: Vec2i = Vec2i(resolution), dedicated: Boolean = false) =
        LayeredArray(units.allocate(), resolution, levels, size, dedicated).also { arrays += it }

    /** Moves every texture whose [sizes] need another resolution or level count than it was placed for. If one does not fit, every texture keeps its previous slot. */
    fun refit(sizes: Map<Texture, Vec2i>, maxLayers: Int, maxResolution: Int = Int.MAX_VALUE) {
        val moving = sizes.mapValues { (texture, size) -> resolution(size, maxResolution).also { check(it > 0) { "Texture $texture exceeds max resolution ($maxResolution): $size" } } }
            .filter { (texture, resolution) ->
                slots.getValue(texture).let { it.resolution != resolution || it.levels != texture.ownLevels || it.array.dedicated && it.array.size != sizes.getValue(texture) }
            }
        if (moving.isEmpty()) return
        // The previous layers stay taken until every texture is placed, so a failure can restore them.
        val previous = moving.keys.associateWith { slots.remove(it)!! }
        try {
            for ((texture, resolution) in moving) add(resolution, listOf(texture), maxLayers, sizeOf = sizes::getValue)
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

    /** [resolution] and [levels] are the ones the texture needs, [array] can differ when no unit was free. */
    class Slot(val texture: Texture, val array: LayeredArray, val layer: Int, val resolution: Int, val levels: Int)

    /** [levels] is 0 for the mipmap levels of the video option. */
    class LayeredArray(val unit: Int, val resolution: Int, val levels: Int = 0, val size: Vec2i = Vec2i(resolution), val dedicated: Boolean = false) {
        val capacity = Int.MAX_VALUE.div(4L * size.x * size.y).toInt().let { if (dedicated) minOf(it, 1) else it }

        init {
            require(capacity > 0) { "Texture layer is too large: $size" }
        }
        private val free = TreeSet<Int>()
        var layers = 0
            private set
        val used: Int get() = layers - free.size

        fun hasSpace(maxLayers: Int) = free.isNotEmpty() || layers < minOf(maxLayers, capacity)

        fun add(): Int = free.pollFirst() ?: layers++

        fun free(layer: Int) {
            free += layer
            while (free.isNotEmpty() && free.last() == layers - 1) {
                free.pollLast()
                layers--
            }
        }
    }

    companion object {
        const val MIN_RESOLUTION = 16
        const val SHARED_RESOLUTION = 4096
        const val MAX_RESOLUTION = 16384

        fun resolution(size: Vec2i, limit: Int = Int.MAX_VALUE): Int {
            val side = maxOf(MIN_RESOLUTION, size.x, size.y)
            if (side > Integer.highestOneBit(minOf(limit, MAX_RESOLUTION))) return -1
            return Integer.highestOneBit(side - 1) shl 1
        }
    }
}
