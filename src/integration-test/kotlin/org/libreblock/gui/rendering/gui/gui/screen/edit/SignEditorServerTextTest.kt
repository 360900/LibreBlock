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

package org.libreblock.gui.rendering.gui.gui.screen.edit

import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.container.creative.withGui
import org.libreblock.data.entities.block.sign.SignBlockEntity
import org.libreblock.data.entities.block.sign.SignSides
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.FormattingCodes
import org.libreblock.data.colors.DyeColors
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.config.key.KeyCodes
import org.libreblock.gui.rendering.gui.gui.screen.title.connect.ConnectScreen
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.libreblock.protocol.packets.c2s.play.block.SignTextC2SP
import org.libreblock.protocol.packets.s2c.play.block.BlockDataS2CP
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkFormatTestUtil
import org.libreblock.protocol.packets.s2c.play.sign.SignEditorS2CP
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** The sign text an editor starts from and what the world shows when the server rejects, changes or ignores an edit. */
@Test(groups = ["gui"])
class SignEditorServerTextTest {
    private val position = BlockPosition(3, 64, 3)

    private fun PlaySession.buffer(write: PlayOutByteBuffer.() -> Unit) = PlayInByteBuffer(PlayOutByteBuffer(this).apply(write).toArray(), this)
    private fun PlaySession.sign() = world.getBlockEntityOrNull(position) as SignBlockEntity
    private fun PlaySession.shown() = sign().front.text.map { it.message }
    private fun PlaySession.updates() = generateSequence { (connection as TestNetwork).take() }.filterIsInstance<SignTextC2SP>().map { packet -> packet.lines.map { it.message } }.toList()

    private fun side(lines: List<Any>, color: String = "black", glowing: Boolean = false) = mapOf("messages" to lines + List(4 - lines.size) { "" }, "color" to color, "has_glowing_text" to (if (glowing) 1 else 0).toByte())
    private fun PlaySession.data(vararg lines: Any, color: String = "black") = BlockDataS2CP(buffer {
        writeBlockPosition(position)
        writeVarInt(ChunkFormatTestUtil.blockEntityTypeId(this@data, "sign"))
        writeNBT(mapOf("front_text" to side(lines.toList(), color), "back_text" to side(emptyList())))
    }).handle(this)

    private fun GUIRenderer.settle() = repeat(4) { context.queue.work() }
    private fun GUIRenderer.editor() = gui.screens.single() as SignEditScreen
    private fun GUIRenderer.edit(session: PlaySession): SignEditScreen {
        SignEditorS2CP(session.buffer { writeBlockPosition(position); writeVarInt(1) }).handle(session)
        settle()
        return editor()
    }

    private fun SignEditScreen.lines() = widgets().map { (it as EditTextInput).value }
    private fun SignEditScreen.widgets() = narratables().map { it.element }.take(4)
    private fun SignEditScreen.type(text: String) {
        repeat((focused!!.element as EditTextInput).value.length) { onKey(KeyCodes.KEY_BACKSPACE, KeyChangeTypes.PRESS) }
        for (char in text) onCharPress(char.code)
    }

    private fun play(test: GUIRenderer.(PlaySession) -> Unit) {
        val session = SessionTestUtil.createSession(1)
        session.registries.parent = CreativeTestUtil.vanilla
        session.world[position] = session.registries.block[minecraft("oak_sign")]!!.states.default
        session.player.forceTeleport(de.bixilon.kmath.vec.vec3.d.Vec3d(3.5, 64.0, 4.5))
        session.withGui {
            EditScreens.register(this)
            session.events.addParent(context.events)
            test(session)
        }
    }

    fun `an editor opened while joining goes above the connecting screen`() = play { session ->
        session.data("old")
        val connecting = ConnectScreen(this, session)
        gui.open(connecting)
        SignEditorS2CP(session.buffer { writeBlockPosition(position); writeVarInt(1) }).handle(session)
        settle()
        assertEquals(gui.screens.size, 2)
        val editor = gui.screens.first() as SignEditScreen
        assertSame(gui.screens.last(), connecting)
        editor.close()
        assertEquals(gui.screens, listOf<Any>(connecting))
    }

    fun `an unanswered edit stays and the next editor starts from it`() = play { session ->
        session.data("old")
        val first = edit(session)
        assertEquals(first.lines(), listOf("old", "", "", ""))
        first.type("new")
        first.close()
        assertEquals(session.updates(), listOf(listOf("new", "", "", "")))
        assertEquals(session.shown(), listOf("new", "", "", ""))
        assertEquals(edit(session).lines(), listOf("new", "", "", ""))
    }

    fun `block entity data before the open packet decides the next editor`() = play { session ->
        session.data("old")
        edit(session).apply { type("new"); close() }
        session.data("old")
        assertEquals(session.shown(), listOf("old", "", "", ""))
        assertEquals(edit(session).lines(), listOf("old", "", "", ""))
    }

    fun `data during an edit shows in the world and not in the editor`() = play { session ->
        session.data("a", color = "red")
        edit(session)
        session.data("b", color = "blue")
        assertEquals(session.shown(), listOf("b", "", "", ""))
        assertEquals(editor().lines(), listOf("a", "", "", ""))
        editor().close()
        assertEquals(session.shown(), listOf("b", "", "", ""))
        assertEquals(session.updates(), listOf(listOf("a", "", "", "")))
    }

    fun `the next changed line overwrites the whole side`() = play { session ->
        session.data("a", color = "red")
        val editor = edit(session)
        session.data("b", color = "blue")
        editor.onKey(KeyCodes.KEY_DOWN, KeyChangeTypes.PRESS)
        editor.type("c")
        assertEquals(session.shown(), listOf("a", "c", "", ""))
        assertEquals(session.sign().front.dye, DyeColors.RED)
    }

    fun `an unchanged editor keeps the line styles`() = play { session ->
        session.data(mapOf("text" to "old", "color" to "red", "bold" to 1.toByte()))
        val styled = session.sign().front.text[0]
        assertTrue(FormattingCodes.BOLD in (styled as TextComponent).formatting)
        edit(session).close()
        assertEquals(session.updates(), listOf(listOf("old", "", "", "")))
        assertSame(session.sign().front.text[0], styled)

        edit(session).apply { type("old2"); close() }
        assertEquals(session.sign().front.text[0], TextComponent("old2") as ChatComponent)
        assertEquals(session.shown().first(), "old2")
    }

    fun `a new editor starts with the edits of the one it replaces`() = play { session ->
        val first = edit(session)
        first.type("x")
        val second = edit(session)
        assertNotSame(first, second)
        assertEquals(second.lines(), listOf("x", "", "", ""))
        assertEquals(session.updates(), listOf(listOf("x", "", "", "")))
    }

    fun `the editor closes on the next tick when its sign is gone`() = play { session ->
        val block = session.registries.block[minecraft("oak_sign")]!!
        val editor = edit(session)
        editor.type("x")
        session.world[position] = block.states.first { it != block.states.default }
        editor.tick()
        assertSame(editor(), editor)
        assertEquals(session.shown().first(), "x")
        session.world[position] = session.registries.block[minecraft("stone")]!!.states.default
        editor.tick()
        assertEquals(gui.screens, emptyList<Any>())
        assertEquals(session.updates(), listOf(listOf("x", "", "", "")))
    }
}
