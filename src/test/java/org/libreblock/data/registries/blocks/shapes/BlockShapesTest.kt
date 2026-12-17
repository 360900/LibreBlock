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

package org.libreblock.data.registries.blocks.shapes

import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.libreblock.assets.IntegratedAssets
import org.libreblock.data.registries.blocks.properties.Halves
import org.libreblock.data.registries.blocks.properties.MultipartDirections
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.registries.shapes.aabb.AABBList
import org.libreblock.data.registries.shapes.shape.Shape
import org.libreblock.data.world.positions.BlockPosition
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Test vectors of spec `block/shapes`. */
class BlockShapesTest {
    companion object {
        @JvmStatic
        @BeforeAll
        fun assets() {
            if (!IntegratedAssets.DEFAULT.loaded) IntegratedAssets.DEFAULT.load()
        }
    }

    private fun shape(name: String) = BlockShapes[minecraft(name)]!!

    private fun b(x1: Double, y1: Double, z1: Double, x2: Double = 16.0, y2: Double = 16.0, z2: Double = 16.0) =
        AABB(x1 / 16.0, y1 / 16.0, z1 / 16.0, x2 / 16.0, y2 / 16.0, z2 / 16.0)

    private fun full() = listOf(AABB.BLOCK)

    private fun props(vararg values: Pair<String, Any>) = mapOf(*values)

    private fun outline(name: String, properties: Map<String, Any> = emptyMap(), x: Int = 0, z: Int = 0, context: ShapeContext = ShapeContext.EMPTY) =
        shape(name).outline(properties, BlockPosition(x, 0, z), context)

    private fun collision(name: String, properties: Map<String, Any> = emptyMap(), x: Int = 0, z: Int = 0, context: ShapeContext = ShapeContext.EMPTY) =
        shape(name).collision(properties, BlockPosition(x, 0, z), context)

    private fun aabbs(shape: Shape?): List<AABB> = when (shape) {
        null -> emptyList()
        is AABB -> listOf(shape)
        is AABBList -> shape.aabbs.toList()
        else -> emptyList()
    }

    private fun cells(first: List<AABB>, second: List<AABB>): Pair<Set<Cell>, Set<Cell>> {
        val xs = (first + second).flatMap { listOf(it.min.x, it.max.x) }.distinct().sorted()
        val ys = (first + second).flatMap { listOf(it.min.y, it.max.y) }.distinct().sorted()
        val zs = (first + second).flatMap { listOf(it.min.z, it.max.z) }.distinct().sorted()
        val a = HashSet<Cell>()
        val b = HashSet<Cell>()
        for (x in xs.zipWithNext()) for (y in ys.zipWithNext()) for (z in zs.zipWithNext()) {
            val cell = Cell((x.first + x.second) / 2, (y.first + y.second) / 2, (z.first + z.second) / 2)
            if (first.any { it.contains(cell) }) a += cell
            if (second.any { it.contains(cell) }) b += cell
        }
        return a to b
    }

    private fun assertShape(expected: List<AABB>, actual: Shape?) {
        val (expectedCells, actualCells) = cells(expected, aabbs(actual))
        assertEquals(expectedCells, actualCells)
    }
    private fun assertFull(actual: Shape?) = assertShape(full(), actual)
    private fun assertNone(actual: Shape?) = assertTrue(aabbs(actual).isEmpty())

    private fun isFull(shape: Shape?) = isFull(aabbs(shape))
    private fun isFull(shape: List<AABB>) = covers(shape, full())

    private fun covers(outer: List<AABB>, inner: List<AABB>) = cells(outer, inner).let { it.first.containsAll(it.second) }

    private fun face(shape: Shape?, direction: String): List<AABB> {
        val boxes = aabbs(shape)
        if (boxes.isEmpty()) return emptyList()
        val epsilon = 1.0E-7
        val reaches = when (direction) {
            "east" -> boxes.any { it.max.x >= 1.0 - epsilon }
            "west" -> boxes.any { it.min.x <= epsilon }
            "up" -> boxes.any { it.max.y >= 1.0 - epsilon }
            "down" -> boxes.any { it.min.y <= epsilon }
            "south" -> boxes.any { it.max.z >= 1.0 - epsilon }
            else -> boxes.any { it.min.z <= epsilon }
        }
        if (!reaches) return emptyList()
        return boxes.mapNotNull {
            when (direction) {
                "east" -> if (it.min.x < 1.0 - epsilon && it.max.x > 1.0 - epsilon) AABB(0.0, it.min.y, it.min.z, 1.0, it.max.y, it.max.z) else null
                "west" -> if (it.min.x < epsilon && it.max.x > epsilon) AABB(0.0, it.min.y, it.min.z, 1.0, it.max.y, it.max.z) else null
                "up" -> if (it.min.y < 1.0 - epsilon && it.max.y > 1.0 - epsilon) AABB(it.min.x, 0.0, it.min.z, it.max.x, 1.0, it.max.z) else null
                "down" -> if (it.min.y < epsilon && it.max.y > epsilon) AABB(it.min.x, 0.0, it.min.z, it.max.x, 1.0, it.max.z) else null
                "south" -> if (it.min.z < 1.0 - epsilon && it.max.z > 1.0 - epsilon) AABB(it.min.x, it.min.y, 0.0, it.max.x, it.max.y, 1.0) else null
                else -> if (it.min.z < epsilon && it.max.z > epsilon) AABB(it.min.x, it.min.y, 0.0, it.max.x, it.max.y, 1.0) else null
            }
        }
    }

    private fun hidden(below: Shape?, above: Shape?, direction: String): Boolean {
        val opposite = opposite(direction)
        if (isFull(face(above, opposite))) return true
        val aboveFace = face(above, opposite)
        if (aboveFace.isEmpty()) return false
        val thisFace = face(below, direction)
        if (thisFace.isEmpty()) return false
        return covers(aboveFace, thisFace)
    }

    private fun lightBlocked(first: Shape?, second: Shape?, direction: String): Boolean {
        if (isFull(first) || isFull(second)) return true
        if (aabbs(first).isEmpty() && aabbs(second).isEmpty()) return false
        return covers(face(first, direction) + face(second, opposite(direction)), full())
    }

    private data class Cell(val x: Double, val y: Double, val z: Double)

    private fun AABB.contains(cell: Cell) = cell.x > min.x && cell.x < max.x && cell.y > min.y && cell.y < max.y && cell.z > min.z && cell.z < max.z

    @Test
    fun `all blocks mapped`() {
        assertEquals(org.libreblock.data.registries.blocks.base.BlockBases.bases.keys, BlockShapes.shapes.keys)
    }

    // 1
    @Test
    fun stone() {
        assertFull(outline("stone"))
        assertFull(collision("stone"))
        assertFull(shape("stone").occlusion(emptyMap()))
        assertTrue(org.libreblock.data.registries.blocks.base.BlockBases[minecraft("stone")]!!.occludes)
    }

    // 2, 3
    @Test
    fun slabs() {
        assertShape(listOf(b(0.0, 8.0, 0.0)), outline("oak_slab", props("type" to "top")))
        assertShape(listOf(b(0.0, 8.0, 0.0)), collision("oak_slab", props("type" to "top")))
        assertTrue(shape("oak_slab").lightShape(props("type" to "top")))
        assertFull(outline("oak_slab", props("type" to "double")))
        assertFull(collision("oak_slab", props("type" to "double")))
        assertFalse(shape("oak_slab").lightShape(props("type" to "double")))
    }

    // 4, 5, 6
    @Test
    fun stairs() {
        val straight = props("facing" to "north", "half" to "bottom", "shape" to "straight")
        assertShape(listOf(b(0.0, 0.0, 0.0, 16.0, 8.0, 16.0), b(0.0, 8.0, 0.0, 16.0, 16.0, 8.0)), outline("oak_stairs", straight))
        assertShape(listOf(b(0.0, 0.0, 0.0, 16.0, 8.0, 16.0), b(0.0, 8.0, 8.0, 8.0, 16.0, 16.0), b(0.0, 8.0, 0.0, 16.0, 16.0, 8.0)), outline("oak_stairs", props("facing" to "north", "half" to "bottom", "shape" to "inner_left")))
        assertShape(listOf(b(0.0, 8.0, 0.0, 16.0, 16.0, 16.0), b(8.0, 0.0, 8.0, 16.0, 8.0, 16.0)), outline("oak_stairs", props("facing" to "east", "half" to "top", "shape" to "outer_right")))
    }

    // 7
    @Test
    fun fence() {
        val p = props("north" to true, "south" to true, "east" to false, "west" to false)
        assertShape(listOf(b(6.0, 0.0, 6.0, 10.0, 16.0, 10.0), b(6.0, 0.0, 0.0, 10.0, 16.0, 8.0), b(6.0, 0.0, 8.0, 10.0, 16.0, 16.0)), outline("oak_fence", p))
        assertShape(listOf(b(6.0, 0.0, 6.0, 10.0, 24.0, 10.0), b(6.0, 0.0, 0.0, 10.0, 24.0, 8.0), b(6.0, 0.0, 8.0, 10.0, 24.0, 16.0)), collision("oak_fence", p))
        assertShape(listOf(b(6.0, 0.0, 6.0, 10.0, 16.0, 10.0), b(7.0, 6.0, 0.0, 9.0, 15.0, 8.0), b(7.0, 6.0, 8.0, 9.0, 15.0, 16.0)), shape("oak_fence").occlusion(p))
    }

    // 8
    @Test
    fun wall() {
        val p = props("up" to true, "north" to "low", "south" to "tall", "east" to "none", "west" to "none")
        assertShape(listOf(b(4.0, 0.0, 4.0, 12.0, 16.0, 12.0), b(5.0, 0.0, 0.0, 11.0, 14.0, 11.0), b(5.0, 0.0, 5.0, 11.0, 16.0, 16.0)), outline("cobblestone_wall", p))
        assertShape(listOf(b(4.0, 0.0, 4.0, 12.0, 24.0, 12.0), b(5.0, 0.0, 0.0, 11.0, 24.0, 11.0), b(5.0, 0.0, 5.0, 11.0, 24.0, 16.0)), collision("cobblestone_wall", p))
    }

    @Test
    fun `decoded multipart connections give the wall post and fence arms their collision boxes`() {
        val connected = MultipartDirections.SIDE
        val absent = MultipartDirections.NONE
        assertShape(listOf(b(4.0, 0.0, 4.0, 12.0, 24.0, 12.0)), collision("cobblestone_wall", props("up" to connected)))
        assertShape(listOf(b(6.0, 0.0, 0.0, 10.0, 24.0, 10.0)), collision("oak_fence", props("north" to connected, "south" to absent)))
    }

    // 9
    @Test
    fun fenceGate() {
        val p = props("facing" to "east", "open" to false, "in_wall" to true)
        assertShape(listOf(b(6.0, 0.0, 0.0, 10.0, 13.0, 16.0)), outline("oak_fence_gate", p))
        assertShape(listOf(b(6.0, 0.0, 0.0, 10.0, 24.0, 16.0)), collision("oak_fence_gate", p))
        assertShape(listOf(b(6.0, 5.0, 0.0, 10.0, 24.0, 16.0)), shape("oak_fence_gate").support(p))
        assertShape(listOf(b(7.0, 2.0, 0.0, 9.0, 13.0, 2.0), b(7.0, 2.0, 14.0, 9.0, 13.0, 16.0)), shape("oak_fence_gate").occlusion(p))
    }

    // 10
    @Test
    fun door() {
        assertShape(listOf(b(13.0, 0.0, 0.0)), outline("oak_door", props("facing" to "north", "open" to true, "hinge" to "right")))
    }

    // 11, 12
    @Test
    fun trapdoor() {
        assertShape(listOf(b(0.0, 13.0, 0.0)), outline("oak_trapdoor", props("open" to false, "half" to "top")))
        assertShape(listOf(b(0.0, 0.0, 0.0, 3.0, 16.0, 16.0)), outline("oak_trapdoor", props("open" to true, "facing" to "east")))
    }

    // 13
    @Test
    fun button() {
        assertShape(listOf(b(6.0, 0.0, 5.0, 10.0, 2.0, 11.0)), outline("stone_button", props("face" to "floor", "facing" to "east", "powered" to false)))
        assertNone(collision("stone_button"))
    }

    // 14
    @Test
    fun lever() {
        assertShape(listOf(b(5.0, 10.0, 4.0, 11.0, 16.0, 12.0)), outline("lever", props("face" to "ceiling", "facing" to "north")))
    }

    // 15, 16
    @Test
    fun snow() {
        assertShape(listOf(b(0.0, 0.0, 0.0, 16.0, 2.0, 16.0)), outline("snow", props("layers" to 1)))
        assertNone(collision("snow", props("layers" to 1)))
        assertShape(listOf(b(0.0, 0.0, 0.0, 16.0, 2.0, 16.0)), shape("snow").support(props("layers" to 1)))
        assertShape(listOf(b(0.0, 0.0, 0.0, 16.0, 2.0, 16.0)), shape("snow").visual(props("layers" to 1)))
        assertFull(outline("snow", props("layers" to 8)))
        assertShape(listOf(b(0.0, 0.0, 0.0, 16.0, 14.0, 16.0)), collision("snow", props("layers" to 8)))
    }

    // 17, 18
    @Test
    fun flowers() {
        assertShape(listOf(b(1.0, 0.0, 1.0, 7.0, 10.0, 7.0)), outline("dandelion"))
        assertNone(collision("dandelion"))
        val poppy = aabbs(outline("dandelion", x = 1)).single()
        assertEquals(6.8666668 / 16, poppy.min.x, 1.0E-6)
        assertEquals(4.7333333 / 16, poppy.min.z, 1.0E-6)
        assertEquals(12.8666668 / 16, poppy.max.x, 1.0E-6)
        assertEquals(10.7333333 / 16, poppy.max.z, 1.0E-6)
    }

    // 19
    @Test
    fun pointedDripstone() {
        val p = props("thickness" to "tip", "vertical_direction" to "down")
        assertShape(listOf(b(3.0, 5.0, 3.0, 9.0, 16.0, 9.0)), outline("pointed_dripstone", p))
        assertShape(listOf(b(3.0, 5.0, 3.0, 9.0, 16.0, 9.0)), collision("pointed_dripstone", p))
    }

    // 20
    @Test
    fun bamboo() {
        assertShape(listOf(b(-1.0, 0.0, -1.0, 9.0, 16.0, 9.0)), outline("bamboo", props("leaves" to "large")))
        assertShape(listOf(b(2.5, 0.0, 2.5, 5.5, 16.0, 5.5)), collision("bamboo", props("leaves" to "large")))
    }

    // 21
    @Test
    fun shortGrass() {
        assertShape(listOf(b(2.0, 0.0, 2.0, 14.0, 13.0, 14.0)), outline("short_grass", x = 1))
    }

    // 22, 23, 24, 25, 120
    @Test
    fun scaffolding() {
        val p = props("distance" to 0, "bottom" to false)
        assertFull(outline("scaffolding", p, context = ShapeContext(item = minecraft("scaffolding"), entityBottom = 0.5, placement = true)))
        assertNone(collision("scaffolding", p, context = ShapeContext(item = minecraft("scaffolding"), entityBottom = 0.5, placement = true)))
        assertShape(listOf(b(0.0, 0.0, 0.0, 16.0, 2.0, 16.0)), collision("scaffolding", props("distance" to 1, "bottom" to true), context = ShapeContext(entityBottom = 0.5, entityContext = true)))
        assertShape(listOf(b(0.0, 0.0, 0.0, 16.0, 2.0, 16.0)), collision("scaffolding", props("distance" to 1, "bottom" to true), context = ShapeContext(entityBottom = 1.0, sneaking = true, entityContext = true)))
        assertShape(aabbs(outline("scaffolding", p)), outline("scaffolding", p, context = ShapeContext(placement = true)))
        assertNone(collision("scaffolding", p, context = ShapeContext(placement = true)))
        val stable = listOf(b(0.0, 14.0, 0.0), b(0.0, 0.0, 0.0, 2.0, 16.0, 2.0), b(14.0, 0.0, 0.0, 16.0, 16.0, 2.0), b(14.0, 0.0, 14.0, 16.0, 16.0, 16.0), b(0.0, 0.0, 14.0, 2.0, 16.0, 16.0))
        assertShape(stable, shape("scaffolding").support(props("distance" to 0, "bottom" to true)))
        assertShape(stable, shape("scaffolding").support(props("distance" to 0, "bottom" to false)))
    }

    // 26, 27, 28
    @Test
    fun powderSnow() {
        val walk = ShapeContext(entityBottom = 1.0, walkOnPowderSnow = true, entityContext = true)
        assertFull(collision("powder_snow", context = walk))
        val sneak = ShapeContext(entityBottom = 1.0, walkOnPowderSnow = true, sneaking = true, entityContext = true)
        assertNone(collision("powder_snow", context = sneak))
        assertFull(shape("powder_snow").entityInside(emptyMap(), context = sneak))
        assertShape(listOf(b(0.0, 0.0, 0.0, 16.0, 14.3999996185302734375, 16.0)), collision("powder_snow", context = ShapeContext(fallDistance = 3.0f, entityContext = true)))
    }

    // 29, 30, 31, 175
    @Test
    fun liquids() {
        assertShape(listOf(b(0.0, 0.0, 0.0, 16.0, 8.0, 16.0)), collision("lava", props("level" to 0), context = ShapeContext(entityBottom = 0.5, fluidWalker = true, entityContext = true)))
        assertNone(collision("lava", props("level" to 0), context = ShapeContext(entityBottom = 0.5, fluidWalker = true, entityContext = true, fluidAbove = minecraft("lava"))))
        assertNone(collision("water", props("level" to 0), context = ShapeContext(entityBottom = 0.5, fluidWalker = true, entityContext = true)))
        assertNone(collision("lava", props("level" to 0), context = ShapeContext(entityBottom = 0.5, fluidWalker = true, entityContext = true, fluidAbove = minecraft("lava"))))
        assertNone(outline("water", props("level" to 0)))
    }

    // 32, 121
    @Test
    fun lightAndFluid() {
        assertFull(outline("light", context = ShapeContext(item = minecraft("light"))))
        assertNone(collision("light", context = ShapeContext(item = minecraft("light"))))
        assertFull(collision("water", props("level" to 0), context = ShapeContext(fluidsSolid = true)))
        assertNone(outline("water", props("level" to 0), context = ShapeContext(fluidsSolid = true)))
    }

    // 33
    @Test
    fun chest() {
        assertShape(listOf(b(1.0, 0.0, 1.0, 16.0, 14.0, 15.0)), outline("chest", props("type" to "left", "facing" to "north")))
    }

    // 34
    @Test
    fun bed() {
        assertShape(listOf(b(0.0, 3.0, 0.0, 16.0, 9.0, 16.0), b(13.0, 0.0, 13.0, 16.0, 3.0, 16.0), b(0.0, 0.0, 13.0, 3.0, 3.0, 16.0)), outline("red_bed", props("part" to "foot", "facing" to "north")))
    }

    // 35, 108
    @Test
    fun hopper() {
        val down = outline("hopper", props("facing" to "down"))
        assertShape(listOf(b(0.0, 10.0, 0.0, 16.0, 11.0, 16.0), b(0.0, 11.0, 0.0, 2.0, 16.0, 16.0), b(14.0, 11.0, 0.0, 16.0, 16.0, 16.0), b(2.0, 11.0, 0.0, 14.0, 16.0, 2.0), b(2.0, 11.0, 14.0, 14.0, 16.0, 16.0), b(4.0, 4.0, 4.0, 12.0, 10.0, 12.0), b(6.0, 0.0, 6.0, 10.0, 6.0, 10.0)), down)
        assertShape(listOf(b(2.0, 11.0, 2.0, 14.0, 16.0, 14.0)), shape("hopper").interaction(props("facing" to "down")))
        assertShape(listOf(b(2.0, 11.0, 2.0, 14.0, 16.0, 14.0), b(12.0, 8.0, 6.0, 16.0, 10.0, 10.0)), shape("hopper").interaction(props("facing" to "east")))
    }

    // 36, 106, 107
    @Test
    fun cauldrons() {
        val cauldron = listOf(b(0.0, 3.0, 0.0, 16.0, 4.0, 16.0), b(0.0, 4.0, 0.0, 2.0, 16.0, 16.0), b(14.0, 4.0, 0.0, 16.0, 16.0, 16.0), b(2.0, 4.0, 0.0, 14.0, 16.0, 2.0), b(2.0, 4.0, 14.0, 14.0, 16.0, 16.0), b(0.0, 0.0, 0.0, 4.0, 3.0, 2.0), b(0.0, 0.0, 0.0, 2.0, 3.0, 4.0), b(12.0, 0.0, 0.0, 16.0, 3.0, 2.0), b(14.0, 0.0, 0.0, 16.0, 3.0, 4.0), b(0.0, 0.0, 14.0, 4.0, 3.0, 16.0), b(0.0, 0.0, 12.0, 2.0, 3.0, 16.0), b(12.0, 0.0, 14.0, 16.0, 3.0, 16.0), b(14.0, 0.0, 12.0, 16.0, 3.0, 16.0))
        assertShape(cauldron + b(2.0, 4.0, 2.0, 14.0, 12.0, 14.0), shape("water_cauldron").entityInside(props("level" to 2)))
        assertShape(listOf(b(2.0, 4.0, 2.0, 14.0, 16.0, 14.0)), shape("cauldron").interaction(emptyMap()))
        assertShape(cauldron + b(2.0, 4.0, 2.0, 14.0, 15.0, 14.0), shape("lava_cauldron").entityInside(emptyMap()))
    }

    // 37
    @Test
    fun composter() {
        val p = props("level" to 3)
        assertShape(listOf(b(0.0, 0.0, 0.0, 16.0, 7.0, 16.0), b(0.0, 7.0, 0.0, 2.0, 16.0, 16.0), b(14.0, 7.0, 0.0, 16.0, 16.0, 16.0), b(2.0, 7.0, 0.0, 14.0, 16.0, 2.0), b(2.0, 7.0, 14.0, 14.0, 16.0, 16.0)), outline("composter", p))
        assertShape(listOf(b(0.0, 0.0, 0.0, 16.0, 2.0, 16.0), b(0.0, 2.0, 0.0, 2.0, 16.0, 16.0), b(14.0, 2.0, 0.0, 16.0, 16.0, 16.0), b(2.0, 2.0, 0.0, 14.0, 16.0, 2.0), b(2.0, 2.0, 14.0, 14.0, 16.0, 16.0)), collision("composter", p))
        assertFull(shape("composter").interaction(p))
    }

    // 38, 39
    @Test
    fun cakeAndCandles() {
        assertShape(listOf(b(7.0, 0.0, 1.0, 15.0, 8.0, 15.0)), outline("cake", props("bites" to 3)))
        assertShape(listOf(b(5.0, 0.0, 6.0, 10.0, 6.0, 11.0)), outline("candle", props("candles" to 3)))
    }

    // 40
    @Test
    fun cocoa() {
        assertShape(listOf(b(4.0, 3.0, 7.0, 12.0, 12.0, 15.0)), outline("cocoa", props("age" to 2, "facing" to "south")))
    }

    // 41
    @Test
    fun amethyst() {
        assertShape(listOf(b(3.0, 9.0, 3.0, 13.0, 16.0, 13.0)), outline("amethyst_cluster", props("facing" to "down")))
    }

    // 42, 43, 44, 75, 76
    @Test
    fun hangingSigns() {
        assertShape(listOf(b(7.0, 0.0, 1.0, 9.0, 10.0, 15.0)), outline("oak_hanging_sign", props("rotation" to 4)))
        assertNone(collision("oak_hanging_sign", props("rotation" to 4)))
        assertShape(listOf(b(3.0, 0.0, 3.0, 13.0, 16.0, 13.0)), outline("oak_hanging_sign", props("rotation" to 2)))
        assertShape(listOf(b(1.0, 0.0, 7.0, 15.0, 10.0, 9.0)), outline("oak_hanging_sign", props("rotation" to 8)))
        assertShape(listOf(b(7.0, 0.0, 1.0, 9.0, 10.0, 15.0)), outline("oak_hanging_sign", props("rotation" to 12)))
        assertShape(listOf(b(6.0, 14.0, 0.0, 10.0, 16.0, 16.0), b(7.0, 0.0, 1.0, 9.0, 10.0, 15.0)), outline("oak_wall_hanging_sign", props("facing" to "east")))
        assertShape(listOf(b(6.0, 14.0, 0.0, 10.0, 16.0, 16.0)), collision("oak_wall_hanging_sign", props("facing" to "east")))
    }

    // 45, 46
    @Test
    fun pistons() {
        assertShape(listOf(b(0.0, 12.0, 0.0, 16.0, 16.0, 16.0), b(6.0, -4.0, 6.0, 10.0, 12.0, 10.0)), outline("piston_head", props("facing" to "up", "short" to false)))
        assertShape(listOf(b(4.0, 0.0, 0.0, 16.0, 16.0, 16.0)), outline("piston", props("extended" to true, "facing" to "west")))
        assertTrue(shape("piston").lightShape(props("extended" to true)))
    }

    // 47, 122, 123, 124
    @Test
    fun movingPiston() {
        assertShape(listOf(b(-8.0, 0.0, 0.0, 8.0, 16.0, 16.0)), collision("moving_piston", context = ShapeContext(movingPiston = MovingPiston(minecraft("stone"), emptyMap(), "east", true, false, 0.5))))
        val piston = MovingPiston(minecraft("sticky_piston"), mapOf("facing" to "north", "extended" to true), "north", false, true, 0.5)
        assertShape(listOf(b(0.0, 0.0, 4.0), b(0.0, 0.0, -8.0, 16.0, 16.0, -4.0), b(6.0, 6.0, -4.0, 10.0, 10.0, 12.0)), collision("moving_piston", context = ShapeContext(movingPiston = piston)))
        assertShape(listOf(b(0.0, 0.0, 4.0), b(0.0, 0.0, -2.0, 16.0, 16.0, 2.0), b(6.0, 6.0, 2.0, 10.0, 10.0, 14.0)), collision("moving_piston", context = ShapeContext(movingPiston = piston.copy(progress = 0.875))))
        assertShape(listOf(b(0.0, 0.0, 4.0)), collision("moving_piston", context = ShapeContext(movingPiston = piston, movingDirection = "south")))
        assertShape(listOf(b(0.0, 0.0, 4.0), b(0.0, 0.0, -8.0, 16.0, 16.0, -4.0), b(6.0, 6.0, -4.0, 10.0, 10.0, 12.0)), collision("moving_piston", context = ShapeContext(movingPiston = piston, movingDirection = "north")))
        val stone = MovingPiston(minecraft("stone"), emptyMap(), "east", true, false, 0.5)
        assertNone(collision("moving_piston", context = ShapeContext(movingPiston = stone, movingDirection = "east")))
        assertShape(listOf(b(-8.0, 0.0, 0.0, 8.0, 16.0, 16.0)), collision("moving_piston", context = ShapeContext(movingPiston = stone, movingDirection = "west")))
        assertFull(collision("moving_piston", context = ShapeContext(movingPiston = stone.copy(progress = 1.0), movingDirection = "east")))
    }

    // 48
    @Test
    fun glowLichen() {
        assertShape(listOf(b(0.0, 0.0, 0.0, 16.0, 1.0, 16.0), b(0.0, 0.0, 0.0, 16.0, 16.0, 1.0)), outline("glow_lichen", props("down" to true, "north" to true, "east" to false, "south" to false, "west" to false, "up" to false)))
    }

    // 49
    @Test
    fun redstoneWire() {
        assertShape(listOf(b(3.0, 0.0, 3.0, 13.0, 1.0, 13.0), b(3.0, 0.0, 0.0, 13.0, 1.0, 8.0), b(3.0, 0.0, 0.0, 13.0, 16.0, 1.0), b(8.0, 0.0, 3.0, 16.0, 1.0, 13.0)), outline("redstone_wire", props("north" to "up", "east" to "side", "south" to "none", "west" to "none")))
    }

    @Test
    fun tripwire() {
        val p = props("attached" to true, "disarmed" to false, "powered" to false, "north" to false, "east" to false, "south" to false, "west" to false)
        assertShape(listOf(b(0.0, 1.0, 0.0, 16.0, 2.5, 16.0)), outline("tripwire", p))
        assertNone(collision("tripwire", p))
        assertShape(listOf(b(0.0, 1.0, 0.0, 16.0, 2.5, 16.0)), shape("tripwire").entityInside(p))
    }

    // 50, 51
    @Test
    fun pinkPetals() {
        assertShape(listOf(b(0.0, 0.0, 0.0, 16.0, 3.0, 8.0)), outline("pink_petals", props("facing" to "east", "flower_amount" to 2)))
        assertShape(listOf(b(0.0, 0.0, 0.0, 16.0, 3.0, 16.0)), outline("pink_petals", props("facing" to "north", "flower_amount" to 3)))
    }

    // 52
    @Test
    fun bigDripleaf() {
        val p = props("tilt" to "partial", "facing" to "north")
        assertShape(listOf(b(0.0, 11.0, 0.0, 16.0, 13.0, 16.0), b(5.0, 0.0, 9.0, 11.0, 13.0, 15.0)), outline("big_dripleaf", p))
        assertShape(listOf(b(0.0, 11.0, 0.0, 16.0, 13.0, 16.0)), collision("big_dripleaf", p))
    }

    // 53
    @Test
    fun bell() {
        assertShape(listOf(b(5.0, 6.0, 5.0, 11.0, 13.0, 11.0), b(4.0, 4.0, 4.0, 12.0, 6.0, 12.0), b(3.0, 13.0, 7.0, 16.0, 15.0, 9.0)), outline("bell", props("attachment" to "single_wall", "facing" to "east")))
    }

    // 54
    @Test
    fun grindstone() {
        assertShape(listOf(b(4.0, 2.0, 4.0, 12.0, 14.0, 16.0), b(12.0, 6.0, 0.0, 14.0, 10.0, 9.0), b(12.0, 5.0, 7.0, 14.0, 11.0, 13.0), b(2.0, 6.0, 0.0, 4.0, 10.0, 9.0), b(2.0, 5.0, 7.0, 4.0, 11.0, 13.0)), outline("grindstone", props("face" to "wall", "facing" to "south")))
    }

    // 55, 56
    @Test
    fun pitcherCrop() {
        assertNone(outline("pitcher_crop", props("half" to "upper", "age" to 1)))
        assertNone(collision("pitcher_crop", props("half" to "upper", "age" to 1)))
        val upper = props("half" to Halves.UPPER, "age" to 3)
        assertShape(listOf(b(3.0, 0.0, 3.0, 13.0, 11.0, 13.0)), outline("pitcher_crop", upper))
        assertNone(collision("pitcher_crop", upper))
        assertShape(listOf(b(3.0, -1.0, 3.0, 13.0, 16.0, 13.0)), outline("pitcher_crop", props("half" to "lower", "age" to 4)))
        assertShape(listOf(b(3.0, -1.0, 3.0, 13.0, 5.0, 13.0)), collision("pitcher_crop", props("half" to "lower", "age" to 4)))
    }

    // 57, 104, 105
    @Test
    fun shulker() {
        assertShape(listOf(b(0.0, 0.0, 0.0, 16.0, 24.0, 16.0)), outline("shulker_box", props("facing" to "up"), context = ShapeContext(lid = 1.0)))
        assertShape(listOf(b(0.0, 0.0, 0.0, 16.0, 24.0, 16.0)), collision("shulker_box", props("facing" to "up"), context = ShapeContext(lid = 1.0)))
        assertShape(listOf(b(0.0, 0.0, 0.0, 16.0, 1.0, 16.0)), shape("shulker_box").support(props("facing" to "up"), context = ShapeContext(lid = 1.0)))
        assertFull(shape("shulker_box").support(props("facing" to "up")))
        assertShape(listOf(b(0.0, 0.0, 0.0, 24.0, 16.0, 16.0)), outline("shulker_box", props("facing" to "east"), context = ShapeContext(lid = 1.0)))
        assertShape(listOf(b(0.0, 0.0, 0.0, 1.0, 16.0, 16.0)), shape("shulker_box").support(props("facing" to "east"), context = ShapeContext(lid = 1.0)))
        assertShape(listOf(b(0.0, 0.0, 0.0, 16.0, 1.0, 16.0)), shape("shulker_box").support(props("facing" to "up"), context = ShapeContext(lid = 0.0, closed = false)))
        assertFull(shape("shulker_box").support(props("facing" to "up"), context = ShapeContext(lid = 0.0, closed = true)))
    }

    // 58, 59, 60
    @Test
    fun faceCulling() {
        val bottom = outline("stone_slab", props("type" to "bottom"))
        val top = outline("stone_slab", props("type" to "top"))
        assertTrue(hidden(bottom, bottom, "east"))
        assertFalse(hidden(bottom, top, "east"))
        assertFalse(hidden(outline("stone"), bottom, "down"))
    }

    // 61, 62, 63
    @Test
    fun lightPassage() {
        assertFalse(lightBlocked(null, shape("stone_slab").occlusion(props("type" to "bottom")), "down"))
        assertTrue(lightBlocked(null, shape("stone_slab").occlusion(props("type" to "top")), "down"))
        assertFalse(lightBlocked(null, null, "down"))
    }

    // 64, 109
    @Test
    fun sinking() {
        assertFull(outline("mud"))
        assertShape(listOf(b(0.0, 0.0, 0.0, 16.0, 14.0, 16.0)), collision("mud"))
        assertFull(shape("mud").support(emptyMap()))
        assertFull(shape("mud").visual(emptyMap()))
        assertFull(outline("soul_sand"))
        assertShape(listOf(b(0.0, 0.0, 0.0, 16.0, 14.0, 16.0)), collision("soul_sand"))
        assertFull(shape("soul_sand").support(emptyMap()))
        assertFull(shape("soul_sand").visual(emptyMap()))
    }

    // 65
    @Test
    fun ironBars() {
        assertShape(listOf(b(7.0, 0.0, 7.0, 9.0, 16.0, 9.0), b(8.0, 0.0, 7.0, 16.0, 16.0, 9.0)), outline("iron_bars", props("east" to true)))
        assertShape(listOf(b(7.0, 0.0, 7.0, 9.0, 16.0, 9.0), b(8.0, 0.0, 7.0, 16.0, 16.0, 9.0)), collision("iron_bars", props("east" to true)))
        assertNone(shape("iron_bars").visual(props("east" to true)))
    }

    // 66
    @Test
    fun tallGrass() {
        assertFull(outline("tall_grass"))
        assertNone(collision("tall_grass"))
    }

    // 67-74
    @Test
    fun wallThin() {
        assertShape(listOf(b(0.0, 4.5, 14.0, 16.0, 12.5, 16.0)), outline("oak_wall_sign", props("facing" to "north")))
        assertNone(collision("oak_wall_sign", props("facing" to "north")))
        assertShape(listOf(b(0.0, 0.0, 14.0, 16.0, 12.5, 16.0)), outline("white_wall_banner", props("facing" to "north")))
        assertNone(collision("white_wall_banner", props("facing" to "north")))
        assertShape(listOf(b(5.5, 3.0, 11.0, 10.5, 13.0, 16.0)), outline("wall_torch", props("facing" to "north")))
        assertNone(collision("wall_torch", props("facing" to "north")))
        assertShape(listOf(b(4.0, 4.0, 8.0, 12.0, 12.0, 16.0)), outline("skeleton_wall_skull", props("facing" to "north")))
        assertShape(listOf(b(4.0, 4.0, 8.0, 12.0, 12.0, 16.0)), collision("skeleton_wall_skull", props("facing" to "north")))
        assertShape(listOf(b(3.0, 4.0, 8.0, 13.0, 12.0, 16.0)), outline("piglin_wall_head", props("facing" to "north")))
        assertShape(listOf(b(3.0, 4.0, 8.0, 13.0, 12.0, 16.0)), collision("piglin_wall_head", props("facing" to "north")))
        assertShape(listOf(b(0.0, 0.0, 13.0)), outline("ladder", props("facing" to "north")))
        assertShape(listOf(b(0.0, 0.0, 13.0)), collision("ladder", props("facing" to "north")))
        assertShape(listOf(b(5.0, 0.0, 10.0, 11.0, 10.0, 16.0)), outline("tripwire_hook", props("facing" to "north")))
        assertNone(collision("tripwire_hook", props("facing" to "north")))
        assertShape(listOf(b(0.0, 4.0, 5.0, 16.0, 12.0, 16.0)), outline("tube_coral_wall_fan", props("facing" to "north")))
        assertNone(collision("tube_coral_wall_fan", props("facing" to "north")))
    }

    // 77, 78
    @Test
    fun lanterns() {
        assertShape(listOf(b(5.0, 0.0, 5.0, 11.0, 7.0, 11.0), b(6.0, 7.0, 6.0, 10.0, 9.0, 10.0)), outline("lantern", props("hanging" to false)))
        assertShape(listOf(b(5.0, 0.0, 5.0, 11.0, 7.0, 11.0), b(6.0, 7.0, 6.0, 10.0, 9.0, 10.0)), collision("lantern", props("hanging" to false)))
        assertShape(listOf(b(5.0, 1.0, 5.0, 11.0, 8.0, 11.0), b(6.0, 8.0, 6.0, 10.0, 10.0, 10.0)), outline("lantern", props("hanging" to true)))
        assertShape(listOf(b(5.0, 1.0, 5.0, 11.0, 8.0, 11.0), b(6.0, 8.0, 6.0, 10.0, 10.0, 10.0)), collision("lantern", props("hanging" to true)))
    }

    // 79, 80, 81
    @Test
    fun rods() {
        assertShape(listOf(b(6.5, 0.0, 6.5, 9.5, 16.0, 9.5)), outline("iron_chain", props("axis" to "y")))
        assertShape(listOf(b(6.5, 0.0, 6.5, 9.5, 16.0, 9.5)), collision("iron_chain", props("axis" to "y")))
        assertShape(listOf(b(6.0, 0.0, 6.0, 10.0, 16.0, 10.0)), outline("end_rod", props("facing" to "up")))
        assertShape(listOf(b(6.0, 0.0, 6.0, 10.0, 16.0, 10.0)), collision("end_rod", props("facing" to "up")))
        assertShape(listOf(b(0.0, 0.0, 6.0, 16.0, 16.0, 10.0)), outline("nether_portal", props("axis" to "x")))
        assertNone(collision("nether_portal", props("axis" to "x")))
    }

    // 82, 83, 84, 85
    @Test
    fun headsAndPots() {
        assertShape(listOf(b(4.0, 0.0, 4.0, 12.0, 8.0, 12.0)), outline("skeleton_skull"))
        assertShape(listOf(b(4.0, 0.0, 4.0, 12.0, 8.0, 12.0)), collision("skeleton_skull"))
        assertShape(listOf(b(3.0, 0.0, 3.0, 13.0, 8.0, 13.0)), outline("piglin_head"))
        assertShape(listOf(b(3.0, 0.0, 3.0, 13.0, 8.0, 13.0)), collision("piglin_head"))
        assertShape(listOf(b(4.0, 0.0, 4.0, 12.0, 8.5, 12.0)), outline("dragon_head"))
        assertShape(listOf(b(4.0, 0.0, 4.0, 12.0, 8.0, 12.0)), collision("dragon_head"))
        assertShape(listOf(b(5.0, 0.0, 5.0, 11.0, 6.0, 11.0)), outline("flower_pot"))
        assertShape(listOf(b(5.0, 0.0, 5.0, 11.0, 6.0, 11.0)), collision("flower_pot"))
    }

    // 86
    @Test
    fun anvil() {
        assertShape(listOf(b(2.0, 0.0, 2.0, 14.0, 4.0, 14.0), b(4.0, 4.0, 3.0, 12.0, 5.0, 13.0), b(6.0, 5.0, 4.0, 10.0, 10.0, 12.0), b(3.0, 10.0, 0.0, 13.0, 16.0, 16.0)), outline("anvil", props("facing" to "north")))
    }

    // 87, 88, 89
    @Test
    fun smallShapes() {
        assertShape(listOf(b(2.0, 0.0, 2.0, 14.0, 6.0, 14.0)), outline("sea_pickle", props("pickles" to 3)))
        assertShape(listOf(b(2.0, 0.0, 2.0, 14.0, 6.0, 14.0)), collision("sea_pickle", props("pickles" to 3)))
        assertShape(listOf(b(1.0, 0.0, 1.0, 15.0, 7.0, 15.0)), outline("turtle_egg", props("eggs" to 2)))
        assertShape(listOf(b(1.0, 0.0, 1.0, 15.0, 7.0, 15.0)), collision("turtle_egg", props("eggs" to 2)))
        val frame = props("eye" to true)
        assertShape(listOf(b(0.0, 0.0, 0.0, 16.0, 13.0, 16.0), b(4.0, 13.0, 4.0, 12.0, 16.0, 12.0)), outline("end_portal_frame", frame))
        assertShape(listOf(b(0.0, 0.0, 0.0, 16.0, 13.0, 16.0), b(4.0, 13.0, 4.0, 12.0, 16.0, 12.0)), collision("end_portal_frame", frame))
        assertTrue(shape("end_portal_frame").lightShape(frame))
    }

    // 90, 91, 92
    @Test
    fun shelves() {
        assertShape(listOf(b(0.0, 12.0, 11.0, 16.0, 16.0, 13.0), b(0.0, 0.0, 13.0, 16.0, 16.0, 16.0), b(0.0, 0.0, 11.0, 16.0, 4.0, 13.0)), outline("oak_shelf", props("facing" to "north")))
        assertTrue(shape("oak_shelf").lightShape(props("facing" to "north")))
        assertShape(listOf(b(3.0, 9.0, 9.0, 13.0, 11.0, 16.0), b(5.0, 8.0, 12.0, 11.0, 9.0, 16.0)), outline("shelf_mushroom", props("facing" to "north", "age" to 0)))
        assertShape(listOf(b(1.0, 8.0, 6.0, 15.0, 11.0, 16.0), b(4.0, 6.0, 10.0, 12.0, 8.0, 16.0)), outline("shelf_mushroom", props("facing" to "north", "age" to 1)))
    }

    // 93
    @Test
    fun chorusPlant() {
        assertShape(listOf(b(3.0, 3.0, 3.0, 13.0, 13.0, 13.0), b(3.0, 3.0, 0.0, 13.0, 13.0, 8.0)), outline("chorus_plant", props("north" to true, "east" to false, "south" to false, "west" to false, "up" to false, "down" to false)))
        assertShape(listOf(b(3.0, 3.0, 3.0, 13.0, 13.0, 13.0), b(3.0, 3.0, 0.0, 13.0, 13.0, 8.0)), collision("chorus_plant", props("north" to true, "east" to false, "south" to false, "west" to false, "up" to false, "down" to false)))
    }

    // 94, 95
    @Test
    fun hangingMoss() {
        assertShape(listOf(b(1.0, 2.0, 1.0, 15.0, 16.0, 15.0)), outline("pale_hanging_moss", props("tip" to true)))
        assertNone(collision("pale_hanging_moss", props("tip" to true)))
        assertShape(listOf(b(1.0, 0.0, 1.0, 15.0, 16.0, 15.0)), outline("pale_hanging_moss", props("tip" to false)))
        assertNone(collision("pale_hanging_moss", props("tip" to false)))
    }

    // 96, 97
    @Test
    fun lecternAndShrieker() {
        val p = props("facing" to "north")
        assertShape(listOf(b(0.0, 0.0, 0.0, 16.0, 2.0, 16.0), b(4.0, 2.0, 4.0, 12.0, 14.0, 12.0), b(0.0, 10.0, 1.0, 16.0, 14.0, 5.333333), b(0.0, 12.0, 5.333333, 16.0, 16.0, 9.666667), b(0.0, 14.0, 9.666667, 16.0, 18.0, 14.0)), outline("lectern", p))
        assertShape(listOf(b(0.0, 0.0, 0.0, 16.0, 2.0, 16.0), b(4.0, 2.0, 4.0, 12.0, 14.0, 12.0)), collision("lectern", p))
        assertShape(listOf(b(0.0, 0.0, 0.0, 16.0, 2.0, 16.0), b(4.0, 2.0, 4.0, 12.0, 14.0, 12.0)), shape("lectern").occlusion(p))
        assertTrue(shape("lectern").lightShape(p))
        assertFull(outline("sculk_shrieker"))
        assertShape(listOf(b(0.0, 0.0, 0.0, 16.0, 8.0, 16.0)), collision("sculk_shrieker"))
        assertShape(listOf(b(0.0, 0.0, 0.0, 16.0, 8.0, 16.0)), shape("sculk_shrieker").occlusion(emptyMap()))
        assertTrue(shape("sculk_shrieker").lightShape(emptyMap()))
    }

    // 98-101
    @Test
    fun paleMossCarpet() {
        val tall = props("bottom" to false, "north" to "tall", "east" to "none", "south" to "none", "west" to "none")
        assertShape(listOf(b(0.0, 0.0, 0.0, 16.0, 16.0, 1.0)), outline("pale_moss_carpet", tall))
        assertNone(collision("pale_moss_carpet", tall))
        val low = props("bottom" to false, "north" to "low", "east" to "none", "south" to "none", "west" to "none")
        assertShape(listOf(b(0.0, 0.0, 0.0, 16.0, 10.0, 1.0)), outline("pale_moss_carpet", low))
        assertNone(collision("pale_moss_carpet", low))
        val bottom = props("bottom" to true, "north" to "tall", "east" to "none", "south" to "none", "west" to "none")
        assertShape(listOf(b(0.0, 0.0, 0.0, 16.0, 1.0, 16.0)), collision("pale_moss_carpet", bottom))
        assertShape(listOf(b(0.0, 0.0, 0.0, 16.0, 1.0, 16.0), b(0.0, 0.0, 0.0, 16.0, 16.0, 1.0)), outline("pale_moss_carpet", bottom))
        assertFull(outline("pale_moss_carpet", props("bottom" to false, "north" to "none", "east" to "none", "south" to "none", "west" to "none")))
        assertNone(collision("pale_moss_carpet", props("bottom" to false, "north" to "none", "east" to "none", "south" to "none", "west" to "none")))
    }

    // 102, 103
    @Test
    fun strawBed() {
        assertShape(listOf(b(0.0, 0.0, 0.0, 16.0, 4.0, 16.0), b(0.0, 0.0, 0.0, 16.0, 5.0, 8.0)), outline("straw_bed", props("part" to "head", "facing" to "north")))
        assertShape(listOf(b(0.0, 0.0, 0.0, 16.0, 4.0, 16.0)), outline("straw_bed", props("part" to "foot", "facing" to "north")))
    }

    // 110-113
    @Test
    fun simpleShapes() {
        assertFull(outline("oak_leaves"))
        assertFull(collision("oak_leaves"))
        assertNone(shape("oak_leaves").support(emptyMap()))
        assertFull(outline("honey_block"))
        assertShape(listOf(b(1.0, 0.0, 1.0, 15.0, 15.0, 15.0)), collision("honey_block"))
        assertFull(shape("honey_block").support(emptyMap()))
        assertFull(outline("chorus_flower"))
        assertFull(collision("chorus_flower"))
        assertShape(listOf(b(1.0, 0.0, 1.0, 15.0, 15.0, 15.0)), shape("chorus_flower").support(emptyMap()))
        assertFull(outline("glass"))
        assertFull(collision("glass"))
        assertNone(shape("glass").visual(emptyMap()))
    }

    // 114, 115, 116
    @Test
    fun offsets() {
        assertShape(listOf(b(3.0, 13.0, 3.0, 5.0, 16.0, 5.0)), outline("mangrove_propagule", props("hanging" to true, "age" to 0)))
        assertNone(collision("mangrove_propagule", props("hanging" to true, "age" to 0)))
        assertShape(listOf(b(3.0, 0.0, 3.0, 5.0, 16.0, 5.0)), outline("mangrove_propagule", props("hanging" to true, "age" to 4)))
        assertNone(collision("mangrove_propagule", props("hanging" to true, "age" to 4)))
        assertShape(listOf(b(5.0, 5.0, 5.0, 11.0, 16.0, 11.0)), outline("icicle", props("thickness" to "tip", "vertical_direction" to "down")))
        assertShape(listOf(b(5.0, 5.0, 5.0, 11.0, 16.0, 11.0)), collision("icicle", props("thickness" to "tip", "vertical_direction" to "down")))
    }

    // 117, 118, 119
    @Test
    fun platesAndRails() {
        assertShape(listOf(b(1.0, 0.0, 1.0, 15.0, 0.5, 15.0)), outline("light_weighted_pressure_plate", props("power" to 5)))
        assertNone(collision("light_weighted_pressure_plate", props("power" to 5)))
        assertShape(listOf(b(0.0, 0.0, 0.0, 16.0, 8.0, 16.0)), outline("rail", props("shape" to "ascending_north")))
        assertNone(collision("rail", props("shape" to "ascending_north")))
        assertShape(listOf(b(0.0, 0.0, 0.0, 16.0, 2.0, 16.0)), outline("rail", props("shape" to "north_south")))
        assertNone(collision("rail", props("shape" to "north_south")))
    }

    // 125, 126, 127
    @Test
    fun experimentalMinecart() {
        val context = ShapeContext(minecartBelow = BlockPosition(0, -1, 0), minecartNeighbour = BlockPosition(1, 0, 0))
        assertNone(shape("stone").collision(emptyMap(), BlockPosition(0, -1, 0), context))
        assertNone(shape("stone").collision(emptyMap(), BlockPosition(1, 0, 0), context))
        assertFull(shape("stone").collision(emptyMap(), BlockPosition(0, 0, -1), context))
    }

    // 128-145, 146-171
    @Test
    fun fixedShapes() {
        assertShape(listOf(b(0.0, 0.0, 0.0, 16.0, 12.0, 16.0)), outline("enchanting_table"))
        assertTrue(shape("enchanting_table").lightShape(emptyMap()))
        assertShape(listOf(b(0.0, 0.0, 0.0, 16.0, 6.0, 16.0)), outline("daylight_detector"))
        assertShape(listOf(b(0.0, 0.0, 0.0, 16.0, 2.0, 16.0)), outline("repeater"))
        assertShape(listOf(b(0.0, 0.0, 0.0, 16.0, 9.0, 16.0)), outline("stonecutter"))
        assertTrue(shape("stonecutter").lightShape(emptyMap()))
        assertShape(listOf(b(0.0, 0.0, 0.0, 16.0, 15.0, 16.0)), outline("farmland"))
        assertTrue(shape("farmland").lightShape(emptyMap()))
        assertShape(listOf(b(0.0, 0.0, 0.0, 16.0, 8.0, 16.0)), outline("sculk_sensor"))
        assertTrue(shape("sculk_sensor").lightShape(emptyMap()))
        assertShape(listOf(b(0.0, 0.0, 0.0, 16.0, 7.0, 16.0)), outline("campfire"))
        assertShape(listOf(b(1.0, 0.0, 1.0, 15.0, 14.0, 15.0)), outline("ender_chest"))
        assertShape(listOf(b(1.0, 0.0, 1.0, 15.0, 16.0, 15.0)), outline("dragon_egg"))
        assertShape(listOf(b(5.0, 5.0, 5.0, 11.0, 11.0, 11.0)), outline("conduit"))
        assertShape(listOf(b(4.0, 0.0, 4.0, 12.0, 8.0, 12.0)), outline("heavy_core"))
        assertShape(listOf(b(1.0, 0.0, 2.0, 15.0, 16.0, 14.0)), outline("sniffer_egg"))
        assertShape(listOf(b(3.0, 0.0, 3.0, 13.0, 10.0, 13.0)), outline("dried_ghast"))
        assertShape(listOf(b(3.0, 0.0, 3.0, 13.0, 14.0, 13.0)), outline("copper_golem_statue"))
        assertShape(listOf(b(1.0, 0.0, 1.0, 15.0, 1.5, 15.0)), outline("lily_pad"))
        assertShape(listOf(b(7.0, 2.0, 7.0, 9.0, 14.0, 9.0), b(1.0, 0.0, 1.0, 15.0, 2.0, 15.0)), outline("brewing_stand"))
        assertShape(listOf(b(0.0, 8.0, 0.0, 16.0, 16.0, 16.0), b(6.0, 0.0, 6.0, 10.0, 8.0, 10.0)), outline("azalea"))
        assertShape(listOf(b(7.0, 8.0, 7.0, 9.0, 14.0, 9.0), b(1.0, 0.0, 1.0, 15.0, 8.0, 15.0)), outline("candle_cake"))
        assertShape(listOf(b(1.0, 0.0, 1.0, 15.0, 16.0, 15.0)), outline("cactus"))
        assertShape(listOf(b(1.0, 0.0, 1.0, 15.0, 15.0, 15.0)), collision("cactus"))
        assertShape(listOf(b(0.0, 6.0, 0.0, 16.0, 12.0, 16.0)), outline("end_portal"))
        assertNone(collision("end_portal"))
        assertShape(listOf(b(0.0, 6.0, 0.0, 16.0, 12.0, 16.0)), shape("end_portal").entityInside(emptyMap()))
        assertShape(listOf(b(5.0, 5.0, 5.0, 11.0, 11.0, 11.0)), outline("structure_void"))
        assertNone(collision("structure_void"))
        assertShape(listOf(b(0.0, 0.0, 0.0, 16.0, 1.5, 16.0)), outline("frogspawn"))
        assertNone(collision("frogspawn"))
        assertShape(listOf(b(0.0, 0.0, 0.0, 16.0, 1.0, 16.0)), outline("soul_fire"))
        assertNone(collision("soul_fire"))
        assertShape(listOf(b(2.0, 0.0, 2.0, 14.0, 12.0, 14.0)), outline("oak_sapling"))
        assertNone(collision("oak_sapling"))
        assertShape(listOf(b(2.0, 0.0, 2.0, 14.0, 13.0, 14.0)), outline("fern"))
        assertNone(collision("fern"))
        assertShape(listOf(b(0.0, 0.0, 0.0, 16.0, 13.0, 16.0)), outline("bush"))
        assertNone(collision("bush"))
        assertShape(listOf(b(2.0, 0.0, 2.0, 14.0, 10.0, 14.0)), outline("short_dry_grass"))
        assertShape(listOf(b(1.0, 0.0, 1.0, 15.0, 16.0, 15.0)), outline("tall_dry_grass"))
        assertShape(listOf(b(2.0, 0.0, 2.0, 14.0, 16.0, 14.0)), outline("tall_seagrass"))
        assertShape(listOf(b(1.0, 0.0, 1.0, 15.0, 12.0, 15.0)), outline("cactus_flower"))
        assertShape(listOf(b(5.0, 0.0, 5.0, 11.0, 6.0, 11.0)), outline("brown_mushroom"))
        assertShape(listOf(b(4.0, 0.0, 4.0, 12.0, 9.0, 12.0)), outline("crimson_fungus"))
        assertShape(listOf(b(2.0, 0.0, 2.0, 14.0, 3.0, 14.0)), outline("nether_sprouts"))
        assertShape(listOf(b(4.0, 9.0, 4.0, 12.0, 16.0, 12.0)), outline("weeping_vines"))
        assertShape(listOf(b(4.0, 0.0, 4.0, 12.0, 15.0, 12.0)), outline("twisting_vines"))
        assertShape(listOf(b(4.0, 0.0, 4.0, 12.0, 16.0, 12.0)), outline("twisting_vines_plant"))
        assertShape(listOf(b(0.0, 0.0, 0.0, 16.0, 9.0, 16.0)), outline("kelp"))
        assertFull(outline("kelp_plant"))
        assertShape(listOf(b(2.0, 13.0, 2.0, 14.0, 16.0, 14.0)), outline("spore_blossom"))
        assertShape(listOf(b(2.0, 10.0, 2.0, 14.0, 16.0, 14.0)), outline("hanging_roots"))
        assertShape(listOf(b(2.0, 0.0, 2.0, 14.0, 15.0, 14.0)), outline("tube_coral"))
        assertShape(listOf(b(2.0, 0.0, 2.0, 14.0, 4.0, 14.0)), outline("tube_coral_fan"))
        assertShape(listOf(b(4.0, 0.0, 4.0, 12.0, 16.0, 12.0)), outline("white_banner"))
        assertShape(listOf(b(6.0, 0.0, 6.0, 10.0, 10.0, 10.0)), outline("torch"))
        assertNone(collision("torch"))
    }

    // 172, 173, 174
    @Test
    fun airAndCarpets() {
        assertNone(outline("air"))
        assertNone(collision("air"))
        assertNone(shape("air").occlusion(emptyMap()))
        assertShape(listOf(b(0.0, 0.0, 0.0, 16.0, 1.0, 16.0)), outline("white_carpet"))
        assertShape(listOf(b(0.0, 0.0, 0.0, 16.0, 1.0, 16.0)), collision("white_carpet"))
        assertShape(listOf(b(0.0, 0.0, 0.0, 16.0, 1.0, 16.0)), shape("white_carpet").occlusion(emptyMap()))
        assertShape(listOf(b(0.0, 0.0, 0.0, 16.0, 1.0, 16.0)), shape("moss_carpet").occlusion(emptyMap()))
    }
}
