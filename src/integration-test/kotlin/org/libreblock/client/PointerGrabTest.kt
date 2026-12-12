/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.client

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.libreblock.LibreBlockSIT
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.options.GameOptions
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.input.slider.SliderElement
import org.libreblock.gui.rendering.gui.elements.layout.ScrollListElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.screen.Screen
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.AccessibilityMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.CloudSettingsMenu
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.nio.file.Files
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** ui/widgets statements 11, 12, 39 and 71: a left press holds the pointer, so a drag follows it beyond the screen and the window until the release. */
@Test(groups = ["rendering"])
class PointerGrabTest {
    private lateinit var context: RenderContext
    private lateinit var gui: GUIRenderer
    private lateinit var options: GameOptions

    private fun run(test: () -> Unit) {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val profiles = createProfiles()
        val client = Client(profiles)
        val previous = GameOptionsManager.options
        val file = Files.createTempDirectory("options").resolve("options.txt")
        try {
            client.context.window.size = Vec2i(854, 480)
            client.start(audio = false, assets = false)
            context = client.context
            gui = context.renderer[GUIRenderer]!!
            options = GameOptions(file)
            GameOptionsManager.attach(profiles, options)
            GameOptionsManager.enabled = true
            awaitFrames(2)
            test()
        } finally {
            GameOptionsManager.enabled = false
            GameOptionsManager.attach(createProfiles(), previous)
            client.stop()
            Files.deleteIfExists(file)
            Files.deleteIfExists(file.parent)
        }
    }

    private class Probe(guiRenderer: GUIRenderer) : Screen(guiRenderer) {
        val events = mutableListOf<String>()

        override fun onMouseEnter(position: Vec2f, absolute: Vec2f) = true.also { events += "enter ${position.x.toInt()} ${position.y.toInt()}" }
        override fun onMouseMove(position: Vec2f, absolute: Vec2f) = true.also { events += "move ${position.x.toInt()} ${position.y.toInt()}" }
        override fun onMouseLeave() = true.also { events += "leave" }
        override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int) = true.also { events += "${button.name.lowercase()} ${action.name.lowercase()} ${position.x.toInt()} ${position.y.toInt()}" }
    }

    /** Positions in GUI pixels, as the window reports them: also outside its bounds while a button is held. */
    private fun move(x: Float, y: Float) {
        fire { gui.onMouseMove(Vec2f(x, y) * (gui.guiScale * context.window.systemScale.x)) }
        awaitFrames(1)
    }

    private fun button(code: KeyCodes, change: KeyChangeTypes) {
        fire { gui.onKey(code, change) }
        awaitFrames(1)
    }

    private fun <T : Screen> open(create: () -> T): T {
        lateinit var screen: T
        fire { screen = create(); gui.gui.push(screen) }
        awaitFrames(2)
        return screen
    }

    fun `the shared layer keeps the pointer of a left press beyond the window`() = run {
        val probe = open { Probe(gui) }
        val size = gui.scaledSize
        move(10.0f, 20.0f)
        probe.events.clear()
        move(-5.0f, 20.0f)
        move(10.0f, 20.0f)
        assertEquals(probe.events, listOf("leave", "enter 10 20"))

        probe.events.clear()
        button(KeyCodes.MOUSE_BUTTON_LEFT, KeyChangeTypes.PRESS)
        move(-30.0f, 20.0f)
        move(size.x + 40.0f, -12.0f)
        button(KeyCodes.MOUSE_BUTTON_LEFT, KeyChangeTypes.RELEASE)
        assertEquals(probe.events, listOf("left press 10 20", "move -30 20", "move ${size.x.toInt() + 40} -12", "left release ${size.x.toInt() + 40} -12", "leave"))

        probe.events.clear()
        move(-30.0f, 20.0f)
        button(KeyCodes.MOUSE_BUTTON_LEFT, KeyChangeTypes.PRESS)
        button(KeyCodes.MOUSE_BUTTON_LEFT, KeyChangeTypes.RELEASE)
        assertEquals(probe.events, emptyList<String>())

        move(10.0f, 20.0f)
        probe.events.clear()
        button(KeyCodes.MOUSE_BUTTON_RIGHT, KeyChangeTypes.PRESS)
        move(-30.0f, 20.0f)
        button(KeyCodes.MOUSE_BUTTON_RIGHT, KeyChangeTypes.RELEASE)
        assertEquals(probe.events, listOf("right press 10 20", "leave"))

        move(10.0f, 20.0f)
        button(KeyCodes.MOUSE_BUTTON_LEFT, KeyChangeTypes.PRESS)
        probe.events.clear()
        move(-30.0f, 20.0f)
        button(KeyCodes.MOUSE_BUTTON_LEFT, KeyChangeTypes.RELEASE)
        move(10.0f, 20.0f)
        assertEquals(probe.events, listOf("move -30 20", "left release -30 20", "leave", "enter 10 20"))
    }

    fun `an options list slider follows the pointer outside the window`() = run {
        val screen = open { AccessibilityMenu(gui) }
        val slider = screen.widgets.filterIsInstance<SliderElement>().first { it.textElement.chatComponent.message.startsWith(ScreenText.tr(context, "options.accessibility.text_background_opacity").message) }
        val origin = screen.position(slider)!!
        val value = { options.textBackgroundOpacity.value }
        move(origin.x + 75.0f, origin.y + 10.0f)
        button(KeyCodes.MOUSE_BUTTON_LEFT, KeyChangeTypes.PRESS)
        assertEquals(value(), 71.0 / 142.0, 1.0E-6)
        move(-40.0f, origin.y + 10.0f)
        assertEquals(value(), 0.0)
        assertTrue(slider.isCapturingMouse)
        move(gui.scaledSize.x + 40.0f, -25.0f)
        assertEquals(value(), 1.0)
        move(origin.x + 40.0f, gui.scaledSize.y + 60.0f)
        assertEquals(value(), 36.0 / 142.0, 1.0E-6)
        move(-40.0f, -40.0f)
        button(KeyCodes.MOUSE_BUTTON_LEFT, KeyChangeTypes.RELEASE)
        assertFalse(slider.isCapturingMouse)
        assertEquals(value(), 0.0)
        move(origin.x + 75.0f, origin.y + 10.0f)
        assertEquals(value(), 0.0)
    }

    fun `a menu slider follows the pointer outside the window`() = run {
        val screen = open { CloudSettingsMenu(gui) }
        val slider = screen.elements().filterIsInstance<SliderElement>().first()
        val origin = screen.origin(slider)
        val width = slider.size.x
        move(origin.x + width / 2.0f, origin.y + 10.0f)
        button(KeyCodes.MOUSE_BUTTON_LEFT, KeyChangeTypes.PRESS)
        assertTrue(slider.isCapturingMouse)
        val middle = slider.value
        move(-60.0f, origin.y + 10.0f)
        val low = slider.value
        assertTrue(low < middle, "$low < $middle")
        move(gui.scaledSize.x + 60.0f, -30.0f)
        val high = slider.value
        assertTrue(high > middle, "$high > $middle")
        move(-60.0f, gui.scaledSize.y + 30.0f)
        assertEquals(slider.value, low)
        button(KeyCodes.MOUSE_BUTTON_LEFT, KeyChangeTypes.RELEASE)
        assertFalse(slider.isCapturingMouse)
        move(gui.scaledSize.x - 1.0f, origin.y + 10.0f)
        assertEquals(slider.value, low)
    }

    fun `a list scroll bar follows the pointer outside the window`() = run {
        lateinit var list: ScrollListElement
        val screen = open {
            object : Menu(gui, 200.0f) {
                init {
                    list = ScrollListElement(gui, 20.0f)
                    list.items = List(40) { TextElement(gui, "Row $it") }
                    add(list)
                }
            }
        }
        val top = ScrollListElement.PADDING
        val origin = screen.origin(list)
        assertEquals(list.entryTop(0), top)
        move(origin.x + list.size.x - 2.0f, origin.y + 4.0f)
        button(KeyCodes.MOUSE_BUTTON_LEFT, KeyChangeTypes.PRESS)
        assertTrue(list.isCapturingMouse)
        move(gui.scaledSize.x + 50.0f, gui.scaledSize.y + 200.0f)
        val bottom = list.entryTop(0)
        assertTrue(bottom < top - 100, "scrolled to the end: $bottom")
        move(-50.0f, -200.0f)
        assertEquals(list.entryTop(0), top)
        move(gui.scaledSize.x + 50.0f, gui.scaledSize.y + 200.0f)
        button(KeyCodes.MOUSE_BUTTON_LEFT, KeyChangeTypes.RELEASE)
        assertFalse(list.isCapturingMouse)
        assertEquals(list.entryTop(0), bottom)
        move(origin.x + 10.0f, origin.y + 4.0f)
        assertEquals(list.entryTop(0), bottom)
    }

    private fun Menu.elements(): List<Element> = Menu::class.java.getDeclaredMethod("getElements").apply { isAccessible = true }.invoke(this) as List<Element>

    /** The top-left corner of a menu element: where the pointer is at its local position (0, 0). */
    private fun Menu.origin(element: Element): Vec2f {
        for (y in 0 until gui.scaledSize.y.toInt()) for (x in 0 until gui.scaledSize.x.toInt()) {
            val (found, offset) = getAt(Vec2f(x, y)) ?: continue
            if (found === element) return Vec2f(x - offset.x, y - offset.y)
        }
        throw AssertionError("$element is not placed")
    }

    private fun fire(action: () -> Unit) = context.rendering.runOnRenderThread(action)

    private fun awaitFrames(frames: Int) {
        val start = context.renderStats.totalFrames
        val timeout = TimeSource.Monotonic.markNow() + 30.seconds
        while (context.renderStats.totalFrames < start + frames) {
            check(!timeout.hasPassedNow()) { "Timed out waiting for $frames frames" }
            Thread.sleep(20)
        }
    }
}
