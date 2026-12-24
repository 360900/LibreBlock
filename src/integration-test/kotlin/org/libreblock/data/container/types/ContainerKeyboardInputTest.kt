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
import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.libreblock.config.key.KeyActions
import org.libreblock.config.key.KeyBinding
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.Container
import org.libreblock.data.container.ContainerTestUtil
import org.libreblock.data.container.creative.CreativeInventory
import org.libreblock.data.container.creative.CreativeTabs
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.container.creative.CreativeTestUtil.stack
import org.libreblock.data.container.creative.withGui
import org.libreblock.data.container.menu.MenuSlot
import org.libreblock.data.entities.entities.player.local.Abilities
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.rendering.events.input.KeyInputEvent
import org.libreblock.gui.rendering.events.input.MouseMoveEvent
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.container.AnvilScreen
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerGUIManager
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerInput
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerScreen
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerSprites
import org.libreblock.gui.rendering.gui.gui.screen.container.CreativeScreen
import org.libreblock.gui.rendering.gui.gui.screen.container.PlayerInventoryScreen
import org.libreblock.gui.rendering.gui.gui.screen.edit.BookViewScreen
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.gui.test.RecordingGuiConsumer
import org.libreblock.gui.rendering.gui.widgets.InputType
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.play.container.ContainerClickC2SP
import org.libreblock.test.testGamemode
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** Which slot or widget of a container screen the keys and tooltips use after keyboard input, and when that input ends. */
@Test(groups = ["container"], singleThreaded = true)
class ContainerKeyboardInputTest {
    private data class Click(val slot: Int, val button: Int, val mode: Int)

    private fun GUIRenderer.move(position: Vec2f) {
        val window = context.window.size
        context.events.fire(MouseMoveEvent(context, Vec2f(position.x * window.x / scaledSize.x, position.y * window.y / scaledSize.y), Vec2f.EMPTY))
    }

    private fun GUIRenderer.key(key: KeyCodes, type: KeyChangeTypes) = context.events.fire(KeyInputEvent(context, key, type))

    private fun GUIRenderer.tap(vararg keys: KeyCodes) {
        for (key in keys) {
            key(key, KeyChangeTypes.PRESS)
            key(key, KeyChangeTypes.RELEASE)
        }
    }

    private fun ContainerScreen<*>.over(slot: Int) = container.slots[slot].let { Vec2f(left + it.x + 4.0f, top + it.y + 4.0f) }

    private fun PlaySession.clicks() = generateSequence { (connection as TestNetwork).take() }.filterIsInstance<ContainerClickC2SP>().map { Click(it.slot, it.button, it.mode) }.toList()

    private fun chest(test: GUIRenderer.(PlaySession, ContainerScreen<*>) -> Unit) {
        val session = CreativeTestUtil.session()
        val bindings = session.profiles.controls.bindings
        val bound = mapOf(ContainerGUIManager.DROP to KeyCodes.KEY_Q, CreativeScreen.hotbarKey(0) to KeyCodes.KEY_1)
        val previous = bound.keys.associateWith { bindings[it] }
        try {
            for ((name, key) in bound) bindings[name] = KeyBinding(KeyActions.PRESS to setOf(key))
            session.withGui {
                val chest = ChestMenu(session, ContainerTestUtil.menuType("generic_9x3"), null, 3, 3)
                session.player.items.containers[3] = chest
                for (slot in listOf(9, 36, 54)) chest.setItem(slot, session.registries.stack("stone"))
                chest.setItem(10, null)
                ContainerGUIManager.setContainer(this, chest)
                session.clicks()
                test(session, gui.screens.single() as ContainerScreen<*>)
            }
        } finally {
            for ((name, key) in previous) if (key == null) bindings.remove(name) else bindings[name] = key
        }
    }

    private fun GUIRenderer.focus(screen: ContainerScreen<*>, slot: Int) {
        tap(KeyCodes.KEY_TAB)
        while ((screen.tabOrder.focused as MenuSlot).index < slot / 9 * 9) tap(KeyCodes.KEY_DOWN)
        repeat(slot % 9) { tap(KeyCodes.KEY_RIGHT) }
        assertEquals(screen.focusedSlot?.index, slot)
    }

    private fun GUIRenderer.click(screen: ContainerScreen<*>, slot: Int) {
        move(screen.over(slot))
        tap(KeyCodes.MOUSE_BUTTON_LEFT)
    }

    fun `the focused slot takes the keys while the pointer rests over another`() = chest { session, screen ->
        move(screen.over(36))
        assertEquals(screen.hoveredSlot?.index, 36)
        focus(screen, 9)
        assertNull(screen.hoveredSlot)
        tap(KeyCodes.KEY_1)
        assertEquals(session.clicks(), listOf(Click(9, 0, Container.SWAP)))
        assertTrue(screen.keyboardInput)
        assertEquals(screen.focusedSlot?.index, 9)
    }

    fun `a clicked slot keeps the focus but the pointer decides in mouse mode`() = chest { session, screen ->
        click(screen, 9)
        assertEquals((screen.tabOrder.focused as MenuSlot).index, 9)
        assertNull(screen.focusedSlot)
        screen.container.floating = null
        screen.container.setItem(9, session.registries.stack("stone"))
        session.clicks()

        move(screen.over(36))
        tap(KeyCodes.KEY_1)
        assertEquals(session.clicks(), listOf(Click(36, 0, Container.SWAP)))

        move(Vec2f(2.0f, 2.0f))
        tap(KeyCodes.KEY_1, KeyCodes.KEY_Q)
        assertEquals(session.clicks(), emptyList<Click>())
        assertFalse(screen.keyboardInput)

        tap(KeyCodes.KEY_RIGHT)
        assertEquals(screen.focusedSlot?.index, 10)
    }

    fun `the drop key needs an item in mouse mode only`() = chest { session, screen ->
        move(screen.over(10))
        tap(KeyCodes.KEY_Q)
        assertEquals(session.clicks(), emptyList<Click>())
        focus(screen, 10)
        tap(KeyCodes.KEY_Q)
        assertEquals(session.clicks(), listOf(Click(10, 0, Container.THROW)))
    }

    fun `without a focused slot the keyboard acts on none`() = chest { session, screen ->
        move(screen.over(9))
        widgetInput.setType(InputType.KEYBOARD_SELECTION)
        tap(KeyCodes.KEY_1, KeyCodes.KEY_Q)
        assertEquals(session.clicks(), emptyList<Click>())
    }

    fun `the keyboard mode ends beyond 7 pixels from the anchor`() = chest { _, screen ->
        val anchor = screen.over(36)
        context.window.size = Vec2i(854, 480)
        move(anchor)
        fun stays(window: List<Vec2f>): Boolean {
            move(anchor)
            tap(KeyCodes.KEY_TAB)
            for (offset in window) move(anchor + offset / 2.0f)
            return screen.keyboardInput
        }
        assertEquals(guiScale, 1)
        assertTrue(stays(listOf(Vec2f(14.0f, 0.0f))))
        widgetInput.onMouseButton()
        assertFalse(stays(listOf(Vec2f(15.0f, 0.0f))))
        assertFalse(stays(listOf(Vec2f(10.0f, 10.0f))))
        assertTrue(stays(listOf(Vec2f(12.0f, 0.0f), Vec2f(0.0f, 0.0f), Vec2f(12.0f, 0.0f))))
    }

    fun `the end of the keyboard mode keeps the focus`() = chest { _, screen ->
        move(screen.over(36))
        focus(screen, 9)
        move(screen.over(40))
        assertFalse(screen.keyboardInput)
        assertNull(screen.focusedSlot)
        assertEquals(screen.hoveredSlot?.index, 40)
        tap(KeyCodes.KEY_RIGHT)
        assertEquals(screen.focusedSlot?.index, 10)
        assertNull(screen.hoveredSlot)
        key(KeyCodes.MOUSE_BUTTON_RIGHT, KeyChangeTypes.PRESS)
        assertEquals(screen.hoveredSlot?.index, 40)
        assertEquals((screen.tabOrder.focused as MenuSlot).index, 10)
    }

    fun `the release of a key alone starts the keyboard mode`() = chest { _, screen ->
        move(screen.over(36))
        key(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS)
        assertTrue(screen.keyboardInput)
        move(screen.over(40))
        assertFalse(screen.keyboardInput)
        key(KeyCodes.KEY_TAB, KeyChangeTypes.RELEASE)
        assertTrue(screen.keyboardInput)
        assertTrue(widgetInput.cursorHidden)

        move(screen.over(36))
        assertFalse(widgetInput.cursorHidden)
        key(KeyCodes.KEY_SPACE, KeyChangeTypes.RELEASE)
        assertTrue(widgetInput.cursorHidden)
        assertNull(screen.hoveredSlot)
        move(screen.over(36) + Vec2f(7.0f, 0.0f))
        assertNull(screen.hoveredSlot)
        move(screen.over(36) + Vec2f(7.5f, 0.0f))
        assertNotNull(screen.hoveredSlot)
    }

    fun `the first movement after the pointer enters the window only sets the anchor`() = chest { _, screen ->
        move(screen.over(36))
        tap(KeyCodes.KEY_TAB)
        widgetInput.onMouseEnter()
        move(screen.over(44))
        assertTrue(screen.keyboardInput)
        move(screen.over(44) + Vec2f(7.0f, 0.0f))
        assertTrue(screen.keyboardInput)
        move(screen.over(44) + Vec2f(0.0f, 8.0f))
        assertFalse(screen.keyboardInput)
    }

    fun `the first movement after a resize only sets the anchor`() = chest { _, screen ->
        move(screen.over(36))
        tap(KeyCodes.KEY_TAB)
        context.window.size = Vec2i(500, 260)
        onFontsChanged()
        move(screen.over(44))
        assertTrue(screen.keyboardInput)
        move(screen.over(44) + Vec2f(0.0f, 8.0f))
        assertFalse(screen.keyboardInput)
    }

    fun `new fonts in the same size leave the anchor`() = chest { _, screen ->
        move(screen.over(36))
        tap(KeyCodes.KEY_TAB)
        move(screen.over(36) + Vec2f(5.0f, 0.0f))
        onFontsChanged()
        move(screen.over(36) + Vec2f(7.0f, 0.0f))
        assertTrue(screen.keyboardInput)
        move(screen.over(36) + Vec2f(8.0f, 0.0f))
        assertFalse(screen.keyboardInput)
    }

    fun `the return from a screen above sets the anchor to the pointer`() = chest { _, screen ->
        val closings = listOf<GUIRenderer.() -> Unit>({ gui.pop() }, { gui.pop(gui.elementOrder.first()) }, { gui.rearrange { it.removeAt(0) } })
        for (close in closings) {
            widgetInput.onMouseButton()
            move(Vec2f(100.0f, 100.0f))
            tap(KeyCodes.KEY_TAB)
            gui.push(BookViewScreen(this, listOf(ChatComponent.EMPTY)))
            move(Vec2f(105.0f, 100.0f))
            close()
            assertSame(gui.screens.single(), screen)
            assertTrue(screen.keyboardInput)
            move(Vec2f(110.0f, 100.0f))
            assertTrue(screen.keyboardInput)
            move(Vec2f(113.0f, 100.0f))
            assertFalse(screen.keyboardInput)
        }
    }

    private fun GUIRenderer.swapOn(key: KeyCodes, block: () -> Unit) {
        val bindings = context.environment.profiles.controls.bindings
        val previous = bindings[ContainerGUIManager.SWAP_OFFHAND]
        try {
            bindings[ContainerGUIManager.SWAP_OFFHAND] = KeyBinding(KeyActions.PRESS to setOf(key))
            block()
        } finally {
            if (previous == null) bindings.remove(ContainerGUIManager.SWAP_OFFHAND) else bindings[ContainerGUIManager.SWAP_OFFHAND] = previous
        }
    }

    fun `a swap key on a mouse button takes only the slot under the pointer`() = chest { session, screen ->
        swapOn(KeyCodes.MOUSE_BUTTON_4) {
            move(Vec2f(2.0f, 2.0f))
            focus(screen, 9)
            tap(KeyCodes.MOUSE_BUTTON_4)
            assertEquals(session.clicks(), emptyList<Click>())
            assertFalse(screen.keyboardInput)

            widgetInput.setType(InputType.MOUSE)
            move(screen.over(36))
            tap(KeyCodes.KEY_LEFT)
            screen.tabOrder.focus(screen.container.slots[9])
            assertEquals(screen.focusedSlot?.index, 9)
            tap(KeyCodes.MOUSE_BUTTON_4)
            assertEquals(session.clicks(), listOf(Click(36, 40, Container.SWAP)))
            assertEquals((screen.tabOrder.focused as MenuSlot).index, 9)
        }
    }

    fun `a swap key on the right button does not swap`() = chest { session, screen ->
        swapOn(KeyCodes.MOUSE_BUTTON_RIGHT) {
            screen.container.setItem(9, session.registries.stack("stone").with(count = 8)!!)
            move(screen.over(9))
            tap(KeyCodes.MOUSE_BUTTON_RIGHT)
            assertEquals(session.clicks(), listOf(Click(9, 1, Container.PICKUP)))
            assertEquals(screen.container.floating?.count, 4)
            assertNull(screen.tabOrder.focused)
        }
    }

    fun `only the left button gives a slot the focus, empty or not and with a carried stack`() = chest { session, screen ->
        fun focused() = (screen.tabOrder.focused as MenuSlot?)?.index
        for (button in listOf(KeyCodes.MOUSE_BUTTON_RIGHT, KeyCodes.MOUSE_BUTTON_MIDDLE, KeyCodes.MOUSE_BUTTON_4)) {
            move(screen.over(10))
            tap(button)
            assertNull(focused())
        }
        click(screen, 10)
        assertEquals(focused(), 10)
        screen.container.floating = session.registries.stack("stone")
        click(screen, 11)
        assertEquals(focused(), 11)
        move(Vec2f(2.0f, 2.0f))
        tap(KeyCodes.MOUSE_BUTTON_LEFT)
        assertEquals(focused(), 11)
    }

    fun `the left button gives the focus before the slot acts`() = chest { _, screen ->
        val seen = mutableListOf<Int?>()
        val send = ContainerInput::class.java.getDeclaredField("send").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val original = send.get(screen.input) as (Int, Int, Int) -> Unit
        send.set(screen.input, { slot: Int, button: Int, mode: Int -> seen += (screen.tabOrder.focused as? MenuSlot)?.index; original(slot, button, mode) })
        move(screen.over(9))
        key(KeyCodes.MOUSE_BUTTON_LEFT, KeyChangeTypes.PRESS)
        assertEquals(seen, listOf(9))
    }

    fun `a compact effect row keeps its tooltip in keyboard mode until the focus has one`() = chest { session, screen ->
        context.font = GuiRenderTestUtil.font()
        val effect = listOf<ChatComponent>(TextComponent("Speed"), TextComponent("1:00"))
        move(Vec2f(300.0f, 60.0f))
        assertEquals(tooltip(screen, effect)?.x, 312.0f)
        focus(screen, 10)
        assertEquals(tooltip(screen, effect)?.x, 312.0f)
        tap(KeyCodes.KEY_LEFT)
        assertEquals(screen.focusedSlot?.index, 9)
        assertTrue(tooltip(screen, effect)!!.x != 312.0f)
        assertEquals(tooltip(screen, effect), tooltip(screen))
    }

    fun `releasing the left button in the creative search takes the focus from the pressed slot`() = creative(CreativeTabs.SEARCH) { _, screen ->
        val hotbar = screen.container.slots.last()
        move(Vec2f(screen.left + hotbar.x + 4.0f, screen.top + hotbar.y + 4.0f))
        key(KeyCodes.MOUSE_BUTTON_LEFT, KeyChangeTypes.PRESS)
        assertSame(screen.tabOrder.focused, hotbar)
        assertFalse(screen.capturesTextInput)
        key(KeyCodes.MOUSE_BUTTON_LEFT, KeyChangeTypes.RELEASE)
        assertFalse(screen.tabOrder.focused is MenuSlot)
        assertTrue(screen.capturesTextInput)
    }

    fun `an arrow key that focuses the rename field lets it take text`() {
        val session = CreativeTestUtil.session()
        session.withGui {
            val menu = AnvilMenu(session, ContainerTestUtil.menuType("anvil"), null, 3)
            session.player.items.containers[3] = menu
            menu.setItem(0, session.registries.stack("stone"))
            ContainerGUIManager.setContainer(this, menu)
            val screen = gui.screens.single() as AnvilScreen
            onFontsChanged()
            assertNull(screen.tabOrder.focused)
            tap(KeyCodes.KEY_DOWN)
            assertTrue(screen.field.focused)
        }
    }

    private fun creative(tab: CreativeTabs, test: GUIRenderer.(PlaySession, CreativeScreen) -> Unit) {
        val session = CreativeTestUtil.session()
        session.player.testGamemode(Gamemodes.CREATIVE)
        session.withGui {
            context.font = GuiRenderTestUtil.font()
            context.window.size = Vec2i(427, 220)
            scaledSize = Vec2f(427, 220)
            CreativeInventory.selected = tab
            ContainerGUIManager.setContainer(this, session.player.items.inventory)
            test(session, gui.screens.single() as CreativeScreen)
        }
    }

    /** The top left of the tooltip text. */
    private fun GUIRenderer.tooltip(screen: ContainerScreen<*>, effect: List<ChatComponent>? = null): Vec2f? {
        val recorder = RecordingGuiConsumer()
        val method = ContainerScreen::class.java.declaredMethods.single { it.name == "drawTooltip" }.apply { isAccessible = true }
        method.invoke(screen, ContainerSprites.Canvas(HudCanvas(this, Vec2f.EMPTY, recorder, null)), screen.mouseX.toInt(), screen.mouseY.toInt(), effect)
        if (recorder.chars.isEmpty()) return null
        return Vec2f(recorder.chars.minOf { it.start.x }, recorder.chars.minOf { it.start.y })
    }

    fun `a focused creative tab has its tooltip below or above`() {
        creative(CreativeTabs.INVENTORY) { _, screen ->
            assertEquals(Pair(screen.left, screen.top), Pair(116, 42))
            assertNull(tooltip(screen))
            tap(KeyCodes.KEY_TAB)
            assertSame(screen.tabOrder.focused, CreativeTabs.INVENTORY)
            assertEquals(tooltip(screen), Vec2f(288, 162))
        }
        creative(CreativeTabs.BUILDING_BLOCKS) { _, screen ->
            tap(KeyCodes.KEY_TAB)
            assertSame(screen.tabOrder.focused, CreativeTabs.BUILDING_BLOCKS)
            assertEquals(tooltip(screen), Vec2f(119, 50))
        }
    }

    fun `digits in the creative search`() = creative(CreativeTabs.SEARCH) { session, screen ->
        val bindings = context.environment.profiles.controls.bindings
        val name = CreativeScreen.hotbarKey(0)
        val previous = bindings[name]
        fun digit() {
            key(KeyCodes.KEY_1, KeyChangeTypes.PRESS)
            gui.onCharPress('1'.code)
            key(KeyCodes.KEY_1, KeyChangeTypes.RELEASE)
        }
        try {
            bindings[name] = KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_1))
            assertTrue(screen.capturesTextInput)
            move(screen.over(0))
            assertNotNull(screen.hoveredSlot?.stack)
            digit()
            assertEquals(screen.searchText, "")
            assertNotNull(session.player.items.inventory[PlayerInventory.HOTBAR_OFFSET])

            session.player.items.inventory.setItem(PlayerInventory.HOTBAR_OFFSET, null)
            widgetInput.setType(InputType.KEYBOARD_TAB)
            digit()
            assertEquals(screen.searchText, "1")
            assertNull(session.player.items.inventory[PlayerInventory.HOTBAR_OFFSET])

            tap(KeyCodes.KEY_BACKSPACE)
            assertEquals(screen.searchText, "")
            tap(KeyCodes.KEY_TAB)
            assertEquals(screen.focusedSlot?.index, 0)
            assertFalse(screen.capturesTextInput)
            digit()
            assertEquals(screen.searchText, "")
            assertNotNull(session.player.items.inventory[PlayerInventory.HOTBAR_OFFSET])

            repeat(8) { if (!screen.capturesTextInput) tap(KeyCodes.KEY_TAB) }
            assertTrue(screen.capturesTextInput)
        } finally {
            if (previous == null) bindings.remove(name) else bindings[name] = previous
        }
    }

    fun `the search field takes the first focus in both modes`() = creative(CreativeTabs.SEARCH) { _, screen ->
        assertFalse(screen.keyboardInput)
        assertTrue(screen.capturesTextInput)
        tap(KeyCodes.KEY_TAB)
        assertFalse(screen.capturesTextInput)
        screen.forceSilentApply()
        assertTrue(screen.keyboardInput)
        assertTrue(screen.capturesTextInput)
    }

    fun `the survival inventory after a game mode change keeps the keyboard mode`() = creative(CreativeTabs.INVENTORY) { session, _ ->
        tap(KeyCodes.KEY_TAB)
        session.player.testGamemode(Gamemodes.SURVIVAL)
        ContainerGUIManager.setContainer(this)
        val screen = gui.screens.single() as PlayerInventoryScreen
        assertTrue(screen.keyboardInput)
        assertNotNull(screen.tabOrder.focused)
    }

    fun `an inventory opened from the world has no focus`() {
        val session = CreativeTestUtil.session()
        session.player.abilities = Abilities()
        session.withGui {
            widgetInput.setType(InputType.KEYBOARD_TAB)
            ContainerGUIManager.setContainer(this, session.player.items.inventory)
            val screen = gui.screens.single() as PlayerInventoryScreen
            assertFalse(screen.keyboardInput)
            assertNull(screen.tabOrder.focused)
        }
    }
}
