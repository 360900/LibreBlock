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

package org.libreblock.gui.rendering.textures.atlas

import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.gui.rendering.system.base.texture.data.buffer.TextureBuffer

/** Fits a sprite's mip chain into the texture array's fixed level count. */
object SpriteLevels {

    /** The first [count] + 1 levels; levels past the chain sample its last level as nearest filtering of it would. */
    fun fit(chain: Array<RGBA8Buffer>, count: Int): Array<TextureBuffer> {
        val levels = ArrayList<TextureBuffer>(count + 1)
        for (level in chain) {
            if (levels.size > count) break
            levels += level
        }
        var last = levels.last() as RGBA8Buffer
        while (levels.size <= count) {
            last = nearestHalf(last) ?: break
            levels += last
        }
        return levels.toTypedArray()
    }

    /** Overwrites [levels] from index [from] on with nearest halvings of the level before. */
    fun refill(levels: Array<TextureBuffer>, from: Int) {
        for (k in maxOf(from, 1) until levels.size) {
            val source = levels[k - 1]
            val target = levels[k]
            for (y in 0 until target.size.y) for (x in 0 until target.size.x) {
                target.setRGBA(x, y, source.getR(2 * x, 2 * y), source.getG(2 * x, 2 * y), source.getB(2 * x, 2 * y), source.getA(2 * x, 2 * y))
            }
        }
    }

    fun nearestHalf(source: RGBA8Buffer): RGBA8Buffer? {
        val size = source.size shr 1
        if (size.x <= 0 || size.y <= 0) return null
        val target = RGBA8Buffer(Vec2i(size.x, size.y))
        for (y in 0 until size.y) for (x in 0 until size.x) {
            target.setRGBA(x, y, source.getR(2 * x, 2 * y), source.getG(2 * x, 2 * y), source.getB(2 * x, 2 * y), source.getA(2 * x, 2 * y))
        }
        return target
    }
}
