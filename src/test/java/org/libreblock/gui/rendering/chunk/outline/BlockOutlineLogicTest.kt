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

package org.libreblock.gui.rendering.chunk.outline

import org.junit.jupiter.api.Test
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.registries.shapes.aabb.AABBList
import org.libreblock.gui.rendering.chunk.outline.BlockOutlineLogic.Edge
import org.libreblock.gui.rendering.chunk.outline.BlockOutlineLogic.Pass
import org.libreblock.gui.rendering.chunk.outline.BlockOutlineLogic.Phase
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Test vectors of spec `rendering/block-breaking-outline`, section "Block selection outline". */
class BlockOutlineLogicTest {

    private fun grid(xs: DoubleArray, ys: DoubleArray, zs: DoubleArray, vararg cells: Triple<Int, Int, Int>) = BlockOutlineLogic.edges(xs, ys, zs) { x, y, z -> Triple(x, y, z) in cells }

    private fun d(vararg values: Double) = values

    private fun tangent(edge: Edge) = Triple(edge.x2 - edge.x1, edge.y2 - edge.y1, edge.z2 - edge.z1).let { (x, y, z) -> Triple(if (x > 0) 1 else 0, if (y > 0) 1 else 0, if (z > 0) 1 else 0) }

    @Test
    fun `unit cube has 12 edges`() {
        val edges = grid(d(0.0, 1.0), d(0.0, 1.0), d(0.0, 1.0), Triple(0, 0, 0))
        assertEquals(12, edges.size)
        val tangents = edges.groupingBy { tangent(it) }.eachCount()
        assertEquals(mapOf(Triple(0, 0, 1) to 4, Triple(0, 1, 0) to 4, Triple(1, 0, 0) to 4), tangents)
    }

    @Test
    fun `adjacent cells merge`() {
        val edges = grid(d(0.0, 0.5, 1.0), d(0.0, 0.5), d(0.0, 1.0), Triple(0, 0, 0), Triple(1, 0, 0))
        assertEquals(12, edges.size)
        assertTrue(edges.none { it.x1 == 0.5 && it.x2 == 0.5 })
        assertTrue(Edge(0.0, 0.0, 0.0, 1.0, 0.0, 0.0) in edges)
    }

    @Test
    fun `stair has concave inner edge`() {
        val edges = grid(d(0.0, 1.0), d(0.0, 0.5, 1.0), d(0.0, 0.5, 1.0), Triple(0, 0, 0), Triple(0, 0, 1), Triple(0, 1, 0))
        assertEquals(18, edges.size)
        assertTrue(Edge(0.0, 0.5, 0.5, 1.0, 0.5, 0.5) in edges)
        assertTrue(edges.none { it.x1 == it.x2 && it.y1 == 0.5 && it.y2 == 0.5 && it.z1 == 0.0 && it.z2 == 0.5 && it.x1 == 0.5 })
    }

    @Test
    fun `diagonal checkerboard shares the center edge`() {
        val edges = grid(d(0.0, 0.5, 1.0), d(0.0, 0.5, 1.0), d(0.0, 1.0), Triple(0, 0, 0), Triple(1, 1, 0))
        assertTrue(Edge(0.5, 0.5, 0.0, 0.5, 0.5, 1.0) in edges)
    }

    @Test
    fun `shape voxelization matches the grid`() {
        val stair = AABBList(arrayOf(AABB(0.0, 0.0, 0.0, 1.0, 0.5, 1.0), AABB(0.0, 0.5, 0.0, 1.0, 1.0, 0.5)))
        val edges = BlockOutlineLogic.edges(stair)
        assertEquals(18, edges.size)
        assertEquals(12, BlockOutlineLogic.edges(AABB(0.0, 0.0, 0.0, 1.0, 1.0, 1.0)).size)
    }

    @Test
    fun `appropriate line width`() {
        assertEquals(2.5f, BlockOutlineLogic.lineWidth(1280))
        assertEquals(2.5f, BlockOutlineLogic.lineWidth(1920))
        assertEquals(3.3333335f, BlockOutlineLogic.lineWidth(2560))
        assertEquals(5.0f, BlockOutlineLogic.lineWidth(3840))
    }

    @Test
    fun `standard outline on translucent and opaque blocks`() {
        assertEquals(listOf(Pass(0x66000000, 3.0f, Phase.AFTER_TRANSLUCENT, false, false)), BlockOutlineLogic.passes(false, true, 3.0f))
        assertEquals(listOf(Pass(0x66000000, 3.0f, Phase.SHAPE_OUTLINES, false, false)), BlockOutlineLogic.passes(false, false, 3.0f))
    }

    @Test
    fun `high contrast outline`() {
        val expected = listOf(Pass(-16777216, 7.0f, Phase.SOLID, true, false), Pass(-11010079, 3.0f, Phase.SOLID, true, true))
        assertEquals(expected, BlockOutlineLogic.passes(true, true, 3.0f))
        assertEquals(expected, BlockOutlineLogic.passes(true, false, 3.0f))
    }

    @Test
    fun `spectator outline`() {
        fun spectator(block: String, menu: Boolean) = BlockOutlineLogic.allowed(false, true, { BlockOutlineLogic.spectatorInteractable(minecraft(block), menu) }, { true })
        assertTrue(spectator("chest", true))
        assertTrue(spectator("nether_portal", false))
        assertTrue(spectator("end_portal", false))
        assertTrue(spectator("end_gateway", false))
        assertTrue(spectator("crafting_table", false))
        assertTrue(spectator("anvil", false))
        assertFalse(spectator("ender_chest", false))
        assertFalse(spectator("stone", false))
    }

    @Test
    fun `adventure outline`() {
        val stone = 1
        val dirt = 10
        val canBreak = listOf(mapOf("blocks" to Codecs.IdSet(null, intArrayOf(stone)), "state" to null, "nbt" to null, "components" to emptyList<Any>(), "predicates" to emptyList<Any>()))
        fun adventure(id: Int) = BlockOutlineLogic.allowed(false, false, { true }, { BlockOutlineLogic.predicates(canBreak, id, { false }, emptyMap()) })
        assertTrue(adventure(stone))
        assertFalse(adventure(dirt))
        assertFalse(BlockOutlineLogic.allowed(false, false, { true }, { BlockOutlineLogic.predicates(null, stone, { false }, emptyMap()) }))
        assertTrue(BlockOutlineLogic.allowed(true, false, { false }, { false }))
    }

    @Test
    fun `predicate tags and properties`() {
        val tagged = mapOf("blocks" to Codecs.IdSet("minecraft:mineable/pickaxe", null), "state" to listOf(mapOf("name" to "layers", "exact" to false, "value" to null, "min" to "2", "max" to "4")))
        assertTrue(BlockOutlineLogic.predicate(tagged, 5, { it == minecraft("mineable/pickaxe") }, mapOf("layers" to "3")))
        assertFalse(BlockOutlineLogic.predicate(tagged, 5, { true }, mapOf("layers" to "5")))
        assertFalse(BlockOutlineLogic.predicate(tagged, 5, { false }, mapOf("layers" to "3")))
    }

    @Test
    fun `air never outlines`() {
        assertTrue(BlockOutlineLogic.air(minecraft("air")))
        assertTrue(BlockOutlineLogic.air(minecraft("cave_air")))
        assertTrue(BlockOutlineLogic.air(minecraft("void_air")))
        assertFalse(BlockOutlineLogic.air(minecraft("stone")))
    }
}
