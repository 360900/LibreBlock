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
import org.libreblock.data.builtin.CorePackTable
import org.libreblock.data.dialog.Dialog
import org.libreblock.data.dialog.DialogAction
import org.libreblock.data.dialog.DialogAfterAction
import org.libreblock.data.dialog.DialogCodec
import org.libreblock.data.dialog.DialogInputControl
import org.libreblock.data.dialog.DialogLogic
import org.libreblock.data.dialog.DialogRegistry
import org.libreblock.data.dialog.DialogType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.events.click.ClickEvents
import org.libreblock.data.text.events.click.CustomClickEvent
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

    private fun PlaySession.pause() = dialogs.pauseScreenDialog(serverLinks.isNotEmpty())?.let { dialogs[it] }

    private fun PlaySession.quickActions() = dialogs.quickActionsDialog()?.let { dialogs[it] }

    private fun PlaySession.choices(dialog: Dialog) = dialogs.resolve((dialog.type as DialogType.DialogList).dialogs).map { it.title.message }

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
        assertEquals(play(session) { writeVarInt(1) }.dialog!!.title.message, "first")
        assertEquals(play(session) { writeVarInt(3) }.dialog!!.title.message, "third")
        assertThrows { play(session) { writeVarInt(4) } }
        assertThrows { play(session) { writeVarInt(-1) } }
        assertEquals(play(session) { writeVarInt(0); writeNBT(notice("inline")) }.dialog!!.title.message, "inline")
        session.dialogs.entries = listOf(ResourceLocation.of("a:unreadable") to 5)
        assertNull(play(session) { writeVarInt(1) }.dialog)
    }

    fun `play inline dialogs may reference the registry`() {
        val session = session()
        session.dialogs.tags = mapOf(ResourceLocation.of("a:pair") to intArrayOf(0, 2))
        val list = mapOf("type" to "minecraft:dialog_list", "title" to "list", "dialogs" to "#a:pair")
        assertEquals(session.choices(play(session) { writeVarInt(0); writeNBT(list) }.dialog!!), listOf("first", "third"))
        val action = mapOf("type" to "minecraft:notice", "title" to "x", "action" to mapOf("label" to "go", "action" to mapOf("type" to "minecraft:show_dialog", "dialog" to "a:second")))
        assertEquals(session.dialogs.resolve(((play(session) { writeVarInt(0); writeNBT(action) }.dialog!!.type as DialogType.Notice).action.action as DialogAction.ShowDialog).dialog)!!.title.message, "second")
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
        assertEquals(dialog.afterAction, DialogAfterAction.WAIT_FOR_RESPONSE)
        assertEquals(dialog.canCloseWithEscape, false)
        assertEquals((dialog.cancelAction as DialogAction.CopyToClipboard).value, "v")
        assertNull(((dialog.type as DialogType.MultiAction).actions.first().action as DialogAction.DynamicCustom).additions)
        assertEquals(dialog.inputs.map { it.key }, listOf("b", "t", "o", "n"))
        assertEquals((dialog.inputs[1].control as DialogInputControl.Text).multiline?.let { DialogLogic.multilineHeight(it) }, 98)
        assertEquals(DialogLogic.initialOption(dialog.inputs[2].control as DialogInputControl.SingleOption), 1)
        assertEquals(DialogLogic.rangeInitial(dialog.inputs[3].control as DialogInputControl.NumberRange), 5.0f)

        val notice = DialogCodec.decode(notice("n"), session.registries)
        assertTrue(notice.cancelAction === (notice.type as DialogType.Notice).action.action)
        val confirmation = DialogCodec.decode(mapOf("type" to "minecraft:confirmation", "title" to "c", "yes" to mapOf("label" to "y"), "no" to mapOf("label" to "n")), session.registries)
        assertTrue(confirmation.cancelAction === (confirmation.type as DialogType.Confirmation).no.action)
        val copy = { value: String -> mapOf("type" to "minecraft:copy_to_clipboard", "value" to value) }
        val actions = DialogCodec.decode(mapOf("type" to "minecraft:confirmation", "title" to "c", "yes" to mapOf("label" to "y", "action" to copy("yes")), "no" to mapOf("label" to "n", "action" to copy("no"))), session.registries)
        assertEquals((actions.cancelAction as DialogAction.CopyToClipboard).value, "no")
    }

    fun `pause screen additions`() {
        val session = session()
        assertNull(session.pause())
        session.serverLinks = listOf(ServerLink(ServerLinksS2CP.Label.BuiltIn(0), URI("https://a.test")))
        assertNull(session.pause())
        session.dialogs.entries = session.dialogs.entries + CorePackTable.entries("dialog").map { (path, data) -> minecraft(path) to data }
        assertTrue(session.pause()!!.type is DialogType.ServerLinks)
        session.dialogs.tags = mapOf(DialogRegistry.PAUSE_SCREEN_ADDITIONS_TAG to intArrayOf(1))
        assertEquals(session.pause()!!.title.message, "second")
        session.dialogs.tags = mapOf(DialogRegistry.PAUSE_SCREEN_ADDITIONS_TAG to intArrayOf(0, 1))
        assertEquals(session.choices(session.pause()!!), listOf("first", "second"))
        session.dialogs.tags = mapOf(DialogRegistry.PAUSE_SCREEN_ADDITIONS_TAG to intArrayOf())
        assertTrue(session.pause()!!.type is DialogType.ServerLinks)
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
        assertNull(session.quickActions())
        session.dialogs.tags = mapOf(DialogRegistry.QUICK_ACTIONS_TAG to intArrayOf())
        assertNull(session.quickActions())
        session.dialogs.tags = mapOf(DialogRegistry.QUICK_ACTIONS_TAG to intArrayOf(2))
        assertEquals(session.quickActions()!!.title.message, "third")
        session.dialogs.entries += DialogRegistry.QUICK_ACTIONS to mapOf("type" to "minecraft:dialog_list", "title" to "quick", "dialogs" to "#minecraft:quick_actions")
        session.dialogs.tags = mapOf(DialogRegistry.QUICK_ACTIONS_TAG to intArrayOf(0, 2))
        val dialog = session.quickActions()!!
        assertEquals(dialog.title.message, "quick")
        assertEquals(session.choices(dialog), listOf("first", "third"))
    }
}
