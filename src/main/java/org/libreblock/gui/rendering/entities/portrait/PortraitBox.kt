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

package org.libreblock.gui.rendering.entities.portrait

import kotlin.math.sqrt

/**
 * A closed box of a portrait model in the entity's own space, with the four corners of each of its six [faces] and whether they are [opaque] all over.
 * A box whose faces toward the viewer are opaque hides its other faces and everything inside of it: they need not be drawn or sorted.
 */
class PortraitBox private constructor(private val planes: FloatArray, private val opaque: BooleanArray) {

    /** Whether nothing behind the box shows through it for a viewer in the direction ([x], [y], [z]). */
    fun hides(x: Float, y: Float, z: Float): Boolean {
        for (face in 0 until FACES) if (!opaque[face] && toward(face, x, y, z) > -EDGE_ON) return false
        return true
    }

    /** Whether the [face] is turned away from a viewer in the direction ([x], [y], [z]). */
    fun away(face: Int, x: Float, y: Float, z: Float) = toward(face, x, y, z) < -EDGE_ON

    /** Whether the four corners [positions] lie inside, so their face does too. */
    fun contains(positions: FloatArray): Boolean {
        for (vertex in 0 until 12 step 3) for (plane in planes.indices step 4) {
            if (planes[plane] * positions[vertex] + planes[plane + 1] * positions[vertex + 1] + planes[plane + 2] * positions[vertex + 2] + planes[plane + 3] > -MARGIN) return false
        }
        return true
    }

    private fun toward(face: Int, x: Float, y: Float, z: Float) = planes[face * 4] * x + planes[face * 4 + 1] * y + planes[face * 4 + 2] * z

    companion object {
        const val FACES = 6

        /** How far inside the box a hidden face is at least, in blocks. */
        private const val MARGIN = 1.0e-4f

        /** The cosine up to which a face counts as seen from its edge. */
        private const val EDGE_ON = 1.0e-4f

        /** The box with the four corners (x, y, z) of each of its [faces], null if it is not a box with a volume. */
        fun of(faces: List<FloatArray>, opaque: BooleanArray): PortraitBox? {
            if (faces.size != FACES) return null
            val center = FloatArray(3)
            for (face in faces) for (index in 0 until 12) center[index % 3] += face[index] / (4 * FACES)
            val planes = FloatArray(FACES * 4)
            for ((index, face) in faces.withIndex()) {
                val ax = face[6] - face[0]; val ay = face[7] - face[1]; val az = face[8] - face[2]
                val bx = face[9] - face[3]; val by = face[10] - face[4]; val bz = face[11] - face[5]
                val x = ay * bz - az * by
                val y = az * bx - ax * bz
                val z = ax * by - ay * bx
                val length = sqrt(x * x + y * y + z * z)
                if (length < 1.0e-12f) return null
                val distance = (x * (center[0] - face[0]) + y * (center[1] - face[1]) + z * (center[2] - face[2])) / length
                if (distance > -MARGIN && distance < MARGIN) return null
                val outward = if (distance > 0.0f) -length else length
                planes[index * 4] = x / outward
                planes[index * 4 + 1] = y / outward
                planes[index * 4 + 2] = z / outward
                planes[index * 4 + 3] = -(x * face[0] + y * face[1] + z * face[2]) / outward
            }
            for (face in faces) for (vertex in 0 until 12 step 3) for (plane in planes.indices step 4) {
                if (planes[plane] * face[vertex] + planes[plane + 1] * face[vertex + 1] + planes[plane + 2] * face[vertex + 2] + planes[plane + 3] > MARGIN) return null
            }
            return PortraitBox(planes, opaque)
        }
    }
}
