/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 */

package org.libreblock.data.container

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.container.types.CraftingMenu
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.container.CraftingScreen
import org.libreblock.gui.rendering.gui.gui.screen.container.PlayerInventoryScreen
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.input.key.manager.InputManager
import org.libreblock.protocol.network.session.play.PacketTestUtil.assertNoPacket
import org.libreblock.protocol.network.session.play.PacketTestUtil.test
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.packets.c2s.play.container.ContainerClickC2SP
import org.libreblock.protocol.packets.c2s.play.recipe.RecipeBookC2SP
import org.libreblock.recipes.book.RecipeBookTypes
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["container"])
class RecipeBookLayoutPressTest {
    private fun PlaySession.item(name: String, count: Int = 1): ItemStack = ItemStack(registries.item[minecraft(name)]!!, count)

    private fun gui(session: PlaySession): GUIRenderer {
        val gui = GuiRenderTestUtil.create(Vec2f(427, 240))
        gui.context.session = session
        gui.context::input.forceSet(InputManager(gui.context))
        return gui
    }

    fun `player inventory toggle press routes with the moved image and swallows the release`() {
        val s = createSession()
        val gui = gui(s)
        val screen = PlayerInventoryScreen(gui, s.player.items.inventory)
        screen.onOpen()
        assertEquals(screen.left, 125)
        screen.container.floating = s.item("stone", 3)
        screen.onMouseAction(Vec2f(235f, 105f), MouseButtons.LEFT, MouseActions.PRESS, 1)
        assertTrue(s.player.recipeBook.isOpen(RecipeBookTypes.CRAFTING))
        assertEquals(screen.left, 202)
        assertNull(screen.hoveredSlot)
        assertFalse(screen.input.dragging)
        assertTrue(screen.input.swallowRelease)
        val pressPacket = s.test().take()
        assertTrue(pressPacket is RecipeBookC2SP)
        s.assertNoPacket()
        screen.onMouseAction(Vec2f(235f, 105f), MouseButtons.LEFT, MouseActions.RELEASE, 1)
        assertFalse(screen.input.swallowRelease)
        assertFalse(screen.input.dragging)
        s.assertNoPacket()
        assertEquals(screen.container.floating?.count, 3)
    }

    fun `crafting toggle press lands in the strip and release sends the -1 click`() {
        val s = createSession()
        val menu = CraftingMenu(s, ContainerTestUtil.menuType("crafting"), null, 1)
        s.player.items.containers[1] = menu
        val gui = gui(s)
        val screen = CraftingScreen(gui, menu)
        screen.onOpen()
        assertEquals(screen.left, 125)
        menu.floating = s.item("stone", 3)
        screen.onMouseAction(Vec2f(135f, 75f), MouseButtons.LEFT, MouseActions.PRESS, 1)
        assertTrue(s.player.recipeBook.isOpen(RecipeBookTypes.CRAFTING))
        assertEquals(screen.left, 202)
        assertNull(screen.hoveredSlot)
        assertFalse(screen.input.dragging)
        val pressPacket = s.test().take()
        assertTrue(pressPacket is RecipeBookC2SP)
        s.assertNoPacket()
        screen.onMouseAction(Vec2f(135f, 75f), MouseButtons.LEFT, MouseActions.RELEASE, 1)
        assertFalse(screen.input.dragging)
        val click = s.test().take() as ContainerClickC2SP
        assertEquals(click.slot, -1)
        assertEquals(click.button, 0)
        assertEquals(click.mode, Container.PICKUP)
        assertEquals(click.item?.count, 3)
        s.assertNoPacket()
    }
}
