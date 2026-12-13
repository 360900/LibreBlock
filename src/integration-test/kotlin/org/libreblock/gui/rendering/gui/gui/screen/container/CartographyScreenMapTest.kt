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

package org.libreblock.gui.rendering.gui.gui.screen.container

import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.world.map.MapPin
import org.libreblock.data.world.map.MapPinTypes
import org.libreblock.data.world.map.WorldMaps
import org.libreblock.gui.rendering.map.GuiMapDrawer
import org.libreblock.gui.rendering.map.MapGeometry
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["map"])
class CartographyScreenMapTest {

    private class DummyItem(name: String) : Item(minecraft(name))

    @Test
    fun `screen decoration quad matches behavior 14 geometry and rotation`() {
        // x=0, y=0, rot=0 at offset (0, 0), scale 1
        val pin0 = MapPin(MapPinTypes.FRAME, 0, 0, 0)
        val q0 = GuiMapDrawer.decorationScreenQuad(pin0, 0f, 0f, 1f)
        // TL (-4.5, -3.5) -> (59.5, 60.5), TR (3.5, -3.5) -> (67.5, 60.5), BR -> (67.5, 68.5), BL -> (59.5, 68.5)
        assertEquals(q0[0], 59.5f, 1e-4f); assertEquals(q0[1], 60.5f, 1e-4f)
        assertEquals(q0[2], 67.5f, 1e-4f); assertEquals(q0[3], 60.5f, 1e-4f)
        assertEquals(q0[4], 67.5f, 1e-4f); assertEquals(q0[5], 68.5f, 1e-4f)
        assertEquals(q0[6], 59.5f, 1e-4f); assertEquals(q0[7], 68.5f, 1e-4f)

        // rot=4 (90 deg clockwise): TL (-4.5, -3.5) -> (67.5, 59.5), BR (3.5, 4.5) -> (59.5, 67.5)
        val pin4 = MapPin(MapPinTypes.FRAME, 0, 0, 4)
        val q4 = GuiMapDrawer.decorationScreenQuad(pin4, 0f, 0f, 1f)
        assertEquals(q4[0], 67.5f, 1e-4f); assertEquals(q4[1], 59.5f, 1e-4f)
        assertEquals(q4[4], 59.5f, 1e-4f); assertEquals(q4[5], 67.5f, 1e-4f)

        // Non-frame decorations skipped on screen
        val maps = WorldMaps()
        val rec = maps.getOrCreate(1, 0, false)
        rec.decorations = listOf(MapPin(MapPinTypes.PLAYER, 0, 0, 0), MapPin(MapPinTypes.TARGET_X, 0, 0, 0))
        val visible = MapGeometry.visibleDecorations(rec, frameOnly = true)
        assertEquals(visible.size, 1)
        assertEquals(visible[0].type, MapPinTypes.TARGET_X)
    }

    @Test
    fun `screen decoration uv is packed with v1 on the top edge`() {
        val uv = GuiMapDrawer.decorationUV(0.25f, 0.5f, 0.75f, 1.0f)
        val expected = listOf(0.25f to 1.0f, 0.75f to 1.0f, 0.75f to 0.5f, 0.25f to 0.5f)
        for ((index, corner) in expected.withIndex()) {
            assertEquals(uv[index].u, corner.first, 1e-3f)
            assertEquals(uv[index].v, corner.second, 1e-3f)
        }
    }

    @Test
    fun `cartography preview modes error icon and missing record`() {
        val maps = WorldMaps()
        val filledMap = DummyItem("filled_map")
        val explorerMap = DummyItem("ocean_monument_map")
        val paper = DummyItem("paper")
        val emptyMap = DummyItem("map")
        val glassPane = DummyItem("glass_pane")

        val map1 = ItemStack(filledMap, components = ItemComponents(mapOf(minecraft("map_id") to 1)))
        val paperStack = ItemStack(paper)
        val emptyMapStack = ItemStack(emptyMap)
        val glassStack = ItemStack(glassPane)

        // Missing record: paper still selects SCALING background sprite, no map image, no error
        val missingWithPaper = CartographyScreen.computePreview(map1, paperStack, maps, isExtendable = true)
        assertEquals(missingWithPaper.mode, CartographyScreen.PreviewMode.SCALING)
        assertFalse(missingWithPaper.showError)
        assertNull(missingWithPaper.record)

        // Loaded unlocked map scale 1 + paper -> SCALING, no error
        maps.getOrCreate(1, 1, false)
        val scaling = CartographyScreen.computePreview(map1, paperStack, maps, isExtendable = true)
        assertEquals(scaling.mode, CartographyScreen.PreviewMode.SCALING)
        assertFalse(scaling.showError)
        assertNotNull(scaling.record)

        // Non-extendable explorer map + paper -> PLAIN + error
        val explorerStack = ItemStack(explorerMap, components = ItemComponents(mapOf(minecraft("map_id") to 1)))
        val notExt = CartographyScreen.computePreview(explorerStack, paperStack, maps, isExtendable = false)
        assertEquals(notExt.mode, CartographyScreen.PreviewMode.PLAIN)
        assertTrue(notExt.showError)

        // Scale 4 + paper -> PLAIN + error
        maps.getOrCreate(2, 4, false)
        val map2 = ItemStack(filledMap, components = ItemComponents(mapOf(minecraft("map_id") to 2)))
        val maxScale = CartographyScreen.computePreview(map2, paperStack, maps, isExtendable = true)
        assertEquals(maxScale.mode, CartographyScreen.PreviewMode.PLAIN)
        assertTrue(maxScale.showError)

        // Locked map + paper -> PLAIN + error; locked + glass -> LOCKING + error; locked + empty map -> DUPLICATING, no error
        maps.getOrCreate(3, 1, true)
        val map3 = ItemStack(filledMap, components = ItemComponents(mapOf(minecraft("map_id") to 3)))
        val lockedPaper = CartographyScreen.computePreview(map3, paperStack, maps, isExtendable = true)
        assertEquals(lockedPaper.mode, CartographyScreen.PreviewMode.PLAIN)
        assertTrue(lockedPaper.showError)

        val lockedGlass = CartographyScreen.computePreview(map3, glassStack, maps, isExtendable = true)
        assertEquals(lockedGlass.mode, CartographyScreen.PreviewMode.LOCKING)
        assertTrue(lockedGlass.showError)

        val lockedDup = CartographyScreen.computePreview(map3, emptyMapStack, maps, isExtendable = true)
        assertEquals(lockedDup.mode, CartographyScreen.PreviewMode.DUPLICATING)
        assertFalse(lockedDup.showError)
    }
}
