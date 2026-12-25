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

package org.libreblock.gui.rendering.gui.mesh

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.collections.primitive.floats.FloatList
import org.libreblock.gui.rendering.RenderingOptions
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs

/**
 * Compares a kept drawing with a new one in every frame and reports what stays stale (`--debug-gui-cache`).
 * What changes between two ticks may follow at the next one.
 */
class GuiCacheCheck {
    private var staleSince = 0L
    private var reported = false

    /** Whether [kept] of [owner] differs from what [draw] draws without any kept drawing, for longer than a tick. */
    fun check(owner: Any, kept: GuiMeshCache, time: Long, draw: (GuiMeshCache) -> Unit): Boolean {
        val fresh = GuiMeshCache(kept.context, kept.halfSize)
        fresh.framebuffer = kept.framebuffer
        rebuild(fresh, draw)
        return check(owner, kept.data, fresh, time)
    }

    /** As above for [drawn], the vertices on the graphics card. */
    fun check(owner: Any, drawn: FloatList, fresh: GuiMeshCache, time: Long): Boolean {
        val count = compared.incrementAndGet()
        if (count % SUMMARY == 0L) Log.log(LogMessageType.RENDERING, LogLevels.INFO) { "Compared $count kept drawings, ${stale.get()} were stale" }
        val shown = visible(drawn.toArray())
        val new = visible(fresh.data.toArray())
        val index = difference(shown, new)
        if (index < 0) {
            staleSince = 0L
            reported = false
            return false
        }
        if (staleSince == 0L) staleSince = time
        if (time - staleSince < GRACE) return false
        if (reported) return true
        reported = true
        stale.incrementAndGet()
        Log.log(LogMessageType.RENDERING, LogLevels.WARN) {
            "The kept drawing of ${owner::class.java.simpleName} is stale: ${quad(shown, index, fresh.halfSize)} instead of ${quad(new, index, fresh.halfSize)}"
        }
        return true
    }

    /** The owner was drawn just now. */
    fun reset() {
        staleSince = 0L
        reported = false
    }

    companion object {
        const val GRACE = 200_000_000L
        private const val SUMMARY = 10_000L
        private const val ROUNDING = 1.0e-4f

        /** The position and texture coordinates at the start of a vertex */
        private const val PLACE = 4
        private const val CORNERS = 4
        private val rebuilding = ThreadLocal.withInitial { false }

        /** How many drawings were compared, so that a run can tell that it did check something */
        val compared = AtomicLong()
        val stale = AtomicLong()

        fun rebuild(target: GuiMeshCache, draw: (GuiMeshCache) -> Unit) = GuiAnimation.ignore {
            val outer = rebuilding.get()
            rebuilding.set(true)
            try {
                draw(target)
            } finally {
                rebuilding.set(outer)
            }
        }

        /** Whether the current drawing may use no kept drawing. */
        val bypass get() = RenderingOptions.debugGuiCache && rebuilding.get()

        /** [data] without the quads that a scissor cut down to nothing: by rounding, one drawing keeps them and the other does not. */
        fun visible(data: FloatArray): FloatArray {
            val stride = GuiMeshBuilder.GUIMeshStruct.floats
            val quad = CORNERS * stride
            val result = FloatArray(data.size)
            var size = 0
            for (start in 0..data.size - quad step quad) {
                if ((0..1).any { axis -> (1 until CORNERS).all { abs(data[start + it * stride + axis] - data[start + axis]) <= ROUNDING } }) continue
                data.copyInto(result, size, start, start + quad)
                size += quad
            }
            return result.copyOf(size)
        }

        /**
         * The first quad that differs as the index of its first value, or -1. A kept child is cut to a scissor in mesh space, a new one in GUI pixels:
         * places may differ by a rounding error, and a cut quad may start at another corner.
         */
        fun difference(drawn: FloatArray, fresh: FloatArray): Int {
            val quad = CORNERS * GuiMeshBuilder.GUIMeshStruct.floats
            for (start in 0 until minOf(drawn.size, fresh.size) step quad) {
                if ((0 until CORNERS).none { sameQuad(drawn, fresh, start, it) }) return start
            }
            return if (drawn.size == fresh.size) -1 else minOf(drawn.size, fresh.size)
        }

        private fun sameQuad(drawn: FloatArray, fresh: FloatArray, start: Int, turn: Int): Boolean {
            val stride = GuiMeshBuilder.GUIMeshStruct.floats
            for (corner in 0 until CORNERS) for (value in 0 until stride) {
                val a = drawn[start + corner * stride + value]
                val b = fresh[start + (corner + turn) % CORNERS * stride + value]
                if (a.toRawBits() != b.toRawBits() && (value >= PLACE || abs(a - b) !in 0.0f..ROUNDING)) return false
            }
            return true
        }

        /** The quad that holds the value at [index], in GUI pixels. */
        private fun quad(data: FloatArray, index: Int, half: Vec2f): String {
            val stride = GuiMeshBuilder.GUIMeshStruct.floats
            val start = index - index % (4 * stride)
            if (start >= data.size) return "nothing"
            val points = (0 until 4).joinToString(" ") { "%.1f,%.1f".format((data[start + it * stride] + 1.0f) * half.x, (1.0f - data[start + it * stride + 1]) * half.y) }
            return "$points (${data.size / (4 * stride)} quads, texture %x, tint %x)".format(data[start + PLACE].toRawBits(), data[start + PLACE + 1].toRawBits())
        }

        /** Colours and textures are bits in a float, many of them NaN, which an array comparison takes for equal. */
        fun FloatArray.sameBits(other: FloatArray): Boolean {
            if (size != other.size) return false
            for (index in indices) if (this[index].toRawBits() != other[index].toRawBits()) return false
            return true
        }
    }
}
