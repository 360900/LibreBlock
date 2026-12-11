/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.protocol.packets.s2c.common

import de.bixilon.kutil.buffer.arbitrary.ArbitraryByteArray
import org.libreblock.data.dialog.AfterAction
import org.libreblock.data.dialog.DialogAction
import org.libreblock.data.dialog.DialogCodec
import org.libreblock.data.dialog.DialogInput
import org.libreblock.data.dialog.DialogRegistry
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.events.click.ClickEvents
import org.libreblock.data.text.events.click.CustomClickEvent
import org.libreblock.gui.rendering.gui.gui.screen.menu.session.dialog.DialogShortcuts
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.ServerLink
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.packets.registry.DefaultPackets
import org.libreblock.protocol.packets.s2c.S2CPacket
import org.libreblock.protocol.protocol.ProtocolStates
import org.libreblock.protocol.protocol.buffers.InByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.protocol.versions.Versions
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertThrows
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.net.URI

@Test(groups = ["network"])
class DialogPacketTest {
    private val setup = org.libreblock.test.IT.VERSION
    private val version = Versions["26.4"]!!

    private fun notice(title: String) = mapOf("type" to "minecraft:notice", "title" to title)

    private fun session(): PlaySession = createSession().apply {
        dialogs.entries = listOf(ResourceLocation.of("a:first") to notice("first"), ResourceLocation.of("a:second") to notice("second"), ResourceLocation.of("a:third") to notice("third"))
    }

    private fun decode(session: PlaySession, state: ProtocolStates, body: ByteArray): S2CPacket {
        val buffer = InByteBuffer(body)
        val id = buffer.readVarInt()
        val type = version.s2c[state, id] ?: throw IllegalArgumentException("Unknown packet $id")
        return type.factory!!.create(PlayInByteBuffer(ArbitraryByteArray(buffer.offset, body.size - buffer.offset, body), session)) as S2CPacket
    }

    private fun play(session: PlaySession, write: PlayOutByteBuffer.() -> Unit): ShowDialogS2CP {
        val body = PlayOutByteBuffer(session).apply { writeVarInt(144); write() }.toArray()
        return decode(session, ProtocolStates.PLAY, body) as ShowDialogS2CP
    }

    fun `play show dialog id`() {
        val session = session()
        assertEquals(version.s2c[ProtocolStates.PLAY, DefaultPackets.S2C[ProtocolStates.PLAY]!!["show_dialog"]!!], 144)
        assertEquals(PlayOutByteBuffer(session).apply { writeVarInt(144) }.toArray().toList(), listOf(0x90.toByte(), 0x01.toByte()))
    }

    fun `play show dialog holder`() {
        val session = session()
        assertEquals(play(session) { writeVarInt(1) }.dialog.title.message, "first")
        assertEquals(play(session) { writeVarInt(3) }.dialog.title.message, "third")
        assertThrows { play(session) { writeVarInt(4) } }
        assertThrows { play(session) { writeVarInt(-1) } }
        assertEquals(play(session) { writeVarInt(0); writeNBT(notice("inline")) }.dialog.title.message, "inline")
    }

    fun `play inline dialogs may reference the registry`() {
        val session = session()
        session.dialogs.tags = mapOf(ResourceLocation.of("a:pair") to intArrayOf(0, 2))
        val list = mapOf("type" to "minecraft:dialog_list", "title" to "list", "dialogs" to "#a:pair")
        assertEquals(play(session) { writeVarInt(0); writeNBT(list) }.dialog.choices.map { it.title.message }, listOf("first", "third"))
        val action = mapOf("type" to "minecraft:notice", "title" to "x", "action" to mapOf("label" to "go", "action" to mapOf("type" to "minecraft:show_dialog", "dialog" to "a:second")))
        assertEquals((play(session) { writeVarInt(0); writeNBT(action) }.dialog.buttons.first().action as DialogAction.ShowDialog).dialog.title.message, "second")
        assertThrows { play(session) { writeVarInt(0); writeNBT(action + ("action" to mapOf("label" to "go", "action" to mapOf("type" to "minecraft:show_dialog", "dialog" to "a:missing")))) } }

        val configuration = PlayOutByteBuffer(session).apply { writeVarInt(DefaultPackets.S2C[ProtocolStates.CONFIGURATION]!!["show_dialog"]!!.let { version.s2c[ProtocolStates.CONFIGURATION, it] }); writeNBT(action) }.toArray()
        assertThrows { decode(session, ProtocolStates.CONFIGURATION, configuration) }
    }

    fun `codec model`() {
        val session = session()
        val node = mapOf(
            "type" to "minecraft:multi_action",
            "title" to "t",
            "pause" to 0.toByte(),
            "after_action" to "wait_for_response",
            "can_close_with_escape" to 0.toByte(),
            "actions" to listOf(mapOf("label" to "a", "action" to mapOf("type" to "minecraft:dynamic/custom", "id" to "a:b"))),
            "exit_action" to mapOf("label" to "exit", "action" to mapOf("type" to "minecraft:copy_to_clipboard", "value" to "v")),
            "inputs" to listOf(
                mapOf("type" to "minecraft:boolean", "key" to "b", "label" to "B"),
                mapOf("type" to "minecraft:text", "key" to "t", "label" to "T", "multiline" to mapOf("max_lines" to 10)),
                mapOf("type" to "minecraft:single_option", "key" to "o", "label" to "O", "options" to listOf("x", mapOf("id" to "y", "initial" to 1.toByte()))),
                mapOf("type" to "minecraft:number_range", "key" to "n", "label" to "N", "start" to 0.0f, "end" to 10.0f, "step" to 1.0f),
            ),
        )
        val dialog = DialogCodec.decode(node, session.registries)
        assertEquals(dialog.pause, false)
        assertEquals(dialog.afterAction, AfterAction.WAIT_FOR_RESPONSE)
        assertEquals(dialog.canCloseWithEscape, false)
        assertEquals((dialog.cancel?.action as DialogAction.CopyToClipboard).value, "v")
        assertNull((dialog.buttons.first().action as DialogAction.DynamicCustom).additions)
        assertEquals(dialog.inputs.map { it.key }, listOf("b", "t", "o", "n"))
        assertEquals((dialog.inputs[1] as DialogInput.Text).multiline?.computedHeight, 98)
        assertEquals((dialog.inputs[2] as DialogInput.SingleOption).initialIndex, 1)
        assertEquals((dialog.inputs[3] as DialogInput.NumberRange).initialValue, 5.0f)

        val notice = DialogCodec.decode(notice("n"), session.registries)
        assertTrue(notice.cancel === notice.buttons.first())
        val confirmation = DialogCodec.decode(mapOf("type" to "minecraft:confirmation", "title" to "c", "yes" to mapOf("label" to "y"), "no" to mapOf("label" to "n")), session.registries)
        assertTrue(confirmation.cancel === confirmation.buttons.last())
    }

    fun `pause screen additions`() {
        val session = session()
        assertNull(DialogShortcuts.pause(session))
        session.serverLinks = listOf(ServerLink(ServerLinksS2CP.Label.BuiltIn(0), URI("https://a.test")))
        assertEquals(DialogShortcuts.pause(session)!!.dialog()!!.type.toString(), "minecraft:server_links")
        session.dialogs.tags = mapOf(DialogRegistry.PAUSE_SCREEN_ADDITIONS_TAG to intArrayOf(1))
        assertEquals(DialogShortcuts.pause(session)!!.dialog()!!.title.message, "second")
        session.dialogs.tags = mapOf(DialogRegistry.PAUSE_SCREEN_ADDITIONS_TAG to intArrayOf(0, 1))
        assertEquals(DialogShortcuts.pause(session)!!.dialog()!!.choices.map { it.title.message }, listOf("first", "second"))
        session.dialogs.tags = mapOf(DialogRegistry.PAUSE_SCREEN_ADDITIONS_TAG to intArrayOf())
        assertEquals(DialogShortcuts.pause(session)!!.dialog()!!.type.toString(), "minecraft:server_links")
    }

    fun `chat custom click events`() {
        val event = ClickEvents.build(mapOf("action" to "custom", "id" to "x", "payload" to mapOf("a" to 1)), false) as CustomClickEvent
        assertEquals(event.id, ResourceLocation.of("minecraft:x"))
        assertEquals(event.payload, mapOf("a" to 1))
        assertTrue(ResourceLocation.of("minecraft:internal/expand_chat_queue") in CustomClickEvent.INTERNAL)
        assertTrue(ResourceLocation.of("minecraft:internal/go_to_restrictions_screen") in CustomClickEvent.INTERNAL)
    }

    fun `quick actions`() {
        val session = session()
        assertNull(DialogShortcuts.quickActions(session))
        session.dialogs.tags = mapOf(DialogRegistry.QUICK_ACTIONS_TAG to intArrayOf())
        assertNull(DialogShortcuts.quickActions(session))
        session.dialogs.tags = mapOf(DialogRegistry.QUICK_ACTIONS_TAG to intArrayOf(2))
        assertEquals(DialogShortcuts.quickActions(session)!!.title.message, "third")
        session.dialogs.entries += DialogRegistry.QUICK_ACTIONS to mapOf("type" to "minecraft:dialog_list", "title" to "quick", "dialogs" to "#minecraft:quick_actions")
        session.dialogs.tags = mapOf(DialogRegistry.QUICK_ACTIONS_TAG to intArrayOf(0, 2))
        val dialog = DialogShortcuts.quickActions(session)!!
        assertEquals(dialog.title.message, "quick")
        assertEquals(dialog.choices.map { it.title.message }, listOf("first", "third"))
    }
}
