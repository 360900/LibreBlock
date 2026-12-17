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

import org.libreblock.config.key.KeyActions
import org.libreblock.config.key.KeyBinding
import org.libreblock.config.key.KeyCodes
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** Container keys follow the user's bindings. */
@Test(groups = ["container"])
class ContainerKeyBindingsTest {

    fun `swap, hotbar, drop and pick-item keys come from the bindings`() {
        val gui = GuiRenderTestUtil.create()
        gui.context.session = createSession()
        val bindings = gui.context.environment.profiles.controls.bindings
        val names = listOf(ContainerGUIManager.SWAP_OFFHAND, ContainerGUIManager.DROP, ContainerGUIManager.PICK_ITEM, CreativeScreen.hotbarKey(0), CreativeScreen.hotbarKey(2))
        val saved = names.associateWith { bindings[it] }
        try {
            bindings[ContainerGUIManager.SWAP_OFFHAND] = KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_G))
            bindings[CreativeScreen.hotbarKey(0)] = KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_G))
            bindings[CreativeScreen.hotbarKey(2)] = KeyBinding(KeyActions.PRESS to setOf(KeyCodes.MOUSE_BUTTON_4))
            bindings[ContainerGUIManager.DROP] = KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_X))
            bindings[ContainerGUIManager.PICK_ITEM] = KeyBinding(KeyActions.PRESS to setOf(KeyCodes.MOUSE_BUTTON_MIDDLE))
            assertEquals(ContainerGUIManager.swapButton(gui, KeyCodes.KEY_G), 40)
            assertEquals(ContainerGUIManager.swapButton(gui, KeyCodes.MOUSE_BUTTON_4), 2)
            assertNull(ContainerGUIManager.swapButton(gui, KeyCodes.KEY_F))
            assertTrue(ContainerGUIManager.bound(gui, ContainerGUIManager.DROP, KeyCodes.KEY_X))
            assertFalse(ContainerGUIManager.bound(gui, ContainerGUIManager.DROP, KeyCodes.KEY_Q))
            assertTrue(ContainerGUIManager.bound(gui, ContainerGUIManager.PICK_ITEM, KeyCodes.MOUSE_BUTTON_3))
        } finally {
            for ((name, binding) in saved) if (binding == null) bindings.remove(name) else bindings[name] = binding
        }
    }
}
