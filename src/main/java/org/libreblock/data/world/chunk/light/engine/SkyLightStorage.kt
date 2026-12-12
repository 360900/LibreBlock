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

package org.libreblock.data.world.chunk.light.engine

import org.libreblock.data.world.chunk.light.engine.LightQueue.Companion.ALL
import org.libreblock.data.world.chunk.light.engine.LightQueue.Companion.UP
import org.libreblock.data.world.chunk.light.engine.LightQueue.Companion.entry
import org.libreblock.data.world.chunk.light.engine.LightQueue.Companion.except
import java.util.concurrent.ConcurrentHashMap

/** Sky light, spec `light/engine` sections 3.4.2, 4.2, 5, 6.3 and 11. */
class SkyLightStorage(engine: LightEngine) : LightStorage(engine) {
    val tops = HashMap<Long, Int>()
    val publishedTops = ConcurrentHashMap<Long, Int>()
    private val changedTops = HashSet<Long>()
    private val removedTops = HashSet<Long>()
    var lowest = Int.MAX_VALUE
        private set

    override fun reset() {
        super.reset()
        tops.clear(); publishedTops.clear(); changedTops.clear(); removedTops.clear()
        lowest = Int.MAX_VALUE
    }

    override fun create(sx: Int, sy: Int, sz: Int): LightLayer {
        val top = tops[column(sx, sz)]
        if (top != null && sy < top) {
            for (y in sy + 1 until top) {
                return layers[key(sx, y, sz)]?.repeatBottom() ?: continue
            }
        }
        return LightLayer(null, if (engine.isLit(sx, sz)) 15 else 0)
    }

    override fun onStored(sx: Int, sy: Int, sz: Int) {
        val column = column(sx, sz)
        tops[column] = maxOf(tops[column] ?: Int.MIN_VALUE, sy + 1)
        changedTops += column
        lowest = minOf(lowest, sy)
    }

    override fun onRemoved(sx: Int, sy: Int, sz: Int) {
        val column = column(sx, sz)
        if (tops[column] == sy + 1) removedTops += column
    }

    override fun onRemovals() {
        for (column in removedTops) {
            val sx = (column shr 32).toInt()
            val sz = column.toInt()
            val top = tops.remove(column) ?: continue
            for (y in top - 1 downTo lowest) {
                if (key(sx, y, sz) !in layers) continue
                tops[column] = y + 1
                break
            }
            changedTops += column
        }
        removedTops.clear()
    }

    override fun onPublish() {
        for (column in changedTops) {
            val top = tops[column]
            if (top == null) publishedTops.remove(column) else publishedTops[column] = top
        }
        changedTops.clear()
    }

    /** Sky fill when a column is switched on, 5.1. */
    fun fill(sx: Int, sz: Int, highest: Int) {
        if (highest == Int.MIN_VALUE || lowest == Int.MAX_VALUE) return
        val top = tops[column(sx, sz)] ?: return
        for (sy in maxOf(lowest, Math.floorDiv(highest - 1, 16) + 1) until top) {
            val key = key(sx, sy, sz)
            val layer = layers[key] ?: continue
            if (!layer.byteless || layer.value != 0) continue
            layer.fill(15)
            markWritten(key)
        }
    }

    override fun check(x: Int, y: Int, z: Int) {
        val source = if (engine.isLit(x shr 4, z shr 4)) engine.source(x, z) else LightEngine.NONE
        if (source != LightEngine.NONE) updateSourceColumn(x, z, source)
        val layer = layerAt(x, y, z) ?: return
        val position = CheckSet.pack(x, y, z)
        if (source != LightEngine.NONE && y >= source) {
            darkening.add(position, entry(15, ALL and UP.inv()))
            brightening.add(position, entry(15, ALL and UP.inv()))
            return
        }
        val level = layer[index(x, y, z)]
        if (level > 0) {
            write(x, y, z, 0)
            darkening.add(position, entry(level, ALL))
        } else {
            pullIn(x, y, z)
        }
    }

    /** Source column update, 11.4. */
    private fun updateSourceColumn(x: Int, z: Int, source: Int) {
        if (lowest == Int.MAX_VALUE) return
        val bottom = lowest * 16
        val sx = x shr 4
        val sz = z shr 4
        if (source > bottom) remove@ for (sy in (source - 1) shr 4 downTo lowest) {
            val layer = layer(key(sx, sy, sz)) ?: continue
            val start = if (sy == (source - 1) shr 4) (source - 1) and 0x0F else 15
            for (ly in start downTo 0) {
                val y = sy * 16 + ly
                if (layer[index(x, y, z)] != 15) break@remove
                write(x, y, z, 0)
                darkening.add(CheckSet.pack(x, y, z), entry(15, if (y == source - 1) ALL else ALL and UP.inv()))
            }
        }
        val top = tops[column(sx, sz)] ?: return
        val neighbours = maxOf(maxOf(engine.reported(x - 1, z), engine.reported(x + 1, z)), maxOf(engine.reported(x, z - 1), engine.reported(x, z + 1)))
        val start = maxOf(source, bottom)
        add@ for (sy in start shr 4 until top) {
            val layer = layer(key(sx, sy, sz)) ?: continue
            for (ly in (if (sy == start shr 4) start and 0x0F else 0)..15) {
                val y = sy * 16 + ly
                if (layer[index(x, y, z)] == 15) break@add
                write(x, y, z, 15)
                if (y < neighbours || y == source) brightening.add(CheckSet.pack(x, y, z), entry(15, ALL and UP.inv()))
            }
        }
    }

    override fun darkened(fx: Int, fy: Int, fz: Int, tx: Int, ty: Int, tz: Int, direction: Int, level: Int) {
        darkening.add(CheckSet.pack(tx, ty, tz), entry(level, except(direction xor 1)))
        extend(fx, fy, fz, tx, tz, direction, level, false)
    }

    override fun brightened(fx: Int, fy: Int, fz: Int, tx: Int, ty: Int, tz: Int, direction: Int, level: Int) {
        extend(fx, fy, fz, tx, tz, direction, level, true)
    }

    /** Extension under sections without data, 11.6. */
    private fun extend(fx: Int, fy: Int, fz: Int, tx: Int, tz: Int, direction: Int, level: Int, brighten: Boolean) {
        if (direction < 2 || fy and 0x0F != 0) return
        val fsx = fx shr 4
        val fsz = fz shr 4
        val tsx = tx shr 4
        val tsz = tz shr 4
        if (fsx == tsx && fsz == tsz) return
        val sy = fy shr 4
        var below = 0
        while (sy - below - 1 >= lowest && layer(key(fsx, sy - below - 1, fsz)) == null) below++
        if (below == 0) return
        val directions = except(direction xor 1)
        for (y in sy - 1 downTo sy - below) {
            layer(key(tsx, y, tsz)) ?: continue
            for (ly in 15 downTo 0) {
                val cy = y * 16 + ly
                val position = CheckSet.pack(tx, cy, tz)
                if (brighten) {
                    write(tx, cy, tz, level)
                    if (level > 1) brightening.add(position, entry(level, directions, shapeless = true))
                } else {
                    write(tx, cy, tz, 0)
                    darkening.add(position, entry(level, directions))
                }
            }
        }
    }

    /** Sky light at a cell as queries see it, 6.3. */
    fun query(x: Int, y: Int, z: Int): Int {
        val sx = x shr 4
        val sy = y shr 4
        val sz = z shr 4
        val top = publishedTops[column(sx, sz)] ?: return 15
        if (sy >= top) return 15
        published[key(sx, sy, sz)]?.let { return it[index(x, y, z)] }
        for (above in sy + 1 until top) {
            val layer = published[key(sx, above, sz)] ?: continue
            return layer[index(x, 0, z)]
        }
        return 15
    }
}
