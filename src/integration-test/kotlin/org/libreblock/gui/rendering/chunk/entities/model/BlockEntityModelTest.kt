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

package org.libreblock.gui.rendering.chunk.entities.model

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kmath.vec.vec3.f.MVec3f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.util.vec.vec3.Vec3fUtil.rotateAssign
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

@Test(groups = ["block_entity_rendering"])
class BlockEntityModelTest {
    private fun assertVector(expected: Vec3f, actual: Vec3f, epsilon: Float = 0.0001f) {
        assertTrue(abs(expected.x - actual.x) < epsilon, "x: expected $expected, got $actual")
        assertTrue(abs(expected.y - actual.y) < epsilon, "y: expected $expected, got $actual")
        assertTrue(abs(expected.z - actual.z) < epsilon, "z: expected $expected, got $actual")
    }

    private fun BlockEntityModel.face(part: String, direction: Directions, index: Int = 0): EvaluatedFace =
        evaluate().first { it.part == part && it.direction == direction && it.cube == index }

    private fun EvaluatedFace.vertex(index: Int) = vertices[index]

    private fun Vec3f.block() = this

    fun `cube from 0 0 0 size 4 mirrored north vertex`() {
        val cube = ModelCube(minecraft("test"), Vec2i(16, 16), Vec2i(0, 0), Vec3f(0.0f), Vec3f(4.0f), faces = setOf(Directions.NORTH), mirror = true)
        val quad = cube.quads().single()
        val vertex = quad.positions
        assertVector(Vec3f(4.0f, 0.0f, 0.0f), Vec3f(vertex[6], vertex[7], vertex[8]))
        assertEquals(quad.uvs[4], 0.25f)
        assertEquals(quad.uvs[5], 0.25f)
    }

    fun `chest single facing south closed lid vertex`() {
        val face = BlockEntityModels.CHEST_SINGLE.face("lid", Directions.NORTH)
        assertVector(Vec3f(0.9375f, 0.5625f, 0.0625f), face.vertex(0).position)
        assertEquals(face.vertex(0).u, 0.4375f)
        assertEquals(face.vertex(0).v, 0.21875f)
    }

    fun `chest single facing south open lid vertex`() {
        val model = BlockEntityModels.CHEST_SINGLE.rotatePart("lid", Vec3f(-PI.toFloat() / 2, 0.0f, 0.0f))
        val face = model.face("lid", Directions.NORTH)
        assertVector(Vec3f(0.9375f, 0.5625f, -0.25f), face.vertex(3).position)
        assertEquals(face.vertex(3).u, 0.4375f)
        assertEquals(face.vertex(3).v, 0.296875f)
    }

    fun `chest single facing north closed lid vertex`() {
        val modelTransform = ModelTransform(rotation = Vec3f(0.0f, PI.toFloat(), 0.0f), pivot = Vec3f(0.5f, 0.0f, 0.5f))
        val face = BlockEntityModels.CHEST_SINGLE.face("lid", Directions.NORTH)
        val rotated = MVec3f(face.vertex(0).position)
        modelTransform.apply(rotated)
        assertVector(Vec3f(0.0625f, 0.5625f, 0.9375f), rotated.unsafe)
        assertEquals(face.vertex(0).u, 0.4375f)
        assertEquals(face.vertex(0).v, 0.21875f)
    }

    fun `shulker facing up progress 0 lid vertex`() {
        val face = BlockEntityModels.SHULKER.face("lid", Directions.UP)
        val point = shulkerTransform(face.vertex(0).position, Vec3f.EMPTY)
        assertVector(Vec3f(0.99975f, 0.250125f, 0.99975f), point)
        assertEquals(face.vertex(0).u, 0.75f)
        assertEquals(face.vertex(0).v, 0.25f)
    }

    fun `shulker facing down progress 0 lid vertex`() {
        val face = BlockEntityModels.SHULKER.face("lid", Directions.UP)
        val point = shulkerTransform(face.vertex(0).position, Vec3f(PI.toFloat(), 0.0f, 0.0f))
        assertVector(Vec3f(0.99975f, 0.749875f, 0.00025f), point)
    }

    fun `banner standing segment 0 flag vertices`() {
        val model = BlockEntityModels.BANNER_FLAG_STANDING.rotatePart("flag", Vec3f(PI.toFloat() * (-0.0125f + 0.01f), 0.0f, 0.0f))
        val face = model.face("flag", Directions.NORTH)
        val east = bannerTransform(face.vertex(0).position, 0.0f)
        assertVector(Vec3f(0.916667f, 1.833988f, 0.583331f), east, 0.00001f)
        assertEquals(face.vertex(0).u, 0.328125f)
        assertEquals(face.vertex(0).v, 0.015625f)

        val west = bannerTransform(face.vertex(1).position, 0.0f)
        assertVector(Vec3f(0.083333f, 1.833988f, 0.583331f), west, 0.00001f)
        assertEquals(face.vertex(1).u, 0.015625f)
        assertEquals(face.vertex(1).v, 0.015625f)
    }

    fun `bell body vertices`() {
        val face = BlockEntityModels.BELL.face("body", Directions.NORTH)
        assertVector(Vec3f(0.6875f, 0.375f, 0.3125f), face.vertex(0).position)
        assertEquals(face.vertex(0).u, 0.375f)
        assertEquals(face.vertex(0).v, 0.1875f)

        val south = BlockEntityModels.BELL.face("body", Directions.SOUTH)
        assertVector(Vec3f(0.3125f, 0.375f, 0.6875f), south.vertex(0).position)
    }

    fun `skull skeleton ground segment 0`() {
        val face = BlockEntityModels.SKULL.face("head", Directions.NORTH)
        val point = skullGround(face.vertex(0).position, 0.0f)
        assertVector(Vec3f(0.25f, 0.5f, 0.25f), point)
        assertEquals(face.vertex(0).u, 0.25f)
        assertEquals(face.vertex(0).v, 0.25f)
    }

    fun `skull zombie wall facing north`() {
        val face = BlockEntityModels.HUMANOID_HEAD.face("head", Directions.NORTH)
        val point = skullWall(face.vertex(1).position, Directions.NORTH)
        assertVector(Vec3f(0.75f, 0.75f, 0.5f), point)
    }

    fun `conduit inactive shell vertex`() {
        val face = BlockEntityModels.CONDUIT_SHELL.face("shell", Directions.NORTH)
        val point = face.vertex(0).position + Vec3f(0.5f, 0.5f, 0.5f)
        assertVector(Vec3f(0.6875f, 0.3125f, 0.3125f), point)
        assertEquals(face.vertex(0).u, 0.375f)
        assertEquals(face.vertex(0).v, 0.375f)
    }

    fun `decorated pot bottom corner`() {
        val face = BlockEntityModels.POT_BASE.face("bottom", Directions.DOWN)
        assertVector(Vec3f(0.0625f, 0.0f, 0.0625f), face.vertex(2).position)
    }

    fun `decorated pot top faces survive`() {
        val model = BlockEntityModels.POT_BASE
        val down = model.face("top", Directions.DOWN)
        assertVector(Vec3f(0.9375f, 1.0f, 0.9375f), down.vertex(0).position)
        assertVector(Vec3f(0.0625f, 1.0f, 0.9375f), down.vertex(1).position)
        assertVector(Vec3f(0.0625f, 1.0f, 0.0625f), down.vertex(2).position)
        assertVector(Vec3f(0.9375f, 1.0f, 0.0625f), down.vertex(3).position)
        val up = model.face("top", Directions.UP)
        assertVector(Vec3f(0.9375f, 1.0f, 0.0625f), up.vertex(0).position)
        val area = (0.9375f - 0.0625f) * (0.9375f - 0.0625f)
        assertEquals(area, 0.765625f)
        for (direction in setOf(Directions.WEST, Directions.NORTH, Directions.EAST, Directions.SOUTH)) {
            assertTrue(model.evaluate().none { it.part == "top" && it.direction == direction })
        }
    }

    fun `banner phase and flag rotation`() {
        val phase = ((1 * 7 + 0 * 9 + 0 * 13 + 0) % 100 + 0) / 100.0f
        assertEquals(phase, 0.07f)
        val rotation = PI.toFloat() * (-0.0125f + 0.01f * cos(2 * PI.toFloat() * phase))
        assertEquals(rotation, -0.010844f, 0.00001f)
    }

    fun `decorated pot positive wobble`() {
        val progress = 0.5f
        val x = 0.015625f * 1.5f * (cos(2 * PI.toFloat() * progress) + 0.5f) * sin(PI.toFloat() * progress)
        val z = 0.015625f * sin(2 * PI.toFloat() * progress)
        assertEquals(x, -0.01171875f, 0.000001f)
        assertEquals(z, 0.0f, 0.000001f)
    }

    fun `decorated pot negative wobble`() {
        val progress = 0.5f
        val y = 0.125f * sin(3 * PI.toFloat() * progress) * (1 - progress)
        assertEquals(y, -0.0625f)
    }

    private fun BlockEntityModel.rotatePart(name: String, rotation: Vec3f): BlockEntityModel = copy(
        parts = parts.mapValues { (partName, part) -> if (partName == name) part.copy(rotation = part.rotation + rotation) else part },
    )

    private fun shulkerTransform(point: Vec3f, rotation: Vec3f): Vec3f {
        val result = MVec3f(point)
        result.y -= 1.0f
        result *= Vec3f(1.0f, -1.0f, -1.0f)
        result.rotateAssign(rotation)
        result *= 0.9995f
        result += Vec3f(0.5f, 0.5f, 0.5f)
        return result.unsafe
    }

    private fun bannerTransform(point: Vec3f, angle: Float): Vec3f {
        val result = MVec3f(point)
        result *= Vec3f(0.6666667f, -0.6666667f, -0.6666667f)
        result.rotateAssign(Vec3f(0.0f, -angle, 0.0f))
        result += Vec3f(0.5f, 0.0f, 0.5f)
        return result.unsafe
    }

    private fun skullGround(point: Vec3f, angle: Float): Vec3f {
        val result = MVec3f(point)
        result *= Vec3f(-1.0f, -1.0f, 1.0f)
        result.rotateAssign(Vec3f(0.0f, -angle, 0.0f))
        result += Vec3f(0.5f, 0.0f, 0.5f)
        return result.unsafe
    }

    private fun skullWall(point: Vec3f, facing: Directions): Vec3f {
        val step = facing.vectorf
        val result = MVec3f(point)
        result *= Vec3f(-1.0f, -1.0f, 1.0f)
        result.rotateAssign(Vec3f(0.0f, -facing.inverted.rotationY(), 0.0f))
        result += Vec3f(0.5f - 0.25f * step.x, 0.25f, 0.5f - 0.25f * step.z)
        return result.unsafe
    }

    private fun Directions.rotationY() = when (this) {
        Directions.NORTH -> 180.0f
        Directions.SOUTH -> 0.0f
        Directions.WEST -> 90.0f
        Directions.EAST -> 270.0f
        else -> 0.0f
    }.let { Math.toRadians(it.toDouble()).toFloat() }

    fun `dragon head cubes, offsets and texture`() {
        val head = BlockEntityModels.DRAGON_HEAD.parts["head"]!!
        assertVector(Vec3f(0.0f, -7.986666f * 0.75f, 0.0f), head.pivot)
        assertVector(Vec3f(0.75f), head.scale)
        val cubes = head.cubes.map { Triple(it.textureOffset, it.from, it.size) to it.mirror }
        assertEquals(cubes, listOf(
            Triple(Vec2i(176, 44), Vec3f(-6.0f, -1.0f, -24.0f), Vec3f(12.0f, 5.0f, 16.0f)) to false,
            Triple(Vec2i(112, 30), Vec3f(-8.0f, -8.0f, -10.0f), Vec3f(16.0f, 16.0f, 16.0f)) to false,
            Triple(Vec2i(0, 0), Vec3f(-5.0f, -12.0f, -4.0f), Vec3f(2.0f, 4.0f, 6.0f)) to true,
            Triple(Vec2i(112, 0), Vec3f(-5.0f, -3.0f, -22.0f), Vec3f(2.0f, 2.0f, 4.0f)) to true,
            Triple(Vec2i(0, 0), Vec3f(3.0f, -12.0f, -4.0f), Vec3f(2.0f, 4.0f, 6.0f)) to false,
            Triple(Vec2i(112, 0), Vec3f(3.0f, -3.0f, -22.0f), Vec3f(2.0f, 2.0f, 4.0f)) to false,
        ))
        val jaw = head.children["jaw"]!!
        assertVector(Vec3f(0.0f, 4.0f, -8.0f), jaw.pivot)
        assertEquals(jaw.cubes.map { Triple(it.textureOffset, it.from, it.size) }, listOf(Triple(Vec2i(176, 65), Vec3f(-6.0f, 0.0f, -16.0f), Vec3f(12.0f, 4.0f, 16.0f))))
        for (cube in head.cubes + jaw.cubes) {
            assertEquals(cube.textureSize, Vec2i(256, 256))
            assertEquals(cube.texture, minecraft("entity/enderdragon/dragon"))
        }
    }

    fun `dragon head draws every face of every cube`() {
        val quads = CodeModelEmitter.quads(BlockEntityModels.DRAGON_HEAD, MMat4f().unsafe)
        assertEquals(quads.size, 7 * 6)
        assertTrue(quads.all { it.texture == minecraft("textures/entity/enderdragon/dragon.png") })
        val north = quads.filter { it.part == "head" && it.direction == Directions.NORTH }
        val jaw = quads.single { it.part == "head.jaw" && it.direction == Directions.NORTH }
        for ((quad, position, uv) in listOf(
            Triple(north[0], Vec3f(0.28125f, -0.42125f, -1.125f), Vec2f(204.0f, 60.0f)),
            Triple(north[1], Vec3f(0.375f, -0.749375f, -0.46875f), Vec2f(144.0f, 46.0f)),
            Triple(north[4], Vec3f(0.234375f, -0.936875f, -0.1875f), Vec2f(8.0f, 6.0f)),
            Triple(jaw, Vec3f(0.28125f, -0.186875f, -1.125f), Vec2f(204.0f, 81.0f)),
        )) {
            assertVector(position, Vec3f(quad.positions[0], quad.positions[1], quad.positions[2]))
            assertEquals(quad.uvs[0] * 256.0f, uv.x, 0.0001f)
            assertEquals(quad.uvs[1] * 256.0f, uv.y, 0.0001f)
        }
    }

    fun `book right pages block display vertex`() {
        val face = BlockEntityModels.BOOK.face("right_pages", Directions.SOUTH)
        val point = MVec3f(face.vertex(2).position)
        point.rotateAssign(Vec3f(PI.toFloat() / 2, 0.0f, 0.0f))
        point.rotateAssign(Vec3f(0.0f, 0.0f, PI.toFloat()))
        point += Vec3f(0.5f, 0.8125f, 0.5f)
        assertVector(Vec3f(0.1875f, 0.874375f, 0.75f), point.unsafe)
        assertEquals(face.vertex(2).u, 0.296875f)
        assertEquals(face.vertex(2).v, 0.59375f)
    }
}
