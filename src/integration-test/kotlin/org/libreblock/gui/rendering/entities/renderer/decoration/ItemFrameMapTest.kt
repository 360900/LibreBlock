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
import de.bixilon.kmath.vec.vec4.f.Vec4f
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.entities.decoration.ItemFrame
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.text.TextComponent
import org.libreblock.data.world.map.MapPin
import org.libreblock.data.world.map.MapPinTypes
import org.libreblock.data.world.map.MapRecord
import org.libreblock.data.world.map.WorldMaps
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.create
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.setInvisible
import org.libreblock.gui.rendering.map.MapGeometry
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["map"])
class ItemFrameMapTest {

    private class DummyItem(name: String) : Item(minecraft(name))

    @Test
    fun `frame draws map only when stack has map_id and record exists`() {
        val maps = WorldMaps()
        val stone = DummyItem("stone")
        val filledMap = DummyItem("filled_map")

        val noId = ItemStack(filledMap)
        val unknownId = ItemStack(filledMap, components = ItemComponents(mapOf(minecraft("map_id") to 3)))
        val stoneWithMapId = ItemStack(stone, components = ItemComponents(mapOf(minecraft("map_id") to 3)))

        assertFalse(ItemFrameRenderer.shouldDrawAsMap(null, maps))
        assertFalse(ItemFrameRenderer.shouldDrawAsMap(noId, maps))
        assertFalse(ItemFrameRenderer.shouldDrawAsMap(unknownId, maps))
        assertFalse(ItemFrameRenderer.shouldDrawAsMap(stoneWithMapId, maps))

        maps.getOrCreate(3, 0, false)
        assertTrue(ItemFrameRenderer.shouldDrawAsMap(unknownId, maps))
        assertTrue(ItemFrameRenderer.shouldDrawAsMap(stoneWithMapId, maps))
    }

    @Test
    fun `frame placement rotation and map content transform`() {
        // Glow item frame map rotation 3 -> (3 mod 4) * 90 = 270 degrees, light 15728850
        assertEquals(ItemFrameRenderer.mapRotationDegrees(3), 270.0f, 1e-5f)
        assertEquals(ItemFrameRenderer.mapRotationDegrees(4), 0.0f, 1e-5f)
        assertEquals(ItemFrameRenderer.mapRotationDegrees(5), 90.0f, 1e-5f)
        assertEquals(MapGeometry.GLOW_FRAME_MAP_LIGHT, 15728850)
        assertEquals(MapGeometry.FULL_BRIGHT_LIGHT, 15728880)

        // South-facing frame at entity pos (0, 0, 0) with rotation 0, visible
        val m = MMat4f()
        ItemFrameRenderer.applyFramePlacement(m, Directions.SOUTH)
        ItemFrameRenderer.applyMapContentTransform(m, itemRotation = 0, invisible = false)

        // Map center (64, 64, 0) should land at x=0, y=0, z = 0.46875 - 0.4375 + 1/128 = 0.0390625
        val center = m.unsafe * Vec4f(64.0f, 64.0f, 0.0f, 1.0f)
        assertEquals(center.x, 0.0f, 1e-4f)
        assertEquals(center.y, 0.0f, 1e-4f)
        assertEquals(center.z, 0.46875f - 0.4375f + 1.0f / 128.0f, 1e-4f)

        // Map (128, 0, 0) (east/top-right in map space) should map to +0.5 X (viewer right), +0.5 Y (top)
        val topRight = m.unsafe * Vec4f(128.0f, 0.0f, 0.0f, 1.0f)
        assertEquals(topRight.x, 0.5f, 1e-4f)
        assertEquals(topRight.y, 0.5f, 1e-4f)

        // Invisible frame moves content from 0.4375 to 0.5 along facing
        val inv = MMat4f()
        ItemFrameRenderer.applyFramePlacement(inv, Directions.SOUTH)
        ItemFrameRenderer.applyMapContentTransform(inv, itemRotation = 0, invisible = true)
        val invCenter = inv.unsafe * Vec4f(64.0f, 64.0f, 0.0f, 1.0f)
        assertEquals(invCenter.z, 0.46875f - 0.5f + 1.0f / 128.0f, 1e-4f)
    }

    @Test
    fun `frame filters non-frame decorations and preserves label`() {
        val record = MapRecord(
            id = 5,
            scale = 0,
            locked = false,
            decorations = listOf(
                MapPin(MapPinTypes.PLAYER, 0, 0, 0),
                MapPin(MapPinTypes.FRAME, 0, 0, 0),
                MapPin(MapPinTypes.BANNER_RED, 0, 0, 0, TextComponent("Base")),
            ),
        )
        val drawn = MapGeometry.visibleDecorations(record, frameOnly = true)
        assertEquals(drawn.size, 2)
        assertEquals(drawn[0].type, MapPinTypes.FRAME)
        assertEquals(MapGeometry.decorationZ(0), -0.02f, 1e-6f)
        assertEquals(drawn[1].type, MapPinTypes.BANNER_RED)
        assertEquals(drawn[1].displayName?.message, "Base")
        assertEquals(MapGeometry.decorationZ(1), -0.023f, 1e-6f)
    }

    @Test
    fun `invisible frame still draws its content`() {
        val renderer = EntityRendererTestUtil.create().create(ItemFrame)
        renderer.entity.setInvisible(true)
        assertTrue(renderer.entity.isInvisible)
        assertFalse(renderer.isHidden())
    }
}
