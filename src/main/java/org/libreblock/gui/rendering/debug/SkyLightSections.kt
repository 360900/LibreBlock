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

package org.libreblock.gui.rendering.debug

import de.bixilon.kmath.vec.vec3.i.Vec3i
import org.libreblock.data.Axes
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.world.chunk.light.engine.LightEngine
import org.libreblock.data.world.chunk.light.engine.LightStorage
import org.libreblock.data.world.positions.SectionPosition

class SkyLightSections {
    data class Face(val minimum: Vec3i, val direction: Directions)
    data class Edge(val start: Vec3i, val end: Vec3i)
    class Surface(val faces: List<Face>, val edges: List<Edge>, val faceColor: RGBAColor, val lineColor: RGBAColor)

    private var lastEntries: List<ResourceLocation>? = null
    private var lastSample = 0L
    var surfaces: List<Surface> = emptyList()
        private set

    fun update(entries: List<ResourceLocation>?, engine: LightEngine, now: Long, center: () -> SectionPosition): Boolean {
        val enabled = entries?.takeIf { engine.hasSky }
        if (enabled == lastEntries && (enabled == null || now - lastSample <= 500_000_000L)) return false
        lastEntries = enabled
        lastSample = now
        surfaces = if (enabled == null) emptyList() else sample(engine, center())
        return true
    }

    private fun sample(engine: LightEngine, center: SectionPosition): List<Surface> {
        val origin = Vec3i(center.x - RADIUS, center.y - RADIUS, center.z - RADIUS)
        val states = ByteArray(STRIDE * STRIDE * STRIDE)
        synchronized(engine) {
            val sky = engine.sky
            for (x in 0 until SIZE) for (y in 0 until SIZE) for (z in 0 until SIZE) {
                val key = LightStorage.key(origin.x + x, origin.y + y, origin.z + z)
                states[index(x, y, z)] = when {
                    sky.nonEmpty(key) -> DATA
                    sky.count(key) > 0 -> LIGHT_ONLY
                    else -> 0
                }
            }
        }
        val minimum = origin * SECTION_SIZE
        return listOf(
            surface(states, minimum, DATA, RGBAColor(255, 255, 0, 0x3F), RGBAColor(255, 255, 0)),
            surface(states, minimum, LIGHT_ONLY, RGBAColor(0x3F, 0x1F, 0, 0x1F), RGBAColor(0x3F, 0x1F, 0)),
        )
    }

    private fun surface(states: ByteArray, minimum: Vec3i, threshold: Byte, faceColor: RGBAColor, lineColor: RGBAColor): Surface {
        val faces = ArrayList<Face>()
        for (x in 0 until SIZE) for (y in 0 until SIZE) for (z in 0 until SIZE) {
            if (states[index(x, y, z)] < threshold) continue
            val position = minimum + Vec3i(x, y, z) * SECTION_SIZE
            for (direction in Directions.VALUES) {
                if (states[index(x + direction.x, y + direction.y, z + direction.z)] < threshold) faces += Face(position, direction)
            }
        }

        val edges = ArrayList<Edge>()
        for (axis in Axes.VALUES) {
            val step = STRIDES[axis.ordinal]
            val sideA = STRIDES[axis.next().ordinal]
            val sideB = STRIDES[axis.previous().ordinal]
            for (a in 0..SIZE) for (b in 0..SIZE) {
                val origin = along(axis, 0, a, b)
                val base = index(origin.x, origin.y, origin.z)
                var start = -1
                for (i in 0..SIZE) {
                    if (i < SIZE && isEdge(states, threshold, base + i * step, sideA, sideB)) {
                        if (start < 0) start = i
                    } else if (start >= 0) {
                        edges += Edge(minimum + along(axis, start, a, b) * SECTION_SIZE, minimum + along(axis, i, a, b) * SECTION_SIZE)
                        start = -1
                    }
                }
            }
        }
        return Surface(faces, edges, faceColor, lineColor)
    }

    private fun isEdge(states: ByteArray, threshold: Byte, index: Int, sideA: Int, sideB: Int): Boolean {
        var mask = 0
        if (states[index] >= threshold) mask = mask or 1
        if (states[index - sideA] >= threshold) mask = mask or 2
        if (states[index - sideB] >= threshold) mask = mask or 4
        if (states[index - sideA - sideB] >= threshold) mask = mask or 8
        return Integer.bitCount(mask) % 2 == 1 || mask == 0b1001 || mask == 0b0110
    }

    private fun along(axis: Axes, i: Int, a: Int, b: Int) = when (axis) {
        Axes.X -> Vec3i(i, a, b)
        Axes.Y -> Vec3i(b, i, a)
        Axes.Z -> Vec3i(a, b, i)
    }

    // One empty cell of padding on each side closes both surfaces at the sample boundary.
    private fun index(x: Int, y: Int, z: Int) = ((x + 1) * STRIDE + y + 1) * STRIDE + z + 1

    companion object {
        const val SECTION_SIZE = 16
        const val LINE_WIDTH = 3.0f
        private const val RADIUS = 10
        private const val SIZE = RADIUS * 2 + 1
        private const val STRIDE = SIZE + 2
        private const val LIGHT_ONLY: Byte = 1
        private const val DATA: Byte = 2
        private val STRIDES = intArrayOf(STRIDE * STRIDE, STRIDE, 1)
    }
}
