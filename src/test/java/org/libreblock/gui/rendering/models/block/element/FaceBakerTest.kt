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

package org.libreblock.gui.rendering.models.block.element

import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.junit.jupiter.api.Test
import org.libreblock.data.Axes
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.dimension.CardinalLight
import org.libreblock.gui.rendering.models.block.element.face.FaceUV
import org.libreblock.gui.rendering.models.block.element.face.ModelFace
import org.libreblock.gui.rendering.models.block.state.apply.BlockRotation
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FaceBakerTest {

    private fun element(from: Vec3f, to: Vec3f, face: ModelFace = ModelFace("#all", null, 0), rotation: ElementRotation? = null) = ModelElement(from / 16.0f, to / 16.0f, Directions.VALUES.associateWith { face }, rotation = rotation)

    private fun assertCorner(quad: FaceBaker.Quad, corner: Int, x: Float, y: Float, z: Float) {
        assertEquals(x, quad.positions[corner * 3 + 0], 0.0001f, "x of corner $corner")
        assertEquals(y, quad.positions[corner * 3 + 1], 0.0001f, "y of corner $corner")
        assertEquals(z, quad.positions[corner * 3 + 2], 0.0001f, "z of corner $corner")
    }

    @Test
    fun `canonical corners of a full cube`() {
        val element = element(Vec3f(0), Vec3f(16))
        val up = FaceBaker.bake(element, Directions.UP, element.faces[Directions.UP]!!, BlockRotation.NONE, false)
        assertEquals(Directions.UP, up.direction)
        assertCorner(up, 0, 0.0f, 1.0f, 0.0f)
        assertCorner(up, 1, 0.0f, 1.0f, 1.0f)
        assertCorner(up, 2, 1.0f, 1.0f, 1.0f)
        assertCorner(up, 3, 1.0f, 1.0f, 0.0f)
        val north = FaceBaker.bake(element, Directions.NORTH, element.faces[Directions.NORTH]!!, BlockRotation.NONE, false)
        assertCorner(north, 0, 1.0f, 1.0f, 0.0f)
        assertCorner(north, 2, 0.0f, 0.0f, 0.0f)
    }

    @Test
    fun `stone faces have the default uv`() {
        val element = element(Vec3f(0), Vec3f(16))
        for (direction in Directions.VALUES) {
            val quad = FaceBaker.bake(element, direction, element.faces[direction]!!, BlockRotation.NONE, false)
            assertEquals(listOf(0.0f, 0.0f, 0.0f, 1.0f, 1.0f, 1.0f, 1.0f, 0.0f), quad.uv.toList())
            assertEquals(direction, quad.direction)
        }
    }

    @Test
    fun `default uv of a lower half north face`() {
        assertEquals(FaceUV(0, 8, 16, 16), ModelFace.fallbackUV(Directions.NORTH, Vec3f(0.0f), Vec3f(1.0f, 0.5f, 1.0f)))
    }

    @Test
    fun `face rotation 90 shifts the corners`() {
        val face = ModelFace("#all", FaceUV(0, 0, 16, 16), 1)
        val uv = FaceBaker.uv(face, Directions.NORTH, element(Vec3f(0), Vec3f(16)))
        assertEquals(0.0f, uv[0])
        assertEquals(1.0f, uv[1])
    }

    @Test
    fun `cross element rotated 45 degrees with rescale`() {
        val rotation = ElementRotation(Vec3f(0.5f), Axes.Y, 45.0f, true)
        val element = element(Vec3f(0.8f, 0.0f, 8.0f), Vec3f(15.2f, 16.0f, 8.0f), rotation = rotation)
        assertTrue(FaceBaker.shouldBake(element, Directions.NORTH))
        assertTrue(FaceBaker.shouldBake(element, Directions.SOUTH))
        assertFalse(FaceBaker.shouldBake(element, Directions.UP))
        assertFalse(FaceBaker.shouldBake(element, Directions.EAST))
        assertEquals(1.4142135f, rotation.matrix[0] / 0.70710677f, 0.0001f)

        val positions = floatArrayOf(0.95f, 0.0f, 0.5f, 0.05f, 1.0f, 0.5f, 0.95f, 1.0f, 0.5f, 0.05f, 0.0f, 0.5f)
        rotation.apply(positions)
        assertEquals(0.95f, positions[0], 0.0001f)
        assertEquals(0.05f, positions[2], 0.0001f)
        assertEquals(0.05f, positions[3], 0.0001f)
        assertEquals(0.95f, positions[5], 0.0001f)
    }

    @Test
    fun `flat elements bake only the faces of their axis`() {
        val flat = element(Vec3f(0.0f, 0.0f, 8.0f), Vec3f(16.0f, 16.0f, 8.0f))
        assertTrue(FaceBaker.shouldBake(flat, Directions.NORTH))
        assertFalse(FaceBaker.shouldBake(flat, Directions.WEST))
        val line = element(Vec3f(8.0f, 0.0f, 8.0f), Vec3f(8.0f, 16.0f, 8.0f))
        assertTrue(Directions.VALUES.none { FaceBaker.shouldBake(line, it) })
    }

    @Test
    fun `north face turned by y 90 faces east`() {
        val face = ModelFace("#all", null, 0, cull = Directions.NORTH)
        val element = element(Vec3f(0), Vec3f(16), face)
        val quad = FaceBaker.bake(element, Directions.NORTH, face, BlockRotation(0, 1, 0), false)
        assertEquals(Directions.EAST, quad.direction)
        assertEquals(Directions.EAST, quad.cull)
        assertCorner(quad, 0, 1.0f, 1.0f, 1.0f)
    }

    @Test
    fun `uv lock of an up face turned by y 90`() {
        val uv = floatArrayOf(0.0f, 0.0f, 0.25f, 0.75f)
        BlockRotation(0, 1, 0).lockUV(Directions.UP, uv)
        assertEquals(listOf(1.0f, 0.0f, 0.25f, 0.25f), uv.toList())
    }

    @Test
    fun `variant angles`() {
        assertEquals(1, BlockRotation.quarters(450))
        assertEquals(3, BlockRotation.quarters(-90))
        assertEquals(2, BlockRotation.quarters(180))
        assertFailsWith<IllegalArgumentException> { BlockRotation.quarters(45) }
    }

    @Test
    fun `variant rotation maps`() {
        val positions = floatArrayOf(0.0f, 0.0f, 0.0f)
        BlockRotation(1, 0, 0).apply(positions)
        assertEquals(listOf(0.0f, 0.0f, 1.0f), positions.toList()) // (x, z, -y) about the centre
        assertEquals(Directions.EAST, BlockRotation(0, 1, 0).rotate(Directions.NORTH))
        assertEquals(Directions.NORTH, BlockRotation(1, 0, 0).rotate(Directions.UP))
        assertEquals(Directions.DOWN, BlockRotation(0, 0, 1).rotate(Directions.EAST))
    }

    private fun turned(axis: Axes, angle: Float, direction: Directions, variant: BlockRotation = BlockRotation.NONE, cull: Directions? = null, rescale: Boolean = false): FaceBaker.Quad {
        val face = ModelFace("#all", null, 0, cull = cull)
        return FaceBaker.bake(element(Vec3f(0), Vec3f(16), face, ElementRotation(Vec3f(0.5f), axis, angle, rescale)), direction, face, variant, false)
    }

    private fun shade(direction: Directions) = CardinalLight.DEFAULT[direction]

    @Test
    fun `faces turned by 45 degrees take the first of the two equal directions`() {
        val table = listOf(
            Triple(Axes.X, 45.0f, mapOf(Directions.UP to Directions.UP, Directions.NORTH to Directions.UP, Directions.DOWN to Directions.DOWN, Directions.SOUTH to Directions.DOWN)),
            Triple(Axes.X, -45.0f, mapOf(Directions.UP to Directions.UP, Directions.SOUTH to Directions.UP, Directions.DOWN to Directions.DOWN, Directions.NORTH to Directions.DOWN)),
            Triple(Axes.Y, 45.0f, mapOf(Directions.NORTH to Directions.NORTH, Directions.EAST to Directions.NORTH, Directions.SOUTH to Directions.SOUTH, Directions.WEST to Directions.SOUTH)),
            Triple(Axes.Y, -45.0f, mapOf(Directions.NORTH to Directions.NORTH, Directions.WEST to Directions.NORTH, Directions.SOUTH to Directions.SOUTH, Directions.EAST to Directions.SOUTH)),
            Triple(Axes.Z, 45.0f, mapOf(Directions.UP to Directions.UP, Directions.EAST to Directions.UP, Directions.DOWN to Directions.DOWN, Directions.WEST to Directions.DOWN)),
            Triple(Axes.Z, -45.0f, mapOf(Directions.UP to Directions.UP, Directions.WEST to Directions.UP, Directions.DOWN to Directions.DOWN, Directions.EAST to Directions.DOWN)),
        )
        for ((axis, angle, faces) in table) {
            for (rescale in listOf(false, true)) for (direction in Directions.VALUES) {
                assertEquals(faces[direction] ?: direction, turned(axis, angle, direction, rescale = rescale).direction, "$direction by $angle around $axis, rescale=$rescale")
            }
        }
        assertEquals(1.0f, shade(turned(Axes.X, 45.0f, Directions.UP).direction))
        assertEquals(0.5f, shade(turned(Axes.X, 45.0f, Directions.DOWN).direction))
        assertEquals(0.8f, shade(turned(Axes.Y, 45.0f, Directions.WEST).direction))
    }

    @Test
    fun `45 degree faces never get the west or east shade in any variant`() {
        for (axis in Axes.VALUES) for (angle in listOf(45.0f, -45.0f)) for (y in 0 until 4) for (x in 0 until 4) {
            val variant = BlockRotation(x, y, 0)
            for (direction in Directions.VALUES) {
                if (direction.axis == axis) {
                    assertEquals(variant.rotate(direction), turned(axis, angle, direction, variant).direction)
                    continue
                }
                assertTrue(turned(axis, angle, direction, variant).direction.axis != Axes.X, "$direction by $angle around $axis, x=$x y=$y")
            }
        }
    }

    @Test
    fun `other angles turn at 45 degrees`() {
        assertEquals(0.6f, shade(turned(Axes.Y, 22.5f, Directions.WEST).direction))
        assertEquals(Directions.WEST, turned(Axes.Y, 44.0f, Directions.WEST).direction)
        assertEquals(Directions.SOUTH, turned(Axes.Y, 46.0f, Directions.WEST).direction)
        assertEquals(Directions.SOUTH, turned(Axes.Y, 134.0f, Directions.WEST).direction)
    }

    @Test
    fun `free angles turn the normal about x, then y, then z`() {
        val rotation = ElementRotation.deserialize(mapOf("x" to 90.0f, "y" to 90.0f))!!
        val face = ModelFace("#all", null, 0)
        val element = element(Vec3f(0), Vec3f(16), face, rotation)
        // up turned by x 90 is south, south turned by y 90 is east
        assertEquals(Directions.EAST, FaceBaker.bake(element, Directions.UP, face, BlockRotation.NONE, false).direction)
    }

    @Test
    fun `the element rotation never changes the cull side`() {
        val quad = turned(Axes.Y, 45.0f, Directions.NORTH, BlockRotation(0, 1, 0), cull = Directions.NORTH)
        assertEquals(Directions.EAST, quad.cull)
        assertNull(turned(Axes.Y, 45.0f, Directions.NORTH).cull)
    }

    @Test
    fun `a face without a normal is up`() {
        val face = ModelFace("#all", null, 0)
        val rotation = ElementRotation(Vec3f(0.5f), FloatArray(9))
        assertEquals(Directions.UP, FaceBaker.bake(element(Vec3f(0), Vec3f(16), face, rotation), Directions.WEST, face, BlockRotation.NONE, false).direction)
    }

    @Test
    fun `crossed planes shade by their override or by north and south`() {
        fun plane(z: Boolean, override: String?): ModelElement {
            val from = if (z) listOf(0.8, 0.0, 8.0) else listOf(8.0, 0.0, 0.8)
            val to = if (z) listOf(15.2, 16.0, 8.0) else listOf(8.0, 16.0, 15.2)
            val faces = (if (z) listOf("north", "south") else listOf("west", "east")).associateWith { mapOf("texture" to "#cross") }
            val rotation = mapOf("origin" to listOf(8.0, 8.0, 8.0), "axis" to "y", "angle" to 45.0, "rescale" to true)
            return ModelElement.deserialize(listOfNotNull("from" to from, "to" to to, "rotation" to rotation, "faces" to faces, override?.let { "shade_direction_override" to it }).toMap())!!
        }
        fun shades(override: String?) = listOf(true, false).flatMap { z ->
            val element = plane(z, override)
            element.faces.map { (direction, face) -> direction to shade(element.shadeDirection ?: FaceBaker.bake(element, direction, face, BlockRotation.NONE, false).direction) }
        }.toMap()
        assertEquals(Directions.VALUES.filter { it.axis != Axes.Y }.associateWith { 0.8f }, shades(null))
        assertEquals(Directions.VALUES.filter { it.axis != Axes.Y }.associateWith { 1.0f }, shades("up"))
        val tendril = plane(true, null)
        val north = FaceBaker.bake(tendril.copy(rotation = ElementRotation(Vec3f(0.5f), Axes.Y, -45.0f)), Directions.NORTH, tendril.faces[Directions.NORTH]!!, BlockRotation.NONE, false)
        assertEquals(Directions.NORTH, north.direction)
    }
}
