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

package org.libreblock.gui.rendering.chunk.mesher.fluid

import de.bixilon.kmath.vec.vec3.d.MVec3d
import org.libreblock.data.Axes
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.dimension.CardinalLight
import org.libreblock.data.registries.fluid.FluidFlow
import org.libreblock.data.registries.fluid.FluidStates.fluidContent
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.chunk.mesher.fluid.FluidCornerHeightUtil.isLegacySolid
import org.libreblock.gui.rendering.chunk.mesher.fluid.FluidCornerHeightUtilTest.Companion.DOWN
import org.libreblock.gui.rendering.chunk.mesher.fluid.FluidCornerHeightUtilTest.Companion.EAST
import org.libreblock.gui.rendering.chunk.mesher.fluid.FluidCornerHeightUtilTest.Companion.NORTH
import org.libreblock.gui.rendering.chunk.mesher.fluid.FluidCornerHeightUtilTest.Companion.ORIGIN
import org.libreblock.gui.rendering.chunk.mesher.fluid.FluidCornerHeightUtilTest.Companion.SOUTH
import org.libreblock.gui.rendering.chunk.mesher.fluid.FluidCornerHeightUtilTest.Companion.STONE
import org.libreblock.gui.rendering.chunk.mesher.fluid.FluidCornerHeightUtilTest.Companion.UP
import org.libreblock.gui.rendering.chunk.mesher.fluid.FluidCornerHeightUtilTest.Companion.WATER
import org.libreblock.gui.rendering.chunk.mesher.fluid.FluidCornerHeightUtilTest.Companion.WEST
import org.libreblock.gui.rendering.chunk.mesher.fluid.FluidCornerHeightUtilTest.Companion.lookup
import org.libreblock.gui.rendering.chunk.mesher.fluid.FluidCornerHeightUtilTest.Companion.sides
import org.libreblock.gui.rendering.chunk.mesher.fluid.FluidCornerHeightUtilTest.Companion.state
import org.libreblock.gui.rendering.chunk.mesher.fluid.FluidCornerHeightUtilTest.Companion.water
import org.libreblock.gui.rendering.chunk.mesher.fluid.FluidGeometry.Sprite
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** Fluid test vectors of rendering/terrain (Fluids, rules 62 to 77) for the water block at the origin */
@Test(groups = ["mesher"], dependsOnGroups = ["block", "fluid"])
class TerrainFluidTest {
    private class Quad(val direction: Directions, val sprite: Sprite, val positions: List<Float>, val uv: List<Float>, val back: Boolean)

    private fun mesh(blocks: Map<BlockPosition, BlockState>): List<Quad> {
        val quads = ArrayList<Quad>()
        val state = blocks[ORIGIN]!!
        val flow = MVec3d()
        FluidGeometry().mesh(state, state.fluidContent, true, blocks.lookup(), 0, 0, { FluidFlow.flow(state.fluidContent, blocks.lookup(), { false }, flow); flow.unsafe }) { direction, sprite, positions, uv, back ->
            quads += Quad(direction, sprite, positions.toList(), uv.toList(), back)
        }
        return quads
    }

    private fun corners(blocks: Map<BlockPosition, BlockState>) = FloatArray(4).apply { FluidCornerHeightUtil.updateCornerHeights(blocks.lookup(), WATER.fluidContent, this) }

    private fun assertCorners(blocks: Map<BlockPosition, BlockState>, vararg expected: Float) {
        val corners = corners(blocks)
        for ((index, value) in expected.withIndex()) assertEquals(corners[index], value, 0.0000005f, "corner $index")
    }

    private operator fun List<Quad>.get(direction: Directions) = firstOrNull { it.direction == direction }

    fun `lone source on a floor`() {
        val blocks = mapOf(ORIGIN to WATER, DOWN to STONE)
        assertCorners(blocks, 0.7407407f, 0.7407407f, 0.7407407f, 0.7407407f)
        assertEquals(mesh(blocks)[Directions.UP]!!.positions[1], 0.7397407f, 0.0000005f)
    }

    fun `source between stone`() {
        val blocks = mapOf(ORIGIN to WATER) + sides(STONE)
        assertCorners(blocks, 0.8888889f, 0.8888889f, 0.8888889f, 0.8888889f)
        assertEquals(mesh(blocks)[Directions.UP]!!.positions[1], 0.8878889f, 0.0000005f)
    }

    fun `north-east corner beside a north source`() {
        assertEquals(corners(mapOf(ORIGIN to WATER, NORTH to WATER))[FluidCornerHeightUtil.NE], 0.8080808f, 0.0000005f)
    }

    fun `level 1 water`() {
        assertCorners(mapOf(ORIGIN to water(7)), 0.0370370f, 0.0370370f, 0.0370370f, 0.0370370f)
    }

    fun `north neighbour with water above`() {
        val corners = corners(mapOf(ORIGIN to WATER, NORTH to WATER, BlockPosition(0, 1, -1) to WATER))
        assertEquals(corners[FluidCornerHeightUtil.NW], 1.0f)
        assertEquals(corners[FluidCornerHeightUtil.NE], 1.0f)
    }

    fun `water above keeps unlowered sides`() {
        val blocks = mapOf(ORIGIN to WATER, UP to WATER)
        assertCorners(blocks, 1.0f, 1.0f, 1.0f, 1.0f)
        val quads = mesh(blocks)
        assertNull(quads[Directions.UP])
        val east = quads[Directions.EAST]!!
        assertEquals(east.positions[1], 1.0f)
        assertEquals(east.uv[1], 0.0f)
    }

    fun `top drawn lowers full corners`() {
        val blocks = mapOf(ORIGIN to WATER, NORTH to WATER, BlockPosition(0, 1, -1) to WATER, SOUTH to WATER, BlockPosition(0, 1, 1) to WATER)
        val east = mesh(blocks)[Directions.EAST]!!
        assertEquals(east.positions[1], 0.999f, 0.000001f)
        assertEquals(east.uv[1], 0.0005f, 0.000001f)
    }

    fun `flow towards east`() {
        val blocks = mapOf(ORIGIN to water(1), WEST to WATER, DOWN to STONE, BlockPosition(-1, -1, 0) to STONE, BlockPosition(1, -1, 0) to STONE)
        val flow = MVec3d()
        FluidFlow.flow(water(1).fluidContent, blocks.lookup(), { false }, flow)
        assertEquals(listOf(flow.x, flow.y, flow.z), listOf(1.0, 0.0, 0.0))
        val top = mesh(blocks)[Directions.UP]!!
        assertEquals(top.sprite, Sprite.FLOWING)
        val expected = listOf(0.75f, 0.25f, 0.25f, 0.25f, 0.25f, 0.75f, 0.75f, 0.75f)
        for (index in expected.indices) assertEquals(top.uv[index], expected[index], 0.0001f)
    }

    fun `lone source is still`() {
        assertEquals(mesh(mapOf(ORIGIN to WATER))[Directions.UP]!!.sprite, Sprite.STILL)
    }

    fun brightness() {
        assertEquals(listOf(Directions.UP, Directions.DOWN, Directions.NORTH, Directions.WEST).map { FluidGeometry.brightness(CardinalLight.DEFAULT, it) }, listOf(255, 128, 204, 153))
        assertEquals(FluidGeometry.brightness(CardinalLight.NETHER, Directions.UP), 230)
    }

    fun `overlay beside glass`() {
        val quads = mesh(mapOf(ORIGIN to WATER, EAST to state("glass")))
        val east = quads[Directions.EAST]!!
        assertEquals(east.sprite, Sprite.OVERLAY)
        assertFalse(east.back)
        assertTrue(quads[Directions.WEST]!!.back)
    }

    fun `sides are drawn north, east, south, west, each with its back`() {
        val quads = mesh(mapOf(ORIGIN to WATER)).filter { it.direction.axis != Axes.Y }
        assertEquals(quads.map { it.direction to it.back }, listOf(Directions.NORTH, Directions.EAST, Directions.SOUTH, Directions.WEST).map { it to true })
    }

    fun `a dry sign is skipped in the corner average`() {
        val blocks = mapOf(ORIGIN to WATER, NORTH to WATER, BlockPosition(1, 0, -1) to WATER)
        assertEquals(corners(blocks + (EAST to state("oak_sign")))[FluidCornerHeightUtil.NE], 0.8888889f, 0.0000005f)
        assertEquals(corners(blocks)[FluidCornerHeightUtil.NE], 0.8602151f, 0.0000005f)
    }

    fun `a waterlogged sign is a water source`() {
        for (sign in SIGNS) {
            val wet = state(sign, "waterlogged" to true)
            assertNull(mesh(mapOf(ORIGIN to WATER, EAST to wet))[Directions.EAST], sign)
            assertNull(mesh(mapOf(ORIGIN to wet, EAST to WATER))[Directions.EAST], sign)
            assertEquals(mapOf(ORIGIN to wet).lookup().let { FluidCornerHeightUtil.height(it, 0, 0, WATER.fluidContent) }, 0.8888889f, 0.0000005f)
            assertEquals(mapOf(ORIGIN to wet, UP to WATER).lookup().let { FluidCornerHeightUtil.height(it, 0, 0, WATER.fluidContent) }, 1.0f)
        }
    }

    fun `no part of a sign hides a fluid`() {
        for (sign in SIGNS) for (waterlogged in listOf(false, true)) {
            val state = state(sign, "waterlogged" to waterlogged)
            for (direction in Directions.VALUES) {
                assertFalse(FluidCulling.occludes(direction, 1.0f, state), "$state $direction")
                assertFalse(FluidCulling.selfOccludes(state, direction), "$state $direction")
            }
        }
    }

    fun `lava and a waterlogged sign both draw their side`() {
        val lava = state("lava")
        for (sign in SIGNS) {
            val wet = state(sign, "waterlogged" to true)
            assertEquals(FluidCornerHeightUtil.height(mapOf(ORIGIN to wet).lookup(), 0, 0, lava.fluidContent), -1.0f, sign)
            assertNotNull(mesh(mapOf(ORIGIN to lava, EAST to wet))[Directions.EAST], sign)
            assertNotNull(mesh(mapOf(ORIGIN to wet, EAST to lava))[Directions.EAST], sign)
        }
    }

    fun `a dry sign blocks the look below in the flow`() {
        fun flow(vararg east: Pair<BlockPosition, BlockState>): Double {
            val flow = MVec3d()
            FluidFlow.flow(water(1).fluidContent, mapOf(ORIGIN to water(1), BlockPosition(1, -1, 0) to WATER, *east).lookup(), { it.isLegacySolid() }, flow)
            return flow.x
        }
        assertTrue(flow() > 0.0)
        for (sign in SIGNS) assertEquals(flow(EAST to state(sign)), 0.0, sign)
    }

    private companion object {
        val SIGNS = listOf("oak_sign", "oak_wall_sign", "oak_hanging_sign", "oak_wall_hanging_sign")
    }
}
