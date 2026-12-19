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
import org.libreblock.commands.arguments.CustomSuggestionSpec
import org.libreblock.commands.arguments.ServerSuggestionManager
import org.libreblock.commands.arguments.WordArgumentType
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.vehicle.CommandBlockMinecart
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.narrator.NarrationElements
import org.libreblock.gui.narrator.NarrationOutput
import org.libreblock.gui.narrator.NarrationTriggers
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.GUIManager
import org.libreblock.gui.rendering.gui.gui.PreeditLayer
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.libreblock.protocol.packets.c2s.play.block.MinecartCommandBlockC2SP
import org.libreblock.protocol.packets.c2s.play.chat.CommandSuggestionsC2SP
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

    private data class Quad(val x0: Float, val y0: Float, val x1: Float, val y1: Float, val argb: Int)

    private class Recorder : GuiVertexConsumer {
        val quads = mutableListOf<Quad>()
        val chars = mutableListOf<Quad>()

        override fun addQuad(positions: FloatArray, uv: PackedUVArray, texture: ShaderTexture, tint: RGBAColor, options: GUIVertexOptions?, glintUV: FloatArray?) = Unit
        override fun addQuad(startX: Float, startY: Float, endX: Float, endY: Float, texture: ShaderTexture, uvStartX: Float, uvStartY: Float, uvEndX: Float, uvEndY: Float, tint: RGBAColor, options: GUIVertexOptions?) {
            quads += Quad(startX, startY, endX, endY, tint.argb)
        }

        override fun addQuad(start: Vec2f, end: Vec2f, tint: RGBAColor, options: GUIVertexOptions?) {
            quads += Quad(start.x, start.y, end.x, end.y, tint.argb)
        }

        override fun addChar(start: Vec2f, end: Vec2f, texture: ShaderTexture, uvStart: Vec2f, uvEnd: Vec2f, topShift: Float, bottomShift: Float, tint: RGBAColor, options: GUIVertexOptions?) {
            chars += Quad(start.x, start.y, end.x, end.y, tint.argb)
        }
    }

    private fun Setup.render(tree: CommandNode26.Root, typed: String): Pair<CommandMinecartScreen, Recorder> {
        session.commandDispatcher = CommandDispatcher(tree)
        val screen = CommandMinecartScreen(renderer, minecart)
        screen.forceSilentApply()
        for (char in typed) screen.onCharPress(char.code)
        screen.forceSilentApply()
        return Pair(screen, Recorder().also { screen.forceRender(Vec2f.EMPTY, it, null) })
    }

    private fun literals(count: Int) = CommandNode26.Root().apply { for (i in 0 until count) addChild(CommandNode26.Literal("b" + ('b' + i), executable = true)) }

    /** With nothing to suggest the parse error draws as a usage line under the box, in the command block fill. */
    fun `parse errors draw as usage lines`() = with(setup()) {
        val (screen, recorder) = render(CommandNode26.Root(), "x")
        val left = screen.width / 2 - 151.0f
        assertTrue(recorder.quads.any { it.x0 == left && it.y0 == 72.0f && it.y1 == 84.0f && it.argb == 0x80000000.toInt() }, recorder.quads.toString())
    }

    /** The command box colours arguments like chat does. */
    fun `command box text is highlighted`() = with(setup()) {
        val tree = CommandNode26.Root().apply { addChild(CommandNode26.Literal("give").addChild(CommandNode26.Argument("target", WordArgumentType, executable = true))) }
        val (_, recorder) = render(tree, "give bcd")
        assertTrue(recorder.chars.any { it.argb == 0xFF55FFFF.toInt() })
    }

    /** The selected row is 0xFFFFFF00, the others 0xFFAAAAAA; with rows hidden below, both strips are drawn and only the bottom one is dotted. */
    fun `suggestion list rows and hidden row strips`() = with(setup()) {
        val (screen, recorder) = render(literals(9), "")
        assertTrue(recorder.chars.any { it.argb == 0xFFFFFF00.toInt() })
        assertTrue(recorder.chars.any { it.argb == 0xFFAAAAAA.toInt() })
        assertFalse(recorder.chars.any { it.argb == 0xFFFFFF55.toInt() })
        val left = screen.width / 2 - 150.0f
        assertTrue(recorder.quads.any { it.y0 == 155.0f && it.y1 == 156.0f && it.argb == 0x80000000.toInt() })
        assertTrue(recorder.quads.any { it.x0 == left && it.y0 == 155.0f && it.x1 == left + 1 && it.argb == -1 })
        assertTrue(recorder.quads.any { it.y0 == 70.0f && it.y1 == 71.0f && it.argb == 0x80000000.toInt() })
        assertFalse(recorder.quads.any { it.y0 == 70.0f && it.y1 == 71.0f && it.x1 - it.x0 == 1.0f && it.argb == -1 })
    }

    /** The rest of the selected suggestion is previewed in gray after the cursor. */
    fun `selected suggestion is previewed after the cursor`() = with(setup()) {
        val (_, recorder) = render(literals(2), "b")
        assertTrue(recorder.chars.any { it.argb == 0xFF808080.toInt() })
    }

    /** A command wider than the box scrolls the view to the cursor, and the preview is drawn at the cursor in that view, inside the box. */
    fun `preview follows the scrolled view of a long command`() = with(setup()) {
        val long = "v".repeat(60)
        val tree = CommandNode26.Root().apply { addChild(CommandNode26.Literal(long).addChild(CommandNode26.Literal("bcd", executable = true))) }
        val typed = "$long b"
        val (screen, recorder) = render(tree, typed)
        val box = screen.narratables().first().element as EditTextInput
        assertTrue(box.viewStart > 0, "the view did not scroll")
        val preview = recorder.chars.filter { it.argb == 0xFF808080.toInt() }
        assertEquals(preview.size, 2, recorder.chars.toString())
        val textLeft = screen.width / 2 - 150.0f + 4.0f
        val start = preview.minOf { it.x0 }
        assertEquals(start, textLeft + box.screenX(typed.length))
        assertTrue(start < textLeft + 292.0f, "preview at $start, the text area ends at ${textLeft + 292.0f}")
    }

    /** Each typed character asks the server once for the whole text, also while no list is shown. */
    fun `typing asks the server once per edit`() = with(setup()) {
        val profile = renderer.context.environment.profiles.gui.chat
        profile.autoSuggestions = false
        try {
            session.commandDispatcher = CommandDispatcher(CommandNode26.Root().apply { addChild(CommandNode26.Argument("target", WordArgumentType, executable = true, customSuggestion = CustomSuggestionSpec.AskServer)) })
            val network = session.connection as TestNetwork
            session::serverSuggestions.forceSet(ServerSuggestionManager { id, input -> network.send(CommandSuggestionsC2SP(id, input)) })
            val screen = CommandMinecartScreen(renderer, minecart)
            screen.forceSilentApply()
            generateSequence { network.take() }.count()
            for (char in "abc") screen.onCharPress(char.code)
            screen.forceSilentApply()
            val requests = generateSequence { network.take() }.filterIsInstance<CommandSuggestionsC2SP>().map { it.text }.toList()
            assertEquals(requests, listOf("a", "ab", "abc"))
        } finally {
            profile.autoSuggestions = true
        }
    }
}
