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

package org.libreblock.gui.rendering.system.base.texture.array

import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.gui.rendering.system.base.texture.data.buffer.TextureBuffer
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import java.nio.ByteBuffer

/** The [textures] of successive layers of [array] from [layer] on, uploaded with one call per level: a driver can take 0.2 ms for every call on a new array */
class LayerBatch(val array: TextureArrayLayout.LayeredArray, val layer: Int, val textures: List<Texture>) {

    /** The memory of all layers with [levels] mipmap levels */
    fun bytes(levels: Int): Long = ArrayGrowth.bytes(array.size, levels) * textures.size

    /** The pixels of all layers by level: an image smaller than its layer sits in the top left corner, the rest of it and levels a texture does not have stay empty; null when an image is not RGBA or too large */
    fun pixels(images: (Texture) -> List<TextureBuffer>): List<ByteBuffer>? {
        val levels = ArrayList<ByteBuffer>()
        if (array.dedicated) return images(textures.single()).map { it.data }
        for ((index, texture) in textures.withIndex()) {
            for ((level, image) in images(texture).withIndex()) {
                if (!fits(image, array, level)) return null
                val size = array.resolution shr level
                if (level == levels.size) levels += ByteBuffer.allocateDirect(size * size * 4 * textures.size)
                val layer = index * size * size * 4
                val row = image.size.x * 4
                if (image.size.x == size) {
                    levels[level].put(layer, image.data, 0, image.size.y * row)
                } else for (y in 0 until image.size.y) {
                    levels[level].put(layer + y * size * 4, image.data, y * row, row)
                }
            }
        }
        return levels
    }

    companion object {
        const val MAX_BYTES = 4 shl 20

        /** If [image] can be copied into [level] of a layer of [array] */
        private fun fits(image: TextureBuffer, array: TextureArrayLayout.LayeredArray, level: Int): Boolean {
            val size = array.resolution shr level
            return image is RGBA8Buffer && image.size.x <= size && image.size.y <= size
        }

        /** [slots] in batches of successive layers, of at most [maxBytes] on level 0 unless a single layer is larger; a texture whose [images] can not be copied into its layer is a batch of its own */
        fun of(slots: Collection<TextureArrayLayout.Slot>, maxBytes: Int = MAX_BYTES, images: (TextureArrayLayout.Slot) -> List<TextureBuffer> = { emptyList() }): List<LayerBatch> {
            val batches = ArrayList<LayerBatch>()
            for ((array, added) in slots.groupBy { it.array }) {
                val most = maxOf(1L, maxBytes / ArrayGrowth.bytes(array.size, 0))
                var run = ArrayList<TextureArrayLayout.Slot>()
                fun close() {
                    if (run.isNotEmpty()) batches += LayerBatch(array, run.first().layer, run.map { it.texture })
                    run = ArrayList()
                }
                for (slot in added.sortedBy { it.layer }) {
                    if (images(slot).withIndex().any { (level, image) -> !fits(image, array, level) }) {
                        close()
                        batches += LayerBatch(array, slot.layer, listOf(slot.texture))
                        continue
                    }
                    if (run.size >= most || (run.isNotEmpty() && run.last().layer + 1 != slot.layer)) close()
                    run += slot
                }
                close()
            }
            return batches
        }
    }
}
