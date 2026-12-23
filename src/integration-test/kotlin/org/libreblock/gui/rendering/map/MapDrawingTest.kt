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

package org.libreblock.gui.rendering.map

import de.bixilon.kmath.mat.mat4.f.Mat4f
import org.libreblock.data.text.TextComponent
import org.libreblock.data.world.map.MapPin
import org.libreblock.data.world.map.MapPinTypes
import org.libreblock.data.world.map.MapRecord
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["map"])
class MapDrawingTest {

    @Test
    fun `map quad corners and uvs`() {
        val q = MapGeometry.MAP_QUAD
        assertEquals(q.size, 4)
        assertEquals(q[0], MapGeometry.QuadVertex(0f, 128f, -0.01f, 0f, 1f))
        assertEquals(q[1], MapGeometry.QuadVertex(128f, 128f, -0.01f, 1f, 1f))
        assertEquals(q[2], MapGeometry.QuadVertex(128f, 0f, -0.01f, 1f, 0f))
        assertEquals(q[3], MapGeometry.QuadVertex(0f, 0f, -0.01f, 0f, 0f))
    }

    @Test
    fun `nothing is drawn while the map texture is missing`() {
        val drawer = WorldMapDrawer::class.java.allocate()
        WorldMapDrawer::class.java.getDeclaredField("loaded").apply { isAccessible = true }.setBoolean(drawer, true)
        drawer.draw(Mat4f(), null, 0, null, MapRecord(1, 0, false), frameOnly = true, handBackground = false) // no shader, no context: any mesh fails
    }

    @Test
    fun `decoration quad at rotation 0 and rotation 4 and z depth`() {
        // x=0, y=0, rotation=0, first drawn (i=0)
        val pin0 = MapPin(MapPinTypes.FRAME, 0, 0, 0)
        val q0 = MapGeometry.decorationQuad(pin0, 0, u0 = 0.1f, v0 = 0.2f, u1 = 0.3f, v1 = 0.4f)
        // x 59.5 to 67.5, y 60.5 to 68.5, z -0.02; v0 on y 68.5 edge
        assertEquals(q0[0].x, 59.5f, 1e-4f); assertEquals(q0[0].y, 68.5f, 1e-4f); assertEquals(q0[0].z, -0.02f, 1e-6f); assertEquals(q0[0].u, 0.1f, 1e-6f); assertEquals(q0[0].v, 0.2f, 1e-6f)
        assertEquals(q0[1].x, 67.5f, 1e-4f); assertEquals(q0[1].y, 68.5f, 1e-4f); assertEquals(q0[1].z, -0.02f, 1e-6f); assertEquals(q0[1].u, 0.3f, 1e-6f); assertEquals(q0[1].v, 0.2f, 1e-6f)
        assertEquals(q0[2].x, 67.5f, 1e-4f); assertEquals(q0[2].y, 60.5f, 1e-4f); assertEquals(q0[2].z, -0.02f, 1e-6f); assertEquals(q0[2].u, 0.3f, 1e-6f); assertEquals(q0[2].v, 0.4f, 1e-6f)
        assertEquals(q0[3].x, 59.5f, 1e-4f); assertEquals(q0[3].y, 60.5f, 1e-4f); assertEquals(q0[3].z, -0.02f, 1e-6f); assertEquals(q0[3].u, 0.1f, 1e-6f); assertEquals(q0[3].v, 0.4f, 1e-6f)

        // rotation 4 (90 degrees): corner (-4.5, -3.5) -> (67.5, 59.5); corner (3.5, 4.5) -> (59.5, 67.5)
        val pin4 = MapPin(MapPinTypes.FRAME, 0, 0, 4)
        val q4 = MapGeometry.decorationQuad(pin4, 0)
        assertEquals(q4[1].x, 59.5f, 1e-4f); assertEquals(q4[1].y, 67.5f, 1e-4f)
        assertEquals(q4[3].x, 67.5f, 1e-4f); assertEquals(q4[3].y, 59.5f, 1e-4f)

        // third drawn decoration (i=2): z = -0.026
        assertEquals(MapGeometry.decorationZ(2), -0.026f, 1e-6f)
    }

    @Test
    fun `decoration label layout test vectors`() {
        val pin = MapPin(MapPinTypes.BANNER_RED, 0, 0, 0, TextComponent("Base"))

        // width 50 -> s = 0.5, origin (51.5, 68)
        val l50 = MapGeometry.decorationLabel(pin, 50.0f)
        assertEquals(l50.scale, 0.5f, 1e-5f)
        assertEquals(l50.originX, 51.5f, 1e-5f)
        assertEquals(l50.originY, 68.0f, 1e-5f)
        assertEquals(l50.textZ, -0.125f, 1e-6f)
        assertEquals(l50.bgZ, -0.115f, 1e-6f)
        assertEquals(l50.bgArgb, 0x80000000.toInt())

        // width 30 -> s = 2/3, origin (54, 68)
        val l30 = MapGeometry.decorationLabel(pin, 30.0f)
        assertEquals(l30.scale, 2.0f / 3.0f, 1e-5f)
        assertEquals(l30.originX, 54.0f, 1e-4f)
        assertEquals(l30.originY, 68.0f, 1e-5f)

        // width 0 -> s = 2/3
        val l0 = MapGeometry.decorationLabel(pin, 0.0f)
        assertEquals(l0.scale, 2.0f / 3.0f, 1e-5f)
        assertEquals(l0.originX, 64.0f, 1e-5f)
    }

    @Test
    fun `frame vs first person decoration filtering and asset ids`() {
        val player = MapPin(MapPinTypes.PLAYER, 0, 0, 0)
        val frame = MapPin(MapPinTypes.FRAME, 10, 10, 0)
        val bannerRed = MapPin(MapPinTypes.BANNER_RED, 20, 20, 0, TextComponent("Base"))
        val record = MapRecord(1, 0, false, decorations = listOf(player, frame, bannerRed))

        val frameList = MapGeometry.visibleDecorations(record, frameOnly = true)
        assertEquals(frameList.size, 2)
        assertEquals(frameList[0].type, MapPinTypes.FRAME)
        assertEquals(frameList[1].type, MapPinTypes.BANNER_RED)
        assertEquals(frameList[1].displayName?.message, "Base")

        val handList = MapGeometry.visibleDecorations(record, frameOnly = false)
        assertEquals(handList.size, 3)
        assertEquals(handList[0].type, MapPinTypes.PLAYER)
        assertEquals(handList[1].type, MapPinTypes.FRAME)
        assertEquals(handList[2].type, MapPinTypes.BANNER_RED)

        // Verify all 40 decoration types and special asset names
        assertEquals(MapPinTypes.VALUES.size, 40)
        assertFalse(MapPinTypes.PLAYER.shownOnFrame)
        assertFalse(MapPinTypes.RED_MARKER.shownOnFrame)
        assertFalse(MapPinTypes.BLUE_MARKER.shownOnFrame)
        assertFalse(MapPinTypes.PLAYER_OFF_MAP.shownOnFrame)
        assertFalse(MapPinTypes.PLAYER_OFF_LIMITS.shownOnFrame)
        assertTrue(MapPinTypes.FRAME.shownOnFrame)
        assertEquals(MapPinTypes.MANSION.asset, "woodland_mansion")
        assertEquals(MapPinTypes.MONUMENT.asset, "ocean_monument")
        assertEquals(MapPinTypes.BANNER_RED.asset, "red_banner")
        assertEquals(MapPinTypes.VILLAGE_DESERT.asset, "desert_village")
        assertEquals(MapPinTypes.OCEAN_RUIN_WARM.asset, "warm_ocean_ruins")
    }
}
