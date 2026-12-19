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
import kotlin.math.roundToInt
import kotlin.math.truncate

/** Writes sprite mip chains into atlas mip levels with edge-repeating padding (rules 33-34, 37-38). */
object AtlasBlitter {

    fun createAtlasLevels(width: Int, height: Int, mipLevel: Int): Array<RGBA8Buffer> =
        Array(mipLevel + 1) { k -> RGBA8Buffer(Vec2i(width shr k, height shr k)) }

    /** Writes a static sprite (or cell at [cellCol], [cellRow]) into all mip levels of [atlasLevels]. */
    fun blitCell(
        atlasLevels: Array<out TextureBuffer>,
        spriteLevels: Array<out TextureBuffer>,
        destX: Int,
        destY: Int,
        frameW: Int,
        frameH: Int,
        padding: Int,
        cellCol: Int = 0,
        cellRow: Int = 0,
    ) {
        val levels = minOf(atlasLevels.size, spriteLevels.size)
        for (k in 0 until levels) {
            val dst = atlasLevels[k]
            val src = spriteLevels[k]
            val dx = destX shr k
            val dy = destY shr k
            val pk = padding shr k
            val wk = frameW shr k
            val hk = frameH shr k
            val slotW = (frameW + 2 * padding) shr k
            val slotH = (frameH + 2 * padding) shr k
            val ox = (cellCol * frameW) shr k
            val oy = (cellRow * frameH) shr k
            for (j in 0 until slotH) {
                val sj = oy + (j - pk).coerceIn(0, hk - 1)
                for (i in 0 until slotW) {
                    val si = ox + (i - pk).coerceIn(0, wk - 1)
                    dst.setRGBA(dx + i, dy + j, src.getR(si, sj), src.getG(si, sj), src.getB(si, sj), src.getA(si, sj))
                }
            }
        }
    }

    /** Writes interpolated blend mix(c, n, q) = c*(1-q) + n*q with edge padding into all mip levels (rules 34, 37). */
    fun blitInterpolated(
        atlasLevels: Array<out TextureBuffer>,
        spriteLevels: Array<out TextureBuffer>,
        destX: Int,
        destY: Int,
        frameW: Int,
        frameH: Int,
        padding: Int,
        curCol: Int,
        curRow: Int,
        nextCol: Int,
        nextRow: Int,
        q: Float,
    ) {
        if (q == 0.0f) {
            blitCell(atlasLevels, spriteLevels, destX, destY, frameW, frameH, padding, curCol, curRow)
            return
        }
        val invQ = 1.0f - q
        val levels = minOf(atlasLevels.size, spriteLevels.size)
        for (k in 0 until levels) {
            val dst = atlasLevels[k]
            val src = spriteLevels[k]
            val dx = destX shr k
            val dy = destY shr k
            val pk = padding shr k
            val wk = frameW shr k
            val hk = frameH shr k
            val slotW = (frameW + 2 * padding) shr k
            val slotH = (frameH + 2 * padding) shr k
            val cx = (curCol * frameW) shr k
            val cy = (curRow * frameH) shr k
            val nx = (nextCol * frameW) shr k
            val ny = (nextRow * frameH) shr k
            for (j in 0 until slotH) {
                val ry = (j - pk).coerceIn(0, hk - 1)
                val cyj = cy + ry
                val nyj = ny + ry
                for (i in 0 until slotW) {
                    val rx = (i - pk).coerceIn(0, wk - 1)
                    val cxi = cx + rx
                    val nxi = nx + rx
                    val r = mixChannel(src.getR(cxi, cyj), src.getR(nxi, nyj), invQ, q)
                    val g = mixChannel(src.getG(cxi, cyj), src.getG(nxi, nyj), invQ, q)
                    val b = mixChannel(src.getB(cxi, cyj), src.getB(nxi, nyj), invQ, q)
                    val a = mixChannel(src.getA(cxi, cyj), src.getA(nxi, nyj), invQ, q)
                    dst.setRGBA(dx + i, dy + j, r, g, b, a)
                }
            }
        }
    }

    fun mixChannel(c: Int, n: Int, invQ: Float, q: Float): Int =
        (c.toFloat() * invQ + n.toFloat() * q).roundToInt().coerceIn(0, 255)
}

/** Per-sprite animation playback state (rules 36-38). */
class SpriteAnimationState(val spec: SpriteAnimationSpec) {
    var entryIndex: Int = 0
        private set
    var subTick: Int = 0
        private set
    var revision: Long = 0
        private set

    val currentEntry: AnimationFrameEntry get() = spec.entries[entryIndex]
    val nextEntry: AnimationFrameEntry get() = spec.entries[(entryIndex + 1) % spec.entries.size]
    val currentCell: Int get() = currentEntry.index
    val nextCell: Int get() = nextEntry.index

    /** Interpolation factor q = trunc(1000 * (s / time)) / 1000 in single precision (rule 37). */
    val interpolationFactor: Float
        get() {
            if (!spec.interpolate || subTick == 0) return 0.0f
            return computeQ(subTick, currentEntry.time)
        }

    /** Advances by one animation step; returns true if the sprite must be redrawn (rules 36-37). */
    fun step(): Boolean {
        val prevCell = currentCell
        subTick += 1
        if (subTick >= currentEntry.time) {
            entryIndex = (entryIndex + 1) % spec.entries.size
            subTick = 0
        }
        val changed = if (spec.interpolate) true else (currentCell != prevCell)
        if (changed) revision++
        return changed
    }

    companion object {
        fun computeQ(subTick: Int, time: Int): Float =
            truncate(1000.0f * (subTick.toFloat() / time.toFloat())) / 1000.0f
    }
}

/** Decides whether animated sprites advance one step on the current rendered frame. */
class AnimationStepGate {
    private var accumulatedNanos: Long = 0L

    /**
     * Feeds frame elapsed time [deltaNanos], the game timer's tick period [tickPeriodNanos] and whether the level runs game elements ([runsGameElements], true when no level or not frozen / stepping).
     * Returns true if animated sprites should perform exactly one step this frame.
     */
    fun onFrame(deltaNanos: Long, runsGameElements: Boolean, tickPeriodNanos: Long = 50_000_000L): Boolean {
        if (deltaNanos > 0L) accumulatedNanos += deltaNanos
        val period = tickPeriodNanos.coerceAtLeast(1L)
        val ticksDue = accumulatedNanos / period
        if (ticksDue <= 0L) return false
        accumulatedNanos %= period
        return runsGameElements
    }
}
