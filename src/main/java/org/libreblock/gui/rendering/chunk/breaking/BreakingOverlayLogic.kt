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

package org.libreblock.gui.rendering.chunk.breaking

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.world.positions.BlockPosition

/** Pure rules of rendering/block-breaking-outline, section "Block breaking overlay rendering". */
object BreakingOverlayLogic {
    const val BLOCK_ENTITY_DISTANCE = 64.0
    const val ALPHA_CUTOUT = 0.1f
    const val DEPTH_BIAS_SLOPE = 1.0f
    const val DEPTH_BIAS_CONSTANT = 10.0f
    private val ORDER = arrayOf(Directions.DOWN, Directions.UP, Directions.NORTH, Directions.SOUTH, Directions.WEST, Directions.EAST)
    private val INVISIBLE = setOf(
        "air", "cave_air", "void_air", "water", "lava", "bubble_column", "barrier", "light", "structure_void", "moving_piston", "end_portal", "end_gateway",
    ).map { minecraft(it) }.toSet()

    private fun distance2(position: BlockPosition, camera: Vec3d): Double {
        val x = position.x + 0.5 - camera.x
        val y = position.y + 0.5 - camera.y
        val z = position.z + 0.5 - camera.z
        return x * x + y * y + z * z
    }

    /** Whether the block model breaking state of [position] is extracted: block center within 32 blocks (inclusive) of the camera. */
    fun extracted(position: BlockPosition, camera: Vec3d) = BreakingStages.isInRange(camera, position)

    /** Whether a crumbling block entity renderer at [position] accepts the camera (its 64 block view distance, exclusive). */
    fun blockEntityVisible(position: BlockPosition, camera: Vec3d) = distance2(position, camera) < BLOCK_ENTITY_DISTANCE * BLOCK_ENTITY_DISTANCE

    /** Whether the block's render shape is model; air and invisible blocks draw no overlay. */
    fun model(block: ResourceLocation) = block !in INVISIBLE

    /** The block translucency flag of a block state's model. */
    fun translucent(state: BlockState): Boolean = (state.model ?: state.block.model)?.translucent == true

    fun texture(stage: Int, oit: Boolean, translucent: Boolean): ResourceLocation = minecraft("textures/block/destroy_${if (oit && translucent) "oit_" else ""}stage_$stage.png")

    enum class Phase { SOLID, BREAKING_OVERLAY, OIT_TRANSLUCENT }

    /** How an overlay draws: classic draws use the multiply blend with depth bias, OIT subpasses use neither; upload sorting only without OIT. */
    data class Overlay(val texture: ResourceLocation, val phase: Phase, val classic: Boolean, val sorted: Boolean)

    fun overlay(stage: Int, oit: Boolean, translucent: Boolean) = Overlay(
        texture(stage, oit, translucent),
        if (!translucent) Phase.SOLID else if (oit) Phase.OIT_TRANSLUCENT else Phase.BREAKING_OVERLAY,
        !(oit && translucent),
        !oit,
    )

    /** The cardinal direction nearest to a reference-space normal: first strict maximum in down, up, north, south, west, east, else north. */
    fun direction(x: Float, y: Float, z: Float): Directions {
        var best = Directions.NORTH
        var score = Float.NEGATIVE_INFINITY
        for (direction in ORDER) {
            val vector = direction.vector
            val dot = x * vector.x + y * vector.y + z * vector.z
            if (dot > score) {
                score = dot
                best = direction
            }
        }
        return best
    }

    /** Sheeted decal texture coordinates (scale 1) of reference-space position [x], [y], [z] on a face nearest to [direction]. */
    fun uv(direction: Directions, x: Float, y: Float, z: Float): Pair<Float, Float> = when (direction) {
        Directions.DOWN -> Pair(x, -z)
        Directions.UP -> Pair(x, z)
        Directions.NORTH -> Pair(-x, -y)
        Directions.SOUTH -> Pair(x, -y)
        Directions.WEST -> Pair(-z, -y)
        Directions.EAST -> Pair(z, -y)
    }

    /** Reverses a CCW block-entity quad (ModelCube winding) to CW block-model winding so outward normals and face culling align. */
    fun flipQuad(positions: FloatArray) = floatArrayOf(
        positions[0], positions[1], positions[2],
        positions[9], positions[10], positions[11],
        positions[6], positions[7], positions[8],
        positions[3], positions[4], positions[5],
    )

    /** Bakes quad order: farthest from the origin first when [enabled], else emission order. Equal distances keep emission order. */
    fun order(centres: FloatArray, enabled: Boolean): IntArray {
        val count = centres.size / 3
        if (!enabled) return IntArray(count) { it }
        val keys = FloatArray(count) {
            val x = centres[it * 3]; val y = centres[it * 3 + 1]; val z = centres[it * 3 + 2]
            x * x + y * y + z * z
        }
        return (0 until count).sortedByDescending { keys[it] }.toIntArray()
    }

    /** Decal coordinates of a quad given as four block-space corners; the outward normal follows the block model winding. */
    fun quad(positions: FloatArray, offset: Vec3f = Vec3f.EMPTY): FloatArray {
        val ax = positions[3] - positions[0]; val ay = positions[4] - positions[1]; val az = positions[5] - positions[2]
        val bx = positions[6] - positions[0]; val by = positions[7] - positions[1]; val bz = positions[8] - positions[2]
        val direction = direction(by * az - bz * ay, bz * ax - bx * az, bx * ay - by * ax)
        val uvs = FloatArray(8)
        for (vertex in 0 until 4) {
            val (u, v) = uv(direction, positions[vertex * 3] + offset.x, positions[vertex * 3 + 1] + offset.y, positions[vertex * 3 + 2] + offset.z)
            uvs[vertex * 2] = u
            uvs[vertex * 2 + 1] = v
        }
        return uvs
    }
}
