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

import de.bixilon.kmath.vec.vec2.i.Vec2i

/** What texture arrays hold beyond the textures drawn so far: spare layers, so that a texture that arrives later finds room and a larger array is started before the last layer is used, and textures loaded early */
object ArrayGrowth {
    private const val SPARE_PART = 8
    private const val MIN_SPARE = 8
    const val MAX_SPARE_BYTES = 16L shl 20
    const val MAX_EARLY_BYTES = 32L shl 20

    /** The bytes of one layer with [levels] mipmap levels */
    fun bytes(resolution: Int, levels: Int): Long = bytes(Vec2i(resolution), levels)

    fun bytes(size: Vec2i, levels: Int): Long = (0..levels).sumOf { level ->
        maxOf(size.x shr level, 1).toLong() * maxOf(size.y shr level, 1) * 4
    }

    /** The spare layers next to [layers] used ones of [layerBytes]: an eighth of them, at most [MAX_SPARE_BYTES], but always one: without it every new large texture copies the whole array in its frame */
    fun spare(layers: Int, layerBytes: Long): Int = maxOf(layers / SPARE_PART, MIN_SPARE).toLong().coerceAtMost(maxOf(MAX_SPARE_BYTES / layerBytes, 1)).toInt()

    /** The layers to allocate for [layers] used ones, at most [limit] */
    fun capacity(layers: Int, layerBytes: Long, limit: Int): Int = minOf(layers.toLong() + spare(layers, layerBytes), limit.toLong()).toInt().coerceAtLeast(layers)

    /** Whether the [free] layers of an array of [capacity] run out soon, so that a larger one should be started */
    fun low(free: Int, capacity: Int, layerBytes: Long, limit: Int): Boolean = capacity < limit && free < (spare(capacity, layerBytes) + 1) / 2

    /**
     * Those of the textures with [sizes] to load before they are drawn, small layers first and at most [MAX_EARLY_BYTES] in all.
     * Layers are square: a pack with many long thin images would fill the video memory with textures that may never be drawn.
     */
    fun <T> early(sizes: Map<T, Vec2i>, levels: Int, maxResolution: Int): Set<T> {
        val layers = sizes.mapValues { TextureArrayLayout.resolution(it.value, maxResolution) }.filterValues { it > 0 }
        var left = MAX_EARLY_BYTES
        return layers.entries.sortedBy { it.value }.takeWhile { left -= bytes(it.value, levels); left >= 0 }.mapTo(LinkedHashSet()) { it.key }
    }
}
