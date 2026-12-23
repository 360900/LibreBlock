/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 */

package org.libreblock.gui.rendering.gui.gui.screen.edit

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.concurrent.queue.Queue
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.commands.arguments.CommandDispatcher
import org.libreblock.commands.arguments.CommandNode26
import org.libreblock.commands.arguments.CustomSuggestionSpec
import org.libreblock.commands.arguments.ServerSuggestionManager
import org.libreblock.commands.arguments.SuggestionItem
import org.libreblock.commands.arguments.WordArgumentType
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.entities.block.redstone.command.CommandBlockEditor
import org.libreblock.data.entities.block.redstone.command.CommandBlockEntity
import org.libreblock.data.registries.blocks.TestBlocks
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.GUIManager
import org.libreblock.gui.rendering.gui.gui.PreeditLayer
import org.libreblock.gui.rendering.gui.gui.elements.input.TextInputElement
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.gui.test.RecordingGuiConsumer
import org.libreblock.gui.rendering.input.key.manager.InputManager
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** Server suggestion replies reaching the command block editor while it shows the text they were asked for, or another one. */
@Test(groups = ["gui"])
class CommandBlockSuggestionReplyTest {
    private val session: PlaySession = SessionTestUtil.createSession().apply { this::serverSuggestions.forceSet(ServerSuggestionManager { _, _ -> }) }
    private val renderer: GUIRenderer = GuiRenderTestUtil.create(session).apply {
        this::gui.forceSet(GUIManager(this))
        this::preedit.forceSet(PreeditLayer(this))
        context::queue.forceSet(Queue())
    }

    private fun screen(vararg locals: String): CommandBlockScreen {
        session.commandDispatcher = CommandDispatcher(CommandNode26.Root().apply {
            addChild(CommandNode26.Literal("give").apply {
                for (local in locals) addChild(CommandNode26.Literal(local, executable = true))
                addChild(CommandNode26.Argument("who", WordArgumentType, executable = true, customSuggestion = CustomSuggestionSpec.AskServer))
            })
        })
        val state = session.registries.block[minecraft("command_block")]?.states?.default ?: TestBlocks.TestBlock(minecraft("command_block")).states.default
        val entity = CommandBlockEntity(session, BlockPosition(0, 0, 0), state)
        return CommandBlockScreen(renderer, entity, CommandBlockEditor(session, entity)).apply { forceSilentApply() }
    }

    private fun AbstractCommandScreen.field(name: String) = AbstractCommandScreen::class.java.getDeclaredField(name).apply { isAccessible = true }.get(this)

    @Suppress("UNCHECKED_CAST")
    private fun AbstractCommandScreen.shown() = (field("suggestions") as List<SuggestionItem>).map { it.text }

    private fun AbstractCommandScreen.text() = (field("command") as TextInputElement).value

    private fun AbstractCommandScreen.type(text: String) {
        for (char in text) onCharPress(char.code)
    }

    private fun pending(): Int = session.serverSuggestions.currentId.also { assertTrue(it >= 0) }

    fun `a reply arriving while Tab cycles leaves the cycle alone`() {
        val screen = screen("all", "alpha")
        screen.type("give ")
        val pending = pending()
        assertEquals(screen.shown(), listOf("all", "alpha"))

        screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS)
        assertEquals(screen.text(), "give all")
        assertTrue(session.serverSuggestions.onResponse(pending, 5, 0, listOf(SuggestionItem(5, 5, "Bob"))))
        renderer.context.queue.work()
        assertEquals(screen.shown(), listOf("all", "alpha"))

        screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS)
        assertEquals(screen.text(), "give alpha")
    }

    fun `a reply with only server suggestions fills the list`() {
        val screen = screen()
        screen.type("give ")
        val pending = pending()
        assertEquals(screen.shown(), emptyList<String>())

        assertTrue(session.serverSuggestions.onResponse(pending, 5, 0, listOf(SuggestionItem(5, 5, "Bob"))))
        assertEquals(screen.shown(), emptyList<String>())
        renderer.context.queue.work()
        assertEquals(screen.shown(), listOf("Bob"))
        assertEquals(screen.text(), "give ")
    }

    private fun hold(vararg keys: KeyCodes) {
        @Suppress("UNCHECKED_CAST")
        val pressed = InputManager::class.java.getDeclaredField("pressed").apply { isAccessible = true }.get(renderer.context.input) as MutableSet<KeyCodes>
        pressed.clear()
        pressed += keys
    }

    fun `the first Shift Tab inserts the selected suggestion and the next one the previous`() {
        val screen = screen("all", "alpha", "amber")
        screen.type("give ")
        hold(KeyCodes.KEY_LEFT_SHIFT)
        screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS)
        assertEquals(screen.text(), "give all")
        screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS)
        assertEquals(screen.text(), "give amber")
    }

    fun `a clicked suggestion is inserted and Tab goes on from it`() {
        val screen = screen("all", "alpha", "amber")
        screen.type("give ")
        val position = Vec2f(EditScreenSpec.commandBox(screen.width).x + screen.textWidth("give ") + 2, 71 + EditScreenSpec.SUGGESTION_HEIGHT + 2)
        screen.onMouseAction(position, MouseButtons.LEFT, MouseActions.PRESS, 1)
        assertEquals(screen.text(), "give alpha")
        assertEquals(screen.shown(), listOf("all", "alpha", "amber"))
        screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS)
        assertEquals(screen.text(), "give amber")
    }

    /** Whether text is drawn in the first usage line. */
    private fun AbstractCommandScreen.drawsUsage() = RecordingGuiConsumer().also { forceRender(Vec2f.EMPTY, it, null) }.chars.any { it.start.y >= 72.0f && it.end.y <= 84.0f }

    fun `usage hints are drawn only when there is nothing to suggest`() {
        fun reply(vararg names: String) {
            assertTrue(session.serverSuggestions.onResponse(pending(), 5, 0, names.map { SuggestionItem(5, 5, it) }))
            renderer.context.queue.work()
        }
        val hidden = screen()
        hidden.type("give ")
        reply("Bob")
        assertEquals(hidden.shown(), listOf("Bob"))
        hidden.onKey(KeyCodes.KEY_ESCAPE, KeyChangeTypes.PRESS)
        assertEquals(hidden.shown(), emptyList<String>())
        assertFalse(hidden.drawsUsage())

        val empty = screen()
        empty.type("give ")
        reply()
        assertTrue(empty.drawsUsage())
    }
}
