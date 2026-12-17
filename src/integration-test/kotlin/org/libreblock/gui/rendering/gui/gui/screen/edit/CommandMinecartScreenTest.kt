/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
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

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.commands.arguments.CommandDispatcher
import org.libreblock.commands.arguments.CommandNode26
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.vehicle.CommandBlockMinecart
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.narrator.NarrationElements
import org.libreblock.gui.narrator.NarrationOutput
import org.libreblock.gui.narrator.NarrationTriggers
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.GUIManager
import org.libreblock.gui.rendering.gui.gui.PreeditLayer
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.libreblock.protocol.packets.c2s.play.block.MinecartCommandBlockC2SP
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** The track-output toggle writes the minecart's flag, and the next editor opened on it starts from that flag. */
@Test(groups = ["gui"])
class CommandMinecartScreenTest {

    private class Setup(val session: PlaySession, val renderer: GUIRenderer, val minecart: CommandBlockMinecart)

    private fun setup(): Setup {
        val session = SessionTestUtil.createSession()
        val renderer = GuiRenderTestUtil.create()
        renderer.context.session = session
        session.commandDispatcher = CommandDispatcher()
        renderer::gui.forceSet(GUIManager(renderer))
        renderer::preedit.forceSet(PreeditLayer(renderer))
        val minecart = CommandBlockMinecart(session, session.registries.entityType[minecraft("command_block_minecart")]!!, EntityData(session), Vec3d.EMPTY, EntityRotation.EMPTY)
        session.world.entities.add(7, null, minecart)
        return Setup(session, renderer, minecart)
    }

    /** Clicks the track-output button of [screen], laid out at the renderer's size. */
    private fun toggle(screen: CommandMinecartScreen) {
        screen.forceSilentApply()
        val rect = EditScreenSpec.trackOutputButton(screen.width, true)
        screen.onMouseAction(Vec2f(rect.x + rect.width / 2, rect.y + rect.height / 2), MouseButtons.LEFT, MouseActions.PRESS, 1)
    }

    /** Opens a new editor on the minecart and submits it unchanged: the sent flag is the one the editor started from. */
    private fun Setup.reopenAndSubmit(): Boolean {
        CommandMinecartScreen(renderer, minecart).done()
        val packet = (session.connection as TestNetwork).take() as MinecartCommandBlockC2SP
        assertEquals(packet.entityId, 7)
        return packet.trackOutput
    }

    fun `toggling track output writes the minecart flag`() = with(setup()) {
        val screen = CommandMinecartScreen(renderer, minecart)
        toggle(screen)
        assertFalse(minecart.trackOutput)
        toggle(screen)
        assertTrue(minecart.trackOutput)
    }

    fun `reopening the editor reads the minecart flag`() = with(setup()) {
        assertTrue(reopenAndSubmit())
        toggle(CommandMinecartScreen(renderer, minecart))
        assertFalse(reopenAndSubmit())
        assertFalse(reopenAndSubmit())
        toggle(CommandMinecartScreen(renderer, minecart))
        assertTrue(reopenAndSubmit())
    }

    /** The box suggests from the command tree, without a slash. */
    fun `command box suggests from the command tree`() = with(setup()) {
        session.commandDispatcher = CommandDispatcher(CommandNode26.Root().apply {
            addChild(CommandNode26.Literal("give", executable = true))
            addChild(CommandNode26.Literal("gamemode", executable = true))
        })
        val screen = CommandMinecartScreen(renderer, minecart)
        screen.forceSilentApply()
        screen.onCharPress('g'.code)
        assertNotNull(screen.suggestionNarration())
        screen.onCharPress('x'.code)
        assertNull(screen.suggestionNarration())
    }

    /** The command box narrates with its name, the label above it. */
    fun `command box narrates its name`() = with(setup()) {
        val screen = CommandMinecartScreen(renderer, minecart)
        screen.forceSilentApply()
        val parts = mutableListOf<String>()
        val output = object : NarrationOutput {
            override val trigger get() = NarrationTriggers.KEYBOARD
            override fun tr(key: String, vararg data: Any?) = if (data.isEmpty()) key else "$key(${data.joinToString()})"
            override fun add(type: NarrationElements, vararg text: String) {
                parts += "$type ${text.joinToString()}"
            }

            override fun nest() = this
        }
        screen.narratables().first().narrate(output)
        assertEquals(parts.first(), "TITLE gui.narrate.editBox(advMode.command, )")
    }
}
