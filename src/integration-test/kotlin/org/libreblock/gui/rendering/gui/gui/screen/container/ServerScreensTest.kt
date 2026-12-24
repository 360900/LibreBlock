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

import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.commands.arguments.CustomChatCompletions
import org.libreblock.client.DialogFlowHarness
import org.libreblock.data.container.Container
import org.libreblock.data.container.ContainerClicks
import org.libreblock.data.container.ContainerTestUtil
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.container.creative.withGui
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.container.types.AnvilMenu
import org.libreblock.data.container.types.CartographyMenu
import org.libreblock.data.container.types.StonecutterMenu
import org.libreblock.data.entities.block.sign.SignBlockEntity
import org.libreblock.data.entities.block.sign.SignSides
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.misc.event.world.handler.win.WinGameEvent
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.elements.input.TextInputElement
import org.libreblock.gui.rendering.gui.gui.screen.credits.CreditsRollScreen
import org.libreblock.gui.rendering.gui.gui.screen.edit.BookViewScreen
import org.libreblock.gui.rendering.gui.gui.screen.edit.EditScreens
import org.libreblock.gui.rendering.gui.gui.screen.edit.SignEditScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.dialog.DialogScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.dialog.DialogScreens
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.OptionsMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.pause.PauseMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.pause.RespawnMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.session.ReconfigureScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.connect.ConnectScreen
import org.libreblock.gui.rendering.gui.hud.elements.chat.ChatElement
import org.libreblock.modding.event.events.OpenBookEvent
import org.libreblock.modding.event.events.PlayerDeathEvent
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.C2SPacket
import org.libreblock.protocol.packets.c2s.play.block.SignTextC2SP
import org.libreblock.protocol.packets.c2s.play.block.AnvilItemNameC2SP
import org.libreblock.protocol.packets.c2s.play.container.CloseContainerC2SP
import org.libreblock.protocol.packets.c2s.play.container.ContainerButtonC2SP
import org.libreblock.protocol.packets.c2s.play.entity.player.ClientActionC2SP
import org.libreblock.protocol.packets.s2c.play.container.CloseContainerS2CP
import org.libreblock.protocol.packets.s2c.play.container.ContainerItemS2CP
import org.libreblock.protocol.packets.s2c.play.container.SetCursorItemS2CP
import org.libreblock.protocol.packets.s2c.play.recipes.RecipesS2CP
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.protocol.protocol.buffers.play.ItemSlotDisplay
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.test.IT
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

private fun PlaySession.sent(): List<C2SPacket> = generateSequence { (connection as TestNetwork).take() as C2SPacket? }.toList()
private fun PlaySession.buffer(write: PlayOutByteBuffer.() -> Unit) = PlayInByteBuffer(PlayOutByteBuffer(this).apply(write).toArray(), this)
private fun PlaySession.serverClose(window: Int = 0) = CloseContainerS2CP(buffer { writeVarInt(window) }).handle(this)
private fun PlaySession.stack(id: String, count: Int = 1) = ItemStack(registries.item[minecraft(id)]!!, count)
private fun PlaySession.holdBook() {
    player.items.inventory.setItem(36 + player.items.hotbar, stack("writable_book"))
}

private fun GUIRenderer.dialog(session: PlaySession) = DialogScreens.open(this, DialogFlowHarness.dialog(session))
private fun GUIRenderer.top() = gui.screens.firstOrNull()

/** Screens the server opens or closes over container screens and the sign editor. */
@Test(groups = ["container"])
class ServerScreensTest {
    private fun PlaySession.slot(window: Int, slot: Int, stack: ItemStack?) = ContainerItemS2CP(buffer { writeVarInt(window); writeVarInt(1); writeShort(slot); writeItemStack(stack) }).handle(this)
    private fun PlaySession.cursor(stack: ItemStack?) = SetCursorItemS2CP(buffer { writeItemStack(stack) }).handle(this)
    private fun PlaySession.openBook() = events.fire(OpenBookEvent(this, Hands.MAIN, false))

    private fun C2SPacket.button() = ContainerButtonC2SP::class.java.getDeclaredField("buttonId").apply { isAccessible = true }.get(this)

    private fun GUIRenderer.settle() = repeat(4) { context.queue.work() }

    private fun play(test: GUIRenderer.(PlaySession) -> Unit) {
        val session = CreativeTestUtil.session()
        session.withGui {
            ContainerGUIManager.register(this)
            EditScreens.register(this)
            session.events.addParent(context.events)
            settle()
            session.sent()
            test(session)
        }
    }

    private fun <T : Container> GUIRenderer.open(session: PlaySession, menu: T): T {
        session.player.items.openFromServer(menu)
        settle()
        assertSame((gui.screens.single() as ContainerScreen<*>).container, menu)
        return menu
    }

    private fun GUIRenderer.chest(session: PlaySession, id: Int = 5) = open(session, ContainerTestUtil.createChest(session, id))

    fun `a dialog over a chest keeps the window and its slot packets`() = play { session ->
        val chest = chest(session)
        val screen = top()
        chest.floating = session.stack("dirt")
        dialog(session)
        assertTrue(top() is DialogScreen)
        session.slot(5, 3, session.stack("stone", 7))
        settle()
        gui.popOrPause()
        assertSame(gui.screens.single(), screen)
        assertSame(session.player.items.opened, chest)
        assertEquals(chest[3]?.count, 7)
        assertEquals(chest.floating?.item, session.stack("dirt").item)
        assertEquals(session.sent(), emptyList<Any>())

        dialog(session)
        DialogScreens.clear(this)
        assertSame(gui.screens.single(), screen)
        (screen as ContainerScreen<*>).closeFromClient()
        assertEquals((session.sent().single() as CloseContainerC2SP).containerId, 5)
    }

    fun `a dialog empties the stonecutter result and keeps its recipe`() = play { session ->
        val id = { name: String -> session.registries.item.getId(session.stack(name).item) }
        session.player.items.recipes.stonecutter = listOf("granite", "stone_slab").map { RecipesS2CP.StonecutterRecipe(Codecs.IdSet(null, intArrayOf(id("stone"))), ItemSlotDisplay(id(it))) }
        val menu = open(session, StonecutterMenu(session, ContainerTestUtil.menuType("stonecutter"), null, 5))
        session.slot(5, 0, session.stack("stone"))
        assertTrue(ContainerClicks.button(menu, 1))
        session.slot(5, 1, session.stack("stone_slab", 2))
        session.sent()

        dialog(session)
        assertNull(menu[1])
        DialogScreens.clear(this)
        assertEquals(menu[0]?.count, 1)
        assertEquals(menu.selected, 1)
        assertNull(menu[1])

        assertFalse(ContainerClicks.button(menu, 1))
        assertNull(menu[1])
        assertEquals(session.sent(), emptyList<Any>())

        assertTrue(ContainerClicks.button(menu, 0))
        assertEquals(session.sent().map { it.button() }, listOf(0))
        session.slot(5, 1, session.stack("granite")) // the server's answer
        assertEquals(menu.selected, 0)
        assertEquals(menu[1]?.item, session.stack("granite").item)
    }

    fun `a dialog empties the cartography and inventory results only`() = play { session ->
        val map = open(session, CartographyMenu(session, ContainerTestUtil.menuType("cartography_table"), null, 5))
        val filled = session.stack("filled_map")
        map.slots[0].stack = filled
        map.slots[1].stack = session.stack("paper")
        map.slots[2].stack = filled
        dialog(session)
        assertNull(map[2])
        assertEquals(map[0], filled)
        assertEquals(map[1]?.count, 1)
        DialogScreens.clear(this)

        session.player.abilities = session.player.abilities.copy(infiniteMaterials = false)
        session.serverClose()
        settle()
        val inventory = session.player.items.inventory
        ContainerGUIManager.openFromKey(this)
        settle()
        inventory.slots[0].stack = session.stack("stick", 4)
        inventory.slots[1].stack = session.stack("oak_planks")
        dialog(session)
        assertNull(inventory[0])
        assertEquals(inventory[1]?.count, 1)

        DialogScreens.clear(this)
        val crafting = open(session, org.libreblock.data.container.types.CraftingMenu(session, ContainerTestUtil.menuType("crafting"), null, 6))
        crafting.slots[0].stack = session.stack("stick", 4)
        dialog(session)
        assertEquals(crafting[0]?.count, 4)
    }

    private fun GUIRenderer.anvil(session: PlaySession): AnvilMenu = open(session, AnvilMenu(session, ContainerTestUtil.menuType("anvil"), null, 5))

    fun `the anvil name is empty after a dialog`() = play { session ->
        val menu = anvil(session)
        val screen = top() as AnvilScreen
        session.slot(5, 0, session.stack("diamond_sword"))
        screen.setField("X")
        assertEquals(menu.cost, 1)
        assertEquals(menu[2]?.count, 1)
        session.sent()

        dialog(session)
        dialog(session)
        assertEquals(menu.name, "X")
        assertEquals(session.sent(), emptyList<Any>())
        DialogScreens.clear(this)
        assertSame(top(), screen)
        assertEquals(screen.fieldText, "")
        assertTrue(screen.field.editable)
        assertEquals((session.sent().single() as AnvilItemNameC2SP).name, "")
        assertNull(menu[2])
        assertEquals(menu.cost, 0)

        session.slot(5, 0, session.stack("diamond_sword"))
        screen.field.poll(false)
        assertEquals(screen.fieldText, "")
        session.slot(5, 0, session.stack("diamond_pickaxe"))
        screen.field.poll(false)
        assertEquals(screen.fieldText, menu.hoverText(menu[0]!!))
    }

    fun `an empty anvil stays silent after a dialog`() = play { session ->
        anvil(session)
        val screen = top() as AnvilScreen
        dialog(session)
        DialogScreens.clear(this)
        assertEquals(screen.fieldText, "")
        assertFalse(screen.field.editable)
        assertEquals(session.sent(), emptyList<Any>())
    }

    fun `a book over a chest leaves the menu open without a screen`() = play { session ->
        val chest = chest(session)
        session.holdBook()
        session.openBook()
        settle()
        assertTrue(gui.screens.single() is BookViewScreen)
        gui.popOrPause()
        settle()
        assertEquals(gui.screens, emptyList<Any>())
        assertEquals(session.sent(), emptyList<Any>())
        assertSame(session.player.items.opened, chest)
        session.slot(5, 0, session.stack("stone", 3))
        assertEquals(chest[0]?.count, 3)

        ContainerGUIManager.openFromKey(this)
        settle()
        assertSame(session.player.items.menu(0), session.player.items.inventory)
        assertNull(session.player.items.menu(5))
        assertTrue(gui.screens.single() is CreativeScreen)
        assertTrue(session.sent().none { it is CloseContainerC2SP })
    }

    fun `a book without content opens nothing`() = play { session ->
        val chest = chest(session)
        session.openBook()
        settle()
        assertSame((gui.screens.single() as ContainerScreen<*>).container, chest)
    }

    fun `a respawn closes a menu without a screen`() = play { session ->
        chest(session)
        session.holdBook()
        session.openBook()
        settle()
        session.player.respawn(true, true)
        settle()
        assertEquals(gui.screens, emptyList<Any>())
        assertEquals((session.sent().single() as CloseContainerC2SP).containerId, 5)
    }

    fun `a death over a menu closes it with the respawn`() = play { session ->
        RespawnMenu.register(this)
        chest(session)
        session.events.fire(PlayerDeathEvent(session, ChatComponent.EMPTY))
        settle()
        assertTrue(top() is RespawnMenu)
        assertEquals(session.sent(), emptyList<Any>())
        session.player.respawn(true, true)
        settle()
        assertEquals((session.sent().single() as CloseContainerC2SP).containerId, 5)
    }

    fun `a session that ends on the death screen leaves none behind`() = play { session ->
        RespawnMenu.register(this)
        session.player.healthCondition = session.player.healthCondition.copy(hp = 0.0f)
        session.events.fire(PlayerDeathEvent(session, ChatComponent.EMPTY))
        settle()
        assertTrue(top() is RespawnMenu)
        gui.unloadPlay()
        settle()
        assertNull(gui.getOrNull(RespawnMenu))
        assertEquals(gui.screens, emptyList<Any>())
    }

    private fun GUIRenderer.carrying(session: PlaySession) {
        ContainerGUIManager.openFromKey(this)
        settle()
        assertTrue(gui.screens.single() is CreativeScreen)
        session.player.items.inventory.floating = session.stack("stone", 64)
        session.sent()
    }

    private fun PlaySession.infinite(infinite: Boolean) {
        player.abilities = player.abilities.copy(infiniteMaterials = infinite)
    }

    fun `the creative and the survival inventory replace each other without a packet`() = play { session ->
        carrying(session)
        session.infinite(false)
        ContainerGUIManager.setContainer(this)
        settle()
        assertTrue(gui.screens.single() is PlayerInventoryScreen)
        assertSame(session.player.items.opened, session.player.items.inventory)
        assertEquals(session.player.items.inventory.floating?.count, 64)
        assertEquals(session.sent(), emptyList<Any>())

        session.infinite(true)
        ContainerGUIManager.setContainer(this)
        settle()
        assertTrue(gui.screens.single() is CreativeScreen)
        assertEquals(session.sent(), emptyList<Any>())
        (top() as ContainerScreen<*>).closeFromClient()
        settle()
        assertEquals((session.sent().single() as CloseContainerC2SP).containerId, 0)
        assertNull(session.player.items.opened)
    }

    fun `the server sets the cursor of a creative inventory behind a dialog`() = play { session ->
        carrying(session)
        val screen = top()
        dialog(session)
        session.cursor(session.stack("dirt", 3))
        assertEquals(session.player.items.inventory.floating?.count, 3)
        DialogScreens.clear(this)
        settle()
        assertSame(gui.screens.single(), screen)
        assertEquals((screen as CreativeScreen).container.floating?.count, 3)
        session.cursor(session.stack("dirt", 5))
        assertEquals(screen.container.floating?.count, 3)
        assertEquals(session.sent(), emptyList<Any>())
    }

    fun `a respawn closes the creative inventory with a packet, also behind a book`() {
        for (book in listOf(false, true)) play { session ->
            carrying(session)
            if (book) {
                session.holdBook()
                session.openBook()
                settle()
                assertTrue(gui.screens.single() is BookViewScreen)
                session.sent()
            }
            session.player.respawn(true, true)
            settle()
            assertEquals(gui.screens, emptyList<Any>())
            assertEquals((session.sent().single() as CloseContainerC2SP).containerId, 0)
            assertNull(session.player.items.inventory.floating)
        }
    }

    fun `a respawn closes the survival inventory without a packet`() = play { session ->
        session.infinite(false)
        ContainerGUIManager.openFromKey(this)
        settle()
        assertTrue(gui.screens.single() is PlayerInventoryScreen)
        session.player.respawn(true, true)
        assertEquals(session.sent(), emptyList<Any>())
    }

    fun `a new menu takes the dialog over the old one with it`() = play { session ->
        chest(session)
        dialog(session)
        session.serverClose(5)
        val next = ContainerTestUtil.createChest(session, 6)
        session.player.items.openFromServer(next)
        settle()
        assertSame((gui.screens.single() as ContainerScreen<*>).container, next)
        assertEquals(session.sent(), emptyList<Any>())
        (top() as ContainerScreen<*>).closeFromClient()
        settle()
        assertEquals(gui.screens, emptyList<Any>())
        assertEquals((session.sent().single() as CloseContainerC2SP).containerId, 6)
    }

    fun `a server close takes any screen and any window id`() = play { session ->
        chest(session)
        session.serverClose(77)
        settle()
        assertEquals(gui.screens, emptyList<Any>())
        assertNull(session.player.items.opened)

        ContainerGUIManager.openFromKey(this)
        settle()
        session.sent()
        session.serverClose(3)
        settle()
        assertEquals(gui.screens, emptyList<Any>())

        session.holdBook()
        session.openBook()
        settle()
        session.serverClose()
        settle()
        assertEquals(gui.screens, emptyList<Any>())
        assertEquals(session.sent(), emptyList<Any>())
    }

    private fun GUIRenderer.joining(session: PlaySession) = ConnectScreen(this, session).also {
        gui.open(it)
        assertTrue(joining)
    }

    fun `a menu opened while joining goes above the connecting screen`() = play { session ->
        val connecting = joining(session)
        val first = ContainerTestUtil.createChest(session, 5)
        session.player.items.openFromServer(first)
        settle()
        assertEquals(gui.screens.size, 2)
        assertSame((top() as ContainerScreen<*>).container, first)
        assertSame(gui.screens.last(), connecting)
        assertTrue(levelLoading)

        val second = ContainerTestUtil.createChest(session, 6)
        session.player.items.openFromServer(second)
        settle()
        assertEquals(gui.screens.size, 2)
        assertSame((top() as ContainerScreen<*>).container, second)
        assertSame(gui.screens.last(), connecting)
        assertEquals(session.sent(), emptyList<Any>())

        (top() as ContainerScreen<*>).closeFromClient()
        settle()
        assertEquals(gui.screens, listOf<Any>(connecting))
        assertEquals((session.sent().single() as CloseContainerC2SP).containerId, 6)
    }

    fun `a server close while joining keeps the connecting screen`() = play { session ->
        val connecting = joining(session)
        session.serverClose()
        settle()
        assertEquals(gui.screens, listOf<Any>(connecting))

        session.player.items.openFromServer(ContainerTestUtil.createChest(session, 5))
        settle()
        dialog(session)
        assertEquals(gui.screens.size, 3)
        session.serverClose(5)
        settle()
        assertEquals(gui.screens, listOf<Any>(connecting))
        assertNull(session.player.items.opened)
        assertEquals(session.sent(), emptyList<Any>())
        assertTrue(joining)
    }

    fun `the server's screens leave the reconfiguring screen on top`() = play { session ->
        val connecting = joining(session)
        session.player.items.openFromServer(ContainerTestUtil.createChest(session, 5))
        settle()
        val reconfiguring = ReconfigureScreen(this, session)
        gui.push(reconfiguring)
        val second = ContainerTestUtil.createChest(session, 6)
        session.player.items.openFromServer(second)
        settle()
        assertEquals(gui.screens.size, 3)
        assertSame(top(), reconfiguring)
        assertSame((gui.screens[1] as ContainerScreen<*>).container, second)
        session.serverClose(6)
        settle()
        assertEquals(gui.screens, listOf<Any>(reconfiguring, connecting))
        gui.remove(reconfiguring)
        assertEquals(gui.screens, listOf<Any>(connecting))
    }

    fun `a book opened while joining takes the place of the menu above the connecting screen`() = play { session ->
        val connecting = joining(session)
        val chest = ContainerTestUtil.createChest(session, 5)
        session.player.items.openFromServer(chest)
        session.holdBook()
        settle()
        session.openBook()
        settle()
        assertEquals(gui.screens.size, 2)
        assertTrue(top() is BookViewScreen)
        assertSame(gui.screens.last(), connecting)
        assertSame(session.player.items.opened, chest)
        assertEquals(session.sent(), emptyList<Any>())
    }

    fun `the sign editor sends its text to a covering dialog and a replacing menu`() = play { session ->
        val position = BlockPosition(0, 64, 0)
        val entity = SignBlockEntity(session, position, IT.REGISTRIES.block["minecraft:oak_sign"]!!.states.default)
        val editor = SignEditScreen(this, position, SignSides.FRONT, entity)
        gui.push(editor)
        editor.onCharPress('a'.code)
        dialog(session)
        settle()
        assertEquals((session.sent().single() as SignTextC2SP).lines.map { it.message }, listOf("a", "", "", ""))
        dialog(session)
        settle()
        assertEquals(gui.screens.size, 2)
        assertEquals(session.sent(), emptyList<Any>())
        DialogScreens.clear(this)
        assertSame(gui.screens.single(), editor)
        chest(session)
        assertEquals((session.sent().single() as SignTextC2SP).lines.first().message, "a")
    }
}

/** The same over the pause menu, options, chat and credits of a running client. */
@Test(groups = ["rendering"])
class ServerScreensPlayTest {
    private fun play(test: Harness.() -> Unit) = DialogFlowHarness.withPlay { context, gui, play -> Harness(context, gui, play).test() }

    private class Harness(val context: RenderContext, val renderer: GUIRenderer, val session: PlaySession) {
        val gui get() = renderer.gui
        fun run(action: () -> Unit) {
            context.rendering.runOnRenderThread(action)
            DialogFlowHarness.awaitFrames(context, 3) // screens open through the queue
        }

        fun input(chat: ChatElement) = ChatElement::class.java.getDeclaredField("input").apply { isAccessible = true }.get(chat) as TextInputElement
        fun escape() = run { gui.popOrPause() }
        fun screen(): Any? = gui.elementOrderSnapshot().firstOrNull()?.let { (it as? LayoutedGUIElement<*>)?.layout }
    }

    fun `screens over the pause menu and options`() = play {
        run { gui.pause() }
        run { session.player.items.openFromServer(ContainerTestUtil.createChest(session, 5)) }
        assertTrue(gui.screens.single() is ContainerScreen<*>)
        run { (screen() as ContainerScreen<*>).closeFromClient() }
        assertEquals(gui.screens, emptyList<Any>())

        run { gui.pause() }
        val pause = screen()
        lateinit var options: OptionsMenu
        run { options = OptionsMenu(renderer); gui.push(options) }
        run { renderer.dialog(session) }
        escape()
        assertSame(screen(), options)
        escape()
        assertSame(screen(), pause)

        run { renderer.dialog(session) }
        run { DialogScreens.clear(renderer) }
        assertSame(screen(), pause)

        run { renderer.dialog(session) }
        run { session.serverClose() }
        assertEquals(gui.screens, emptyList<Any>())

        run { gui.pause() }
        assertTrue(screen() is PauseMenu)
        run { session.serverClose() }
        assertEquals(gui.screens, emptyList<Any>())
    }

    fun `chat keeps its input as a draft behind a book and as it is behind a dialog`() = play {
        session::customChatCompletions.forceSet(CustomChatCompletions())
        session.holdBook()
        run { ChatElement.open(renderer, "abc") }
        val chat = screen() as ChatElement
        run { renderer.dialog(session) }
        run { DialogScreens.clear(renderer) }
        assertSame(screen(), chat)
        assertEquals(input(chat).value, "abc")

        run { session.events.fire(OpenBookEvent(session, Hands.MAIN, false)) }
        assertTrue(gui.screens.single() is BookViewScreen)
        escape()
        assertEquals(gui.screens, emptyList<Any>())
        run { renderer.gui.open(ChatElement) }
        assertEquals(input(screen() as ChatElement).value, "abc")
        run { session.serverClose() }
        assertEquals(gui.screens, emptyList<Any>())
    }

    fun `credits replace every screen and a server close asks for no respawn`() = play {
        run { gui.pause() }
        session.sent()
        run { session.events.fire(WinGameEvent(session, true)) }
        assertTrue(gui.screens.single() is CreditsRollScreen)
        run { session.serverClose() }
        assertEquals(gui.screens, emptyList<Any>())
        assertTrue(session.sent().none { it is ClientActionC2SP })

        run { session.events.fire(WinGameEvent(session, true)) }
        escape()
        assertEquals(gui.screens, emptyList<Any>())
        assertEquals(session.sent().filterIsInstance<ClientActionC2SP>().map { it.action }, listOf(ClientActionC2SP.ClientActions.PERFORM_RESPAWN))
    }
}
