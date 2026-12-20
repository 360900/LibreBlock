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
import org.libreblock.config.key.KeyActions
import org.libreblock.config.key.KeyBinding
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.container.ContainerClicks
import org.libreblock.data.container.menu.ItemRules
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.container.creative.CreativeTestUtil.stack
import org.libreblock.data.container.menu.MenuSlot
import org.libreblock.data.container.types.PlayerInventory
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.events.input.MouseScrollEvent
import org.libreblock.gui.rendering.gui.GUIElement
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerGUIManager
import org.libreblock.gui.rendering.gui.gui.screen.container.CreativeMenu
import org.libreblock.gui.rendering.gui.gui.screen.container.CreativeScreen
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.input.interaction.InteractionManagerKeys
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.gui.rendering.system.window.dummy.DummyWindow
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.play.container.CloseContainerC2SP
import org.libreblock.protocol.packets.c2s.play.item.BundleItemSelectedC2SP
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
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

    private fun PlaySession.bundle(vararg contents: String): ItemStack {
        val bundle = registries.item[minecraft("bundle")]!!
        tags = CreativeTestUtil.tags(mapOf(ContainerClicks.BUNDLES to setOf(bundle)))
        return ItemStack(bundle, components = ItemComponents(added = mapOf(ItemRules.BUNDLE_CONTENTS to contents.map { registries.stack(it) })))
    }

    /** The bundle-selection and close packets sent since the last call, in order, as (slot, selected) and "close". */
    private fun PlaySession.sentPackets(): List<Any> {
        val sent = ArrayList<Any>()
        while (true) {
            when (val packet = (connection as TestNetwork).take() ?: break) {
                is BundleItemSelectedC2SP -> sent += Pair(packet.bundleSlot, packet.itemSlot)
                is CloseContainerC2SP -> sent += "close"
            }
        }
        return sent
    }

    private fun CreativeScreen.wrapping(index: Int) = container.slots.single { (it as? CreativeMenu.WrappedSlot)?.wrapped?.index == index }

    private fun CreativeScreen.over(slot: MenuSlot) = Vec2f(left + slot.x + 1, top + slot.y + 1)

    private fun creative(session: PlaySession, tab: CreativeTabs, test: GUIRenderer.() -> Unit) = session.withGui {
        val bindings = context.environment.profiles.controls.bindings
        val chat = bindings[ContainerGUIManager.CHAT]
        try {
            bindings[ContainerGUIManager.CHAT] = KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_T))
            CreativeInventory.selected = tab
            test()
        } finally {
            if (chat == null) bindings.remove(ContainerGUIManager.CHAT) else bindings[ContainerGUIManager.CHAT] = chat
        }
    }

    fun `a tab change leaves the hovered bundle before the slots are rebuilt`() {
        val session = CreativeTestUtil.session()
        session.player.items.inventory.setItem(PlayerInventory.OFFHAND_SLOT, session.bundle("stone", "granite"))
        creative(session, CreativeTabs.INVENTORY) {
            val screen = CreativeScreen(this, session.player.items.inventory)
            screen.onOpen()
            val offhand = screen.wrapping(PlayerInventory.OFFHAND_SLOT)
            val pos = screen.over(offhand)
            screen.onMouseMove(pos, pos)
            session.sentPackets()
            assertTrue(screen.onScroll(pos, Vec2f(0.0f, -1.0f)))
            assertEquals(session.sentPackets(), listOf<Any>(Pair(offhand.index, 0)))

            screen.onKey(KeyCodes.KEY_T, KeyChangeTypes.PRESS)
            assertEquals(screen.container.tab, CreativeTabs.SEARCH)
            assertEquals(session.sentPackets(), listOf<Any>(Pair(offhand.index, -1)))
            assertEquals(session.player.items.inventory[PlayerInventory.OFFHAND_SLOT]?.bundleSelectedIndex, -1)

            // Before any redraw the pointer is over a search grid cell: the grid scrolls and no bundle packet is sent.
            assertTrue(screen.container.canScroll)
            assertTrue(screen.onScroll(pos, Vec2f(0.0f, -1.0f)))
            assertEquals(screen.container.startRow(), 1)
            assertEquals(session.sentPackets(), emptyList<Any>())
        }
    }

    fun `a wheel after a resize selects the bundle now under the pointer and closing deselects it first`() {
        val session = CreativeTestUtil.session()
        val inventory = session.player.items.inventory
        inventory.setItem(9, session.bundle("stone", "granite"))
        inventory.setItem(10, session.bundle("stone", "granite"))
        creative(session, CreativeTabs.INVENTORY) {
            val screen = CreativeScreen(this, inventory)
            screen.onOpen()
            val first = screen.wrapping(9)
            val second = screen.wrapping(10)
            val pos = screen.over(first)
            screen.onMouseMove(pos, pos)
            val left = screen.left
            scaledSize = Vec2f(scaledSize.x - 36, scaledSize.y)
            screen.forceSilentApply()
            assertEquals(screen.left, left - 18)
            session.sentPackets()

            assertTrue(screen.onScroll(pos, Vec2f(0.0f, -1.0f)))
            assertEquals(session.sentPackets(), listOf<Any>(Pair(first.index, -1), Pair(second.index, 0)))
            screen.closeFromClient()
            assertEquals(session.sentPackets(), listOf<Any>(Pair(second.index, -1), "close"))
        }
    }

    fun `a wheel the creative screen declines reaches lower elements but never the hotbar`() {
        val session = CreativeTestUtil.session()
        session.player.items.inventory.setItem(36, session.bundle())
        creative(session, CreativeTabs.INVENTORY) {
            InteractionManagerKeys(context.input, session.camera.interactions).register()
            val window = context.window as DummyWindow
            window.fire(MouseScrollEvent(context, Vec2f(0.0f, -1.0f)))
            assertEquals(session.player.items.hotbar, 1)

            val screen = CreativeScreen(this, session.player.items.inventory)
            gui.push(screen)
            val scrolls = ArrayList<Vec2f>()
            val lower = object : GUIElement {
                override val guiRenderer get() = this@creative
                override val context get() = this@creative.context
                override var enabled = true
                override val activeWhenHidden get() = true
                override fun onScroll(scrollOffset: Vec2f): Boolean = true.also { scrolls += scrollOffset }
            }
            gui.elementOrder.add(lower)
            assertFalse(screen.container.canScroll)
            val pos = screen.over(screen.wrapping(36))
            gui.onMouseMove(pos)
            assertEquals(screen.hoveredSlot, screen.wrapping(36))

            window.fire(MouseScrollEvent(context, Vec2f(0.0f, -1.0f)))
            assertEquals(scrolls, listOf(Vec2f(0.0f, -1.0f)))
            assertEquals(session.player.items.hotbar, 1)
        }
    }
}
