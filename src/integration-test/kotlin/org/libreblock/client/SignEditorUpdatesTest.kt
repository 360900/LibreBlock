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

package org.libreblock.client

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.dialog.DialogNavigation
import org.libreblock.data.entities.block.sign.SignBlockEntity
import org.libreblock.data.entities.block.sign.SignSides
import org.libreblock.data.physics.spec.MovementSpecUtil.packets
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.WorldTestUtil.fill
import org.libreblock.data.world.WorldTestUtil.initialize
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.credits.CreditsRollScreen
import org.libreblock.gui.rendering.gui.gui.screen.edit.EditTextInput
import org.libreblock.gui.rendering.gui.gui.screen.edit.SignEditScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.dialog.DialogScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.dialog.DialogScreens
import org.libreblock.gui.rendering.gui.gui.screen.menu.dialog.WaitingScreen
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.modding.event.events.OpenSignEditorEvent
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.play.block.SignTextC2SP
import org.libreblock.protocol.packets.s2c.play.sign.SignEditorS2CP
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** The updates a sign editor sends each time it stops being the open screen. */
@Test(groups = ["rendering"])
class SignEditorUpdatesTest {
    private val position = BlockPosition(0, 65, 0)

    private class Editor(val context: RenderContext, val gui: GUIRenderer, val play: PlaySession) {
        val screen get() = gui.gui.screens.first() as SignEditScreen

        fun run(action: () -> Unit) {
            context.rendering.runOnRenderThread(action)
            DialogFlowHarness.awaitFrames(context)
        }

        fun type(text: String) = run { for (char in text) screen.onCharPress(char.code) }
        fun updates() = play.packets().filterIsInstance<SignTextC2SP>().map { it.lines.first().message }
        fun dialog(title: String) = run { DialogScreens.open(gui, DialogFlowHarness.dialog(play, "title" to title, "after_action" to "close")) }
        fun done() = run { gui.gui.popOrPause() }
    }

    private fun Editor.open() {
        val packet = PlayOutByteBuffer(play).apply { writeBlockPosition(position); writeVarInt(1) }
        run { play.events.fire(OpenSignEditorEvent(play, SignEditorS2CP(PlayInByteBuffer(packet.toArray(), play)))) }
    }

    private fun withEditor(test: Editor.() -> Unit) = DialogFlowHarness.withPlay { context, gui, play ->
        play.world.initialize(0)
        play.world.fill(position, position, play.registries.block[minecraft("oak_sign")]!!.states.default)
        assertTrue(play.world.getBlockEntity(position) is SignBlockEntity)
        play.player.forceTeleport(Vec3d(0.5, 65.0, 1.5))
        val editor = Editor(context, gui, play)
        editor.open()
        editor.updates()
        editor.test()
    }

    private fun Editor.focusFirst() = run { screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS) }

    fun `a dialog sends one update and the returned editor another`() = withEditor {
        val editor = screen
        type("a")
        dialog("D")
        assertEquals(updates(), listOf("a"))
        run { DialogScreens.clear(gui) }
        assertSame(screen, editor)
        assertNull(editor.focused)
        type("x")
        assertEquals((play.world.getBlockEntity(position) as SignBlockEntity)[SignSides.FRONT].text[0].message, "a")
        focusFirst()
        assertNotNull(editor.focused)
        run { (editor.focused!!.element as EditTextInput).moveToEnd() }
        type("b")
        done()
        assertEquals(updates(), listOf("ab"))
        assertTrue(gui.gui.screens.isEmpty())
    }

    fun `a line longer than the sign is typed when the limit is off`() = withEditor {
        type("w".repeat(60))
        val limited = screen.lines().first().length
        assertTrue(limited < 60, "$limited")
        run { gui.environment.profiles.gui.sign.limitLength = false }
        type("w".repeat(60))
        assertTrue(screen.lines().first().length > limited)
    }

    private fun SignEditScreen.lines() = (SignEditScreen::class.java.getDeclaredField("lines").apply { isAccessible = true }.get(this) as Array<*>).map { (it as EditTextInput).value }

    fun `every dialog in turn sends one update, one that replaces another none`() = withEditor {
        for (index in 0 until 3) {
            dialog("D$index")
            run { DialogScreens.clear(gui) }
        }
        assertEquals(updates().size, 3)
        dialog("A")
        updates()
        dialog("B")
        val dialog = gui.gui.screens.first() as DialogScreen
        run { DialogScreens.replace(dialog, DialogFlowHarness.dialog(play, "title" to "C")) }
        run { DialogScreens.switch(gui.gui.screens.first() as DialogScreen, DialogNavigation.Target.WAITING) }
        assertEquals(gui.gui.screens.size, 2)
        assertEquals(updates().size, 0)
        run { DialogScreens.close(gui, gui.gui.screens.first() as WaitingScreen) }
        done()
        assertEquals(updates().size, 1)
    }

    fun `the sign is checked on the first tick after the return only`() = withEditor {
        dialog("D")
        updates()
        play.world[position] = null
        Thread.sleep(200)
        assertEquals(gui.gui.screens.size, 2)
        run { DialogScreens.clear(gui) }
        Thread.sleep(300)
        assertTrue(gui.gui.screens.isEmpty())
        assertEquals(updates().size, 1)
    }

    fun `credits send one update and the editor does not return`() = withEditor {
        type("a")
        run { CreditsRollScreen.open(gui, poem = true) }
        assertEquals(updates(), listOf("a"))
        assertEquals(gui.gui.screens.size, 1)
        run { gui.gui.pop() }
        assertTrue(gui.gui.screens.none { it is SignEditScreen })
        assertEquals(updates().size, 0)
    }

    fun `a second editor starts from the first one's text, then each sends its lines`() = withEditor {
        val first = screen
        type("a")
        open()
        assertNotSame(screen, first)
        assertEquals(updates(), listOf("a"))
        assertEquals(gui.gui.screens.size, 1)
        type("x")
        done()
        assertEquals(updates().single().toSet(), setOf('a', 'x'))
    }
}
