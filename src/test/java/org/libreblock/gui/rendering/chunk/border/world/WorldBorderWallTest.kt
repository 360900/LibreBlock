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

package org.libreblock.gui.rendering.chunk.border.world

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.junit.jupiter.api.Test
import org.libreblock.data.world.border.WorldBorder
import org.libreblock.gui.rendering.chunk.border.world.WorldBorderWall.EAST
import org.libreblock.gui.rendering.chunk.border.world.WorldBorderWall.SOUTH
import org.libreblock.gui.rendering.system.base.BlendingFunctions
import org.libreblock.gui.rendering.system.base.DepthFunctions
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WorldBorderWallTest {
    private val range = 192.0

    private fun border() = WorldBorder().apply { setSize(1000.0) }

    @Test
    fun `deep inside is hidden`() {
        val border = border()
        assertEquals(0.0f, WorldBorderWall.alpha(border, 0.0, 0.0, range, 0.0f))
    }

    @Test
    fun `near east edge draws east only`() {
        val border = border()
        assertEquals(0.0527165f, WorldBorderWall.alpha(border, 400.0, 0.0, range, 0.0f), 1.0E-7f)
        assertEquals(0x20A0FF, WorldBorderWall.tint(border.state))
        assertContentEquals(intArrayOf(EAST), WorldBorderWall.sides(border, 400.0, 0.0, range, 0.0f))
    }

    @Test
    fun `corner draws south then east`() {
        val border = border()
        assertEquals(0.299191f, WorldBorderWall.alpha(border, 450.0, 450.0, range, 0.0f), 1.0E-6f)
        assertContentEquals(intArrayOf(SOUTH, EAST), WorldBorderWall.sides(border, 450.0, 450.0, range, 0.0f))
    }

    @Test
    fun `outside past one edge`() {
        val border = border()
        assertEquals(1.0f, WorldBorderWall.alpha(border, 600.0, 0.0, range, 0.0f))
        assertContentEquals(intArrayOf(EAST), WorldBorderWall.sides(border, 600.0, 0.0, range, 0.0f))
    }

    @Test
    fun `far outside is hidden`() {
        assertEquals(0.0f, WorldBorderWall.alpha(border(), 700.0, 0.0, range, 0.0f))
    }

    @Test
    fun `not deep inside but at range has zero alpha`() {
        assertEquals(0.0f, WorldBorderWall.alpha(border(), 308.0, 0.0, range, 0.0f))
    }

    @Test
    fun `status tints`() {
        val border = border()
        border.lerpSize(1000.0, 1200.0, 10)
        assertEquals(0x40FF80, WorldBorderWall.tint(border.state))
        border.lerpSize(1000.0, 800.0, 10)
        assertEquals(0xFF3030, WorldBorderWall.tint(border.state))
    }

    @Test
    fun `mesh values`() {
        val geometry = WorldBorderWall.Geometry(border(), Vec3d(400.3, 70.6, 0.2), range, 768.0f, 0.0f)
        assertEquals(-192.0, geometry.z0)
        assertEquals(193.0, geometry.z1)
        assertEquals(0.0f, geometry.az)
        assertEquals(192.5f, geometry.wz)
        assertEquals(208.0, geometry.x0)
        assertEquals(499.99, geometry.x1)
        assertEquals(0.0f, geometry.ax)
        assertEquals(145.995f, geometry.wx, 1.0E-4f)
        assertEquals(-0.3f, geometry.vTop, 1.0E-5f)
        assertEquals(767.7f, geometry.vBottom, 1.0E-4f)
        val east = geometry.quad(EAST)
        for (vertex in 0 until 4) assertEquals(291.99f, east[vertex * 5], 1.0E-4f)
        val offset = geometry.offset(Vec3d(400.3, 70.6, 0.2))
        assertEquals(-192.3f, offset.x, 1.0E-4f)
        assertEquals(-70.6f, offset.y, 1.0E-5f)
        assertEquals(-192.2f, offset.z, 1.0E-4f)
    }

    @Test
    fun `south quad layout`() {
        val geometry = WorldBorderWall.Geometry(border(), Vec3d(400.3, 70.6, 0.2), range, 768.0f, 0.0f)
        val z = (499.99 - -192.0).toFloat()
        val expected = floatArrayOf(
            0.0f, -768.0f, z, 0.0f, geometry.vBottom,
            geometry.lx, -768.0f, z, geometry.wx, geometry.vBottom,
            geometry.lx, 768.0f, z, geometry.wx, geometry.vTop,
            0.0f, 768.0f, z, 0.0f, geometry.vTop,
        )
        assertContentEquals(expected, geometry.quad(SOUTH))
    }

    @Test
    fun `odd start shifts texture by half`() {
        val geometry = WorldBorderWall.Geometry(border(), Vec3d(401.3, 70.6, 1.2), range, 768.0f, 0.0f)
        assertEquals(209.0, geometry.x0)
        assertEquals(0.5f, geometry.ax)
        assertEquals(-191.0, geometry.z0)
        assertEquals(0.5f, geometry.az)
    }

    @Test
    fun `same section keeps mesh`() {
        val border = border()
        val geometry = WorldBorderWall.Geometry(border, Vec3d(400.3, 70.6, 0.2), range, 768.0f, 0.0f)
        val camera = Vec3d(410.0, 70.6, 0.2)
        assertTrue(geometry.isValid(border, camera, 0.3f))
        val offset = geometry.offset(camera)
        assertEquals(-202.0f, offset.x)
        assertEquals(-70.6f, offset.y, 1.0E-5f)
        assertEquals(-192.2f, offset.z, 1.0E-4f)
        assertFalse(geometry.isValid(border, Vec3d(416.0, 70.6, 0.2), 0.0f))
        assertFalse(geometry.isValid(border, Vec3d(400.3, 80.0, 0.2), 0.0f))
    }

    @Test
    fun `moving border rebuilds every frame`() {
        val border = border()
        border.lerpSize(1000.0, 900.0, 100)
        border.tick()
        val geometry = WorldBorderWall.Geometry(border, Vec3d(400.3, 70.6, 0.2), range, 768.0f, 0.25f)
        assertFalse(geometry.isValid(border, Vec3d(400.3, 70.6, 0.2), 0.5f))
    }

    @Test
    fun scroll() {
        assertEquals(0.5f, WorldBorderWall.scroll(4500L))
        assertEquals(-0.5f, WorldBorderWall.scroll(-1500L))
        assertEquals(0.0f, WorldBorderWall.scroll(3000L))
    }

    @Test
    fun `blend adds tinted colour weighted by alpha`() {
        val source = WorldBorderWall.source(WorldBorderWall.STATIONARY, 0.5f, floatArrayOf(1.0f, 1.0f, 1.0f, 1.0f))
        val added = floatArrayOf(source[0] * source[3], source[1] * source[3], source[2] * source[3])
        assertEquals(0.0627451f, added[0], 1.0E-6f)
        assertEquals(0.3137255f, added[1], 1.0E-6f)
        assertEquals(0.5f, added[2], 1.0E-6f)
        assertEquals(0.5f, source[3])

        val settings = WorldBorderRenderer.WorldBorderLayer.settings
        assertTrue(settings.blending)
        assertEquals(BlendingFunctions.SOURCE_ALPHA, settings.sourceRGB)
        assertEquals(BlendingFunctions.ONE, settings.destinationRGB)
        assertEquals(BlendingFunctions.ZERO, settings.sourceAlpha)
        assertEquals(BlendingFunctions.ONE, settings.destinationAlpha)
        assertTrue(settings.depthTest)
        assertTrue(settings.depthMask)
        assertEquals(DepthFunctions.GREATER_OR_EQUAL, settings.depth)
        assertFalse(settings.faceCulling)
    }
}
