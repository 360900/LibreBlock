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
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec4.f.Vec4f
import org.libreblock.data.direction.Directions
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModel
import org.libreblock.gui.rendering.chunk.entities.model.ModelQuad
import org.libreblock.gui.rendering.chunk.entities.model.SkeletalModelBuilder
import org.libreblock.gui.rendering.entities.model.code.EntityMesh
import org.libreblock.gui.rendering.entities.model.code.EntityMesh.find
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic
import org.libreblock.gui.rendering.entities.model.code.LivingModelRenderer
import org.libreblock.gui.rendering.skeletal.SkeletalManager
import org.libreblock.gui.rendering.skeletal.model.SkeletalModel
import kotlin.math.PI
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Dragon fireball, experience orb and fishing bobber quads, the fishing line and painting meshes. */
class SpriteRenderersTest {

    private fun assertClose(expected: Double, actual: Double) = assertEquals(expected, actual, 1e-6)
    private fun assertClose(expected: Float, actual: Float) = assertEquals(expected, actual, 1e-5f)

    @Test
    fun quadIsOneFrontFace() {
        val quads = SpriteQuad.mesh(16, 16, 0, 0, -0.5f, -0.25f).find("root")!!.cubes.single().quads()
        val quad = quads.single()
        assertEquals(Directions.NORTH, quad.direction)
        val xs = (0 until 4).map { quad.positions[it * 3] }
        val ys = (0 until 4).map { quad.positions[it * 3 + 1] }
        assertEquals(-8.0f, xs.min()); assertEquals(8.0f, xs.max())
        assertEquals(-12.0f, ys.min()); assertEquals(4.0f, ys.max())
        assertEquals(0.0f, quad.uvs.min()); assertEquals(1.0f, quad.uvs.max())
    }

    /** The sprite quads have the normal (0, 1, 0) in the billboard frame. */
    @Test
    fun quadNormalIsUpInTheBillboardFrame() {
        val normal = SpriteQuad.mesh(64, 64, 0, 0, -0.5f, -0.25f).find("root")!!.cubes.single().quads().single().normal
        val turned = SpriteQuad.billboard(MMat4f(), 1.0f, 180.0f, 0.0f) * Vec4f(normal.x, normal.y, normal.z, 0.0f)
        assertClose(0.0f, turned.x); assertClose(1.0f, turned.y); assertClose(0.0f, turned.z)
    }

    @Test
    fun billboardFacesTheCameraWithYUp() {
        val matrix = SpriteQuad.billboard(MMat4f(), 2.0f, 180.0f, 0.0f)
        val top = matrix * Vec4f(0.0f, -16.0f, 0.0f, 1.0f)
        assertEquals(32.0f, top.y, 1e-4f)
    }

    @Test
    fun dragonFireballSpansTwoBlocks() {
        assertEquals(2.0f, DragonFireballRenderer.SCALE)
        assertEquals(0.5f, FishingBobberRenderer.SCALE)
    }

    @Test
    fun experienceOrbIconRegions() {
        assertEquals(11, ExperienceOrbRenderer.MODELS.size)
        val icon10 = ExperienceOrbRenderer.MODELS[10].mesh.find("root")!!.cubes.single().quads().single()
        assertEquals(0.5f, icon10.uvs.min())
        assertEquals(0.75f, icon10.uvs.max())
        val icon3 = ExperienceOrbRenderer.MODELS[3].mesh.find("root")!!.cubes.single().quads().single()
        assertEquals(0.75f, (0 until 4).minOf { icon3.uvs[it * 2] })
        assertEquals(0.0f, (0 until 4).minOf { icon3.uvs[it * 2 + 1] })
    }

    @Test
    fun ghostAndShulkerBulletAlpha() {
        assertEquals(38, EntityRenderLogic.INVISIBLE_TINT ushr 24)
        assertEquals(38.0f / 255.0f, LivingModelRenderer.GHOST_ALPHA)
    }

    @Test
    fun fishingLineArm() {
        assertTrue(FishingLine.rightArm(mainRight = true, rodInMainHand = true))
        assertTrue(!FishingLine.rightArm(mainRight = true, rodInMainHand = false))
        assertTrue(FishingLine.rightArm(mainRight = false, rodInMainHand = false))
    }

    @Test
    fun fishingLineUsesTheWindowLineWidth() {
        assertEquals(2.5f, FishingLine.width(1280))
        assertEquals(2.5f, FishingLine.width(1920))
        assertEquals(3.3333335f, FishingLine.width(2560))
        assertEquals(5.0f, FishingLine.width(3840))
    }

    @Test
    fun fishingLineThirdPersonHand() {
        val hand = FishingLine.thirdPerson(Vec3d(0.0, 1.62, 0.0), 0.0f, 1.0f, crouching = false, sign = 1.0f)
        assertClose(-0.35, hand.x); assertClose(1.17, hand.y); assertClose(0.8, hand.z)
        val crouching = FishingLine.thirdPerson(Vec3d(0.0, 1.62, 0.0), (PI / 2).toFloat(), 2.0f, crouching = true, sign = -1.0f)
        assertClose(-1.6, crouching.x); assertClose(1.62 - 0.1875 - 0.9, crouching.y); assertClose(0.7, crouching.z)
    }

    @Test
    fun fishingLinePoints() {
        val position = Vec3d(10.0, 64.0, 5.0)
        val hand = Vec3d(12.0, 66.25, 1.0)
        val points = FishingLine.points(position, hand)
        assertEquals(17, points.size)
        assertEquals(Vec3d(10.0, 64.25, 5.0), points.first())
        assertClose(12.0, points.last().x); assertClose(66.25, points.last().y); assertClose(1.0, points.last().z)
        assertClose(64.0 + 2.0 * (0.25 + 0.5) / 2.0 + 0.25, points[8].y)
    }

    @Test
    fun fishingLineFirstPersonWithoutSwing() {
        val hand = FishingLine.firstPerson(Vec3d(0.0, 0.0, 0.0), 0.0f, 0.0f, 70, 16.0f / 9.0f, 1.0f, 0.0f)
        val h = Math.tan(Math.toRadians(35.0)) * 0.05
        val k = 960.0 / 70
        assertClose(0.05 * k, hand.z)
        assertClose(h * -0.1 * k, hand.y)
        assertClose(-(h * 16.0 / 9.0 * 0.525) * k, hand.x)
    }

    /** A quad's vertices after the painting turn (model X and Y flipped, pixels to blocks): x, y, z, u, v. */
    private fun ModelQuad.vertices() = (0 until 4).map { floatArrayOf(-positions[it * 3] / 16.0f, -positions[it * 3 + 1] / 16.0f, positions[it * 3 + 2] / 16.0f, uvs[it * 2], uvs[it * 2 + 1]) }

    private fun ModelQuad.at(x: Float, y: Float) = vertices().single { abs(it[0] - x) < 1e-5f && abs(it[1] - y) < 1e-5f }

    @Test
    fun paintingCellsMapTheirPartOfTheFrontAndTheWholeBack() {
        val (w, h) = 4 to 3
        val mesh = PaintingRenderer.mesh(w, h)
        for (j in 0 until h) for (i in 0 until w) {
            val cubes = mesh.find(PaintingRenderer.cell(i, j))!!.cubes
            val cell = SpriteEntityLogic.Painting.cell(i, j, w, h)
            val front = cubes[0].quads().single()
            assertEquals(Directions.NORTH, front.direction)
            assertEquals(-1.0f, front.normal.z)
            for (vertex in front.vertices()) assertEquals(SpriteEntityLogic.Painting.FRONT_Z, vertex[2])
            front.at(cell.x0, cell.y0).let { assertClose(cell.u0, it[3]); assertClose(cell.v0, it[4]) }
            front.at(cell.x1, cell.y1).let { assertClose(cell.u1, it[3]); assertClose(cell.v1, it[4]) }
            val back = cubes[1].quads().single()
            assertEquals(Directions.SOUTH, back.direction)
            for (vertex in back.vertices()) assertEquals(SpriteEntityLogic.Painting.BACK_Z, vertex[2])
            back.at(cell.x1, cell.y1).let { assertClose(1.0f, it[3]); assertClose(0.0f, it[4]) }
            back.at(cell.x0, cell.y0).let { assertClose(0.0f, it[3]); assertClose(1.0f, it[4]) }
            val strips = (if (j == h - 1) 1 else 0) + (if (j == 0) 1 else 0) + (if (i == w - 1) 1 else 0) + (if (i == 0) 1 else 0)
            assertEquals(2 + strips, cubes.size)
        }
    }

    /** What the baked model takes of the transform buffer. */
    private fun transforms(mesh: BlockEntityModel): Int {
        val build = SkeletalModel::class.java.getDeclaredMethod("buildTransforms").apply { isAccessible = true }
        return (build.invoke(SkeletalModelBuilder.build(mesh)) as Pair<*, *>).second as Int
    }

    @Test
    fun paintingsOfEverySizeFitTheTransformBuffer() {
        for (width in 1..16) for (height in 1..16) for (page in 0 until PaintingRenderer.pages(width, height)) {
            assertTrue(transforms(PaintingRenderer.mesh(width, height, page = page)) <= SkeletalManager.MAX_TRANSFORMS, "$width x $height, $page")
        }
    }

    @Test
    fun paintingsBeyondTheTransformLimitKeepOneCellPerBlockAcrossMeshes() {
        assertEquals(2, PaintingRenderer.pages(7, 9))
        assertEquals(2, PaintingRenderer.pages(8, 8))
        assertEquals(5, PaintingRenderer.pages(16, 16))
        val meshes = (0 until PaintingRenderer.pages(16, 16)).map { PaintingRenderer.mesh(16, 16, page = it) }
        for (mesh in meshes) assertTrue(transforms(mesh) <= SkeletalManager.MAX_TRANSFORMS)
        for (j in 0 until 16) for (i in 0 until 16) {
            val cubes = meshes.mapNotNull { it.find(PaintingRenderer.cell(i, j)) }.single().cubes
            val strips = (if (j == 15) 1 else 0) + (if (j == 0) 1 else 0) + (if (i == 15) 1 else 0) + (if (i == 0) 1 else 0)
            assertEquals(2 + strips, cubes.size)
        }
    }

    @Test
    fun paintingEdgeStripsAreOnePixelDeepAndUseTheBackSprite() {
        val mesh = PaintingRenderer.mesh(2, 2)
        fun strip(i: Int, j: Int, direction: Directions) = mesh.find(PaintingRenderer.cell(i, j))!!.cubes.flatMap { it.quads() }.single { it.direction == direction }
        val top = strip(0, 1, Directions.DOWN)
        assertEquals(1.0f, -top.normal.y)
        for (vertex in top.vertices()) assertClose(1.0f, vertex[1])
        assertEquals(setOf(-0.03125f, 0.03125f), top.vertices().map { it[2] }.toSet())
        assertEquals(setOf(0.0f, 1.0f), top.vertices().map { it[3] }.toSet())
        assertEquals(setOf(0.0f, 1.0f / 16.0f), top.vertices().map { it[4] }.toSet())
        val bottom = strip(1, 0, Directions.UP)
        assertEquals(-1.0f, -bottom.normal.y)
        for (vertex in bottom.vertices()) assertClose(-1.0f, vertex[1])
        assertEquals(setOf(0.0f, 1.0f), bottom.vertices().map { it[3] }.toSet())
        assertEquals(setOf(0.0f, 1.0f / 16.0f), bottom.vertices().map { it[4] }.toSet())
        val high = strip(1, 0, Directions.EAST)
        assertEquals(-1.0f, -high.normal.x)
        for (vertex in high.vertices()) assertClose(1.0f, vertex[0])
        assertEquals(setOf(0.0f, 1.0f / 16.0f), high.vertices().map { it[3] }.toSet())
        assertEquals(setOf(0.0f, 1.0f), high.vertices().map { it[4] }.toSet())
        val low = strip(0, 1, Directions.WEST)
        assertEquals(1.0f, -low.normal.x)
        for (vertex in low.vertices()) assertClose(-1.0f, vertex[0])
        assertEquals(setOf(0.0f, 1.0f / 16.0f), low.vertices().map { it[3] }.toSet())
        assertEquals(setOf(0.0f, 1.0f), low.vertices().map { it[4] }.toSet())
    }

    @Test
    fun paintingCellLightPositions() {
        val position = Vec3d(10.5, 64.5, 20.03125)
        assertEquals(BlockPosition(10, 64, 20), SpriteEntityLogic.Painting.light(position, Directions.NORTH, 0, 0, 2, 2))
        assertEquals(BlockPosition(11, 65, 20), SpriteEntityLogic.Painting.light(position, Directions.NORTH, 1, 1, 2, 2))
        assertEquals(BlockPosition(11, 64, 20), SpriteEntityLogic.Painting.light(position, Directions.SOUTH, 0, 0, 2, 2))
        assertEquals(BlockPosition(10, 64, 20), SpriteEntityLogic.Painting.light(position, Directions.SOUTH, 1, 0, 2, 2))
        assertEquals(BlockPosition(10, 64, 19), SpriteEntityLogic.Painting.light(Vec3d(10.5, 64.5, 19.5), Directions.WEST, 0, 0, 1, 1))
        assertEquals(BlockPosition(10, 64, 20), SpriteEntityLogic.Painting.light(Vec3d(10.5, 64.5, 19.5), Directions.EAST, 1, 0, 2, 1))
    }

    @Test
    fun paintingFacingSouthTurns180() {
        val matrix = PaintingRenderer.transform(MMat4f(), Directions.SOUTH)
        val front = matrix * Vec4f(0.0f, 0.0f, -0.5f / 16.0f, 1.0f)
        assertEquals(0.5f / 16.0f, front.z, 1e-6f)
    }
}
