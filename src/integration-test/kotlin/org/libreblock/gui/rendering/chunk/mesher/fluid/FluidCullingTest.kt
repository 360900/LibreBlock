/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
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

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.fluid.FluidStates.fluidContent
import org.libreblock.data.world.positions.BlockPosition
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
import org.libreblock.gui.rendering.chunk.mesher.fluid.FluidGeometry.Sprite
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["mesher"], dependsOnGroups = ["block", "fluid"])
class FluidCullingTest {

    data class Quad(val direction: Directions, val sprite: Sprite, val positions: List<Float>, val uv: List<Float>, val back: Boolean) {
        fun y(vertex: Int) = positions[vertex * 3 + 1]
    }

    private fun mesh(blocks: Map<BlockPosition, BlockState>, flow: Vec3d = Vec3d.EMPTY): List<Quad> {
        val quads = ArrayList<Quad>()
        val state = blocks[ORIGIN]!!
        FluidGeometry().mesh(state, state.fluidContent, state.block.identifier.path != "lava", blocks.lookup(), 3, 5, { flow }) { direction, sprite, positions, uv, back ->
            quads += Quad(direction, sprite, positions.toList(), uv.toList(), back)
        }
        return quads
    }

    private operator fun List<Quad>.get(direction: Directions) = firstOrNull { it.direction == direction }

    private fun floor(state: BlockState = STONE) = mapOf(DOWN to state)

    fun `source on stone with air around`() {
        val quads = mesh(mapOf(ORIGIN to WATER) + floor())
        val top = quads[Directions.UP]!!
        for (vertex in 0 until 4) assertEquals(top.y(vertex), 0.7397408f, 1.0E-7f)
        assertEquals(quads[Directions.NORTH]!!.y(0), 0.7397408f, 1.0E-7f)
        assertNull(quads[Directions.DOWN])
    }

    fun `source surrounded by stone`() {
        val quads = mesh(mapOf(ORIGIN to WATER) + sides(STONE) + floor())
        assertEquals(quads.map { it.direction }, listOf(Directions.UP))
        assertEquals(quads[0].y(0), 0.8878889f, 1.0E-7f)
    }

    fun `stone above does not hide a lower top`() {
        val quads = mesh(mapOf(ORIGIN to WATER, UP to STONE) + sides(STONE) + floor())
        assertEquals(quads[Directions.UP]!!.y(0), 0.8878889f, 1.0E-7f)
    }

    fun `water above with air east`() {
        val quads = mesh(mapOf(ORIGIN to WATER, UP to WATER, NORTH to STONE, SOUTH to STONE, WEST to STONE) + floor())
        assertEquals(quads.map { it.direction }, listOf(Directions.EAST))
        assertEquals(quads[0].y(0), 1.0f)
        assertEquals(quads[0].y(1), 1.0f)
        assertEquals(quads[0].uv[1], 0.0f)
    }

    fun `stone above a full height column`() {
        val blocks = mapOf(ORIGIN to WATER, UP to STONE) + sides(WATER) + listOf(NORTH, SOUTH, WEST, EAST).associate { BlockPosition(it.x, 1, it.z) to WATER } + floor()
        assertTrue(mesh(blocks).isEmpty())
    }

    fun `waterlogged bottom slab`() {
        val quads = mesh(mapOf(ORIGIN to state("oak_slab", "type" to "bottom", "waterlogged" to true)))
        assertEquals(quads.map { it.direction }, listOf(Directions.UP, Directions.NORTH, Directions.EAST, Directions.SOUTH, Directions.WEST))
        assertEquals(quads[Directions.NORTH]!!.y(2), 0.0f)
    }

    fun `waterlogged top slab`() {
        val quads = mesh(mapOf(ORIGIN to state("oak_slab", "type" to "top", "waterlogged" to true)))
        assertEquals(quads.map { it.direction }, listOf(Directions.UP, Directions.DOWN, Directions.NORTH, Directions.EAST, Directions.SOUTH, Directions.WEST))
        assertEquals(quads[Directions.DOWN]!!.y(0), 0.001f)
        assertEquals(quads[Directions.NORTH]!!.y(2), 0.001f)
    }

    fun `overlay next to glass and leaves`() {
        for (neighbour in listOf(state("glass"), state("oak_leaves", "waterlogged" to false))) {
            val north = mesh(mapOf(ORIGIN to WATER, NORTH to neighbour) + floor())[Directions.NORTH]!!
            assertEquals(north.sprite, Sprite.OVERLAY)
            assertFalse(north.back)
        }
    }

    fun `overlay blocks`() {
        assertTrue(FluidCulling.overlay(state("blue_ice")))
        assertTrue(FluidCulling.overlay(state("glass")))
        assertTrue(FluidCulling.overlay(state("oak_leaves")))
        assertFalse(FluidCulling.overlay(state("packed_ice")))
        assertFalse(FluidCulling.overlay(state("glass_pane")))
        assertFalse(FluidCulling.overlay(state("barrier")))
    }

    fun `flowing sprite next to a glass pane`() {
        val north = mesh(mapOf(ORIGIN to WATER, NORTH to state("glass_pane", "waterlogged" to false)) + floor())[Directions.NORTH]!!
        assertEquals(north.sprite, Sprite.FLOWING)
        assertTrue(north.back)
    }

    fun `lava next to glass`() {
        val north = mesh(mapOf(ORIGIN to state("lava", "level" to 0), NORTH to state("glass")) + floor())[Directions.NORTH]!!
        assertEquals(north.sprite, Sprite.FLOWING)
        assertTrue(north.back)
    }

    private fun layerAbove(corner: BlockState): Map<BlockPosition, BlockState> {
        val layer = HashMap<BlockPosition, BlockState>()
        for (x in -1..1) for (z in -1..1) layer[BlockPosition(x, 1, z)] = if (x == 0 && z == 0) STONE else WATER
        layer[BlockPosition(1, 1, 1)] = corner
        return layer
    }

    fun `no top back face below water and stone`() {
        val top = mesh(mapOf(ORIGIN to WATER) + layerAbove(WATER) + sides(STONE) + floor())[Directions.UP]!!
        assertFalse(top.back)
    }

    fun `top back face below glass`() {
        val layer = HashMap<BlockPosition, BlockState>()
        for (x in -1..1) for (z in -1..1) layer[BlockPosition(x, 1, z)] = STONE
        layer[BlockPosition(1, 1, 1)] = state("glass")
        val top = mesh(mapOf(ORIGIN to WATER) + layer + sides(STONE) + floor())[Directions.UP]!!
        assertTrue(top.back)
    }

    fun `side emission order`() {
        val quads = mesh(mapOf(ORIGIN to WATER, UP to WATER) + floor())
        assertEquals(quads.map { it.direction }, listOf(Directions.NORTH, Directions.EAST, Directions.SOUTH, Directions.WEST))
        assertTrue(quads.all { it.back })
    }

    fun `side vertex positions`() {
        val quads = mesh(mapOf(ORIGIN to WATER, UP to WATER) + floor())
        val near = (5 + 0.001f) - 5
        val far = ((5 + 1.0f) - 0.001f) - 5
        val left = (3 + 0.001f) - 3
        val right = ((3 + 1.0f) - 0.001f) - 3
        assertEquals(quads[Directions.NORTH]!!.positions, listOf(0.0f, 1.0f, near, 1.0f, 1.0f, near, 1.0f, 0.0f, near, 0.0f, 0.0f, near))
        assertEquals(quads[Directions.EAST]!!.positions, listOf(right, 1.0f, 0.0f, right, 1.0f, 1.0f, right, 0.0f, 1.0f, right, 0.0f, 0.0f))
        assertEquals(quads[Directions.SOUTH]!!.positions, listOf(1.0f, 1.0f, far, 0.0f, 1.0f, far, 0.0f, 0.0f, far, 1.0f, 0.0f, far))
        assertEquals(quads[Directions.WEST]!!.positions, listOf(left, 1.0f, 1.0f, left, 1.0f, 0.0f, left, 0.0f, 0.0f, left, 0.0f, 1.0f))
    }

    fun `top and bottom vertices`() {
        val quads = mesh(mapOf(ORIGIN to WATER) + sides(STONE))
        val top = quads[Directions.UP]!!
        val bottom = quads[Directions.DOWN]!!
        assertEquals(top.positions.filterIndexed { index, _ -> index % 3 != 1 }, listOf(0.0f, 0.0f, 0.0f, 1.0f, 1.0f, 1.0f, 1.0f, 0.0f))
        assertEquals(top.uv, listOf(0.0f, 0.0f, 0.0f, 1.0f, 1.0f, 1.0f, 1.0f, 0.0f))
        assertEquals(top.sprite, Sprite.STILL)
        assertEquals(bottom.positions, listOf(0.0f, 0.001f, 0.0f, 1.0f, 0.001f, 0.0f, 1.0f, 0.001f, 1.0f, 0.0f, 0.001f, 1.0f))
        assertEquals(bottom.uv, listOf(0.0f, 0.0f, 1.0f, 0.0f, 1.0f, 1.0f, 0.0f, 1.0f))
        assertFalse(bottom.back)
    }

    fun `flowing top sprite`() {
        val top = mesh(mapOf(ORIGIN to WATER) + sides(STONE) + floor(), Vec3d(1.0, 0.0, 0.0))[Directions.UP]!!
        assertEquals(top.sprite, Sprite.FLOWING)
        assertEquals(top.uv, listOf(0.75f, 0.25f, 0.25f, 0.25f, 0.25f, 0.75f, 0.75f, 0.75f))
    }

    fun `falling flow keeps the still sprite`() {
        val top = mesh(mapOf(ORIGIN to WATER) + sides(STONE) + floor(), Vec3d(0.0, -1.0, 0.0))[Directions.UP]!!
        assertEquals(top.sprite, Sprite.STILL)
    }

    fun `all faces occluded after height computation is not meshed`() {
        val blocks = mapOf(ORIGIN to WATER, UP to STONE) + sides(WATER) + listOf(NORTH, SOUTH, WEST, EAST).associate { BlockPosition(it.x, 1, it.z) to WATER } + floor()
        val state = blocks[ORIGIN]!!
        assertFalse(FluidGeometry().mesh(state, state.fluidContent, true, blocks.lookup(), 0, 0, { Vec3d.EMPTY }) { _, _, _, _, _ -> })
    }

    fun `fully hidden fluid`() {
        val blocks = mapOf(ORIGIN to WATER, UP to WATER, DOWN to WATER) + sides(WATER)
        assertTrue(mesh(blocks).isEmpty())
        val state = blocks[ORIGIN]!!
        assertFalse(FluidGeometry().mesh(state, state.fluidContent, true, blocks.lookup(), 0, 0, { throw AssertionError("flow queried") }) { _, _, _, _, _ -> })
    }
}
