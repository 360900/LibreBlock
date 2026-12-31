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
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.commands.arguments.CommandDispatcher
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.block.JigsawBlockEntity
import org.libreblock.data.entities.block.redstone.command.CommandBlockEditor
import org.libreblock.data.entities.block.redstone.command.CommandBlockEntity
import org.libreblock.data.entities.block.structure.StructureBlockEntity
import org.libreblock.data.entities.block.test.TestInstanceBlockBlockEntity
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.vehicle.CommandBlockMinecart
import org.libreblock.data.registries.blocks.TestBlocks
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.properties.StructureBlockModes
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.input.button.AbstractButtonElement
import org.libreblock.gui.rendering.gui.elements.input.slider.SliderElement
import org.libreblock.gui.rendering.gui.gui.GUIManager
import org.libreblock.gui.rendering.gui.gui.PreeditLayer
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.input.key.manager.InputManager
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.libreblock.protocol.packets.c2s.play.block.StructureBlockC2SP
import org.libreblock.protocol.packets.c2s.play.block.TestInstanceBlockActionC2SP
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["gui"])
class BlockEditorTabOrderTest {
    private val session: PlaySession = SessionTestUtil.createSession().apply { commandDispatcher = CommandDispatcher() }
    private val renderer: GUIRenderer = GuiRenderTestUtil.create(session, Vec2f(400.0f, 300.0f)).apply {
        this::gui.forceSet(GUIManager(this))
        this::preedit.forceSet(PreeditLayer(this))
    }

    private fun state(name: String) = session.registries.block[minecraft(name)]?.states?.default ?: TestBlocks.TestBlock(minecraft(name)).states.default

    private fun <T : EditScreen> T.open() = apply { forceSilentApply() }

    private fun EditScreen.resize() {
        renderer.scaledSize += Vec2f(10.0f, 0.0f)
        forceSilentApply()
    }

    @Suppress("UNCHECKED_CAST")
    private fun shift(down: Boolean) {
        val pressed = InputManager::class.java.getDeclaredField("pressed").apply { isAccessible = true }.get(renderer.context.input) as MutableSet<KeyCodes>
        if (down) pressed += KeyCodes.KEY_LEFT_SHIFT else pressed -= KeyCodes.KEY_LEFT_SHIFT
    }

    private fun EditScreen.press(key: KeyCodes) = onKey(key, KeyChangeTypes.PRESS)

    private fun EditScreen.tab(back: Boolean = false): String? {
        shift(back)
        press(KeyCodes.KEY_TAB)
        shift(false)
        return stop
    }

    private val EditScreen.stop get() = focused?.element?.let { name(it) }

    /** The last part of a widget's name or label key. */
    private fun name(element: Element): String = when (element) {
        is EditTextInput -> EditTextInput::class.java.getDeclaredField("narration").apply { isAccessible = true }.get(element) as String
        is SliderElement -> "levels"
        is AbstractButtonElement -> element.cycle?.invoke()?.name?.takeIf { it.isNotEmpty() } ?: element.textElement.chatComponent.message
        else -> element.toString()
    }.substringAfterLast(':').substringAfterLast('.')

    /** Every stop once, from the focused one on; Shift+Tab gives the same ring backwards. */
    private fun EditScreen.ring(): List<String?> {
        val first = focused
        val ring = mutableListOf(stop)
        while (true) {
            val next = tab()
            if (focused === first) break
            ring += next
            assertTrue(ring.size < 50, ring.toString())
        }
        assertEquals(List(ring.size) { tab(back = true) }, ring.drop(1).reversed() + ring[0])
        return ring
    }

    private fun assertRing(screen: EditScreen, order: String) {
        val expected = order.split(' ')
        val ring = screen.ring()
        val start = ring.indexOf(expected[0])
        assertEquals(ring.drop(start) + ring.take(start), expected)
    }

    private fun structure(mode: StructureBlockModes) = StructureBlockScreen(renderer, StructureBlockEntity(session, BlockPosition(0, 0, 0), state("structure_block")).apply { this.mode = mode }).open()

    fun `structure block orders`() {
        assertRing(structure(StructureBlockModes.SAVE), "done cancel save save detect_size include_entities show_air structure_name x y z x y z")
        assertRing(structure(StructureBlockModes.LOAD), "done cancel load load include_entities strict none show_boundingbox 90 180 270 structure_name x y z integrity seed")
        assertRing(structure(StructureBlockModes.CORNER), "done cancel corner structure_name")
        val data = structure(StructureBlockModes.DATA)
        assertNull(data.focused)
        data.tab()
        assertRing(data, "done cancel data custom_data")
    }

    fun `structure block first focus`() {
        val screen = structure(StructureBlockModes.SAVE)
        assertEquals(screen.stop, "structure_name")
        assertEquals(listOf(screen.tab(), screen.tab()), listOf("x", "y"))
        screen.resize()
        assertEquals(screen.stop, "structure_name")
        assertEquals(screen.tab(back = true), "show_air")
        assertEquals(structure(StructureBlockModes.DATA).tab(), "done")
    }

    private fun inits() = generateSequence { (session.connection as TestNetwork).take() }.count { it is TestInstanceBlockActionC2SP }

    fun `a finished reload lays the open editor out again`() {
        val entity = TestInstanceBlockBlockEntity(session, BlockPosition(0, 0, 0), state("test_instance_block")).apply { test = "minecraft:first" }
        val screen = TestInstanceScreen(renderer, entity)
        renderer.gui.push(screen)
        val box = { screen.narratables().map { it.element }.filterIsInstance<EditTextInput>().first() }
        box().replace("minecraft:typed")
        inits()

        renderer.gui.onScreenChange() // as when the reload overlay starts to fade out
        assertEquals(box().value, "minecraft:first")
        assertEquals(inits(), 1)

        renderer.scaledSize += Vec2f(10.0f, 0.0f)
        renderer.gui.onScreenChange()
        assertEquals(inits(), 1)
    }

    fun `a pressed rotation button keeps the focus`() {
        val screen = structure(StructureBlockModes.LOAD)
        repeat(3) { screen.tab(back = true) }
        assertEquals(screen.stop, "90")
        screen.press(KeyCodes.KEY_SPACE)
        assertEquals(screen.entity.rotation.ordinal, 1)
        assertEquals(screen.stop, "90")
        screen.press(KeyCodes.KEY_SPACE)
        assertEquals(screen.entity.rotation.ordinal, 1)
        assertEquals(screen.tab(), "180")
        screen.press(KeyCodes.KEY_SPACE)
        assertEquals(screen.tab(back = true), "90")

        screen.press(KeyCodes.KEY_SPACE)
        val network = session.connection as TestNetwork
        while (network.take() != null) Unit
        screen.press(KeyCodes.KEY_ENTER)
        assertEquals((network.take() as StructureBlockC2SP).action, StructureBlockC2SP.StructureBlockActions.UPDATE)
    }

    fun `a clicked rotation button keeps the focus`() {
        val screen = structure(StructureBlockModes.LOAD)
        screen.onMouseAction(Vec2f(EditScreenSpec.structureRotationX(screen.width, 1) + 5.0f, 190.0f), MouseButtons.LEFT, MouseActions.PRESS, 1)
        assertEquals(screen.stop, "90")
        assertEquals(screen.tab(), "180")
    }

    fun `jigsaw order`() {
        val screen = JigsawScreen(renderer, JigsawBlockEntity(session, BlockPosition(0, 0, 0), state("jigsaw"))).open()
        assertEquals(screen.stop, "pool")
        assertRing(screen, "pool name target final_state selection_priority placement_priority levels keep_jigsaws generate done cancel")
        while (screen.stop != "placement_priority") screen.tab()
        assertEquals(screen.tab(), "levels")
        screen.resize()
        assertEquals(screen.stop, "pool")
        screen.onCharPress(' '.code)
        assertRing(screen, "pool name target final_state selection_priority placement_priority levels keep_jigsaws cancel")

        val up = CreativeTestUtil.vanilla.block[minecraft("jigsaw")]!!.states.first { JigsawBlockEntity.verticalFront(it[BlockProperties.ORIENTATION]) }
        assertRing(JigsawScreen(renderer, JigsawBlockEntity(session, BlockPosition(0, 0, 0), up)).open(), "pool name target final_state selection_priority placement_priority joint_label levels keep_jigsaws generate done cancel")
    }

    private fun commandBlock(): Pair<CommandBlockEditor, CommandBlockScreen> {
        val entity = CommandBlockEntity(session, BlockPosition(0, 0, 0), state("command_block"))
        val editor = CommandBlockEditor(session, entity)
        return Pair(editor, CommandBlockScreen(renderer, entity, editor).open())
    }

    fun `command block order before its data arrives`() {
        val (_, screen) = commandBlock()
        assertEquals(screen.stop, "command")
        assertEquals(List(3) { screen.tab() }, listOf("previousOutput", "cancel", "command"))
        screen.resize()
        assertEquals(screen.stop, "command")
        assertEquals(List(2) { screen.tab() }, listOf("previousOutput", "trackOutput"))
        assertRing(screen, "command previousOutput trackOutput mode type triggering done cancel")
    }

    fun `command block minecart order`() {
        val minecart = CommandBlockMinecart(session, session.registries.entityType[minecraft("command_block_minecart")]!!, EntityData(session), Vec3d.EMPTY, EntityRotation.EMPTY)
        val screen = CommandMinecartScreen(renderer, minecart).open()
        assertEquals(screen.stop, "command")
        assertRing(screen, "command previousOutput trackOutput done cancel")
        screen.resize()
        assertEquals(screen.stop, "command")
    }
}
