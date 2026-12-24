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

package org.libreblock.gui.rendering.gui

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.client.DialogFlowHarness
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.container.ContainerTestUtil
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.events.input.CharInputEvent
import org.libreblock.gui.rendering.events.input.FileDropEvent
import org.libreblock.gui.rendering.events.input.KeyInputEvent
import org.libreblock.gui.rendering.events.input.MouseMoveEvent
import org.libreblock.gui.rendering.events.input.MouseScrollEvent
import org.libreblock.gui.rendering.gui.elements.input.slider.SliderElement
import org.libreblock.gui.rendering.gui.gui.FileDropTarget
import org.libreblock.gui.rendering.gui.gui.screen.Screen
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerScreen
import org.libreblock.gui.rendering.gui.gui.screen.container.PlayerInventoryScreen
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.widgets.InputType
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.gui.rendering.title.ReloadOverlay
import org.libreblock.gui.rendering.title.TitleSpec
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.C2SPacket
import org.libreblock.protocol.packets.c2s.play.container.CloseContainerC2SP
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.nio.file.Path

/** What input does while the resource reload overlay is shown, and once it is gone. */
@Test(groups = ["rendering"])
class ReloadOverlayInputTest {

    private class Harness(val context: RenderContext, val renderer: GUIRenderer, val session: PlaySession) {
        @Volatile
        var now = 1_000_000L

        @Volatile
        private var complete = false
        val gui get() = renderer.gui
        val hovered get() = (gui.screens.first() as ContainerScreen<*>).hoveredSlot

        fun run(action: () -> Unit) {
            context.rendering.runOnRenderThread(action)
            DialogFlowHarness.awaitFrames(context)
        }

        fun key(code: KeyCodes, change: KeyChangeTypes = KeyChangeTypes.PRESS) = run { context.events.fire(KeyInputEvent(context, code, change)) }
        fun tap(code: KeyCodes) {
            key(code)
            key(code, KeyChangeTypes.RELEASE)
        }

        /** Moves the pointer to the GUI position ([x], [y]). */
        fun point(x: Double, y: Double) = run {
            val scale = renderer.guiScale
            context.events.fire(MouseMoveEvent(context, position = Vec2f(x.toFloat() * scale, y.toFloat() * scale), delta = Vec2f(1.0f, 0.0f)))
        }

        fun point(index: Int) {
            val (x, y) = center(index)
            point(x, y)
        }

        private fun center(index: Int): Pair<Double, Double> {
            val screen = gui.screens.first() as ContainerScreen<*>
            val slot = screen.container.slots.first { it.index == index }
            return Pair(screen.left + slot.x + 8.0, screen.top + slot.y + 8.0)
        }

        fun show(fadeIn: Boolean = false) {
            complete = false
            run { renderer.showReload(fadeIn, { complete }) }
            assertEquals(renderer.overlayPhase, if (fadeIn) ReloadOverlay.Phases.FADE_IN else ReloadOverlay.Phases.COVERED)
        }

        fun fadeOut() {
            complete = true
            val overlay = renderer.overlay!!
            val end = System.nanoTime() + 30_000_000_000L
            while (!overlay.finished) {
                check(System.nanoTime() < end) { "The reload did not finish" }
                DialogFlowHarness.awaitFrames(context)
            }
            now = overlay.state.fadeOutStart + 1000L
            DialogFlowHarness.awaitFrames(context)
            assertEquals(renderer.overlayPhase, ReloadOverlay.Phases.FADE_OUT)
        }

        fun end() {
            fadeOut()
            now += 1000L
            DialogFlowHarness.awaitFrames(context)
            assertNull(renderer.overlay)
        }

        fun chest(): ContainerScreen<*> {
            run { session.player.items.openFromServer(ContainerTestUtil.createChest(session, 5)) }
            sent()
            return gui.screens.single() as ContainerScreen<*>
        }

        fun sent(): List<C2SPacket> = generateSequence { (session.connection as TestNetwork).take() as C2SPacket? }.toList()

        fun <T : Screen> push(screen: T) = screen.also { run { gui.push(it) } }
        fun type(type: InputType) = run { renderer.widgetInput.setType(type) }
    }

    private fun play(test: Harness.() -> Unit) = DialogFlowHarness.withPlay { context, gui, session ->
        val harness = Harness(context, gui, session)
        TitleSpec.clock = { harness.now }
        try {
            harness.test()
        } finally {
            TitleSpec.clock = { System.nanoTime() / 1_000_000L }
        }
    }

    /** Records what it receives. */
    private class Recorder(guiRenderer: GUIRenderer) : Screen(guiRenderer), FileDropTarget {
        val events = ArrayList<String>()
        val pointers = ArrayList<Vec2f>()

        override fun onMouseMove(position: Vec2f, absolute: Vec2f) = true.also { pointers += position; if (!guiRenderer.placingPointer) events += "move" }
        override fun onMouseEnter(position: Vec2f, absolute: Vec2f) = onMouseMove(position, absolute)
        override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int) = true.also { events += "$button $action $count" }
        override fun onKey(key: KeyCodes, type: KeyChangeTypes) = true.also { events += "$key $type" }
        override fun onCharPress(char: Int) = true.also { events += "char" }
        override fun onScroll(position: Vec2f, scrollOffset: Vec2f) = true.also { events += "scroll" }
        override fun onFileDrop(paths: List<Path>) { events += "files" }
        override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) = Unit
    }

    fun `escape closes the hidden chest and tells the server`() = play {
        chest()
        show()
        key(KeyCodes.KEY_ESCAPE)
        assertEquals(gui.screens, emptyList<Any>())
        assertEquals(sent().filterIsInstance<CloseContainerC2SP>().map { it.containerId }, listOf(5))
        assertNotNull(renderer.overlay)
    }

    fun `the inventory key opens the inventory on the first tick after the overlay`() = play {
        show()
        tap(KeyCodes.KEY_E)
        val interactions = session.camera.interactions
        session.world.loaded = true
        assertTrue(interactions.overlay())
        run { interactions.tick() }
        assertEquals(gui.screens, emptyList<Any>())
        end()
        run { interactions.tick() }
        assertTrue(gui.screens.singleOrNull() is PlayerInventoryScreen, "${gui.screens}")
    }

    fun `an attack button released under the overlay stays down`() = play {
        val attack = libreblock("attack")
        val interactions = session.camera.interactions
        key(KeyCodes.MOUSE_BUTTON_LEFT)
        assertTrue(attack in context.input.bindings)
        show()
        key(KeyCodes.MOUSE_BUTTON_LEFT, KeyChangeTypes.RELEASE)
        end()
        assertTrue(attack in context.input.bindings)
        assertTrue(interactions.attackDown)
        tap(KeyCodes.MOUSE_BUTTON_LEFT)
        assertFalse(attack in context.input.bindings)

        key(KeyCodes.MOUSE_BUTTON_LEFT)
        show()
        key(KeyCodes.MOUSE_BUTTON_LEFT, KeyChangeTypes.RELEASE)
        end()
        chest()
        assertFalse(attack in context.input.bindings)
    }

    fun `a button pressed under the overlay presses no binding`() = play {
        show()
        key(KeyCodes.MOUSE_BUTTON_LEFT)
        assertFalse(libreblock("attack") in context.input.bindings)
        end()
        assertFalse(libreblock("attack") in context.input.bindings)
    }

    fun `the slot under a pointer moved below the overlay is highlighted without a move`() = play {
        val screen = chest()
        point(0.0, 0.0)
        assertNull(hovered)
        show()
        point(3)
        assertNull(hovered)
        fadeOut()
        assertNull(hovered)
        point(4)
        assertNull(hovered)
        now += 1000L
        DialogFlowHarness.awaitFrames(context)
        assertNull(renderer.overlay)
        assertSame(screen, gui.screens.single())
        assertEquals(hovered?.index, 4)
        assertEquals(sent(), emptyList<Any>())
    }

    fun `a fading in overlay keeps the hover live`() = play {
        chest()
        point(3)
        assertEquals(hovered?.index, 3)
        show(fadeIn = true)
        point(4)
        assertEquals(hovered?.index, 4)
        now += 500L
        DialogFlowHarness.awaitFrames(context)
        assertEquals(renderer.overlayPhase, ReloadOverlay.Phases.COVERED)
        now += 500L
        fadeOut()
        assertNull(hovered)
        now += 1000L
        DialogFlowHarness.awaitFrames(context)
        assertEquals(hovered?.index, 4)
    }

    fun `a screen gets keys and files but no pointer events or text`() = play {
        val screen = push(Recorder(renderer))
        point(10.0, 10.0)
        show()
        screen.events.clear()
        point(20.0, 20.0)
        run { context.events.fire(CharInputEvent(context, 'a'.code)) }
        run { context.events.fire(MouseScrollEvent(context, Vec2f(0.0f, 1.0f))) }
        tap(KeyCodes.MOUSE_BUTTON_LEFT)
        assertEquals(screen.events, emptyList<String>())
        key(KeyCodes.KEY_A)
        key(KeyCodes.KEY_A, KeyChangeTypes.REPEAT)
        key(KeyCodes.KEY_A, KeyChangeTypes.RELEASE)
        run { context.events.fire(FileDropEvent(context, emptyList(), 0)) }
        assertEquals(screen.events, listOf("KEY_A PRESS", "KEY_A REPEAT", "KEY_A RELEASE", "files"))
        assertEquals(renderer.currentMousePosition, Vec2f(20.0f, 20.0f))

        screen.events.clear()
        screen.pointers.clear()
        end()
        assertEquals(screen.events, emptyList<String>())
        assertEquals(screen.pointers.last(), Vec2f(20.0f, 20.0f))
        point(25.0, 20.0)
        assertEquals(screen.events, listOf("move"))
    }

    fun `buttons across the overlay's end`() = play {
        val screen = push(Recorder(renderer))
        point(10.0, 10.0)
        key(KeyCodes.MOUSE_BUTTON_LEFT)
        show()
        screen.events.clear()
        key(KeyCodes.MOUSE_BUTTON_LEFT, KeyChangeTypes.RELEASE)
        key(KeyCodes.MOUSE_BUTTON_LEFT)
        end()
        assertEquals(screen.events, emptyList<String>())
        assertTrue(renderer.pointerDrags)
        point(11.0, 10.0)
        key(KeyCodes.MOUSE_BUTTON_LEFT, KeyChangeTypes.RELEASE)
        assertEquals(screen.events.take(2), listOf("move", "LEFT RELEASE 1"))
    }

    fun `the double click record runs on under the overlay`() = play {
        val screen = push(Recorder(renderer))
        val clicks = renderer.widgetInput
        var time = 0L
        clicks.clockMs = { time }
        point(10.0, 10.0)
        tap(KeyCodes.MOUSE_BUTTON_LEFT)
        show()
        time = 100L
        tap(KeyCodes.MOUSE_BUTTON_LEFT)
        end()
        screen.events.clear()
        time = 249L
        tap(KeyCodes.MOUSE_BUTTON_LEFT)
        time = 499L
        tap(KeyCodes.MOUSE_BUTTON_LEFT)
        assertEquals(screen.events.filter { it != "move" }, listOf("LEFT PRESS 2", "LEFT RELEASE 1", "LEFT PRESS 1", "LEFT RELEASE 1"))
    }

    fun `the input type follows the mouse`() = play {
        fun type() = renderer.widgetInput.inputType
        push(Recorder(renderer))
        point(10.0, 10.0)
        show()
        type(InputType.KEYBOARD_TAB)
        key(KeyCodes.MOUSE_BUTTON_LEFT)
        assertEquals(type(), InputType.MOUSE)
        type(InputType.KEYBOARD_TAB)
        run { context.events.fire(MouseScrollEvent(context, Vec2f(0.0f, 1.0f))) }
        assertEquals(type(), InputType.MOUSE)
        type(InputType.KEYBOARD_TAB)
        point(14.0, 14.0)
        assertEquals(type(), InputType.KEYBOARD_TAB)
        point(18.0, 14.0)
        assertEquals(type(), InputType.MOUSE)
    }

    fun `a slider released under the overlay is not dragged on`() = play {
        val slider = SliderElement(renderer, "", 0.0, 100.0, 50.0) {}
        slider.size = Vec2f(108.0f, 20.0f)
        fun move(x: Float) = slider.onMouseMoveOutside(Vec2f(x, 5.0f))
        slider.onMouseAction(Vec2f(54.0f, 5.0f), MouseButtons.LEFT, MouseActions.PRESS, 1)
        move(64.0f)
        assertEquals(slider.value, 60.0, 0.001)
        renderer.widgetInput.onHiddenButton(false, true)
        move(74.0f)
        assertEquals(slider.value, 60.0, 0.001)
        assertFalse(slider.isCapturingMouse)
        renderer.widgetInput.onButtonPressed()
        slider.onMouseMove(Vec2f(84.0f, 5.0f), Vec2f.EMPTY)
        assertEquals(slider.value, 60.0, 0.001)
    }
}
