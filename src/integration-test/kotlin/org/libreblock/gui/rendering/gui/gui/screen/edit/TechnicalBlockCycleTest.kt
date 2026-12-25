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
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.commands.arguments.CommandDispatcher
import org.libreblock.commands.arguments.CommandNode26
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.entities.block.JigsawBlockEntity
import org.libreblock.data.entities.block.redstone.command.CommandBlockEditor
import org.libreblock.data.entities.block.redstone.command.CommandBlockEntity
import org.libreblock.data.entities.block.structure.StructureBlockEntity
import org.libreblock.data.entities.block.test.TestBlockBlockEntity
import org.libreblock.data.language.lang.LanguageFile
import org.libreblock.data.registries.blocks.TestBlocks
import org.libreblock.data.registries.blocks.properties.StructureBlockModes
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.narrator.NarrationCollector
import org.libreblock.gui.narrator.NarrationTriggers
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.input.slider.SliderElement
import org.libreblock.gui.rendering.gui.gui.GUIManager
import org.libreblock.gui.rendering.gui.gui.PreeditLayer
import org.libreblock.gui.rendering.gui.gui.popper.PopperManager
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.gui.widgets.InputType
import org.libreblock.gui.rendering.input.key.manager.InputManager
import org.libreblock.gui.rendering.system.window.KeyChangeTypes.PRESS
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.libreblock.protocol.packets.c2s.play.block.GenerateStructureC2SP
import org.libreblock.protocol.packets.c2s.play.block.JigsawBlockC2SP
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** The cycle buttons and levels slider of the technical block editors, checked against interpolated texts of a test language. */
@Test(groups = ["gui"])
class TechnicalBlockCycleTest {
    private val session: PlaySession = SessionTestUtil.createSession()
    private val renderer: GUIRenderer = GuiRenderTestUtil.create(session).apply {
        this::gui.forceSet(GUIManager(this))
        this::preedit.forceSet(PreeditLayer(this))
    }

    init {
        session.language = language(LANGUAGE)
    }

    private fun language(texts: Map<String, String>) = LanguageFile("test", Namespaces.MINECRAFT, texts.toMutableMap())

    private fun state(name: String) = session.registries.block[minecraft(name)]?.states?.default ?: TestBlocks.TestBlock(minecraft(name)).states.default

    @Suppress("UNCHECKED_CAST")
    private fun hold(vararg keys: KeyCodes) {
        val pressed = InputManager::class.java.getDeclaredField("pressed").apply { isAccessible = true }.get(renderer.context.input) as MutableSet<KeyCodes>
        pressed.clear()
        pressed += keys
    }

    private fun <T : EditScreen> T.open() = apply { forceSilentApply() }

    private fun EditScreen.buttons() = narratables().map { it.element }.filterIsInstance<ButtonElement>()

    /** The button showing [label]. */
    private fun EditScreen.button(label: String) = buttons().single { it.label() == label }

    private fun ButtonElement.label() = textElement.chatComponent.message

    private fun ButtonElement.press() = onMouseAction(Vec2f.EMPTY, MouseButtons.LEFT, MouseActions.PRESS, 1)

    private fun ButtonElement.wheel(amount: Float) = onScroll(Vec2f.EMPTY, Vec2f(0.0f, amount))

    /** The focused narration, every key written as `key(arguments)`. */
    private fun ButtonElement.speak(): String {
        val collector = NarrationCollector()
        collector.update(NarrationTriggers.KEYBOARD, { key, data -> key + data.joinToString(",", "(", ")") }) { narrate(it.nest(), true) }
        return collector.collect(true)
    }

    /** The title and usage of a focused cycle button named [name] showing [current] whose next value reads [next]. */
    private fun assertCycle(button: ButtonElement, name: String, current: String, next: String) {
        val spoken = button.speak()
        assertTrue(spoken.contains("gui.narrate.button(options.generic_value($name,$current))"), spoken)
        assertTrue(spoken.contains("narration.cycle_button.usage.focused($next)"), spoken)
    }

    private fun network() = session.connection as TestNetwork

    private fun drain() = generateSequence { network().take() }.toList()

    private fun structure(mode: StructureBlockModes): Pair<StructureBlockEntity, StructureBlockScreen> {
        val entity = StructureBlockEntity(session, BlockPosition(0, 0, 0), state("structure_block")).apply { this.mode = mode }
        return Pair(entity, StructureBlockScreen(renderer, entity).open())
    }

    fun `fresh data mode steps to save`() {
        val (entity, screen) = structure(StructureBlockModes.DATA)
        val mode = screen.button("Data")
        assertCycle(mode, "", "Data", "Save")
        mode.press()
        assertEquals(entity.mode, StructureBlockModes.SAVE)
        assertEquals(mode.label(), "Save")
    }

    fun `data chosen with alt steps on to load`() {
        val (entity, screen) = structure(StructureBlockModes.SAVE)
        val mode = screen.button("Save")
        hold(KeyCodes.KEY_LEFT_ALT)
        repeat(3) { mode.press() }
        assertEquals(entity.mode, StructureBlockModes.DATA)
        assertEquals(mode.label(), "Data")
        hold()
        mode.press()
        assertEquals(entity.mode, StructureBlockModes.LOAD)
        hold(KeyCodes.KEY_LEFT_SHIFT)
        mode.press()
        assertEquals(entity.mode, StructureBlockModes.SAVE)
        hold()
        mode.wheel(1.0f)
        assertEquals(entity.mode, StructureBlockModes.CORNER)
        mode.wheel(-1.0f)
        assertEquals(entity.mode, StructureBlockModes.SAVE)
        assertEquals(mode.label(), "Save")
    }

    fun `unnamed mode cycle narrates the next value of the list in force`() {
        val (_, screen) = structure(StructureBlockModes.CORNER)
        val mode = screen.button("Corner")
        assertCycle(mode, "", "Corner", "Save")
        hold(KeyCodes.KEY_LEFT_ALT)
        assertCycle(mode, "", "Corner", "Data")
        hold()
        val (_, load) = structure(StructureBlockModes.LOAD)
        val mirror = load.button("No Mirror")
        assertCycle(mirror, "", "No Mirror", "Left Right")
    }

    fun `structure toggles cycle with the wheel and narrate their name`() {
        val (entity, screen) = structure(StructureBlockModes.SAVE)
        val air = screen.buttons().single { it.speak().contains("options.generic_value(Air,") }
        assertCycle(air, "Air", "Off", "On")
        air.wheel(-1.0f)
        assertTrue(entity.showAir)
        assertEquals(air.label(), "On")
        assertCycle(air, "Air", "On", "Off")
    }

    private fun commandScreen(dispatcher: CommandDispatcher = CommandDispatcher()): CommandBlockScreen {
        session.commandDispatcher = dispatcher
        val entity = CommandBlockEntity(session, BlockPosition(0, 0, 0), state("command_block"))
        val screen = CommandBlockScreen(renderer, entity, CommandBlockEditor(session, entity)).open()
        // a resize enables the buttons
        renderer.scaledSize = renderer.scaledSize + Vec2f(10.0f, 0.0f)
        screen.forceSilentApply()
        return screen
    }

    fun `command block cycles narrate caption current and next`() {
        val screen = commandScreen()
        val mode = screen.button("Pulse")
        assertCycle(mode, "Kind", "Pulse", "Chain")
        hold(KeyCodes.KEY_LEFT_SHIFT)
        mode.press()
        hold()
        assertEquals(mode.label(), "Loop")
        assertCycle(mode, "Kind", "Loop", "Pulse")
        mode.wheel(-1.0f)
        assertEquals(mode.label(), "Pulse")
        assertCycle(screen.button("Plain"), "Condition", "Plain", "Gated")
        assertCycle(screen.button("Wired"), "Start", "Wired", "Always On")
        assertCycle(screen.button("O"), "Output", "O", "X")
        screen.button("O").press()
        assertEquals(screen.buttons().count { it.label() == "X" }, 1)
    }

    fun `open command suggestions handle keys before the focused button`() {
        val root = CommandNode26.Root().apply {
            addChild(CommandNode26.Literal("give", executable = true))
            addChild(CommandNode26.Literal("help", executable = true))
        }
        val screen = commandScreen(CommandDispatcher(root))
        val box = screen.focused!!.element as EditTextInput
        val mode = EditScreenSpec.commandModeButton(screen.width)
        screen.onMouseAction(Vec2f(mode.x + mode.width / 2, mode.y + mode.height / 2), MouseButtons.LEFT, MouseActions.PRESS, 1)
        val focused = screen.focused
        assertTrue(focused?.element === screen.button("Chain"))

        assertEquals(screen.suggestionNarration(), "1/2: give")
        assertTrue(screen.onKey(KeyCodes.KEY_DOWN, PRESS))
        assertEquals(screen.suggestionNarration(), "2/2: help")
        assertTrue(screen.onKey(KeyCodes.KEY_UP, PRESS))
        assertEquals(screen.suggestionNarration(), "1/2: give")
        screen.onKey(KeyCodes.KEY_TAB, PRESS)
        assertEquals(box.value, "give")
        screen.onKey(KeyCodes.KEY_TAB, PRESS)
        assertEquals(box.value, "help")
        hold(KeyCodes.KEY_LEFT_SHIFT)
        try {
            screen.onKey(KeyCodes.KEY_TAB, PRESS)
            assertEquals(box.value, "give")
        } finally {
            hold()
        }
        assertTrue(screen.focused === focused)
        assertTrue(screen.onKey(KeyCodes.KEY_ESCAPE, PRESS))
        assertTrue(screen.guiRenderer.gui.escapeTaken)
        screen.guiRenderer.gui.escapeTaken = false
        assertNull(screen.suggestionNarration())
        screen.onKey(KeyCodes.KEY_TAB, PRESS)
        assertTrue(screen.focused?.element === screen.button("Plain"))
        assertNull(screen.suggestionNarration())
    }

    private fun jigsaw() = JigsawScreen(renderer, JigsawBlockEntity(session, BlockPosition(0, 0, 0), state("jigsaw"))).open()

    private fun EditScreen.slider() = narratables().map { it.element }.filterIsInstance<SliderElement>().single()

    fun `jigsaw levels survive movement and resize and reach generate`() {
        val screen = jigsaw()
        assertEquals(screen.slider().textElement.chatComponent.message, "Depth 0")
        screen.slider().value = 0.5
        assertEquals(screen.slider().textElement.chatComponent.message, "Depth 10")
        screen.slider().value = 0.049
        assertEquals(screen.slider().textElement.chatComponent.message, "Depth 0")
        screen.slider().value = 0.999
        assertEquals(screen.slider().textElement.chatComponent.message, "Depth 19")

        val keep = screen.button("Keep: On")
        assertCycle(keep, "Keep", "On", "options.generic_value(Keep,Off)")
        keep.press()
        assertEquals(keep.label(), "Keep: Off")

        renderer.scaledSize = renderer.scaledSize + Vec2f(10.0f, 0.0f)
        screen.forceSilentApply()
        val slider = screen.slider()
        assertEquals(slider.value, 0.0)
        assertEquals(slider.textElement.chatComponent.message, "Depth 19")
        assertEquals(screen.button("Keep: Off").label(), "Keep: Off")

        // pressing the handle where it already is changes no value: the label and Generate keep 19
        slider.onMouseAction(Vec2f.EMPTY, MouseButtons.LEFT, MouseActions.PRESS, 1)
        slider.onMouseAction(Vec2f.EMPTY, MouseButtons.LEFT, MouseActions.RELEASE, 1)
        assertEquals(slider.textElement.chatComponent.message, "Depth 19")

        drain()
        screen.button("Generate").press()
        val sent = drain()
        assertTrue(sent[0] is JigsawBlockC2SP, sent.toString())
        val generate = sent[1] as GenerateStructureC2SP
        assertEquals(generate.levels, 19)
        assertFalse(generate.keepJigsaw)
    }

    fun `jigsaw priority boxes show their tooltip on keyboard focus`() {
        renderer::popper.forceSet(PopperManager(renderer))
        renderer::currentMousePosition.forceSet(DataObserver(Vec2f.EMPTY))
        renderer.widgetInput.setType(InputType.KEYBOARD_TAB)
        val screen = jigsaw()
        repeat(3) { screen.onKey(KeyCodes.KEY_TAB, PRESS) }
        assertTrue(renderer.popper.shown.isEmpty())
        for (box in listOf(EditScreenSpec.jigsawSelectionPriority(screen.width), EditScreenSpec.jigsawPlacementPriority(screen.width))) {
            screen.onKey(KeyCodes.KEY_TAB, PRESS)
            assertEquals(renderer.popper.shown.single().layoutOffset, Vec2f(box.x + 3, box.y + box.height + 4))
        }

        renderer.widgetInput.setType(InputType.MOUSE)
        screen.tick()
        assertTrue(renderer.popper.shown.isEmpty())
        val box = EditScreenSpec.jigsawSelectionPriority(screen.width)
        val mouse = Vec2f(box.x + 5, box.y + 5)
        screen.onMouseMove(mouse, mouse)
        assertEquals(renderer.popper.shown.single().position, mouse)
        renderer.widgetInput.setType(InputType.KEYBOARD_TAB)
        screen.onClose()
        screen.onMouseLeave()
        assertTrue(renderer.popper.shown.isEmpty())
    }

    fun `test block mode steps back with shift`() {
        val entity = TestBlockBlockEntity(session, BlockPosition(0, 0, 0), state("test_block"))
        val screen = TestBlockScreen(renderer, entity).open()
        val names = mapOf(TestBlockBlockEntity.Mode.START to "Begin", TestBlockBlockEntity.Mode.LOG to "Note", TestBlockBlockEntity.Mode.FAIL to "Lose", TestBlockBlockEntity.Mode.ACCEPT to "Win")
        val mode = screen.button(names[entity.mode]!!)
        val previous = TestBlockBlockEntity.Mode.entries[Math.floorMod(entity.mode.ordinal - 1, 4)]
        val next = TestBlockBlockEntity.Mode.entries[Math.floorMod(entity.mode.ordinal + 1, 4)]
        assertCycle(mode, "", names[entity.mode]!!, names[next]!!)
        hold(KeyCodes.KEY_LEFT_SHIFT)
        mode.press()
        hold()
        assertEquals(mode.label(), names[previous])
    }

    fun `open editors follow a language reload`() {
        val command = commandScreen()
        val jigsaw = jigsaw()
        val mode = command.button("Pulse")
        val keep = jigsaw.button("Keep: On")
        val slider = jigsaw.slider()
        try {
            session.language = language(LANGUAGE.mapValues { (_, text) -> text.uppercase().replace("%S", "%s") })
            assertEquals(mode.label(), "PULSE")
            assertCycle(mode, "KIND", "PULSE", "CHAIN")
            assertEquals(keep.label(), "KEEP: ON")
            assertCycle(keep, "KEEP", "ON", "options.generic_value(KEEP,OFF)")
            assertEquals(slider.textElement.chatComponent.message, "DEPTH 0")
            keep.wheel(1.0f)
            assertEquals(keep.label(), "KEEP: OFF")
        } finally {
            session.language = language(LANGUAGE)
        }
    }

    private companion object {
        /** Short texts of this test, not the game's. */
        val LANGUAGE = mapOf(
            "options.generic_value" to "%s: %s",
            "options.on" to "On",
            "options.off" to "Off",
            "structure_block.mode.save" to "Save",
            "structure_block.mode.load" to "Load",
            "structure_block.mode.corner" to "Corner",
            "structure_block.mode.data" to "Data",
            "structure_block.show_air" to "Air",
            "structure_block.show_boundingbox" to "Box",
            "structure_block.strict" to "Exact",
            "structure_block.include_entities" to "Mobs",
            "mirror.none" to "No Mirror",
            "mirror.left_right" to "Left Right",
            "mirror.front_back" to "Front Back",
            "advMode.mode" to "Kind",
            "advMode.mode.sequence" to "Chain",
            "advMode.mode.auto" to "Loop",
            "advMode.mode.redstone" to "Pulse",
            "advMode.type" to "Condition",
            "advMode.mode.conditional" to "Gated",
            "advMode.mode.unconditional" to "Plain",
            "advMode.triggering" to "Start",
            "advMode.mode.autoexec.bat" to "Always On",
            "advMode.mode.redstoneTriggered" to "Wired",
            "advMode.trackOutput" to "Output",
            "narration.suggestion" to "%s/%s: %s",
            "jigsaw_block.levels" to "Depth %s",
            "jigsaw_block.keep_jigsaws" to "Keep",
            "jigsaw_block.generate" to "Generate",
            "jigsaw_block.joint_label" to "Joint",
            "jigsaw_block.joint.rollable" to "Roll",
            "jigsaw_block.joint.aligned" to "Fixed",
            "test_block.mode.start" to "Begin",
            "test_block.mode.log" to "Note",
            "test_block.mode.fail" to "Lose",
            "test_block.mode.accept" to "Win",
        )
    }
}
