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
import org.libreblock.assets.pack.server.PackPrompt
import org.libreblock.client.DialogFlowHarness
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.container.ContainerTestUtil
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.container.creative.withGui
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.entities.entities.player.local.HealthCondition
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.Screen
import org.libreblock.gui.rendering.gui.gui.screen.edit.BookViewScreen
import org.libreblock.gui.rendering.gui.gui.screen.edit.EditScreens
import org.libreblock.gui.rendering.gui.gui.screen.menu.debug.DebugOptionsScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.dialog.DialogScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.dialog.DialogScreens
import org.libreblock.gui.rendering.gui.gui.screen.menu.pause.RespawnMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.session.ReconfigureScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.session.ResourcePackScreen
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.modding.event.events.OpenBookEvent
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.util.SessionUtil
import org.libreblock.protocol.packets.c2s.C2SPacket
import org.libreblock.protocol.packets.c2s.play.container.CloseContainerC2SP
import org.libreblock.protocol.packets.c2s.play.entity.player.ClientActionC2SP
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil
import org.libreblock.protocol.packets.s2c.play.ReconfigureS2CP
import org.libreblock.protocol.packets.s2c.play.combat.KillCombatEventS2CP
import org.libreblock.protocol.packets.s2c.play.container.CloseContainerS2CP
import org.libreblock.protocol.packets.s2c.play.container.ContainerItemsS2CP
import org.libreblock.protocol.packets.s2c.play.container.SetCursorItemS2CP
import org.libreblock.protocol.protocol.ProtocolDefinition
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** The carried stack of the creative screen belongs to the player inventory menu: what closes the screen, what is sent, and where the stack shows again. */
@Test(groups = ["container"])
class CreativeCursorTest {
    private fun PlaySession.buffer(write: PlayOutByteBuffer.() -> Unit) = PlayInByteBuffer(PlayOutByteBuffer(this).apply(write).toArray(), this)
    private fun PlaySession.sent(): List<C2SPacket> = generateSequence { (connection as TestNetwork).take() as C2SPacket? }.toList()
    private fun PlaySession.stack(id: String, count: Int = 1) = ItemStack(registries.item[minecraft(id)]!!, count)
    private fun PlaySession.cursor(id: String, count: Int) = SetCursorItemS2CP(buffer { writeItemStack(stack(id, count)) }).handle(this)
    private val PlaySession.floating get() = player.items.inventory.floating?.let { it.item.identifier.path to it.count }

    private fun GUIRenderer.settle() = repeat(4) { context.queue.work() }
    private fun GUIRenderer.top() = gui.screens.firstOrNull()
    private fun GUIRenderer.dialog(session: PlaySession) = DialogScreens.open(this, DialogFlowHarness.dialog(session))

    private fun GUIRenderer.escape() {
        (top() as Screen).onKey(KeyCodes.KEY_ESCAPE, KeyChangeTypes.PRESS)
        gui.popOrPause()
        settle()
    }

    private fun GUIRenderer.inventory() {
        ContainerGUIManager.openFromKey(this)
        settle()
    }

    private fun PlaySession.assertClosed(vararg windows: Int) = assertEquals(sent().map { (it as CloseContainerC2SP).containerId }, windows.toList())
    private fun PlaySession.assertSilent() = assertEquals(sent(), emptyList<Any>())

    private fun GUIRenderer.assertCreative(session: PlaySession, id: String = "stone", count: Int = 64) {
        assertEquals((gui.screens.single() as CreativeScreen).container.floating?.let { it.item.identifier.path to it.count }, id to count)
        assertEquals(session.floating, id to count)
    }

    /** The creative screen open with 64 stone on the cursor. */
    private fun play(test: GUIRenderer.(PlaySession) -> Unit) {
        val session = CreativeTestUtil.session()
        session.withGui {
            session::util.forceSet(SessionUtil(session))
            ContainerGUIManager.register(this)
            EditScreens.register(this)
            session.events.addParent(context.events)
            settle()
            session.player.items.inventory.setItem(36 + session.player.items.hotbar, session.stack("writable_book"))
            inventory()
            (top() as CreativeScreen).container.floating = session.stack("stone", 64)
            session.sent()
            assertCreative(session)
            test(session)
        }
    }

    fun `escape and the inventory key close it with the stack kept`() = play { session ->
        escape()
        assertEquals(gui.screens, emptyList<Any>())
        session.assertClosed(0)
        inventory()
        assertCreative(session)
        assertTrue(session.sent().none { it is CloseContainerC2SP })
        (top() as CreativeScreen).closeFromClient()
        settle()
        session.assertClosed(0)
        assertEquals(session.floating, "stone" to 64)
    }

    fun `a server close or another menu sends nothing`() = play { session ->
        CloseContainerS2CP(session.buffer { writeVarInt(0) }).handle(session)
        settle()
        assertEquals(gui.screens, emptyList<Any>())
        inventory()
        assertCreative(session)
        val chest = ContainerTestUtil.createChest(session, 5)
        session.player.items.openFromServer(chest)
        settle()
        assertNull((gui.screens.single() as ContainerScreen<*>).container.floating)
        session.cursor("dirt", 2)
        assertEquals(chest.floating?.count, 2)
        assertEquals(session.floating, "stone" to 64)
        assertTrue(session.sent().none { it is CloseContainerC2SP })
    }

    fun `the survival and creative screens replace each other with the stack`() = play { session ->
        val creative = session.player.abilities
        session.player.abilities = creative.copy(infiniteMaterials = false)
        (top() as CreativeScreen).tick()
        settle()
        assertEquals((gui.screens.single() as PlayerInventoryScreen).container.floating?.count, 64)
        session.assertSilent()
        session.cursor("dirt", 3)
        assertEquals(session.floating, "dirt" to 3)

        session.player.abilities = creative
        (top() as PlayerInventoryScreen).tick()
        settle()
        assertCreative(session, "dirt", 3)
        assertTrue(session.sent().none { it is CloseContainerC2SP })
    }

    /** Measured: 1.9.4 and 1.13.2 leave a stack the picker made in the slot it is put into, 1.17.1 and newer take it away. */
    fun `servers that do not correct a click get no creative stack in the survival inventory`() {
        for ((protocol, kept) in listOf(110 to false, 404 to false, 754 to false, 755 to true, ProtocolDefinition.PROTOCOL_VERSION to true)) play { session ->
            (session.connection as TestNetwork).serverProtocol = protocol
            escape()
            assertEquals(session.floating, "stone" to 64, "$protocol")
            session.player.abilities = session.player.abilities.copy(infiniteMaterials = false)
            inventory()
            assertEquals((gui.screens.single() as PlayerInventoryScreen).container.floating?.count, if (kept) 64 else null, "$protocol")
        }
    }

    fun `a stack the server holds stays from creative to survival on older servers`() = play { session ->
        (session.connection as TestNetwork).serverProtocol = 404
        val creative = session.player.abilities
        session.player.items.inventory.floating = session.stack("dirt", 3)
        session.player.abilities = creative.copy(infiniteMaterials = false)
        (top() as CreativeScreen).tick()
        settle()
        assertTrue(gui.screens.single() is PlayerInventoryScreen)
        assertEquals(session.floating, "dirt" to 3)
    }

    fun `the cursor packet applies only below another screen`() = play { session ->
        session.cursor("dirt", 3)
        assertCreative(session)
        dialog(session)
        assertTrue(top() is DialogScreen)
        session.cursor("dirt", 3)
        DialogScreens.clear(this)
        settle()
        assertCreative(session, "dirt", 3)
        session.assertSilent()
        session.cursor("stone", 1)
        assertCreative(session, "dirt", 3)

        ContainerItemsS2CP(session.buffer { writeVarInt(0); writeVarInt(1); writeVarInt(0); writeItemStack(session.stack("stone", 5)) }).handle(session)
        assertCreative(session, "stone", 5)
    }

    fun `a dialog over it leads to the survival inventory without infinite materials`() = play { session ->
        dialog(session)
        session.player.abilities = session.player.abilities.copy(infiniteMaterials = false)
        DialogScreens.clear(this)
        settle()
        (top() as? CreativeScreen)?.tick()
        settle()
        assertEquals((gui.screens.single() as PlayerInventoryScreen).container.floating?.count, 64)
        session.assertSilent()
    }

    fun `a book keeps the menu until the respawn closes it`() = play { session ->
        session.events.fire(OpenBookEvent(session, Hands.MAIN, false))
        settle()
        assertTrue(gui.screens.single() is BookViewScreen)
        session.assertSilent()
        session.cursor("dirt", 3)
        assertEquals(session.floating, "dirt" to 3)
        escape()
        assertEquals(gui.screens, emptyList<Any>())
        session.assertSilent()
        session.player.respawn(true, true)
        settle()
        session.assertClosed(0)
        assertNull(session.floating)
    }

    fun `a respawn closes the open screen once`() = play { session ->
        session.player.respawn(false, false)
        settle()
        assertEquals(gui.screens, emptyList<Any>())
        session.assertClosed(0)
        assertNull(session.floating)
        inventory()
        escape()
        session.sent()
        session.player.respawn(false, false)
        settle()
        session.assertSilent()
    }

    fun `the pack prompt leads back to it`() {
        for ((required, escape) in listOf(false to false, true to false, false to true)) play { session ->
            val answers = ArrayList<Boolean>()
            lateinit var prompt: ResourcePackScreen
            fun answer(yes: Boolean) {
                answers += yes
                context.queue += { gui.remove(prompt) }
            }
            prompt = ResourcePackScreen(this, PackPrompt(emptyList(), required, null), { answer(true) }, { answer(false) })
            gui.push(prompt)
            session.cursor("dirt", 3)
            gui.debugOptions()
            assertEquals(top(), prompt)
            if (escape) escape() else prompt.yesButton.onSubmit()
            settle()
            assertEquals(answers, listOf(!escape))
            assertCreative(session, "dirt", 3)
            session.assertSilent()
        }
    }

    fun `a reconfiguration takes the menu without a close packet`() = play { session ->
        val reconfiguring = ReconfigureScreen(this, session)
        gui.push(reconfiguring)
        ReconfigureS2CP(PlayInByteBuffer(ByteArray(0), session)).handle(session)
        settle()
        assertEquals(gui.screens, listOf<Any>(reconfiguring))
        assertNull(session.player.items.opened)
        assertTrue(session.sent().none { it is CloseContainerC2SP })
        session.player.login()
        gui.remove(reconfiguring)
        settle()
        assertEquals(gui.screens, emptyList<Any>())
        assertNull(session.floating)
        assertTrue(session.sent().none { it is CloseContainerC2SP })
    }

    fun `the debug options key closes it like escape`() = play { session ->
        gui.debugOptions()
        settle()
        assertTrue(gui.screens.single() is DebugOptionsScreen)
        session.assertClosed(0)
        escape()
        assertEquals(gui.screens, emptyList<Any>())
        session.assertSilent()
        inventory()
        assertCreative(session)
    }

    fun `a nether portal closes it like escape but keeps the menu below a dialog`() = play { session ->
        gui.closeInPortal()
        settle()
        assertEquals(gui.screens, emptyList<Any>())
        session.assertClosed(0)
        inventory()
        session.sent()
        dialog(session)
        gui.closeInPortal()
        settle()
        assertEquals(gui.screens, emptyList<Any>())
        session.assertSilent()
        assertTrue(session.player.items.opened is CreativeMenu)
    }

    private fun PlaySession.kill() = PlayPacketTestUtil.read(this, "00 " + PlayPacketTestUtil.text("killed"), ::KillCombatEventS2CP).handle(this)

    fun `a death without the death screen requests the respawn, then closes and requests it again`() = play { session ->
        session.player.id = 0
        session.player.showDeathScreen = false
        session.player.healthCondition = HealthCondition(hp = 0.0f)
        session.kill()
        settle()
        assertEquals((session.sent().single() as ClientActionC2SP).action, ClientActionC2SP.ClientActions.PERFORM_RESPAWN)
        assertCreative(session)
        (top() as CreativeScreen).tick()
        settle()
        val sent = session.sent()
        assertEquals((sent.first() as CloseContainerC2SP).containerId, 0)
        assertEquals((sent[1] as ClientActionC2SP).action, ClientActionC2SP.ClientActions.PERFORM_RESPAWN)
        assertEquals(sent.size, 2)
        assertEquals(gui.screens, emptyList<Any>())
        assertEquals(session.floating, "stone" to 64)
    }

    fun `the death screen sends nothing until the respawn`() = play { session ->
        RespawnMenu.register(this)
        session.player.id = 0
        session.player.healthCondition = HealthCondition(hp = 0.0f)
        session.kill()
        settle()
        assertTrue(gui.screens.single() is RespawnMenu)
        session.assertSilent()
        assertFalse(session.player.items.creative.sync.attached)
        session.player.respawn(false, false)
        settle()
        session.assertClosed(0)
    }
}
