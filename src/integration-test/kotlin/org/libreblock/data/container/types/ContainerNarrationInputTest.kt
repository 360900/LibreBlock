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

package org.libreblock.data.container.types

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.Trade
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.ContainerTestUtil
import org.libreblock.data.container.creative.CreativeInventory
import org.libreblock.data.container.creative.CreativeTabs
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.container.creative.withGui
import org.libreblock.data.container.menu.MenuSlot
import org.libreblock.data.container.menu.SlotSection
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.narrator.NarratableEntry
import org.libreblock.gui.narrator.NarrationElements
import org.libreblock.gui.narrator.NarrationOutput
import org.libreblock.gui.narrator.NarrationTriggers
import org.libreblock.gui.rendering.events.input.KeyInputEvent
import org.libreblock.gui.rendering.events.input.MouseMoveEvent
import org.libreblock.gui.rendering.events.input.MouseScrollEvent
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerGUIManager
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerScreen
import org.libreblock.gui.rendering.gui.gui.screen.container.CraftingScreen
import org.libreblock.gui.rendering.gui.gui.screen.container.CreativeScreen
import org.libreblock.gui.rendering.gui.gui.screen.container.MerchantScreen
import org.libreblock.gui.rendering.gui.gui.screen.container.RecipeBookPanel
import org.libreblock.gui.rendering.gui.gui.screen.container.StonecutterScreen
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.packets.s2c.play.recipes.RecipesS2CP
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.protocol.protocol.buffers.play.EmptySlotDisplay
import org.libreblock.protocol.protocol.buffers.play.ItemSlotDisplay
import org.libreblock.protocol.protocol.buffers.play.ShapelessRecipeDisplay
import org.libreblock.recipes.book.RecipeBookTestUtil
import org.libreblock.recipes.book.RecipeBookTypes
import org.libreblock.test.testGamemode
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotEquals
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** Container screens follow the client's input type, hide covered widgets and narrate the recipe book and scrolled lists as the input sees them. */
@Test(groups = ["container"])
class ContainerNarrationInputTest {

    private fun narrate(entry: NarratableEntry, trigger: NarrationTriggers): List<String> {
        val parts = mutableListOf<String>()
        entry.narrate(object : NarrationOutput {
            override val trigger = trigger
            override fun tr(key: String, vararg data: Any?) = if (data.isEmpty()) key else "$key(${data.joinToString()})"
            override fun add(type: NarrationElements, vararg text: String) {
                parts += "$type ${text.joinToString()}"
            }

            override fun nest(): NarrationOutput = this
        })
        return parts
    }

    private fun ContainerScreen<*>.hovered() = narratables().singleOrNull { it.hovered }
    private fun ContainerScreen<*>.focused() = narratables().singleOrNull { it.focused }
    private fun ContainerScreen<*>.press(key: KeyCodes) {
        onKey(key, KeyChangeTypes.PRESS)
        onKey(key, KeyChangeTypes.RELEASE)
    }

    private fun ContainerScreen<*>.point(x: Int, y: Int) {
        val position = Vec2f(x, y)
        guiRenderer.widgetInput.onMouseMove(position.x.toDouble(), position.y.toDouble()) // as the GUI does before
        onMouseMove(position, position)
    }

    /** Input through the window and the GUI renderer, positions in GUI pixels. */
    private fun GUIRenderer.move(x: Float, y: Float) {
        val window = context.window.size
        context.events.fire(MouseMoveEvent(context, Vec2f(x * window.x / scaledSize.x, y * window.y / scaledSize.y), Vec2f.EMPTY))
    }

    private fun GUIRenderer.key(key: KeyCodes, type: KeyChangeTypes) = context.events.fire(KeyInputEvent(context, key, type))

    private fun GUIRenderer.tap(key: KeyCodes) {
        key(key, KeyChangeTypes.PRESS)
        key(key, KeyChangeTypes.RELEASE)
    }

    private fun GUIRenderer.wheel(dy: Float) = context.events.fire(MouseScrollEvent(context, Vec2f(0.0f, dy)))

    private fun PlaySession.crafting(entries: Int = 44): CraftingMenu {
        player.recipeBook.setOpen(RecipeBookTypes.CRAFTING, true)
        val results = listOf("stone", "dirt").map { name -> ShapelessRecipeDisplay(emptyList(), ItemSlotDisplay(registries.item.getId(registries.item[minecraft(name)]!!)), EmptySlotDisplay) }
        player.recipeBook.add((0 until entries).map { Pair(RecipeBookTestUtil.entry(it + 1, group = it / 2 + 1, display = results[it % 2]), 0) }, true)
        val menu = CraftingMenu(this, ContainerTestUtil.menuType("crafting"), null, 1)
        player.items.containers[1] = menu
        return menu
    }

    private val ContainerScreen<*>.book get() = ContainerScreen::class.java.getDeclaredMethod("getRecipeBook").apply { isAccessible = true }.invoke(this) as RecipeBookPanel

    fun `a chest keeps keyboard focus on small pointer moves and gives the hover back on a stationary wheel`() {
        val session = CreativeTestUtil.session()
        session.withGui {
            val chest = ChestMenu(session, ContainerTestUtil.menuType("generic_9x3"), null, 3, 3)
            session.player.items.containers[3] = chest
            ContainerGUIManager.setContainer(this, chest)
            val screen = gui.screens.single() as ContainerScreen<*>
            val slot = chest.slots[13]
            val x = screen.left + slot.x + 8.0f
            val y = screen.top + slot.y + 8.0f
            move(x, y)
            assertEquals(screen.hovered()?.element, SlotSection.CONTAINER)

            tap(KeyCodes.KEY_TAB)
            assertTrue(screen.keyboardInput)
            assertNull(screen.hovered())
            assertEquals(screen.focused()?.element, SlotSection.CONTAINER)

            move(x + 3.0f, y + 3.0f)
            assertTrue(screen.keyboardInput, "a move of at most 7 pixels keeps the keyboard input")
            assertNull(screen.hovered())

            wheel(-1.0f)
            assertFalse(screen.keyboardInput, "any wheel event is mouse input")
            assertEquals(screen.hovered()?.element, SlotSection.CONTAINER)
            assertTrue(narrate(screen.hovered()!!, NarrationTriggers.MOUSE).first().contains("narrator.position.grid(5, 9, 2, 3)"))

            tap(KeyCodes.KEY_TAB)
            move(x + 20.0f, y)
            assertFalse(screen.keyboardInput)
            assertEquals(screen.hovered()?.element, SlotSection.CONTAINER)
        }
    }

    fun `a control tab taken by the recipe tab strip is keyboard input`() {
        val session = createSession()
        val menu = session.crafting()
        session.withGui {
            ContainerGUIManager.setContainer(this, menu)
            val screen = gui.screens.single() as CraftingScreen
            move(1.0f, 1.0f)
            tap(KeyCodes.KEY_TAB)
            val strip = screen.focused()!!.element
            move(200.0f, 200.0f)
            assertFalse(screen.keyboardInput)
            val selected = screen.book.widget.selected
            key(KeyCodes.KEY_LEFT_CONTROL, KeyChangeTypes.PRESS)
            tap(KeyCodes.KEY_TAB)
            key(KeyCodes.KEY_LEFT_CONTROL, KeyChangeTypes.RELEASE)
            assertNotEquals(screen.book.widget.selected, selected, "control and Tab switched the recipe tab")
            assertTrue(screen.keyboardInput)
            assertEquals(screen.focused()?.element, strip)
            assertTrue("USAGE narration.tab_navigation.usage" in narrate(screen.focused()!!, NarrationTriggers.KEYBOARD), "the bundled usage outside macOS")
        }
    }

    fun `a narrow screen covered by the recipe book hides its slots and toggle from Tab, narration and Enter`() {
        val session = createSession()
        val menu = session.crafting()
        val stone = ItemStack(session.registries.item[minecraft("stone")]!!)
        menu.setItem(1, stone)
        session.player.recipeBook.setOpen(RecipeBookTypes.CRAFTING, false)
        val screen = CraftingScreen(GuiRenderTestUtil.create(session, Vec2f(300, 240)), menu).apply { onOpen() }
        val book = screen.book
        assertFalse(book.visible)
        repeat(4) { if ((screen.tabOrder.focused as? MenuSlot)?.index != 1) screen.press(KeyCodes.KEY_TAB) }
        assertEquals((screen.tabOrder.focused as? MenuSlot)?.index, 1)

        book.toggle()
        assertTrue(book.visible)
        assertTrue(screen.narratables().none { it.element is SlotSection }, screen.narratables().map { it.element }.toString())
        screen.press(KeyCodes.KEY_ENTER)
        assertNull(menu.floating, "the covered slot took no Enter")
        assertEquals(menu.slots[1].stack?.item, stone.item)

        val candidates = screen.narratables().size
        repeat(candidates * 2) {
            screen.press(KeyCodes.KEY_TAB)
            assertFalse(screen.tabOrder.focused is MenuSlot, "Tab reached a covered slot")
            assertNotNull(screen.focused(), "Tab reached the hidden toggle or another stop that is no candidate")
        }
    }

    fun `a spectator's keys do not activate the visible recipe book`() {
        val session = createSession()
        val menu = session.crafting()
        session.player.testGamemode(Gamemodes.SPECTATOR)
        val screen = CraftingScreen(GuiRenderTestUtil.create(session, Vec2f(427, 240)), menu).apply { onOpen() }
        val widget = screen.book.widget
        assertTrue(widget.visible)
        repeat(3) { screen.press(KeyCodes.KEY_TAB) }
        val filter = widget.filterButton
        val page = widget.page
        screen.press(KeyCodes.KEY_ENTER)
        assertEquals(widget.filterButton, filter)
        screen.press(KeyCodes.KEY_TAB)
        screen.press(KeyCodes.KEY_ENTER)
        assertNull(widget.overlay)
        assertEquals(widget.page, page)
    }

    fun `recipe grid and overlay narrate the focused button by real keys, the panel's widgets by the input hit tests`() {
        val session = createSession()
        val menu = session.crafting()
        val gui = GuiRenderTestUtil.create(session, Vec2f(427, 240))
        val screen = CraftingScreen(gui, menu).apply { onOpen() }
        val widget = screen.book.widget
        fun focused() = narrate(screen.focused()!!, NarrationTriggers.KEYBOARD)

        repeat(4) { screen.press(KeyCodes.KEY_TAB) }
        assertTrue("POSITION narrator.position.grid(1, 5, 1, 4)" in focused(), focused().toString())
        gui.context.events.fire(KeyInputEvent(gui.context, KeyCodes.KEY_LEFT_CONTROL, KeyChangeTypes.PRESS))
        screen.press(KeyCodes.KEY_ENTER)
        gui.context.events.fire(KeyInputEvent(gui.context, KeyCodes.KEY_LEFT_CONTROL, KeyChangeTypes.RELEASE))
        val overlay = widget.overlay!!
        val first = focused()
        assertTrue("POSITION narrator.position.grid(1, 2, 1, 1)" in first, first.toString())
        screen.press(KeyCodes.KEY_RIGHT)
        assertEquals(overlay.focus, 1)
        val second = focused()
        assertTrue("POSITION narrator.position.grid(2, 2, 1, 1)" in second, second.toString())
        assertNotEquals(first.first(), second.first(), "the two recipes of the overlay have their own titles")

        val next = Vec2f(widget.panelX + 96, widget.panelY + 140)
        assertTrue(overlay.at(next.x.toInt(), next.y.toInt()) < 0)
        screen.onMouseMove(next, next)
        assertTrue(screen.narratables().none { it.hovered }, "nothing behind the overlay is hovered")
        screen.press(KeyCodes.KEY_ESCAPE)
        assertNull(widget.overlay)

        fun hovered(x: Int, y: Int): List<String> {
            screen.point(widget.panelX + x, widget.panelY + y)
            return narrate(screen.hovered()!!, NarrationTriggers.MOUSE)
        }
        assertEquals(hovered(30, 15).first(), "TITLE gui.narrate.editBox(gui.recipebook.search_box, )")
        assertTrue(hovered(115, 15).first().startsWith("TITLE gui.narrate.button(options.generic_value(gui.recipebook.filter, "))
        assertEquals(hovered(96, 140).first(), "TITLE gui.narrate.button(gui.recipebook.next_page). narration.recipe_book.current_page(1, 2)")
        screen.point(widget.panelX + 92, widget.panelY + 140)
        assertNull(screen.hovered(), "one pixel left of the next page button, as a click there")
    }

    fun `a focused recipe grid button narrates as focused while hovered`() {
        val session = createSession()
        val menu = session.crafting()
        val screen = CraftingScreen(GuiRenderTestUtil.create(session, Vec2f(427, 240)), menu).apply { onOpen() }
        repeat(4) { screen.press(KeyCodes.KEY_TAB) }
        val widget = screen.book.widget
        screen.onMouseMove(Vec2f(widget.buttonX(0) + 1.0f, widget.buttonY(0) + 1.0f), Vec2f(widget.buttonX(0) + 1.0f, widget.buttonY(0) + 1.0f))
        val parts = narrate(screen.focused()!!, NarrationTriggers.MOUSE)
        assertTrue(parts.first().startsWith("TITLE narration.recipe("), parts.toString())
        assertTrue(parts.any { it.startsWith("USAGE narration.button.usage.focused") }, parts.toString())
        assertTrue(parts.none { it.startsWith("USAGE narration.button.usage.hovered") }, parts.toString())
        assertTrue(parts.any { it.startsWith("USAGE narration.group_navigation.usage.recipe(") }, parts.toString())
    }

    fun `a press the recipe book takes moves the focus from the slot to the book`() {
        val session = createSession()
        val screen = CraftingScreen(GuiRenderTestUtil.create(session, Vec2f(427, 240)), session.crafting()).apply { onOpen() }
        val widget = screen.book.widget
        val slot = screen.container.slots[1]
        fun press(x: Float, y: Float, button: MouseButtons) = screen.onMouseAction(Vec2f(x, y), button, MouseActions.PRESS, 1)
        val x = widget.buttonX(1) + 1.0f
        val y = widget.buttonY(1) + 1.0f
        for (button in listOf(MouseButtons.MIDDLE, MouseButtons.LEFT)) {
            screen.tabOrder.focus(slot)
            press(x, y, button)
            assertFalse(screen.tabOrder.focused is MenuSlot, "$button")
            assertEquals(screen.book.position(screen.tabOrder.focused!!), Pair(widget.buttonX(1), widget.buttonY(1)))
        }
        screen.tabOrder.focus(slot)
        press(widget.panelX + 2.0f, widget.panelY + 2.0f, MouseButtons.LEFT)
        assertNull(screen.tabOrder.focused)
        screen.tabOrder.focus(slot)
        press(x, y, MouseButtons.RIGHT)
        assertNotNull(widget.overlay)
        assertNotNull(screen.focused())
        assertFalse(screen.tabOrder.focused is MenuSlot)
    }

    fun `a recipe overlay opened by mouse holds keyboard focus while the mouse is the last input`() {
        val session = createSession()
        val menu = session.crafting()
        val screen = CraftingScreen(GuiRenderTestUtil.create(session, Vec2f(427, 240)), menu).apply { onOpen() }
        val widget = screen.book.widget
        val opener = Vec2f(widget.buttonX(0) + 1.0f, widget.buttonY(0) + 1.0f)
        screen.onMouseAction(opener, MouseButtons.RIGHT, MouseActions.PRESS, 1)
        val overlay = widget.overlay!!
        assertFalse(screen.keyboardInput)
        assertEquals(overlay.focus, 0)
        val entry = screen.focused()
        assertNotNull(entry, "the overlay holds keyboard focus after the right-click that opened it")
        val parts = narrate(entry!!, NarrationTriggers.MOUSE)
        assertTrue(parts.first().startsWith("TITLE narration.recipe("), parts.toString())
        assertTrue(parts.any { it.startsWith("USAGE narration.button.usage.focused") }, parts.toString())
        assertTrue(parts.any { it.contains("narration.recipe.usage.close") }, parts.toString())
        val x = overlay.buttonX(0) + 1.0f
        val y = overlay.buttonY(0) + 1.0f
        screen.onMouseMove(Vec2f(x, y), Vec2f(x, y))
        val hovered = narrate(screen.focused()!!, NarrationTriggers.MOUSE)
        assertTrue(hovered.first().startsWith("TITLE narration.recipe("), hovered.toString())
        assertTrue(hovered.any { it.startsWith("USAGE narration.button.usage.focused") }, hovered.toString())
        assertTrue(hovered.none { it.startsWith("USAGE narration.button.usage.hovered") }, hovered.toString())
    }

    fun `the recipe search narrates as focused while typing away from the pointer`() {
        val session = createSession()
        val menu = session.crafting()
        val screen = CraftingScreen(GuiRenderTestUtil.create(session, Vec2f(427, 240)), menu).apply { onOpen() }
        val widget = screen.book.widget
        val search = Vec2f(widget.panelX + 30, widget.panelY + 15)
        screen.onMouseAction(search, MouseButtons.LEFT, MouseActions.PRESS, 1)
        screen.onMouseAction(search, MouseButtons.LEFT, MouseActions.RELEASE, 1)
        val slot = menu.slots[1]
        screen.point(screen.left + slot.x + 4, screen.top + slot.y + 4)
        assertEquals(screen.hovered()?.element, SlotSection.INPUT)
        "oak".forEach { screen.onCharPress(it.code) }
        assertFalse(screen.keyboardInput)
        assertEquals(narrate(screen.focused()!!, NarrationTriggers.KEYBOARD), listOf("TITLE gui.narrate.editBox(gui.recipebook.search_box, oak)"))
    }

    fun `the creative search narrates as focused while typing away from the pointer`() {
        val session = CreativeTestUtil.session()
        session.player.testGamemode(Gamemodes.CREATIVE)
        session.withGui {
            CreativeInventory.selected = CreativeTabs.SEARCH
            val screen = CreativeScreen(this, session.player.items.inventory).apply { onOpen() }
            val cell = screen.container.slots.first { it.active }
            screen.point(screen.left + cell.x + 4, screen.top + cell.y + 4)
            "st".forEach { screen.onCharPress(it.code) }
            assertFalse(screen.keyboardInput)
            assertEquals(narrate(screen.focused()!!, NarrationTriggers.KEYBOARD).first(), "TITLE gui.narrate.editBox(itemGroup.search, st)")
        }
    }

    fun `a scrolled stonecutter list is entered at its first drawn recipe and left by Tab after arrows`() {
        val session = createSession()
        val stone = session.registries.item[minecraft("stone")]!!
        val result = session.registries.item[minecraft("stone_slab")]!!
        session.player.items.recipes.stonecutter = List(20) {
            RecipesS2CP.StonecutterRecipe(Codecs.IdSet(null, intArrayOf(session.registries.item.getId(stone))), ItemSlotDisplay(session.registries.item.getId(result)))
        }
        val menu = StonecutterMenu(session, ContainerTestUtil.menuType("stonecutter"), null, 5)
        session.player.items.containers[5] = menu
        menu.setItem(0, ItemStack(stone))
        val screen = StonecutterScreen(GuiRenderTestUtil.create(session), menu).apply { onOpen() }
        val over = Vec2f(screen.left + 60, screen.top + 30)
        repeat(20) { if (screen.scrollAmount < 18.0) screen.onScroll(over, Vec2f(0.0f, -1.0f)) }
        assertTrue(screen.scrollAmount >= 18.0)
        val row = screen.scrollAmount.toInt() / 18

        repeat(2) { screen.press(KeyCodes.KEY_TAB) }
        assertEquals(screen.tabOrder.focused, StonecutterScreen.RecipeFocus(row * 4))
        assertTrue("POSITION narrator.position.grid(1, 4, ${row + 1}, 5)" in narrate(screen.focused()!!, NarrationTriggers.KEYBOARD))
        screen.press(KeyCodes.KEY_RIGHT)
        assertTrue("POSITION narrator.position.grid(2, 4, ${row + 1}, 5)" in narrate(screen.focused()!!, NarrationTriggers.KEYBOARD))
        screen.press(KeyCodes.KEY_TAB)
        assertEquals((screen.tabOrder.focused as? MenuSlot)?.section, SlotSection.RESULT, "Tab leaves the list for the next stop")
    }

    fun `a scrolled trade list is entered at its first drawn trade and left by Tab after arrows`() {
        val session = createSession()
        val menu = MerchantMenu(session, ContainerTestUtil.menuType("merchant"), null, 6)
        session.player.items.containers[6] = menu
        val emerald = ItemStack(session.registries.item[minecraft("emerald")]!!)
        menu.update(List(12) { Trade(emerald, ItemStack(session.registries.item[minecraft(if (it % 2 == 0) "bread" else "apple")]!!), null, true, 0, 12, 1, 0, 0.0f, 0) }, 1, 0, true, false)
        val screen = MerchantScreen(GuiRenderTestUtil.create(session), menu).apply { onOpen() }
        val over = Vec2f(screen.left + 20, screen.top + 40)
        repeat(40) { if (screen.scrollAmount < 40.0) screen.onScroll(over, Vec2f(0.0f, -1.0f)) }
        assertTrue(screen.scrollAmount >= 40.0)
        val first = screen.scrollAmount.toInt() / 20

        screen.press(KeyCodes.KEY_TAB)
        assertEquals(screen.tabOrder.focused, MerchantScreen.TradeFocus(first))
        assertTrue("POSITION narrator.position.list(${first + 1}, 12)" in narrate(screen.focused()!!, NarrationTriggers.KEYBOARD))
        screen.press(KeyCodes.KEY_DOWN)
        assertTrue("POSITION narrator.position.list(${first + 2}, 12)" in narrate(screen.focused()!!, NarrationTriggers.KEYBOARD))
        screen.press(KeyCodes.KEY_TAB)
        assertTrue(screen.tabOrder.focused is MenuSlot, "Tab leaves the trade list for the payment slots")
    }
}
