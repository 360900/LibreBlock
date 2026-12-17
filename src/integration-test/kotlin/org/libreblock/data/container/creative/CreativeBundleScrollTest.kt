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

package org.libreblock.data.container.creative

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.container.ContainerClicks
import org.libreblock.data.container.menu.ItemRules
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.container.creative.CreativeTestUtil.stack
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.gui.gui.screen.container.CreativeScreen
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

/** Each bundle slot's scroll totals restart when the screen rebuilds its slots. */
@Test(groups = ["creative"])
class CreativeBundleScrollTest {

    fun `a creative tab change restarts the bundle scroll totals`() {
        val session = CreativeTestUtil.session()
        val bundle = session.registries.item[minecraft("bundle")]!!
        session.tags = CreativeTestUtil.tags(mapOf(ContainerClicks.BUNDLES to setOf(bundle)))
        val contents = listOf(session.registries.stack("stone"), session.registries.stack("granite"))
        session.player.items.inventory.setItem(36, ItemStack(bundle, components = ItemComponents(added = mapOf(ItemRules.BUNDLE_CONTENTS to contents))))
        val previous = CreativeInventory.selected
        try {
            CreativeInventory.selected = CreativeTabs.BUILDING_BLOCKS
            val gui = GuiRenderTestUtil.create(Vec2f(427, 240))
            gui.context.session = session
            val screen = CreativeScreen(gui, session.player.items.inventory)
            screen.onOpen()
            val menu = screen.container
            val slot = menu.slots[45]
            val pos = Vec2f(screen.left + slot.x + 1, screen.top + slot.y + 1)
            screen.onMouseMove(pos, pos)
            screen.onScroll(pos, Vec2f(0.0f, -0.5f))
            menu.selectTab(CreativeTabs.COLORED_BLOCKS)
            screen.onMouseMove(pos, pos)
            screen.onScroll(pos, Vec2f(0.0f, -0.5f))
            assertEquals(menu.bundleSelection[45] ?: -1, -1)
            screen.onScroll(pos, Vec2f(0.0f, -0.5f))
            assertEquals(menu.bundleSelection[45], 0)
        } finally {
            CreativeInventory.selected = previous
        }
    }
}
