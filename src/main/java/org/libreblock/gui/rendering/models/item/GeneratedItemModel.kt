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

package org.libreblock.gui.rendering.models.item

import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.direction.Directions
import org.libreblock.gui.rendering.models.util.CuboidUtil
import org.libreblock.gui.rendering.system.base.texture.texture.Texture

/** The generated flat item model of rendering/items rule 28, in model units (0 to 16). */
object GeneratedItemModel {
    private const val FRONT = 8.49f
    private const val BACK = 7.51f
    private const val INSET = 0.01f
    val SLOTS = arrayOf("layer0", "layer1", "layer2", "layer3", "layer4")

    /** A face with four positions in model units and four UVs in sprite units (0 to 1). */
    class Face(val direction: Directions, val positions: FloatArray, val uvs: FloatArray)

    /** One frame of a sprite: the alpha of pixel (x, y), row 0 at the top. */
    fun interface Frame {
        fun alpha(x: Int, y: Int): Int
    }

    /** Marked edge pixels from (x0, y0) to (x1, y1); left edges are baked as east faces and right edges as west faces. */
    data class Run(val direction: Directions, val x0: Int, val y0: Int, val x1: Int, val y1: Int)

    /** Edge runs of a [width] × [height] frame, row 0 at the top; a pixel outside the frame is transparent. */
    fun runs(width: Int, height: Int, opaque: (x: Int, y: Int) -> Boolean): Set<Run> {
        val runs = LinkedHashSet<Run>()
        fun solid(x: Int, y: Int) = x in 0 until width && y in 0 until height && opaque(x, y)
        for ((direction, dy) in listOf(Directions.UP to -1, Directions.DOWN to 1)) {
            for (y in 0 until height) {
                var start = -1
                for (x in 0..width) {
                    val marked = solid(x, y) && !solid(x, y + dy)
                    if (marked && start < 0) start = x
                    if (!marked && start >= 0) runs += Run(direction, start, y, x - 1, y).also { start = -1 }
                }
            }
        }
        for ((direction, dx) in listOf(Directions.EAST to -1, Directions.WEST to 1)) {
            for (x in 0 until width) {
                var start = -1
                for (y in 0..height) {
                    val marked = solid(x, y) && !solid(x + dx, y)
                    if (marked && start < 0) start = y
                    if (!marked && start >= 0) runs += Run(direction, x, start, x, y - 1).also { start = -1 }
                }
            }
        }
        return runs
    }

    /** Every distinct animation frame of [texture], or none when it is not an atlas sprite. */
    fun frames(texture: Texture): List<Frame> {
        val sprite = texture.sprite ?: return emptyList()
        val sheet = sprite.mipChain[0]
        val animation = sprite.animation
        return (animation?.distinctCells ?: intArrayOf(0)).map { cell ->
            val origin = animation?.cellOrigin(cell, sprite.width, sprite.height)
            val ox = origin?.x ?: 0
            val oy = origin?.y ?: 0
            Frame { x, y -> sheet.getA(ox + x, oy + y) }
        }
    }

    /** The runs of every distinct animation frame of [texture], or none when it is not an atlas sprite. */
    fun runs(texture: Texture): Set<Run> {
        val sprite = texture.sprite ?: return emptySet()
        return frames(texture).flatMapTo(LinkedHashSet()) { frame -> runs(sprite.width, sprite.height) { x, y -> frame.alpha(x, y) != 0 } }
    }

    /** The faces of layer [layer] for a [width] × [height] sprite with the edge [runs]. */
    fun faces(layer: Int, width: Int, height: Int, runs: Collection<Run>): List<Face> {
        val o = 0.001f * layer
        val sx = 16.0f / width
        val sy = 16.0f / height
        val faces = ArrayList<Face>(runs.size + 2)
        faces += face(Directions.SOUTH, Vec3f(0.0f, 0.0f, FRONT), Vec3f(16.0f, 16.0f, FRONT)) { x, y, _ -> Pair(x / 16.0f, (16.0f - y) / 16.0f) }
        faces += face(Directions.NORTH, Vec3f(0.0f, 0.0f, BACK), Vec3f(16.0f, 16.0f, BACK)) { x, y, _ -> Pair(x / 16.0f, (16.0f - y) / 16.0f) }
        for (run in runs) {
            val u0 = run.x0 + INSET
            val u1 = run.x1 + 1 - INSET
            val top = 16.0f - sy * run.y0
            val bottom = 16.0f - sy * (run.y1 + 1)
            val left = sx * run.x0
            val right = sx * (run.x1 + 1)
            val (from, to) = when (run.direction) {
                Directions.UP -> Pair(Vec3f(left, top + o, 7.5f - o), Vec3f(right, top + o, 8.5f + o))
                Directions.DOWN -> Pair(Vec3f(left, bottom - o, 7.5f - o), Vec3f(right, bottom - o, 8.5f + o))
                Directions.EAST -> Pair(Vec3f(left - o, bottom, 7.5f - o), Vec3f(left - o, top, 8.5f + o))
                else -> Pair(Vec3f(right + o, bottom, 7.5f - o), Vec3f(right + o, top, 8.5f + o))
            }
            faces += if (run.direction.axis == Directions.UP.axis) {
                face(run.direction, from, to) { x, _, z -> Pair(map(x, from.x, to.x, u0, u1) / width, map(z, from.z, to.z, run.y0 + INSET, run.y1 + 1 - INSET) / height) }
            } else {
                face(run.direction, from, to) { _, y, z -> Pair(map(z, from.z, to.z, u0, u1) / width, map(y, from.y, to.y, run.y1 + 1 - INSET, run.y0 + INSET) / height) }
            }
        }
        return faces
    }

    /** The faces of layer [layer] with the edge runs of every one of [frames]. */
    fun faces(layer: Int, width: Int, height: Int, frames: List<Frame>): List<Face> {
        val runs = LinkedHashSet<Run>()
        for (frame in frames) runs += runs(width, height) { x, y -> frame.alpha(x, y) != 0 }
        return faces(layer, width, height, runs)
    }

    /** Rule 29: translucent when any pixel has alpha strictly between 0 and 255. */
    fun translucent(width: Int, height: Int, frames: List<Frame>) = frames.any { frame -> (0 until height).any { y -> (0 until width).any { x -> frame.alpha(x, y) in 1..254 } } }

    fun faces(layer: Int, texture: Texture): List<Face> {
        val runs = runs(texture)
        if (runs.isEmpty()) return faces(layer, 16, 16, runs)
        return faces(layer, texture.size.x, texture.size.y, runs)
    }

    private fun map(value: Float, from: Float, to: Float, a: Float, b: Float) = if (from == to) a else a + (value - from) / (to - from) * (b - a)

    private fun face(direction: Directions, from: Vec3f, to: Vec3f, uv: (x: Float, y: Float, z: Float) -> Pair<Float, Float>): Face {
        val positions = CuboidUtil.positions(direction, from, to)
        val uvs = FloatArray(8)
        for (vertex in 0 until 4) {
            val (u, v) = uv(positions[vertex * 3], positions[vertex * 3 + 1], positions[vertex * 3 + 2])
            uvs[vertex * 2] = u
            uvs[vertex * 2 + 1] = v
        }
        return Face(direction, positions, uvs)
    }
}
