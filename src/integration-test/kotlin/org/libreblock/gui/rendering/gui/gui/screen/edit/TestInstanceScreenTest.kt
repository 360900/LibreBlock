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

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.entities.block.sign.SignBlockEntity
import org.libreblock.data.entities.block.sign.SignSides
import org.libreblock.data.entities.block.structure.StructureBlockEntity
import org.libreblock.data.entities.block.test.TestBlockBlockEntity
import org.libreblock.data.entities.block.test.TestInstanceBlockBlockEntity
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.language.lang.LanguageFile
import org.libreblock.data.registries.blocks.TestBlocks
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.TextComponent
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.narrator.NarratableEntry
import org.libreblock.gui.narrator.NarrationCollector
import org.libreblock.gui.narrator.NarrationTriggers
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.gui.GUIManager
import org.libreblock.gui.rendering.gui.gui.PreeditLayer
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.gui.test.RecordingGuiConsumer
import org.libreblock.gui.rendering.gui.test.ScreenSpriteTestUtil
import org.libreblock.gui.rendering.gui.widgets.InputType
import org.libreblock.gui.rendering.gui.widgets.ScrollArea
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.libreblock.protocol.packets.c2s.play.block.TestInstanceBlockActionC2SP
import org.libreblock.test.IT
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["gui"])
class TestInstanceScreenTest {

    private fun screen(renderer: GUIRenderer = GuiRenderTestUtil.create(), session: PlaySession = SessionTestUtil.createSession(), test: String? = null): TestInstanceScreen {
        renderer.context.session = session
        renderer::gui.forceSet(GUIManager(renderer))
        renderer::preedit.forceSet(PreeditLayer(renderer))
        val state = session.registries.block[minecraft("test_instance_block")]?.states?.default ?: TestBlocks.TestBlock(minecraft("test_instance_block")).states.default
        return TestInstanceScreen(renderer, TestInstanceBlockBlockEntity(session, BlockPosition(0, 0, 0), state).also { it.test = test }).apply { forceSilentApply() }
    }

    private fun speak(entry: NarratableEntry): String {
        val collector = NarrationCollector()
        collector.update(NarrationTriggers.KEYBOARD) { entry.narrate(it.nest()) }
        return collector.collect(true)
    }

    fun `editor screens narrate their titles`() {
        val instance = screen()
        val renderer = instance.guiRenderer
        val session = renderer.context.requireSession()
        fun state(name: String) = session.registries.block[minecraft(name)]?.states?.default ?: TestBlocks.TestBlock(minecraft(name)).states.default
        fun sign(name: String) = SignEditScreen(renderer, BlockPosition(0, 0, 0), SignSides.FRONT, SignBlockEntity(session, BlockPosition(0, 0, 0), IT.REGISTRIES.block["minecraft:$name"]!!.states.default))
        val screens = mapOf(
            instance to "block.minecraft.test_instance_block",
            StructureBlockScreen(renderer, StructureBlockEntity(session, BlockPosition(0, 0, 0), state("structure_block"))) to "block.minecraft.structure_block",
            TestBlockScreen(renderer, TestBlockBlockEntity(session, BlockPosition(0, 0, 0), state("test_block"))) to "block.minecraft.test_block",
            sign("oak_sign") to "sign.edit",
            sign("oak_hanging_sign") to "hanging_sign.edit",
            BookEditScreen(renderer, Hands.MAIN, listOf("")).signing to "book.sign.title",
        )
        for ((screen, key) in screens) {
            assertTrue(screen.narrationTitle.isNotEmpty(), key)
            assertEquals(screen.narrationTitle, screen.translate(key).plain)
        }
    }

    /** The status panel is the second of 12 candidates; its title is the current status text, cleared on resize. */
    fun `status panel is a narrated candidate`() {
        val renderer = GuiRenderTestUtil.create()
        val screen = screen(renderer)
        val entries = screen.narratables()
        assertEquals(entries.size, 12)
        val panel = entries[1]
        assertEquals(speak(panel), "")
        screen.status(TextComponent("S"), null)
        assertEquals(speak(panel), "S")
        screen.entity.errorMessage = TextComponent("E")
        screen.status(TextComponent("S"), null)
        assertEquals(speak(panel), screen.translate("test_instance.description.failed", "E").message + "\n\nS")
        (entries[0].element as EditTextInput).replace("Bad Id")
        assertEquals(speak(panel), screen.translate("test_instance.description.invalid_id").message)
        renderer.scaledSize = renderer.scaledSize + Vec2f(10.0f, 0.0f)
        screen.forceSilentApply()
        assertEquals(speak(screen.narratables()[1]), "")
    }

    /** The bordered test id box follows the cursor past its inner width */
    fun `a long test id scrolls its view`() {
        val screen = screen()
        val id = screen.narratables()[0].element as EditTextInput
        id.replace("m".repeat(100))
        assertTrue(id.viewStart > 0)
    }

    /** A prefilled test id longer than the box is laid out in its inner width before the first frame, so that frame draws it inside the box */
    fun `a prefilled long test id is drawn inside its box on the first frame`() {
        val screen = screen(test = "m".repeat(100))
        val left = EditScreenSpec.testLeft(screen.width)
        val chars = RecordingGuiConsumer().also { screen.forceRender(Vec2f.EMPTY, it, null) }.chars.filter { it.start.y >= 40.0f && it.end.y <= 60.0f }
        assertTrue(chars.isNotEmpty())
        assertTrue(chars.all { it.start.x >= left + 4.0f && it.end.x <= left + EditScreenSpec.TEST_WIDTH - 4.0f + 1.0f }, chars.toString())
    }

    /** The status panel scrolls by pixels and clips its lines to the box, so a half step shows 8 partly visible lines. */
    fun `status panel scrolls by pixels and clips its lines`() {
        val screen = screen()
        screen.status(TextComponent((1..20).joinToString("\n") { "H" }), null)
        val left = EditScreenSpec.testLeft(screen.width)
        assertTrue(screen.onScroll(Vec2f(left + 10, 80), Vec2f(0.0f, -0.5f)))

        val consumer = RecordingGuiConsumer()
        screen.forceRender(Vec2f.EMPTY, consumer, null)
        val chars = consumer.chars.map { it.start.y to it.end.y }.filter { it.first >= 60.0f && it.first < 145.0f }
        assertTrue(chars.all { it.first >= 71.0f && it.second <= 141.0f }, chars.toString())
        assertEquals(chars.map { ((it.first - 69.5f) / 9.0f).toInt() }.distinct().size, 8, chars.toString())
    }

    private fun click(screen: TestInstanceScreen, position: Vec2f) {
        screen.onMouseAction(position, MouseButtons.LEFT, MouseActions.PRESS, 1)
        screen.onMouseAction(position, MouseButtons.LEFT, MouseActions.RELEASE, 1)
    }

    /** Twenty status lines, line i holding i + 1 letters, so each drawn row tells which line it is. */
    private fun TestInstanceScreen.staircase() = status(TextComponent((1..20).joinToString("\n") { "H".repeat(it) }), null)

    /**
     * The scroll amount as drawn: line i has its top at 74 + 9i − scroll. Rows are the whole (unclipped, 8 high) glyphs drawn
     * inside the box, grouped by top; a shadow row lies one lower and gives one less, so the largest value is the scroll.
     */
    private fun assertScroll(screen: TestInstanceScreen, expected: Float) {
        val consumer = RecordingGuiConsumer()
        screen.forceRender(Vec2f.EMPTY, consumer, null)
        val left = EditScreenSpec.testLeft(screen.width)
        val rows = consumer.chars.filter { it.start.x >= left && it.end.x <= left + EditScreenSpec.TEST_WIDTH && it.start.y >= 70.0f && it.end.y <= 142.0f && it.end.y - it.start.y == 8.0f }.groupBy { it.start.y }
        assertTrue(rows.isNotEmpty(), consumer.chars.toString())
        assertEquals(rows.maxOf { (top, chars) -> 74.0f + 9.0f * (chars.size - 1) - top }, expected, rows.entries.joinToString("\n") { (top, chars) -> "$top: ${chars.size} $chars" })
    }

    /** A click focuses the status panel; the wheel over it still scrolls by 9 pixels a step. */
    fun `focused status panel still takes the wheel`() {
        val screen = screen()
        screen.staircase()
        assertScroll(screen, 0.0f)
        val position = Vec2f(EditScreenSpec.testLeft(screen.width) + 10, 80)
        click(screen, position)
        assertEquals(screen.focused?.element, screen.narratables()[1].element)
        screen.onScroll(position, Vec2f(0.0f, -1.0f))
        assertScroll(screen, 9.0f)
        screen.onScroll(position, Vec2f(0.0f, -2.0f))
        assertScroll(screen, 27.0f)
        screen.onScroll(position, Vec2f(0.0f, 3.0f))
        assertScroll(screen, 0.0f)
    }

    /** Pressing the scroll bar right of the box focuses the panel and drags: 188 content, 72 high, handle 32, so 10 pixels move 29. */
    fun `status panel drags its scroll bar`() {
        val screen = screen()
        screen.staircase()
        val bar = EditScreenSpec.testLeft(screen.width) + EditScreenSpec.TEST_WIDTH + ScrollArea.BAR_WIDTH / 2
        screen.onMouseAction(Vec2f(bar, 75), MouseButtons.LEFT, MouseActions.PRESS, 1)
        screen.onMouseMove(Vec2f(bar, 85), Vec2f(bar, 85))
        assertScroll(screen, 29.0f)
        assertEquals(screen.focused?.element, screen.narratables()[1].element)
        screen.onMouseMove(Vec2f(bar + 40, 1000), Vec2f(bar + 40, 1000))
        assertScroll(screen, 116.0f)
        screen.onMouseAction(Vec2f(bar + 40, 1000), MouseButtons.LEFT, MouseActions.RELEASE, 1)
        screen.onMouseMove(Vec2f(bar, 70), Vec2f(bar, 70))
        assertScroll(screen, 116.0f)
    }

    /** The text field sprite drawn as the status box, (left, 70) to (left + 316, 142): the only one that belongs to none of the text fields. */
    private fun statusSprite(screen: TestInstanceScreen): String? {
        val recording = RecordingGuiConsumer()
        screen.forceRender(Vec2f.EMPTY, recording, null)
        val left = EditScreenSpec.testLeft(screen.width).toFloat()
        @Suppress("UNCHECKED_CAST")
        val widgets = EditScreen::class.java.getDeclaredField("widgets").apply { isAccessible = true }.get(screen) as List<EditScreen.Widget>
        val fields = widgets.filter { it.element is EditTextInput }.map { it.rect }
        assertEquals(fields.size, 4)
        val box = ScreenSpriteTestUtil.drawn(screen.guiRenderer, recording, FIELD, HIGHLIGHTED).filter { (_, quad) -> fields.none { quad.start.x >= it.x && quad.start.y >= it.y && quad.end.x <= it.x + it.width && quad.end.y <= it.y + it.height } }
        assertTrue(box.isNotEmpty(), recording.quads.toString())
        assertEquals(Vec2f(box.minOf { it.second.start.x }, box.minOf { it.second.start.y }), Vec2f(left, 70.0f), box.toString())
        assertEquals(Vec2f(box.maxOf { it.second.end.x }, box.maxOf { it.second.end.y }), Vec2f(left + EditScreenSpec.TEST_WIDTH, 142.0f), box.toString())
        return box.map { it.first }.distinct().single()
    }

    /** The status panel is a text area: highlighted sprite while hovered in mouse mode or focused in a keyboard mode, never in mode none. */
    fun `status panel highlights like a text area`() {
        val session = SessionTestUtil.createSession()
        val renderer = GuiRenderTestUtil.create(session, Vec2f(1920.0f, 1080.0f))
        ScreenSpriteTestUtil.load(session, renderer, FIELD, HIGHLIGHTED)
        val screen = screen(renderer, session)
        val left = EditScreenSpec.testLeft(screen.width)
        val inside = Vec2f(left + 10, 80)
        val away = Vec2f(left + 10, 20)

        renderer.widgetInput.setType(InputType.MOUSE)
        assertEquals(statusSprite(screen), FIELD)
        screen.onMouseMove(inside, inside)
        assertEquals(statusSprite(screen), HIGHLIGHTED)
        screen.onMouseMove(Vec2f(left + EditScreenSpec.TEST_WIDTH + 3, 80), Vec2f(left + EditScreenSpec.TEST_WIDTH + 3, 80))
        assertEquals(statusSprite(screen), FIELD)
        screen.onMouseMove(inside, inside)
        renderer.widgetInput.setType(InputType.NONE)
        assertEquals(statusSprite(screen), FIELD)

        renderer.widgetInput.setType(InputType.MOUSE)
        click(screen, inside)
        screen.onMouseMove(away, away)
        assertEquals(screen.focused?.element, screen.narratables()[1].element)
        assertEquals(statusSprite(screen), FIELD)
        renderer.widgetInput.setType(InputType.KEYBOARD_TAB)
        assertEquals(statusSprite(screen), HIGHLIGHTED)
        screen.focus(null)
        assertEquals(statusSprite(screen), FIELD)
    }

    private fun TestInstanceScreen.buttons() = narratables().map { it.element }.filterIsInstance<ButtonElement>()

    private fun TestInstanceScreen.button(label: String) = buttons().single { it.textElement.chatComponent.message == label }

    private fun ButtonElement.press() = onMouseAction(Vec2f.EMPTY, MouseButtons.LEFT, MouseActions.PRESS, 1)

    /** Rotation cycles 0, 90, 180, 270 and back; Save is active only at 0 with a valid id; both cycles reach the sent action. */
    fun `rotation and entities cycles drive save and the sent action`() {
        val session = SessionTestUtil.createSession()
        session.language = LanguageFile("test", Namespaces.MINECRAFT, mutableMapOf("options.on" to "On", "options.off" to "Off", "test_instance.action.save" to "Store", "test_instance.action.run" to "Go"))
        val renderer = GuiRenderTestUtil.create(session)
        val screen = screen(renderer, session)
        val network = session.connection as TestNetwork
        val save = screen.buttons().single { it.textElement.chatComponent.message == "Store" }
        val rotation = screen.button("0")
        val entities = screen.button("On")
        assertFalse(save.disabled)

        rotation.press()
        assertEquals(rotation.textElement.chatComponent.message, "90")
        assertTrue(save.disabled)
        repeat(2) { rotation.press() }
        assertEquals(rotation.textElement.chatComponent.message, "270")
        rotation.onScroll(Vec2f.EMPTY, Vec2f(0.0f, -1.0f))
        assertEquals(rotation.textElement.chatComponent.message, "0")
        assertFalse(save.disabled)
        rotation.onScroll(Vec2f.EMPTY, Vec2f(0.0f, 1.0f))
        assertEquals(rotation.textElement.chatComponent.message, "270")
        assertTrue(save.disabled)

        entities.press()
        assertEquals(entities.textElement.chatComponent.message, "Off")
        generateSequence { network.take() }.count()
        screen.buttons().single { it.textElement.chatComponent.message == "Go" }.press()
        val sent = network.take() as TestInstanceBlockActionC2SP
        assertEquals(sent.rotation, 3)
        assertTrue(sent.ignoreEntities)

        val fresh = screen(renderer, session)
        val freshSave = fresh.buttons().single { it.textElement.chatComponent.message == "Store" }
        assertFalse(freshSave.disabled)
        (fresh.narratables()[0].element as EditTextInput).replace("Bad Id")
        assertTrue(freshSave.disabled)
        (fresh.narratables()[0].element as EditTextInput).replace("a:b")
        assertFalse(freshSave.disabled)
    }

    fun `cycle buttons keep the status the server sent for an invalid id`() {
        val session = SessionTestUtil.createSession()
        val screen = screen(GuiRenderTestUtil.create(session), session)
        val entries = screen.narratables()
        (entries[0].element as EditTextInput).replace("Bad Id")
        assertEquals(speak(entries[1]), screen.translate("test_instance.description.invalid_id").message)
        screen.status(TextComponent("S"), null)
        for (button in screen.buttons().filterIsInstance<EditCycleButton<*>>()) {
            button.press()
            assertEquals(speak(entries[1]), "S")
        }
    }

    private companion object {
        const val FIELD = "widget/text_field"
        const val HIGHLIGHTED = "widget/text_field_highlighted"
    }
}
