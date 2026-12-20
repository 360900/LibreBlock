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

package org.libreblock.data.registries.blocks.flags

import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.libreblock.assets.IntegratedAssets
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.blocks.shapes.BlockShapes
import org.libreblock.data.registries.blocks.shapes.MovingPiston
import org.libreblock.data.registries.blocks.shapes.ShapeContext
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.materials.PushReactions
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.Tag
import org.libreblock.tags.TagList
import org.libreblock.tags.TagManager
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Test vectors of spec `block/state-flags`. */
class BlockFlagsTest {
    companion object {
        @JvmStatic
        @BeforeAll
        fun assets() {
            if (!IntegratedAssets.DEFAULT.loaded) IntegratedAssets.DEFAULT.load()
        }

        private val EMPTY = FluidContent.EMPTY
        private val WATER = FluidContent.WATER_SOURCE
    }

    private fun state(name: String, vararg properties: Pair<String, Any>, lid: Double = 0.0, moving: MovingPiston? = null, closed: Boolean = lid <= 0.0) =
        BlockFlags.state(minecraft(name), mapOf(*properties), lid, moving, closed)!!

    private fun rect(x1: Int, y1: Int, x2: Int, y2: Int) = listOf(x1 / 16.0, y1 / 16.0, x2 / 16.0, y2 / 16.0)

    private fun face(vararg rectangles: List<Double>) = FaceShape(rectangles.map { FaceShape.Rect(it[0], it[1], it[2], it[3]) })

    private fun assertFace(actual: FaceShape, expected: FaceShape) {
        assertTrue(expected.covers(actual) && actual.covers(expected), "Expected $expected, got $actual")
    }

    private fun assertAllFull(state: StateFlags) {
        val full = face(rect(0, 0, 16, 16))
        assertFaces(state, down = full, up = full, north = full, south = full, west = full, east = full)
    }

    private fun assertFaces(state: StateFlags, down: FaceShape = FaceShape.EMPTY, up: FaceShape = FaceShape.EMPTY, north: FaceShape = FaceShape.EMPTY, south: FaceShape = FaceShape.EMPTY, west: FaceShape = FaceShape.EMPTY, east: FaceShape = FaceShape.EMPTY) {
        assertFace(state.face(Directions.DOWN.ordinal), down)
        assertFace(state.face(Directions.UP.ordinal), up)
        assertFace(state.face(Directions.NORTH.ordinal), north)
        assertFace(state.face(Directions.SOUTH.ordinal), south)
        assertFace(state.face(Directions.WEST.ordinal), west)
        assertFace(state.face(Directions.EAST.ordinal), east)
    }

    private fun assertFlags(state: StateFlags, solid: Boolean, damp: Int, sky: Boolean, conductor: Boolean, suffocates: Boolean, view: StateFlags.View, full: Boolean, fluid: FluidContent, lightShape: Boolean) {
        assertEquals(solid, state.solid, "solid")
        assertEquals(damp, state.damp, "damp")
        assertEquals(sky, state.sky, "sky")
        assertEquals(conductor, state.conductor, "conductor")
        assertEquals(suffocates, state.suffocates, "suffocates")
        assertEquals(view, state.view, "view")
        assertEquals(full, state.full, "full")
        assertEquals(fluid, state.fluid, "fluid")
        assertEquals(lightShape, state.lightShape, "light shape")
    }

    @Test
    fun `every block has a rule`() {
        assertEquals(1311, BlockFlags.blocks.size)
        for ((identifier, data) in BlockFlags.blocks) {
            assertTrue(BlockShapes[identifier] != null, "Missing shapes for $identifier")
            assertEquals(data.rule, StateFlags.Rule.of(data.rule.id))
        }
    }

    @Test
    fun `air`() = state("air").let {
        assertFlags(it, false, 0, true, false, false, StateFlags.View.NONE, false, EMPTY, false)
        assertFaces(it)
    }

    @Test
    fun `stone`() = state("stone").let {
        assertFlags(it, true, 15, false, true, true, StateFlags.View.YES, true, EMPTY, false)
        assertFaces(it, face(rect(0, 0, 16, 16)), face(rect(0, 0, 16, 16)), face(rect(0, 0, 16, 16)), face(rect(0, 0, 16, 16)), face(rect(0, 0, 16, 16)), face(rect(0, 0, 16, 16)))
    }

    @Test
    fun `tnt`() = state("tnt", "unstable" to false).let {
        assertFlags(it, true, 15, false, false, true, StateFlags.View.YES, true, EMPTY, false)
        assertAllFull(it)
    }

    @Test
    fun `soul sand`() = state("soul_sand").let {
        assertFlags(it, true, 15, false, true, true, StateFlags.View.YES, false, EMPTY, false)
        assertAllFull(it)
    }

    @Test
    fun `wheat`() = state("wheat", "age" to 3).let {
        assertFlags(it, false, 0, true, false, false, StateFlags.View.NONE, false, EMPTY, false)
        assertFaces(it)
    }

    @Test
    fun `oak wall sign dry`() = state("oak_wall_sign").let {
        assertFlags(it, false, 0, true, false, false, StateFlags.View.NONE, false, EMPTY, false)
        assertFaces(it)
    }

    @Test
    fun `oak wall sign wet`() = state("oak_wall_sign", "waterlogged" to true).let {
        assertFlags(it, false, 1, false, false, false, StateFlags.View.NONE, false, WATER, false)
        assertFaces(it)
    }

    @Test
    fun `kelp plant`() = state("kelp_plant").let {
        assertFlags(it, false, 1, false, false, false, StateFlags.View.NONE, false, WATER, false)
        assertFaces(it)
    }

    @Test
    fun `cobweb`() = state("cobweb").let {
        assertFlags(it, false, 1, false, false, false, StateFlags.View.NONE, false, EMPTY, false)
        assertFaces(it)
    }

    @Test
    fun `honey block`() = state("honey_block").let {
        assertFlags(it, false, 1, false, false, false, StateFlags.View.NONE, false, EMPTY, false)
        assertFaces(it)
    }

    @Test
    fun `water levels`() {
        assertFlags(state("water", "level" to 0), false, 1, false, false, false, StateFlags.View.NONE, false, WATER, false)
        assertFlags(state("water", "level" to 3), false, 1, false, false, false, StateFlags.View.NONE, false, FluidContent(FluidKind.WATER, false, 5, false), false)
        assertFlags(state("water", "level" to 8), false, 1, false, false, false, StateFlags.View.NONE, false, FluidContent(FluidKind.WATER, false, 8, true), false)
        assertFlags(state("lava", "level" to 15), false, 1, false, false, false, StateFlags.View.NONE, false, FluidContent(FluidKind.LAVA, false, 8, true), false)
        for (block in listOf(state("water", "level" to 0), state("water", "level" to 3), state("water", "level" to 8), state("lava", "level" to 15))) assertFaces(block)
    }

    @Test
    fun `glass`() = state("glass").let {
        assertFlags(it, false, 0, true, false, false, StateFlags.View.NONE, true, EMPTY, false)
        assertFaces(it)
    }

    @Test
    fun `copper grate wet`() = state("copper_grate", "waterlogged" to true).let {
        assertFlags(it, false, 0, true, false, false, StateFlags.View.NONE, true, WATER, false)
        assertFaces(it)
    }

    @Test
    fun `tinted glass`() = state("tinted_glass").let {
        assertFlags(it, false, 15, false, false, false, StateFlags.View.NONE, true, EMPTY, false)
        assertFaces(it)
    }

    @Test
    fun `oak leaves wet`() = state("oak_leaves", "waterlogged" to true).let {
        assertFlags(it, false, 1, false, false, false, StateFlags.View.NONE, true, WATER, false)
        assertFaces(it)
    }

    @Test
    fun `spawner`() = state("spawner").let {
        assertFlags(it, false, 1, false, true, true, StateFlags.View.YES, true, EMPTY, false)
        assertFaces(it)
    }

    @Test
    fun `slime block`() = state("slime_block").let {
        assertFlags(it, false, 1, false, true, true, StateFlags.View.YES, true, EMPTY, false)
        assertFaces(it)
    }

    @Test
    fun `beacon`() = state("beacon").let {
        assertFlags(it, false, 1, false, false, true, StateFlags.View.YES, true, EMPTY, false)
        assertFaces(it)
    }

    @Test
    fun `ice`() = state("ice").let {
        assertFlags(it, false, 1, false, false, true, StateFlags.View.YES, true, EMPTY, false)
        assertFaces(it)
    }

    @Test
    fun `chorus flower`() = state("chorus_flower", "age" to 0).let {
        assertFlags(it, false, 1, false, false, false, StateFlags.View.NONE, true, EMPTY, false)
        assertFaces(it)
    }

    @Test
    fun `mangrove roots wet`() = state("mangrove_roots", "waterlogged" to true).let {
        assertFlags(it, false, 1, false, true, false, StateFlags.View.NONE, true, WATER, false)
        assertFaces(it)
    }

    @Test
    fun `barrier`() {
        assertFlags(state("barrier"), false, 0, true, true, true, StateFlags.View.YES, true, EMPTY, false)
        assertFlags(state("barrier", "waterlogged" to true), false, 1, false, true, true, StateFlags.View.YES, true, WATER, false)
        assertFaces(state("barrier"))
        assertFaces(state("barrier", "waterlogged" to true))
    }

    @Test
    fun `shulker box`() {
        assertFlags(state("shulker_box"), false, 1, false, true, true, StateFlags.View.YES, true, EMPTY, false)
        assertFlags(state("shulker_box", lid = 0.5), false, 1, false, false, false, StateFlags.View.NONE, false, EMPTY, false)
        assertFaces(state("shulker_box"))
        assertFaces(state("shulker_box", lid = 0.5))
    }

    @Test
    fun `moving piston without entity`() = state("moving_piston").let {
        assertFlags(it, false, 0, true, false, false, StateFlags.View.NONE, false, EMPTY, false)
        assertFaces(it)
    }

    @Test
    fun `moving piston full follows live collision`() {
        fun flags(moved: String, extending: Boolean, source: Boolean, progress: Double) =
            state("moving_piston", "facing" to "north", moving = MovingPiston(minecraft(moved), emptyMap(), "north", extending, source, progress))
        assertTrue(flags("stone", true, false, 1.0).full)
        assertFalse(flags("stone", true, false, 0.5).full)
        assertFalse(flags("piston", false, true, 0.0).full)
        assertTrue(flags("piston", false, true, 1.0).full)
    }

    @Test
    fun `shulker opening at progress zero`() {
        val opening = state("shulker_box", closed = false)
        assertFlags(opening, false, 1, false, true, false, StateFlags.View.NONE, true, EMPTY, false)
        val closed = state("shulker_box", closed = true)
        assertFlags(closed, false, 1, false, true, true, StateFlags.View.YES, true, EMPTY, false)
        val open = state("shulker_box", lid = 0.5, closed = false)
        assertFlags(open, false, 1, false, false, false, StateFlags.View.NONE, false, EMPTY, false)
    }

    @Test
    fun `suffocation tag is evaluated at run time`() {
        val tag = minecraft("causes_suffocation")
        val empty = TagManager(mapOf(MinecraftTagTypes.BLOCK to TagList(mapOf(tag to Tag(emptySet())))))
        fun block(name: String) = object : RegistryItem() {
            override val identifier = minecraft(name)
        }
        val stone = state("stone")
        val stoneBlock = block("stone")
        val bound = TagManager(mapOf(MinecraftTagTypes.BLOCK to TagList(mapOf(tag to Tag(setOf(stoneBlock))))))
        assertFalse(stone.suffocates(null, stoneBlock))
        assertFalse(stone.suffocates(empty, stoneBlock))
        assertFalse(stone.suffocates(TagManager(), stoneBlock))
        assertTrue(stone.suffocates(bound, stoneBlock))
        assertFalse(stone.blocksView(AABB(0.0, 0.0, 0.0, 0.1, 0.1, 0.1), tags = empty, block = stoneBlock))
        assertFalse(stone.blocksView(AABB(0.0, 0.0, 0.0, 0.1, 0.1, 0.1), block = stoneBlock))
        assertFalse(stone.blocksView(AABB(0.0, 0.0, 0.0, 0.1, 0.1, 0.1), tags = bound))
        assertTrue(stone.blocksView(AABB(0.0, 0.0, 0.0, 0.1, 0.1, 0.1), tags = bound, block = stoneBlock))
        val soulSand = state("soul_sand")
        assertTrue(soulSand.suffocates(empty, block("soul_sand")))
        assertTrue(soulSand.suffocates(null, block("soul_sand")))
        val closedBox = state("shulker_box", closed = true)
        assertTrue(closedBox.suffocates(empty, block("shulker_box")))
        assertTrue(closedBox.blocksView(AABB(0.0, 0.0, 0.0, 0.1, 0.1, 0.1), tags = empty, block = block("shulker_box")))
    }

    @Test
    fun `cactus`() = state("cactus", "age" to 0).let {
        assertFlags(it, false, 0, true, false, false, StateFlags.View.NONE, false, EMPTY, false)
        assertFaces(it, up = face(rect(1, 1, 15, 15)), down = face(rect(1, 1, 15, 15)))
    }

    @Test
    fun `composter`() = state("composter", "level" to 0).let {
        assertFlags(it, false, 0, true, false, false, StateFlags.View.NONE, false, EMPTY, false)
        val full = face(rect(0, 0, 16, 16))
        assertFaces(it, down = full, north = full, south = full, west = full, east = full, up = face(rect(0, 0, 2, 16), rect(14, 0, 16, 16), rect(2, 0, 14, 2), rect(2, 14, 14, 16)))
    }

    @Test
    fun `chest`() {
        val down = face(rect(1, 1, 15, 15))
        assertFlags(state("chest"), false, 0, true, false, false, StateFlags.View.NONE, false, EMPTY, false)
        assertFaces(state("chest"), down = down)
        assertFaces(state("chest", "waterlogged" to true), down = down)
        assertFlags(state("chest", "waterlogged" to true), false, 1, false, false, false, StateFlags.View.NONE, false, WATER, false)
    }

    @Test
    fun `light shape blocks`() {
        for (name in listOf("daylight_detector", "enchanting_table", "lectern", "sculk_shrieker", "sculk_sensor")) {
            assertTrue(state(name).lightShape, name)
        }
    }

    @Test
    fun `daylight detector faces`() = state("daylight_detector").let {
        val sides = face(rect(0, 0, 16, 6))
        assertFaces(it, down = face(rect(0, 0, 16, 16)), north = sides, south = sides, west = sides, east = sides)
    }

    @Test
    fun `enchanting table faces`() = state("enchanting_table").let {
        val sides = face(rect(0, 0, 16, 12))
        assertFaces(it, down = face(rect(0, 0, 16, 16)), north = sides, south = sides, west = sides, east = sides)
    }

    @Test
    fun `lectern faces`() = state("lectern", "facing" to "north").let {
        val sides = face(rect(0, 0, 16, 2))
        assertFaces(it, down = face(rect(0, 0, 16, 16)), north = sides, south = sides, west = sides, east = sides)
    }

    @Test
    fun `sculk shrieker`() {
        val sides = face(rect(0, 0, 16, 8))
        val down = face(rect(0, 0, 16, 16))
        val faces = { s: StateFlags -> assertFaces(s, down = down, north = sides, south = sides, west = sides, east = sides) }
        faces(state("sculk_shrieker"))
        faces(state("sculk_shrieker", "waterlogged" to true))
    }

    @Test
    fun `sculk sensor`() {
        val sides = face(rect(0, 0, 16, 8))
        val down = face(rect(0, 0, 16, 16))
        val faces = { s: StateFlags -> assertFaces(s, down = down, north = sides, south = sides, west = sides, east = sides) }
        faces(state("sculk_sensor"))
        faces(state("sculk_sensor", "waterlogged" to true))
    }

    @Test
    fun `shelf`() {
        val north = state("oak_shelf", "facing" to "north")
        assertTrue(north.lightShape)
        assertFaces(
            north,
            down = face(rect(0, 11, 16, 16)),
            up = face(rect(0, 11, 16, 16)),
            south = face(rect(0, 0, 16, 16)),
            west = face(rect(13, 0, 16, 16), rect(11, 0, 13, 4), rect(11, 12, 13, 16)),
            east = face(rect(13, 0, 16, 16), rect(11, 0, 13, 4), rect(11, 12, 13, 16)),
        )
    }

    @Test
    fun `fence`() = state("oak_fence", "north" to true).let {
        assertFaces(it, up = face(rect(6, 6, 10, 10)), down = face(rect(6, 6, 10, 10)), north = face(rect(7, 6, 9, 15)))
    }

    @Test
    fun `fence gate`() {
        val inside = face(rect(7, 2, 9, 13))
        assertFaces(state("oak_fence_gate", "facing" to "north", "in_wall" to true), west = inside, east = inside)
        val outside = face(rect(7, 5, 9, 16))
        assertFaces(
            state("oak_fence_gate", "facing" to "north", "in_wall" to false),
            up = face(rect(0, 7, 2, 9), rect(14, 7, 16, 9)),
            west = outside,
            east = outside,
        )
    }

    @Test
    fun `iron bars`() = state("iron_bars").let {
        assertFaces(it)
        assertFlags(it, false, 0, true, false, false, StateFlags.View.NONE, false, EMPTY, false)
    }

    @Test
    fun `farmland`() = state("farmland", "moisture" to 0).let {
        assertFaces(it, down = face(rect(0, 0, 16, 16)), north = face(rect(0, 0, 16, 15)), south = face(rect(0, 0, 16, 15)), west = face(rect(0, 0, 16, 15)), east = face(rect(0, 0, 16, 15)))
        assertTrue(it.suffocates)
        assertEquals(StateFlags.View.YES, it.view)
        assertTrue(it.lightShape)
    }

    @Test
    fun `snow layers`() {
        val one = state("snow", "layers" to 1)
        assertFaces(one, down = face(rect(0, 0, 16, 16)), north = face(rect(0, 0, 16, 2)), south = face(rect(0, 0, 16, 2)), west = face(rect(0, 0, 16, 2)), east = face(rect(0, 0, 16, 2)))
        assertEquals(StateFlags.View.BOUNDS, one.view)
        assertTrue(one.lightShape)
        val eight = state("snow", "layers" to 8)
        assertTrue(eight.solid)
        assertEquals(15, eight.damp)
        assertFalse(eight.suffocates)
        assertFalse(eight.full)
        assertFaces(eight, down = face(rect(0, 0, 16, 16)), up = face(rect(0, 0, 16, 16)), north = face(rect(0, 0, 16, 16)), south = face(rect(0, 0, 16, 16)), west = face(rect(0, 0, 16, 16)), east = face(rect(0, 0, 16, 16)))
    }

    @Test
    fun `slabs`() {
        val bottom = state("oak_slab", "type" to "bottom")
        assertFaces(bottom, down = face(rect(0, 0, 16, 16)), north = face(rect(0, 0, 16, 8)), south = face(rect(0, 0, 16, 8)), west = face(rect(0, 0, 16, 8)), east = face(rect(0, 0, 16, 8)))
        assertEquals(StateFlags.View.BOUNDS, bottom.view)
        assertTrue(bottom.lightShape)
        val top = state("oak_slab", "type" to "top", "waterlogged" to true)
        assertFaces(top, up = face(rect(0, 0, 16, 16)), north = face(rect(0, 8, 16, 16)), south = face(rect(0, 8, 16, 16)), west = face(rect(0, 8, 16, 16)), east = face(rect(0, 8, 16, 16)))
        val double = state("oak_slab", "type" to "double", "waterlogged" to true)
        assertTrue(double.solid)
        assertEquals(15, double.damp)
        assertFalse(double.sky)
        assertTrue(double.conductor)
        assertTrue(double.full)
        assertFalse(double.lightShape)
        assertFaces(double, down = face(rect(0, 0, 16, 16)), up = face(rect(0, 0, 16, 16)), north = face(rect(0, 0, 16, 16)), south = face(rect(0, 0, 16, 16)), west = face(rect(0, 0, 16, 16)), east = face(rect(0, 0, 16, 16)))
    }

    @Test
    fun `petrified slab view`() {
        assertEquals(StateFlags.View.NONE, state("petrified_oak_slab", "type" to "bottom").view)
        assertEquals(StateFlags.View.NONE, state("petrified_oak_slab", "type" to "top").view)
        assertEquals(StateFlags.View.YES, state("petrified_oak_slab", "type" to "double").view)
        assertTrue(state("petrified_oak_slab", "type" to "double", "waterlogged" to true).full)
    }

    @Test
    fun `stairs faces`() = state("oak_stairs", "facing" to "north", "half" to "bottom", "shape" to "straight").let {
        assertFaces(
            it,
            down = face(rect(0, 0, 16, 16)),
            up = face(rect(0, 0, 16, 8)),
            north = face(rect(0, 0, 16, 16)),
            south = face(rect(0, 0, 16, 8)),
            west = face(rect(0, 0, 16, 8), rect(0, 8, 8, 16)),
            east = face(rect(0, 0, 16, 8), rect(0, 8, 8, 16)),
        )
    }

    @Test
    fun `piston`() {
        val retracted = state("piston", "facing" to "up", "extended" to false)
        assertTrue(retracted.solid)
        assertTrue(retracted.full)
        assertFalse(retracted.conductor)
        assertTrue(retracted.suffocates)
        val extended = state("piston", "facing" to "up", "extended" to true)
        assertFalse(extended.solid)
        assertEquals(0, extended.damp)
        assertTrue(extended.sky)
        assertTrue(extended.lightShape)
        assertFaces(extended, down = face(rect(0, 0, 16, 16)), north = face(rect(0, 0, 16, 12)), south = face(rect(0, 0, 16, 12)), west = face(rect(0, 0, 16, 12)), east = face(rect(0, 0, 16, 12)))
    }

    @Test
    fun `bubble column`() = state("bubble_column").let {
        assertFlags(it, false, 1, false, false, false, StateFlags.View.NONE, false, WATER, false)
        assertFaces(it)
    }

    @Test
    fun `moving piston collision`() {
        val block = minecraft("moving_piston")
        fun collision(moved: String, movedProperties: Map<String, Any>, extending: Boolean, source: Boolean, progress: Double) =
            BlockShapes[block]!!.collision(mapOf("facing" to "north"), BlockPosition.EMPTY, ShapeContext(movingPiston = MovingPiston(minecraft(moved), movedProperties, "north", extending, source, progress)), offset = false)

        assertFull(collision("piston", emptyMap(), extending = false, source = true, progress = 0.0), false)
        assertFull(collision("stone", emptyMap(), extending = true, source = false, progress = 1.0), true)
        assertFull(collision("stone", emptyMap(), extending = true, source = false, progress = 0.5), false)
        assertFull(collision("piston", emptyMap(), extending = false, source = true, progress = 0.5), false)
        assertFull(collision("piston", emptyMap(), extending = false, source = true, progress = 1.0), true)
    }

    private fun assertFull(shape: org.libreblock.data.registries.shapes.shape.Shape?, full: Boolean) {
        assertEquals(full, StateFlags.isFull(shape), "Expected full=$full, got $shape")
    }

    @Test
    fun `view with a near plane box`() {
        val box = { x1: Double, y1: Double, z1: Double, x2: Double, y2: Double, z2: Double -> AABB(x1, y1, z1, x2, y2, z2) }
        val table = state("enchanting_table")
        assertFalse(table.blocksView(box(0.1, 0.8, 0.1, 0.2, 0.9, 0.2)))
        assertTrue(table.blocksView(box(0.1, 0.7, 0.1, 0.2, 0.8, 0.2)))
        assertFalse(table.blocksView(box(0.1, 0.75, 0.1, 0.2, 0.9, 0.2)))
        val stairs = state("oak_stairs", "facing" to "north", "half" to "bottom", "shape" to "straight")
        assertFalse(stairs.blocksView(box(0.1, 0.6, 0.6, 0.2, 0.7, 0.7)))
        val stone = object : RegistryItem() {
            override val identifier = minecraft("stone")
        }
        val slab = object : RegistryItem() {
            override val identifier = minecraft("petrified_oak_slab")
        }
        val tags = TagManager(mapOf(MinecraftTagTypes.BLOCK to TagList(mapOf(minecraft("causes_suffocation") to Tag(setOf(stone, slab))))))
        assertTrue(state("stone").blocksView(box(0.0, 0.0, 0.0, 0.1, 0.1, 0.1), tags = tags, block = stone))
        assertFalse(state("petrified_oak_slab", "type" to "bottom").blocksView(box(0.1, 0.1, 0.1, 0.2, 0.2, 0.2)))
        assertTrue(state("oak_slab", "type" to "bottom").blocksView(box(0.1, 0.1, 0.1, 0.2, 0.2, 0.2)))
        assertFalse(state("petrified_oak_slab", "type" to "top").blocksView(box(0.1, 0.6, 0.1, 0.2, 0.7, 0.2)))
        assertTrue(state("petrified_oak_slab", "type" to "double").blocksView(box(0.1, 0.1, 0.1, 0.2, 0.2, 0.2), tags = tags, block = slab))
    }

    @Test
    fun `face culling`() {
        val tags = cullTags(listOf("iron_bars", "copper_bars"), listOf("ice", "frosted_ice", "brittle_ice"))
        fun cull(a: StateFlags, direction: Directions, b: StateFlags, leaves: Boolean = true) = StateFlags.canCull(a, b, direction, leaves, tags)
        val stone = state("stone")
        val glass = state("glass")
        assertTrue(cull(stone, Directions.EAST, stone))
        assertFalse(cull(stone, Directions.EAST, glass))
        assertTrue(cull(glass, Directions.EAST, glass))
        assertFalse(cull(glass, Directions.EAST, state("white_stained_glass")))
        assertFalse(cull(state("oak_leaves"), Directions.EAST, state("birch_leaves")))
        assertTrue(cull(state("oak_leaves"), Directions.EAST, state("birch_leaves"), leaves = false))
        assertFalse(cull(state("oak_leaves"), Directions.EAST, state("glass"), leaves = false))
        assertFalse(cull(state("oak_leaves"), Directions.EAST, state("air"), leaves = false))
        assertTrue(cull(state("oak_slab", "type" to "bottom"), Directions.UP, stone))
        assertFalse(cull(stone, Directions.DOWN, state("oak_slab", "type" to "bottom")))
        assertTrue(cull(state("oak_slab", "type" to "bottom"), Directions.EAST, state("oak_slab", "type" to "bottom")))
        assertFalse(cull(state("oak_slab", "type" to "bottom"), Directions.EAST, state("oak_slab", "type" to "top")))
        assertTrue(cull(state("water", "level" to 0), Directions.UP, state("water", "level" to 3)))
        assertTrue(cull(state("water"), Directions.EAST, state("oak_stairs", "facing" to "north", "waterlogged" to true)))
        assertFalse(cull(state("lava"), Directions.UP, state("water")))
        assertFalse(cull(state("water"), Directions.UP, state("air")))
        assertTrue(cull(state("iron_bars", "east" to true), Directions.EAST, state("iron_bars", "west" to true)))
        assertFalse(cull(state("iron_bars", "east" to true), Directions.EAST, state("copper_bars", "west" to false)))
        assertTrue(cull(state("iron_bars", "east" to true), Directions.EAST, state("copper_bars", "west" to true)))
        assertTrue(cull(state("iron_bars"), Directions.UP, state("iron_bars")))
        assertFalse(cull(state("iron_bars"), Directions.UP, state("copper_bars")))
        assertFalse(cull(state("glass_pane", "east" to true), Directions.EAST, state("iron_bars", "west" to true)))
        assertTrue(cull(state("mangrove_roots"), Directions.UP, state("mangrove_roots")))
        assertFalse(cull(state("mangrove_roots"), Directions.EAST, state("mangrove_roots")))
        assertTrue(cull(state("ice"), Directions.EAST, state("frosted_ice")))
        assertFalse(cull(state("honey_block"), Directions.EAST, state("slime_block")))
        assertTrue(cull(state("oak_fence", "north" to true), Directions.NORTH, stone))
        assertFalse(cull(stone, Directions.SOUTH, state("oak_fence", "north" to true)))
    }

    @Test
    fun `ice and bars skip rules follow the synced tags`() {
        val tags = cullTags(listOf("iron_bars"), listOf("ice"))
        fun cull(a: StateFlags, b: StateFlags, tags: TagManager? = null) = StateFlags.canCull(a, b, Directions.EAST, tags = tags)
        val iron = state("iron_bars", "east" to true)
        val copper = state("copper_bars", "west" to true)
        assertFalse(cull(iron, copper, tags))
        assertTrue(cull(iron, state("iron_bars", "west" to true), tags))
        assertTrue(cull(iron, copper, cullTags(listOf("iron_bars", "copper_bars"), listOf())))
        assertFalse(cull(iron, copper))
        assertFalse(cull(state("ice"), state("frosted_ice"), tags))
        assertTrue(cull(state("frosted_ice"), state("ice"), tags))
        assertTrue(cull(state("ice"), state("ice")))
        assertFalse(cull(state("ice"), state("brittle_ice")))
    }

    private fun cullTags(bars: List<String>, ice: List<String>): TagManager {
        fun tag(names: List<String>) = Tag<RegistryItem>(names.map { object : RegistryItem() { override val identifier = minecraft(it) } })
        return TagManager(mapOf(MinecraftTagTypes.BLOCK to TagList(mapOf(minecraft("bars") to tag(bars), minecraft("face_occluding_ice_blocks") to tag(ice)))))
    }

    @Test
    fun `lighting`() {
        assertEquals(1, maxOf(1, state("glass").damp))
        assertEquals(1, maxOf(1, state("oak_leaves").damp))
        assertEquals(15, maxOf(1, state("tinted_glass").damp))
        assertEquals(15, maxOf(1, state("stone").damp))

        val air = state("air")
        val slab = state("oak_slab", "type" to "bottom")
        val airLight = org.libreblock.data.registries.blocks.light.StateLightProperties(air)
        val slabLight = org.libreblock.data.registries.blocks.light.StateLightProperties(slab)
        assertFalse(slabLight.propagatesLight(Directions.DOWN), "Light moving up into a slab")
        assertTrue(slabLight.propagatesLight(Directions.UP), "Light moving down into a slab")
        assertTrue(airLight.propagatesLight(Directions.UP))
        val composter = org.libreblock.data.registries.blocks.light.StateLightProperties(state("composter", "level" to 0))
        assertTrue(composter.propagatesLight(Directions.UP))
        assertTrue(composter.propagatesLight(Directions.DOWN))

        val top = state("oak_slab", "type" to "top")
        assertTrue(top.lightShape && top.face(Directions.UP.ordinal).isFull)
        assertTrue(slab.lightShape && slab.face(Directions.DOWN.ordinal).isFull)
        assertTrue(BlockFlags.lightUpdate(state("oak_slab", "type" to "bottom"), state("oak_slab", "type" to "top"), 0, 0))
        assertFalse(BlockFlags.lightUpdate(state("stone"), state("granite"), 0, 0))
    }

    @Test
    fun `map colors`() {
        assertEquals(13, BlockFlags[minecraft("oak_log")]!!.mapColor(mapOf("axis" to "y")))
        assertEquals(34, BlockFlags[minecraft("oak_log")]!!.mapColor(mapOf("axis" to "x")))
        assertEquals(8, BlockFlags[minecraft("white_bed")]!!.mapColor(mapOf("part" to "foot")))
        assertEquals(3, BlockFlags[minecraft("white_bed")]!!.mapColor(mapOf("part" to "head")))
        assertEquals(7, BlockFlags[minecraft("wheat")]!!.mapColor(mapOf("age" to 5)))
        assertEquals(18, BlockFlags[minecraft("wheat")]!!.mapColor(mapOf("age" to 6)))
        assertEquals(0, BlockFlags[minecraft("barrier")]!!.mapColor(emptyMap()))
        assertEquals(12, BlockFlags[minecraft("barrier")]!!.mapColor(mapOf("waterlogged" to true)))
        assertEquals(11, BlockFlags[minecraft("stone")]!!.map)
    }

    @Test
    fun `block columns`() {
        val stone = BlockFlags[minecraft("stone")]!!
        assertEquals(PushReactions.NORMAL, stone.push)
        assertFalse(stone.lava)
        assertEquals(0 to 0, stone.fireOdds(emptyMap()))
        assertEquals(minecraft("stone"), stone.item)

        val planks = BlockFlags[minecraft("oak_planks")]!!
        assertTrue(planks.lava)
        assertEquals(5 to 20, planks.fireOdds(emptyMap()))

        assertEquals(0 to 0, BlockFlags[minecraft("oak_stairs")]!!.fireOdds(mapOf("waterlogged" to true)))
        assertEquals(15 to 100, BlockFlags[minecraft("tnt")]!!.fireOdds(emptyMap()))
        assertEquals(PushReactions.BLOCK, BlockFlags[minecraft("obsidian")]!!.push)
        assertEquals(PushReactions.PUSH_ONLY, BlockFlags[minecraft("white_glazed_terracotta")]!!.push)
        assertTrue(org.libreblock.data.registries.blocks.base.BlockBases[minecraft("bedrock")]!!.unbreakable)

        fun push(name: String, hasEntity: Boolean = false, properties: Map<String, Any> = emptyMap(), move: Directions? = Directions.EAST) =
            BlockFlags.pushResult(minecraft(name), properties, org.libreblock.data.registries.blocks.base.BlockBases[minecraft(name)]!!.destroyTime, hasEntity, Directions.EAST, move)

        assertEquals(PushResult.BLOCK, push("obsidian"))
        assertEquals(PushResult.MOVE, push("white_glazed_terracotta"))
        assertEquals(PushResult.BLOCK, push("white_glazed_terracotta", move = Directions.WEST))
        assertEquals(PushResult.BLOCK, push("bedrock"))
        assertEquals(PushResult.BLOCK, push("furnace", hasEntity = true))
        assertEquals(PushResult.DESTROY, push("oak_leaves"))
        assertEquals(PushResult.MOVE, push("sticky_piston", properties = mapOf("extended" to false)))
        assertEquals(PushResult.BLOCK, push("sticky_piston", properties = mapOf("extended" to true)))
    }

    @Test
    fun `items`() {
        fun item(name: String) = BlockFlags[minecraft(name)]!!.item
        fun pick(name: String) = BlockFlags[minecraft(name)]!!.pick

        assertEquals(minecraft("redstone"), item("redstone_wire"))
        assertEquals(minecraft("redstone"), pick("redstone_wire"))
        assertEquals(minecraft("oak_sign"), item("oak_wall_sign"))
        assertEquals(minecraft("cauldron"), item("water_cauldron"))
        assertEquals(minecraft("wheat_seeds"), item("wheat"))
        assertEquals(null, item("kelp_plant"))
        assertEquals(minecraft("kelp"), pick("kelp_plant"))
        assertEquals(minecraft("brittle_ice"), item("brittle_ice"))
        assertEquals(minecraft("brittle_ice"), pick("brittle_ice"))
        assertEquals(minecraft("big_dripleaf"), item("big_dripleaf_stem"))
        assertEquals(minecraft("big_dripleaf"), pick("big_dripleaf_stem"))
        assertEquals(minecraft("beehive"), pick("beehive"))
        assertEquals(minecraft("bee_nest"), pick("bee_nest"))
        assertEquals(null, item("tall_seagrass"))
        assertEquals(minecraft("seagrass"), pick("tall_seagrass"))
        assertEquals(null, item("potted_azalea_bush"))
        assertEquals(minecraft("azalea"), pick("potted_azalea_bush"))
        assertEquals(null, item("potted_dandelion"))
        assertEquals(minecraft("dandelion"), pick("potted_dandelion"))
        assertEquals(null, item("piston_head"))
        assertTrue(BlockFlags[minecraft("piston_head")]!!.dynamicPick)
        assertEquals(null, item("candle_cake"))
        assertEquals(minecraft("cake"), pick("candle_cake"))
        assertEquals(null, item("frosted_ice"))
        assertEquals(null, pick("frosted_ice"))
        assertEquals(null, item("air"))
    }
}
