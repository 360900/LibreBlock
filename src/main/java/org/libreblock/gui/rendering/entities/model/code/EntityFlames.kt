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

package org.libreblock.gui.rendering.entities.model.code

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kmath.vec.vec4.f.Vec4f
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.display.DisplayEntity
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.light.CardinalLights
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.PI

/** rendering/entity-flames: the camera-turned fire quads of a burning entity. */
object EntityFlames {
    const val SCALE = 1.4f
    const val HEIGHT = 1.4f
    const val RADIUS = 0.5f
    const val RADIUS_FACTOR = 0.9f
    const val STEP = 0.45f
    const val DEPTH_STEP = 0.03f
    const val OFFSET = 0.3f
    const val OFFSET_STEP = 0.02f
    const val VERTEX_LIMIT = 16777215
    const val MAX_QUADS = VERTEX_LIMIT / 4

    /** LibreBlock's answer to the open question: one flame draws at most this many quads, so a huge box cannot build a huge mesh. */
    const val FLAME_QUADS = 4096
    val SPRITES = listOf(minecraft("block/fire_0"), minecraft("block/fire_1"))

    /** Statement 6: the box size of the render state; a display entity's box is 0 by 0. */
    fun box(entity: Entity): Vec2f = if (entity is DisplayEntity) Vec2f.EMPTY else entity.dimensions

    /** 6.1: the uniform scale. */
    fun scale(width: Float) = width * SCALE

    /** 6.2: the flame height in local units. */
    fun height(width: Float, height: Float) = height / scale(width)

    /** 6.3: quads drawn while the 32-bit height stays above 0, stopping at [limit] (a huge or infinite height never runs down). */
    fun count(height: Float, limit: Int = FLAME_QUADS): Int {
        var left = height
        var count = 0
        while (left > 0.0f && count < limit) {
            count++
            left -= STEP
        }
        return count
    }

    /** 6.4: the depth toward the camera, from the truncated height (0 when not a number). */
    fun depth(height: Float) = OFFSET - height.toInt() * OFFSET_STEP

    /** Statement 7: quad k with its sprite index, horizontal mirror, half-width, bottom and depth. */
    data class Quad(val sprite: Int, val mirrored: Boolean, val radius: Float, val bottom: Float, val depth: Float)

    fun quads(count: Int): List<Quad> {
        val quads = ArrayList<Quad>(count)
        var radius = RADIUS
        var bottom = 0.0f
        var depth = 0.0f
        for (k in 0 until count) {
            quads += Quad(k and 1, (k shr 1) and 1 == 1, radius, bottom, depth)
            radius *= RADIUS_FACTOR
            bottom += STEP
            depth -= DEPTH_STEP
        }
        return quads
    }

    /** Statement 8: one vertex, local position and whether it takes the sprite's high U and high V. */
    data class Vertex(val x: Float, val y: Float, val z: Float, val highU: Boolean, val highV: Boolean)

    fun vertices(quad: Quad): List<Vertex> {
        val left = quad.mirrored
        val top = quad.bottom + HEIGHT
        return listOf(
            Vertex(-quad.radius, quad.bottom, quad.depth, left, true),
            Vertex(quad.radius, quad.bottom, quad.depth, !left, true),
            Vertex(quad.radius, top, quad.depth, !left, false),
            Vertex(-quad.radius, top, quad.depth, left, false),
        )
    }

    /** Statement 12: the camera twist about the world Y axis, in radians. */
    fun theta(cameraYaw: Float) = PI.toFloat() - cameraYaw * (PI.toFloat() / 180.0f)

    /** Statement 10: the caller's [pose], turned by [theta], scaled by s and moved by d toward the camera. */
    fun matrix(pose: Mat4f, theta: Float, scale: Float, depth: Float): Mat4f = MMat4f(pose).apply {
        rotateYAssign(theta)
        scaleAssign(scale)
        translateAssign(0.0f, 0.0f, depth)
    }.unsafe

    fun transform(matrix: Mat4f, vertex: Vertex): Vec3f = (matrix * Vec4f(vertex.x, vertex.y, vertex.z, 1.0f)).let { Vec3f(it.x, it.y, it.z) }

    /** 16.4: the local up normal through the pose; its direction flips with a negative scale. */
    fun normal(matrix: Mat4f): Vec3f = (matrix * Vec4f(0.0f, 1.0f, 0.0f, 0.0f)).let { Vec3f(it.x, it.y, it.z).normalize() }

    /** 15 and 16: the single-sided cardinal shade of the flame. */
    fun shade(matrix: Mat4f, lights: CardinalLights) = lights.diffuse(normal(matrix))

    /** 16.3: bits 16 to 23 of the packed light kept, everything else cleared, then block 15. */
    fun light(packed: Int) = (packed and 0xFF0000) or 0xF0

    /**
     * Edge cases, vertex limit: all flames of a frame share one batch of at most [VERTEX_LIMIT] vertices. Where the game crashes on the next
     * vertex, the quads that no longer fit are left out.
     */
    class Batch {
        private val vertices = AtomicInteger()

        val used get() = vertices.get()

        fun clear() = vertices.set(0)

        /** The number of the [quads] that still fit, reserved in submission order. */
        fun reserve(quads: Int): Int {
            while (true) {
                val used = vertices.get()
                val granted = minOf(quads, (VERTEX_LIMIT - used) / 4)
                if (vertices.compareAndSet(used, used + granted * 4)) return granted
            }
        }
    }
}
