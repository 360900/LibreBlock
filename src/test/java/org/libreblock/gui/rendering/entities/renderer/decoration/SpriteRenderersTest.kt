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
import org.libreblock.gui.rendering.entities.model.code.EntityMesh.find
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic
import org.libreblock.gui.rendering.entities.model.code.LivingModelRenderer
import kotlin.math.PI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Dragon fireball, experience orb and fishing bobber quads and the fishing line of rendering/entity-models behaviors 83 and 84. */
class SpriteRenderersTest {

    private fun assertClose(expected: Double, actual: Double) = assertEquals(expected, actual, 1e-6)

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

    @Test
    fun paintingFrontAndBackQuads() {
        val front = PaintingRenderer.front(4, 2).find("root")!!.cubes.single().quads().single()
        assertEquals(Directions.NORTH, front.direction)
        assertEquals(-32.0f, (0 until 4).minOf { front.positions[it * 3] }); assertEquals(32.0f, (0 until 4).maxOf { front.positions[it * 3] })
        assertEquals(-16.0f, (0 until 4).minOf { front.positions[it * 3 + 1] }); assertEquals(16.0f, (0 until 4).maxOf { front.positions[it * 3 + 1] })
        assertEquals(-0.5f, front.positions[2])
        assertEquals(0.0f, front.uvs.min()); assertEquals(1.0f, front.uvs.max())
        val back = PaintingRenderer.back(4, 2).find("root")!!.cubes.single().quads().single()
        assertEquals(Directions.SOUTH, back.direction)
        assertEquals(0.5f, back.positions[2])
        assertEquals(0.0f, back.uvs.min()); assertEquals(1.0f, back.uvs.max())
    }

    @Test
    fun paintingFacingSouthTurns180() {
        val matrix = PaintingRenderer.transform(MMat4f(), Directions.SOUTH)
        val front = matrix * Vec4f(0.0f, 0.0f, -0.5f / 16.0f, 1.0f)
        assertEquals(0.5f / 16.0f, front.z, 1e-6f)
    }
}
