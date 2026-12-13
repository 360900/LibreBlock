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

package org.libreblock.gui.rendering.tint.sampler

import java.util.function.IntSupplier

/** Blended biome colors per color resolver and block, FIFO over at most [columns] chunk columns (rendering/item-glint-dye, rule 16). */
class BiomeTintCache(val columns: Int = 256) {
    private val resolvers: MutableMap<Any, LinkedHashMap<Long, HashMap<Int, IntArray>>> = HashMap()

    private fun layer(resolver: Any, x: Int, y: Int, z: Int): IntArray {
        val columns = resolvers.getOrPut(resolver) { LinkedHashMap() }
        val key = key(x shr 4, z shr 4)
        val column = columns[key] ?: HashMap<Int, IntArray>().also {
            if (columns.size >= this.columns) columns.remove(columns.keys.first())
            columns[key] = it
        }
        return column.getOrPut(y) { IntArray(256) { UNSET } }
    }

    /** The cached color, or [compute] when it is unset; white (-1) is the unset sentinel and is thus never cached. */
    fun get(resolver: Any, x: Int, y: Int, z: Int, compute: IntSupplier): Int {
        get(resolver, x, y, z).let { if (it != UNSET) return it }
        val color = compute.asInt
        set(resolver, x, y, z, color)
        return color
    }

    /** The cached color, or [UNSET]. */
    fun get(resolver: Any, x: Int, y: Int, z: Int): Int = synchronized(this) { layer(resolver, x, y, z)[index(x, z)] }

    fun set(resolver: Any, x: Int, y: Int, z: Int, color: Int) = synchronized(this) { layer(resolver, x, y, z)[index(x, z)] = color }

    @Synchronized
    fun invalidate(chunkX: Int, chunkZ: Int) {
        for (columns in resolvers.values) {
            for (z in -1..1) for (x in -1..1) columns.remove(key(chunkX + x, chunkZ + z))
        }
    }

    @Synchronized
    fun invalidate() = resolvers.clear()

    companion object {
        const val UNSET = -1

        private fun index(x: Int, z: Int) = (z and 0x0F shl 4) or (x and 0x0F)

        private fun key(x: Int, z: Int) = (x.toLong() shl 32) or (z.toLong() and 0xFFFFFFFFL)

        /** The integer mean of the 8 bit channels over the (2r + 1)² square at constant y, opaque; radius 0 returns the single sample as is (world/biome-blending 5.2). */
        inline fun blend(radius: Int, x: Int, y: Int, z: Int, sample: (x: Int, y: Int, z: Int) -> Int): Int {
            if (radius <= 0) return sample(x, y, z)
            var red = 0
            var green = 0
            var blue = 0
            for (bz in z - radius..z + radius) {
                for (bx in x - radius..x + radius) {
                    val color = sample(bx, y, bz)
                    red += color shr 16 and 0xFF
                    green += color shr 8 and 0xFF
                    blue += color and 0xFF
                }
            }
            val count = (2 * radius + 1) * (2 * radius + 1)
            return (0xFF shl 24) or (red / count shl 16) or (green / count shl 8) or (blue / count)
        }
    }
}
