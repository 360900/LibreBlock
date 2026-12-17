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

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.junit.jupiter.api.Test
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.chunk.breaking.BreakingOverlayLogic.Overlay
import org.libreblock.gui.rendering.chunk.breaking.BreakingOverlayLogic.Phase
import org.libreblock.gui.rendering.models.util.CuboidUtil
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.gui.rendering.system.base.texture.loader.MemoryLoader
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Test vectors of spec `rendering/block-breaking-outline`, section "Block breaking overlay rendering". */
class BreakingOverlayLogicTest {

    @Test
    fun `block model distance cap`() {
        val camera = Vec3d(0.5, 64.5, 0.5)
        assertTrue(BreakingOverlayLogic.extracted(BlockPosition(32, 64, 0), camera))
        assertFalse(BreakingOverlayLogic.extracted(BlockPosition(33, 64, 0), camera))
    }

    @Test
    fun `block entity crumbling uses its view distance`() {
        val camera = Vec3d(0.5, 64.5, 0.5)
        assertFalse(BreakingOverlayLogic.extracted(BlockPosition(40, 64, 0), camera))
        assertTrue(BreakingOverlayLogic.blockEntityVisible(BlockPosition(40, 64, 0), camera))
        assertFalse(BreakingOverlayLogic.blockEntityVisible(BlockPosition(64, 64, 0), camera))
    }

    @Test
    fun `invisible blocks draw no overlay`() {
        assertFalse(BreakingOverlayLogic.model(minecraft("air")))
        assertFalse(BreakingOverlayLogic.model(minecraft("barrier")))
        assertFalse(BreakingOverlayLogic.model(minecraft("light")))
        assertFalse(BreakingOverlayLogic.model(minecraft("water")))
        assertFalse(BreakingOverlayLogic.model(minecraft("bubble_column")))
        assertFalse(BreakingOverlayLogic.model(minecraft("moving_piston")))
        assertFalse(BreakingOverlayLogic.model(minecraft("end_portal")))
        assertFalse(BreakingOverlayLogic.model(minecraft("end_gateway")))
        assertTrue(BreakingOverlayLogic.model(minecraft("stone")))
    }

    @Test
    fun `sheeted decal uv`() {
        fun uv(direction: Directions) = BreakingOverlayLogic.uv(BreakingOverlayLogic.direction(direction.vector.x.toFloat(), direction.vector.y.toFloat(), direction.vector.z.toFloat()), 0.25f, 0.75f, 0.5f)
        assertEquals(Pair(0.25f, 0.5f), uv(Directions.UP))
        assertEquals(Pair(0.25f, -0.5f), uv(Directions.DOWN))
        assertEquals(Pair(0.25f, -0.75f), uv(Directions.SOUTH))
        assertEquals(Pair(-0.25f, -0.75f), uv(Directions.NORTH))
        assertEquals(Pair(-0.5f, -0.75f), uv(Directions.WEST))
        assertEquals(Pair(0.5f, -0.75f), uv(Directions.EAST))
    }

    @Test
    fun `nearest direction`() {
        assertEquals(Directions.UP, BreakingOverlayLogic.direction(0.7071f, 0.7071f, 0.0f))
        assertEquals(Directions.DOWN, BreakingOverlayLogic.direction(0.0f, 0.0f, 0.0f))
        assertEquals(Directions.NORTH, BreakingOverlayLogic.direction(Float.NaN, 0.0f, 0.0f))
    }

    @Test
    fun `quad normals follow the block model winding`() {
        for (direction in Directions.VALUES) {
            val positions = CuboidUtil.positions(direction, Vec3f(0.0f), Vec3f(1.0f))
            val uvs = BreakingOverlayLogic.quad(positions)
            for (vertex in 0 until 4) {
                val expected = BreakingOverlayLogic.uv(direction, positions[vertex * 3], positions[vertex * 3 + 1], positions[vertex * 3 + 2])
                assertEquals(expected, Pair(uvs[vertex * 2], uvs[vertex * 2 + 1]), "$direction")
            }
        }
    }

    @Test
    fun `decal uvs include the random block offset`() {
        val offset = Vec3f(0.25f, -0.5f, 0.75f)
        val positions = CuboidUtil.positions(Directions.UP, Vec3f.EMPTY, Vec3f.ONE)
        val uvs = BreakingOverlayLogic.quad(positions, offset)
        for (vertex in 0 until 4) assertEquals(BreakingOverlayLogic.uv(Directions.UP, positions[vertex * 3] + offset.x, positions[vertex * 3 + 1] + offset.y, positions[vertex * 3 + 2] + offset.z), Pair(uvs[vertex * 2], uvs[vertex * 2 + 1]))
    }

    @Test
    fun `flipped block entity quads match block model winding`() {
        val cube = org.libreblock.gui.rendering.chunk.entities.model.ModelCube(minecraft("entity/chest/normal"), de.bixilon.kmath.vec.vec2.i.Vec2i(64, 64), de.bixilon.kmath.vec.vec2.i.Vec2i(0, 0), Vec3f(0.0f), Vec3f(16.0f))
        for (quad in cube.quads()) {
            val scaled = FloatArray(12) { quad.positions[it] / 16.0f }
            val flipped = BreakingOverlayLogic.flipQuad(scaled)
            val uvs = BreakingOverlayLogic.quad(flipped)
            for (vertex in 0 until 4) {
                val expected = BreakingOverlayLogic.uv(quad.direction, flipped[vertex * 3], flipped[vertex * 3 + 1], flipped[vertex * 3 + 2])
                assertEquals(expected, Pair(uvs[vertex * 2], uvs[vertex * 2 + 1]), "${quad.direction}")
            }
        }
    }

    @Test
    fun `stage textures, phases and pipelines`() {
        assertEquals(Overlay(minecraft("textures/block/destroy_oit_stage_4.png"), Phase.OIT_TRANSLUCENT, false, false), BreakingOverlayLogic.overlay(4, true, true))
        assertEquals(Overlay(minecraft("textures/block/destroy_stage_4.png"), Phase.SOLID, true, false), BreakingOverlayLogic.overlay(4, true, false))
        assertEquals(Overlay(minecraft("textures/block/destroy_stage_4.png"), Phase.BREAKING_OVERLAY, true, true), BreakingOverlayLogic.overlay(4, false, true))
        assertEquals(1.0f, BreakingOverlayLogic.DEPTH_BIAS_SLOPE)
        assertEquals(10.0f, BreakingOverlayLogic.DEPTH_BIAS_CONSTANT)
        assertEquals(0.1f, BreakingOverlayLogic.ALPHA_CUTOUT)
        assertEquals(minecraft("textures/block/destroy_stage_0.png"), BreakingOverlayLogic.texture(0, false, true))
        assertEquals(minecraft("textures/block/destroy_stage_9.png"), BreakingOverlayLogic.texture(9, false, false))
    }

    @Test
    fun `classic crumbling sorts quads farthest from origin first and OIT keeps emission order`() {
        val centres = floatArrayOf(1.0f, 0.0f, 0.0f, 4.0f, 0.0f, 0.0f, 2.0f, 0.0f, 0.0f)
        assertTrue(BreakingOverlayLogic.order(centres, true).contentEquals(intArrayOf(1, 2, 0)))
        assertTrue(BreakingOverlayLogic.order(centres, false).contentEquals(intArrayOf(0, 1, 2)))
    }

    /** rendering/terrain rules 107 and 110: only translucent blocks take the OIT stage textures, and only with improved transparency */
    @Test
    fun `break animation picks the OIT stage textures for translucent blocks`() {
        val buffer = RGBA8Buffer(Vec2i(1, 1))
        val animation = BreakAnimation(Array(10) { Texture(MemoryLoader { buffer }) }, Array(10) { Texture(MemoryLoader { buffer }) })
        assertSame(animation.transparency[4], animation[4, true, true])
        assertSame(animation.frames[4], animation[4, true, false])
        assertSame(animation.frames[4], animation[4, false, true])
        assertSame(animation.frames[9], animation[9])
        assertNull(animation[10, true, true])
    }
}
