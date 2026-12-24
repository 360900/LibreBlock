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

package org.libreblock.gui.rendering.entities.renderer.decoration

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.blocks.properties.ChestTypes
import org.libreblock.data.colors.DyeColors
import org.libreblock.gui.rendering.chunk.entities.model.CodeModelEmitter
import org.libreblock.gui.rendering.chunk.entities.model.SpecialModel
import org.libreblock.gui.rendering.models.raw.display.ModelDisplay
import org.testng.Assert.assertEquals
import org.testng.annotations.Test
import kotlin.math.PI

/** Where the points of framed items end up, seen by the viewer in front of the frame: right, up and toward the viewer from the content center. */
@Test(groups = ["entities"])
class ItemFrameContentTest {
    private class View(val right: Vec3f, val up: Vec3f, val front: Vec3f)

    private val views = mapOf(
        Directions.SOUTH to View(EAST, UP, SOUTH),
        Directions.NORTH to View(WEST, UP, NORTH),
        Directions.WEST to View(SOUTH, UP, WEST),
        Directions.EAST to View(NORTH, UP, EAST),
        Directions.UP to View(EAST, NORTH, UP),
        Directions.DOWN to View(EAST, SOUTH, DOWN),
    )

    private infix fun Vec3f.dot(other: Vec3f) = x * other.x + y * other.y + z * other.z

    private fun content(facing: Directions, rotation: Int, invisible: Boolean) = MMat4f().apply {
        ItemFrameRenderer.place(this, Vec3f(10.0f, 20.0f, 30.0f), facing)
        ItemFrameRenderer.applyItemContentTransform(this, rotation, invisible)
    }.unsafe

    /** The world offset from the frame's position of an item point that is at ([right], [up], [front]) from the content center at rotation 0. */
    private fun world(right: Float, up: Float, front: Float, facing: Directions, rotation: Int, invisible: Boolean = false): Vec3f {
        val point = CodeModelEmitter.transform(content(facing, rotation, invisible), -2.0f * right, 2.0f * up, -2.0f * front)
        return Vec3f(point.x - 10.0f, point.y - 20.0f, point.z - 30.0f)
    }

    private fun viewed(point: Vec3f, facing: Directions, invisible: Boolean = false): Vec3f {
        val view = views.getValue(facing)
        return Vec3f(point dot view.right, point dot view.up, (point dot view.front) - if (invisible) -0.03125f else 0.03125f)
    }

    private fun assertPoint(actual: Vec3f, x: Float, y: Float, z: Float, message: String, epsilon: Float = 5.0e-5f) {
        assertEquals(actual.x, x, epsilon, "$message x")
        assertEquals(actual.y, y, epsilon, "$message y")
        assertEquals(actual.z, z, epsilon, "$message z")
    }

    fun `the content center is in front of a visible frame and behind an invisible one`() {
        for ((facing, view) in views) {
            assertPoint(world(0.0f, 0.0f, 0.0f, facing, 0), view.front.x * 0.03125f, view.front.y * 0.03125f, view.front.z * 0.03125f, "$facing")
            assertPoint(world(0.0f, 0.0f, 0.0f, facing, 0, invisible = true), view.front.x * -0.03125f, view.front.y * -0.03125f, view.front.z * -0.03125f, "invisible $facing")
        }
    }

    fun `each rotation turns the content clockwise around the center`() {
        val points = listOf(0.0f to 0.333333f, 0.003125f to 0.003125f, 0.0f to 0.25f, 0.0f to 0.185938f, 0.0f to -0.015625f)
        val turned = listOf(
            "0, 0.333333; 0.003125, 0.003125; 0, 0.25; 0, 0.185938; 0, -0.015625",
            "0.235702, 0.235702; 0.004419, 0; 0.176777, 0.176777; 0.131478, 0.131478; -0.011049, -0.011049",
            "0.333333, 0; 0.003125, -0.003125; 0.25, 0; 0.185938, 0; -0.015625, 0",
            "0.235702, -0.235702; 0, -0.004419; 0.176777, -0.176777; 0.131478, -0.131478; -0.011049, 0.011049",
            "0, -0.333333; -0.003125, -0.003125; 0, -0.25; 0, -0.185938; 0, 0.015625",
            "-0.235702, -0.235702; -0.004419, 0; -0.176777, -0.176777; -0.131478, -0.131478; 0.011049, 0.011049",
            "-0.333333, 0; -0.003125, 0.003125; -0.25, 0; -0.185938, 0; 0.015625, 0",
            "-0.235702, 0.235702; 0, 0.004419; -0.176777, 0.176777; -0.131478, 0.131478; 0.011049, -0.011049",
        ).map { row -> row.split("; ").map { point -> point.split(", ").map { it.toFloat() } } }
        for (facing in views.keys) for ((rotation, row) in turned.withIndex()) for ((index, point) in points.withIndex()) for (invisible in listOf(false, true)) {
            val actual = viewed(world(point.first, point.second, 0.02f, facing, rotation, invisible), facing, invisible)
            assertPoint(actual, row[index][0], row[index][1], 0.02f, "$facing $rotation $index")
        }
    }

    fun `world positions of a banner top`() {
        assertPoint(world(0.0f, 0.333333f, 0.0f, Directions.SOUTH, 2), 0.333333f, 0.0f, 0.03125f, "south")
        assertPoint(world(0.0f, 0.333333f, 0.0f, Directions.WEST, 2), -0.03125f, 0.0f, 0.333333f, "west")
        assertPoint(world(0.0f, 0.333333f, 0.0f, Directions.SOUTH, 2, invisible = true), 0.333333f, 0.0f, -0.03125f, "invisible")
    }

    private fun matrix(right: Pair<Float, Float>, up: Pair<Float, Float>, front: Pair<Float, Float>) = { point: Vec3f ->
        Vec3f(right.first * point.x + right.second, up.first * point.y + up.second, front.first * point.z + front.second)
    }

    /** Smallest and largest right, up and front of [points] after [row], in a south facing frame at rotation 0. */
    private fun extents(points: List<Vec3f>, row: (Vec3f) -> Vec3f): List<Float> {
        val placed = points.map { point -> row(point).let { viewed(world(it.x, it.y, it.z, Directions.SOUTH, 0), Directions.SOUTH) } }
        return listOf(placed.minOf { it.x }, placed.maxOf { it.x }, placed.minOf { it.y }, placed.maxOf { it.y }, placed.minOf { it.z }, placed.maxOf { it.z })
    }

    private fun points(model: SpecialModel, scale: Float = 1.0f, matrix: Mat4f = MMat4f().unsafe) = model.submissions().flatMap { submission ->
        CodeModelEmitter.quads(submission.model, matrix, submission.poses, submission.texture).flatMap { quad ->
            (0 until 4).map { Vec3f(quad.positions[it * 3] * scale, quad.positions[it * 3 + 1] * scale, quad.positions[it * 3 + 2] * scale) }
        }
    }

    private fun assertExtents(actual: List<Float>, vararg expected: Float, epsilon: Float = 2.0e-6f) {
        for ((index, value) in expected.withIndex()) assertEquals(actual[index], value, epsilon, "$index of $actual")
    }

    private val pixel = 1.0f / 32
    private val centered = matrix(0.25f to -0.125f, 0.25f to -0.125f, 0.25f to -0.125f)

    fun `special models fill their part of the frame`() {
        assertExtents(extents(points(SpecialModel.Shield(null), 16.0f), matrix(0.0171875f to 0.003125f, -0.0171875f to 0.003125f, -0.0171875f to 0.01875f)), -0.1f, 0.10625f, -0.185938f, 0.192188f, -0.067188f, 0.053125f)
        assertExtents(extents(points(SpecialModel.Head("skeleton"), 16.0f), matrix(pixel to 0.0f, -pixel to -0.125f, -pixel to 0.0f)), -0.125f, 0.125f, -0.125f, 0.125f, -0.125f, 0.125f)
        assertExtents(extents(points(SpecialModel.Conduit, 16.0f), matrix(pixel to 0.0f, pixel to 0.0f, pixel to 0.0f)), -0.09375f, 0.09375f, -0.09375f, 0.09375f, -0.09375f, 0.09375f)
        assertExtents(extents(points(SpecialModel.Chest(ChestTypes.SINGLE, "entity/chest/normal")), centered), -0.109375f, 0.109375f, -0.125f, 0.09375f, -0.109375f, 0.125f)
        assertExtents(extents(points(SpecialModel.Pot()), centered), -0.109375f, 0.109375f, -0.125f, 0.185938f, -0.109375f, 0.109375f)
    }

    fun `a banner reaches further to one side`() {
        val banner = extents(points(SpecialModel.Banner(false, DyeColors.WHITE), 16.0f), matrix(1.0f / 96 to 0.0f, -1.0f / 96 to -0.125f, -1.0f / 96 to 0.0f))
        for ((index, value) in listOf(-0.104167f, 0.104167f, -0.125f, 0.333333f, -0.010417f, 0.020833f + 0.003272f).withIndex()) assertEquals(banner[index], value, 2.0e-4f, "$index of $banner") // the flag is tilted
    }

    fun `beds, blocks and flat items follow their display`() {
        val bed = listOf(Vec3f(0.0f, 0.0f, 0.0f), Vec3f(1.0f, 9.0f / 16, 2.0f))
        assertExtents(extents(bed) { Vec3f(0.25f * (it.x - 0.5f), 0.125f - 0.25f * (it.z - 0.5f), 0.0625f + 0.25f * (it.y - 0.5f)) }, -0.125f, 0.125f, -0.25f, 0.25f, -0.0625f, 0.078125f)

        fun placed(display: ModelDisplay, points: List<Vec3f>): List<Float> {
            val matrix = (MMat4f(content(Directions.SOUTH, 0, false)) * ItemFrameRenderer.itemPlacement(display)).unsafe
            val viewed = points.map { point -> CodeModelEmitter.transform(matrix, point.x, point.y, point.z).let { viewed(Vec3f(it.x - 10.0f, it.y - 20.0f, it.z - 30.0f), Directions.SOUTH) } }
            return listOf(viewed.minOf { it.x }, viewed.maxOf { it.x }, viewed.minOf { it.y }, viewed.maxOf { it.y }, viewed.minOf { it.z }, viewed.maxOf { it.z })
        }

        val turned = ModelDisplay(rotation = Vec3f(0.0f, PI.toFloat(), 0.0f))
        assertExtents(placed(turned, listOf(Vec3f(0.0f, 0.0f, 7.5f / 16), Vec3f(1.0f, 1.0f, 8.5f / 16))), -0.25f, 0.25f, -0.25f, 0.25f, -0.015625f, 0.015625f)
        assertExtents(placed(turned, listOf(Vec3f(1.0f, 1.0f, 8.5f / 16))), 0.25f, 0.25f, 0.25f, 0.25f, 0.015625f, 0.015625f)
    }

    /** The extents of every cube of a framed head, in the order of its model. */
    private fun cubes(model: SpecialModel): List<List<Float>> = model.submissions().flatMap { submission ->
        CodeModelEmitter.quads(submission.model, MMat4f().unsafe, submission.poses, submission.texture).groupBy { it.cube }.values.map { quads ->
            extents(quads.flatMap { quad -> (0 until 4).map { Vec3f(quad.positions[it * 3] * 16, quad.positions[it * 3 + 1] * 16, quad.positions[it * 3 + 2] * 16) } }, matrix(pixel to 0.0f, -pixel to -0.125f, -pixel to 0.0f))
        }
    }

    fun `every head fills its part of the frame`() {
        for (kind in listOf("skeleton", "wither_skeleton", "creeper")) assertExtents(cubes(SpecialModel.Head(kind)).single(), -0.125f, 0.125f, -0.125f, 0.125f, -0.125f, 0.125f)
        for (kind in listOf("player", "zombie")) {
            val (head, hat) = cubes(SpecialModel.Head(kind))
            assertExtents(head, -0.125f, 0.125f, -0.125f, 0.125f, -0.125f, 0.125f)
            assertExtents(hat, -0.132813f, 0.132813f, -0.132813f, 0.132813f, -0.132813f, 0.132813f)
        }
        val piglin = cubes(SpecialModel.Head("piglin"))
        val head = piglin.dropLast(2)
        assertExtents(listOf(head.minOf { it[0] }, head.maxOf { it[1] }, head.minOf { it[2] }, head.maxOf { it[3] }, head.minOf { it[4] }, head.maxOf { it[5] }), -0.15625f, 0.15625f, -0.125f, 0.125f, -0.125f, 0.15625f)
        val ears = piglin.takeLast(2)
        assertExtents(listOf(ears.minOf { it[0] }, ears.maxOf { it[1] }), -0.265185f, 0.265185f, epsilon = TURNED)
        for (ear in ears) assertExtents(ear.drop(2), -0.057007f, 0.082632f, -0.0625f, 0.0625f, epsilon = TURNED)
    }

    fun `a framed dragon head reaches far out of the frame`() {
        val (snout, skull, scale, _, otherScale, _, jaw) = cubes(SpecialModel.Head("dragon"))
        assertExtents(skull, -0.1875f, 0.1875f, -0.125313f, 0.249688f, -0.140625f, 0.234375f)
        assertEquals(maxOf(scale[1], otherScale[1]), 0.117188f, 2.0e-6f)
        assertEquals(minOf(scale[0], otherScale[0]), -0.117188f, 2.0e-6f)
        assertEquals(scale[3], 0.343438f, 2.0e-6f)
        assertExtents(snout.take(2), -0.140625f, 0.140625f)
        assertEquals(snout[5], 0.5625f, 2.0e-6f)
        assertExtents(jaw.take(2), -0.140625f, 0.140625f)
        assertEquals(jaw[2], -0.197945f, TURNED)
        assertEquals(jaw[5], 0.555025f, TURNED)
    }

    fun `heads turn around the centre of their cube`() {
        val south = Directions.SOUTH
        assertPoint(viewed(world(0.0f, 0.343438f, 0.0f, south, 1), south), 0.242847f, 0.242847f, 0.0f, "scales")
        assertPoint(viewed(world(0.0f, 0.343438f, 0.0f, south, 2), south), 0.343438f, 0.0f, 0.0f, "scales")
        assertPoint(viewed(world(0.125f, 0.125f, 0.0f, south, 2), south), 0.125f, -0.125f, 0.0f, "corner")
    }

    private operator fun <T> List<T>.component6() = this[5]
    private operator fun <T> List<T>.component7() = this[6]

    private companion object {
        /** Turned parts: the matrices take the sine from a table with steps of 1.0e-4 rad. */
        const val TURNED = 1.0e-5f
        val EAST = Vec3f(1.0f, 0.0f, 0.0f)
        val WEST = Vec3f(-1.0f, 0.0f, 0.0f)
        val UP = Vec3f(0.0f, 1.0f, 0.0f)
        val DOWN = Vec3f(0.0f, -1.0f, 0.0f)
        val SOUTH = Vec3f(0.0f, 0.0f, 1.0f)
        val NORTH = Vec3f(0.0f, 0.0f, -1.0f)
    }
}
