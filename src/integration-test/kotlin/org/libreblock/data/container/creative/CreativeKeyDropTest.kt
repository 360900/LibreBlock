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
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.creative.CreativeTestUtil.id
import org.libreblock.data.container.creative.CreativeTestUtil.stack
import org.libreblock.data.container.menu.MenuSlot
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerGUIManager
import org.libreblock.gui.rendering.gui.gui.screen.container.CreativeMenu
import org.libreblock.gui.rendering.gui.gui.screen.container.CreativeScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.pause.PauseMenu
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.test.testGamemode
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** The drop and pick-item keys on the creative screen (inventory/containers). */
@Test(groups = ["creative"])
class CreativeKeyDropTest {

    private fun PlaySession.drain(): Int {
        var count = 0
        while ((connection as TestNetwork).take() != null) count++
        return count
    }

    private fun press(drop: Boolean, pick: Boolean, test: (CreativeScreen, PlaySession) -> Unit) {
        val session = CreativeTestUtil.session()
        session.player.testGamemode(Gamemodes.CREATIVE)
        session.player.items.inventory.items[36] = session.registries.stack("stone").copy(count = 5)
        session.withGui {
            val bindings = context.environment.profiles.controls.bindings
            val saved = listOf(ContainerGUIManager.DROP, ContainerGUIManager.PICK_ITEM).associateWith { bindings[it] }
            try {
                if (drop) bindings[ContainerGUIManager.DROP] = KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_X))
                if (pick) bindings[ContainerGUIManager.PICK_ITEM] = KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_X))
                CreativeInventory.selected = CreativeTabs.INVENTORY
                val screen = CreativeScreen(this, session.player.items.inventory)
                screen.onOpen()
                session.drain()
                test(screen, session)
            } finally {
                for ((name, binding) in saved) if (binding == null) bindings.remove(name) else bindings[name] = binding
            }
        }
    }

    private fun CreativeScreen.hover(slot: MenuSlot) {
        val position = Vec2f(left + slot.x + 1, top + slot.y + 1)
        onMouseMove(position, position)
    }

    private fun CreativeScreen.wrapping(index: Int) = container.slots.single { (it as? CreativeMenu.WrappedSlot)?.wrapped?.index == index }

    fun `drop key over an empty hovered slot drops from the focused slot`() = press(drop = true, pick = false) { screen, session ->
        screen.hover(screen.wrapping(37))
        screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS)
        screen.tabOrder.focus(screen.wrapping(36))
        screen.onKey(KeyCodes.KEY_X, KeyChangeTypes.PRESS)
        assertEquals(session.player.items.inventory.items[36]?.count, 4)
    }

    fun `pick item takes precedence over drop on the same key`() = press(drop = true, pick = true) { screen, session ->
        screen.hover(screen.wrapping(36))
        screen.onKey(KeyCodes.KEY_X, KeyChangeTypes.PRESS)
        assertEquals(session.player.items.inventory.items[36]?.count, 5)
        assertEquals(screen.container.floating?.id, "stone")
        assertNull(session.player.items.inventory.items[37])
    }

    fun `number key in the search tab types the digit while a stack is carried`() {
        val session = CreativeTestUtil.session()
        session.player.testGamemode(Gamemodes.CREATIVE)
        session.withGui {
            val bindings = context.environment.profiles.controls.bindings
            val key = CreativeScreen.hotbarKey(0)
            val saved = bindings[key]
            try {
                bindings[key] = KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_1))
                val screen = CreativeScreen(this, session.player.items.inventory)
                screen.onOpen()
                screen.container.floating = session.registries.stack("stone")
                screen.hover(screen.container.slots[0])
                screen.onKey(KeyCodes.KEY_1, KeyChangeTypes.PRESS)
                screen.onCharPress('1'.code)
                assertNull(session.player.items.inventory.items[36])
                assertEquals(screen.searchText, "1")
            } finally {
                if (saved == null) bindings.remove(key) else bindings[key] = saved
            }
        }
    }

    fun `chat and swap keys drop only the character of their own key press`() {
        val session = CreativeTestUtil.session()
        session.player.testGamemode(Gamemodes.CREATIVE)
        session.withGui {
            val bindings = context.environment.profiles.controls.bindings
            val hotbar = CreativeScreen.hotbarKey(0)
            val saved = listOf(ContainerGUIManager.CHAT, hotbar).associateWith { bindings[it] }
            try {
                bindings[ContainerGUIManager.CHAT] = KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_T))
                bindings[hotbar] = KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_1))
                CreativeInventory.selected = CreativeTabs.INVENTORY
                val screen = CreativeScreen(this, session.player.items.inventory)
                screen.onOpen()
                fun press(key: KeyCodes, char: Char?) {
                    screen.onKey(key, KeyChangeTypes.PRESS)
                    char?.let { screen.onCharPress(it.code) }
                    screen.onKey(key, KeyChangeTypes.RELEASE)
                }
                press(KeyCodes.KEY_T, null)
                assertEquals(screen.container.tab, CreativeTabs.SEARCH)
                press(KeyCodes.KEY_S, 's')
                assertEquals(screen.searchText, "s")

                screen.hover(screen.container.slots.first { it is CreativeMenu.CreativeGridSlot && it.stack != null })
                press(KeyCodes.KEY_1, '1')
                assertEquals(screen.searchText, "s")
                assertTrue(session.player.items.inventory.items[36] != null)
                press(KeyCodes.KEY_1, null)
                press(KeyCodes.KEY_T, 't')
                assertEquals(screen.searchText, "st")
            } finally {
                for ((name, binding) in saved) if (binding == null) bindings.remove(name) else bindings[name] = binding
            }
        }
    }

    fun `drop key still drops from the slot while a stack is carried`() = press(drop = true, pick = false) { screen, session ->
        val carried = session.registries.stack("stone").copy(count = 3)
        screen.container.floating = carried
        screen.hover(screen.wrapping(36))
        screen.onKey(KeyCodes.KEY_X, KeyChangeTypes.PRESS)
        assertEquals(session.player.items.inventory.items[36]?.count, 4)
        assertEquals(screen.container.floating, carried)
        assertEquals(session.drain(), 2)
    }

    fun `keys and releases a container does not use reach the F3 keys`() = press(drop = true, pick = false) { screen, _ ->
        assertFalse(screen.onKey(KeyCodes.KEY_B, KeyChangeTypes.PRESS))
        assertFalse(screen.onKey(KeyCodes.KEY_H, KeyChangeTypes.PRESS))
        assertFalse(screen.onKey(KeyCodes.KEY_F3, KeyChangeTypes.RELEASE))
        assertTrue(screen.onKey(KeyCodes.KEY_X, KeyChangeTypes.PRESS))
    }

    fun `keys and releases the pause screen does not use reach the F3 keys`() = CreativeTestUtil.session().withGui {
        val pause = PauseMenu(this)
        assertFalse(pause.onKey(KeyCodes.KEY_T, KeyChangeTypes.PRESS))
        assertFalse(pause.onKey(KeyCodes.KEY_F3, KeyChangeTypes.RELEASE))
    }
}
