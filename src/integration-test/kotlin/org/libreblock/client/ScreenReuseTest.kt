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

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.libreblock.LibreBlockSIT
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.events.input.KeyInputEvent
import org.libreblock.gui.rendering.events.input.MouseMoveEvent
import org.libreblock.gui.rendering.frame.WindowStartup
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.input.button.AbstractButtonElement
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.input.slider.SliderElement
import org.libreblock.gui.rendering.gui.elements.input.textbox.TextBoxElement
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.KeyBindsScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.FontSettingsMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.LanguageSettingsMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.OptionsMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.VideoSettingsMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.pause.PauseMenu
import org.libreblock.gui.rendering.gui.gui.screen.spec.OptionsListScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.SpecScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.multiplayer.MultiplayerWarningScreen
import org.libreblock.gui.rendering.gui.widgets.InputType
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.gui.rendering.system.window.dummy.DummyWindow
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** Which screens are new or reused and what they keep on return (spec ui/gaps A1, A3, A6 to A8). */
@Test(groups = ["rendering"])
class ScreenReuseTest {

    private fun run(test: (RenderContext, GUIRenderer) -> Unit) {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles())
        try {
            client.context.window.size = Vec2i(854, 480)
            client.start(audio = false, assets = false)
            val guiRenderer = client.context.renderer[GUIRenderer]!!
            awaitFrames(client.context, 2)
            test(client.context, guiRenderer)
        } finally {
            client.stop()
        }
    }

    fun `pause options and video settings by mouse then by keyboard`() = run { context, gui ->
        fire(context) { gui.gui.push(PauseMenu(gui)) }
        awaitFrames(context, 2)
        val pause = screen<PauseMenu>(gui)!!
        val options = pause.buttons[7]
        click(context, gui, pause, options)
        val o1 = screen<OptionsMenu>(gui)!!
        click(context, gui, o1, o1.buttons[2])
        val v1 = screen<VideoSettingsMenu>(gui)!!
        assertNull(v1.focusedElement)
        click(context, gui, v1, v1.widgets[0])
        assertSame(screen<OptionsMenu>(gui), o1)
        assertSame(o1.focusedElement, o1.buttons[2])
        click(context, gui, o1, o1.widgets.last())
        assertSame(screen<PauseMenu>(gui), pause)
        assertNotSame(pause.buttons[7], options)
        assertNull(pause.focusedElement)

        click(context, gui, pause, pause.buttons[7])
        val o2 = screen<OptionsMenu>(gui)!!
        assertNotSame(o2, o1)
        click(context, gui, o2, o2.buttons[2])
        val v2 = screen<VideoSettingsMenu>(gui)!!
        assertNotSame(v2, v1)
        key(context, KeyCodes.KEY_TAB)
        assertTrue(v2.focusedElement is OptionsListScreen.HeaderElement)
        shiftTab(context)
        assertSame(v2.focusedElement, v2.widgets[0])
        key(context, KeyCodes.KEY_ENTER)
        assertSame(screen<OptionsMenu>(gui), o2)
        assertSame(o2.focusedElement, o2.buttons[2])
        assertTrue((o2.buttons[2] as AbstractButtonElement).hovered)
        repeat(20) { if (o2.focusedElement !== o2.widgets.last()) shiftTab(context) }
        assertSame(o2.focusedElement, o2.widgets.last())
        key(context, KeyCodes.KEY_ENTER)
        assertSame(screen<PauseMenu>(gui), pause)
        assertSame(pause.focusedElement, pause.buttons[0])
    }

    fun `video settings opened again starts from scroll 0`() = run { context, gui ->
        fire(context) { gui.gui.push(OptionsMenu(gui)) }
        awaitFrames(context, 2)
        val options = screen<OptionsMenu>(gui)!!
        click(context, gui, options, options.buttons[2])
        val v1 = screen<VideoSettingsMenu>(gui)!!
        fire(context) { v1.onScroll(Vec2f(1.0f, 100.0f), Vec2f(0.0f, -25.0f)) }
        assertEquals(scroll(v1), 300.0)
        click(context, gui, v1, v1.widgets[0])
        click(context, gui, options, options.buttons[2])
        val v2 = screen<VideoSettingsMenu>(gui)!!
        assertNotSame(v2, v1)
        assertEquals(scroll(v2), 0.0)
        assertNull(v2.focusedElement)
        click(context, gui, v2, v2.widgets[0])

        key(context, KeyCodes.KEY_ENTER)
        val v3 = screen<VideoSettingsMenu>(gui)!!
        assertNotSame(v3, v2)
        assertTrue(v3.focusedElement is OptionsListScreen.HeaderElement)
        assertEquals(v3.selectedRow, 0)
    }

    fun `the language screen keeps its search across font settings`() = run { context, gui ->
        fire(context) { gui.gui.push(OptionsMenu(gui)) }
        awaitFrames(context, 2)
        val options = screen<OptionsMenu>(gui)!!
        click(context, gui, options, options.buttons[4])
        val language = screen<LanguageSettingsMenu>(gui)!!
        assertSame(language.focusedElement, language.search)
        val all = language.list.entries.size
        fire(context) { language.search.value = "en" }
        val filtered = language.list.entries
        assertTrue(filtered.all { it.matches("en") })
        click(context, gui, language, language.widgets[2])
        val font = screen<FontSettingsMenu>(gui)!!
        click(context, gui, font, font.widgets[0])
        assertSame(screen<LanguageSettingsMenu>(gui), language)
        assertEquals(language.search.value, "en")
        assertEquals(language.list.entries, filtered)
        assertTrue(filtered.size <= all)
        assertNotSame(language.focusedElement, language.search)
    }

    fun `opening a screen clears only a focus capturing text input`() = run { context, gui ->
        val screen = TextScreen(gui)
        fire(context) {
            gui.gui.push(screen)
            gui.widgetInput.setType(InputType.KEYBOARD_ARROW)
            screen.focus(screen.box)
        }
        awaitFrames(context, 1)
        assertTrue(!screen.box.capturesTextInput)
        fire(context) { gui.gui.push(OptionsMenu(gui)) }
        awaitFrames(context, 1)
        assertSame(screen.focusedElement, screen.box)
        fire(context) { gui.gui.pop() }
        awaitFrames(context, 1)
        assertSame(screen<TextScreen>(gui), screen)
        assertSame(screen.focusedElement, screen.box)

        fire(context) {
            screen.focus(null)
            gui.widgetInput.setType(InputType.KEYBOARD_TAB)
            screen.focus(screen.box)
        }
        assertTrue(screen.box.capturesTextInput)
        fire(context) { gui.gui.push(OptionsMenu(gui)) }
        awaitFrames(context, 1)
        assertNull(screen.focusedElement)
    }

    fun `video settings keeps its list on a resize and rebuilds it on another monitor`() = run { context, gui ->
        fire(context) { gui.gui.push(VideoSettingsMenu(gui)) }
        awaitFrames(context, 2)
        val video = screen<VideoSettingsMenu>(gui)!!
        key(context, KeyCodes.KEY_TAB)
        val header = video.focusedElement
        assertTrue(header is OptionsListScreen.HeaderElement)
        fire(context) { video.onScroll(Vec2f(1.0f, 100.0f), Vec2f(0.0f, -10.0f)) }
        assertEquals(scroll(video), 120.0)
        val widgets = video.widgets.toList()
        fire(context) { context.window.size = Vec2i(900, 500) }
        awaitFrames(context, 2)
        assertSame(screen<VideoSettingsMenu>(gui), video)
        assertEquals(video.widgets, widgets)
        assertSame(video.focusedElement, header)
        assertEquals(scroll(video), 0.0)

        fire(context) { video.onScroll(Vec2f(1.0f, 100.0f), Vec2f(0.0f, -10.0f)) }
        assertEquals(scroll(video), 120.0)
        fire(context) {
            (context.window as DummyWindow).monitor = 1L
            context.window.size = Vec2i(854, 480)
        }
        awaitFrames(context, 2)
        assertSame(screen<VideoSettingsMenu>(gui), video)
        assertEquals(scroll(video), 0.0)
        assertNotSame(video.widgets[1], widgets[1])
        assertTrue(video.focusedElement is OptionsListScreen.HeaderElement)
        assertNotSame(video.focusedElement, header)
    }

    fun `video settings reads the display modes each time it shows`() = run { context, gui ->
        val window = context.window as DummyWindow
        val small = WindowStartup.VideoMode(1280, 720, 8, 8, 8, 60)
        val large = WindowStartup.VideoMode(1920, 1080, 8, 8, 8, 60)
        fun choices(video: VideoSettingsMenu) = (VideoSettingsMenu::class.java.getDeclaredField("modes").apply { isAccessible = true }.get(video) as List<*>) to video.widgets.firstNotNullOf { it as? SliderElement }.disabled
        fire(context) { gui.gui.push(VideoSettingsMenu(gui)) }
        awaitFrames(context, 2)
        val video = screen<VideoSettingsMenu>(gui)!!
        assertEquals(choices(video), emptyList<Any>() to true)
        for ((monitor, modes) in listOf(1L to listOf(small), 1L to listOf(small, large), 2L to listOf(large))) {
            fire(context) { gui.gui.push(PauseMenu(gui)) }
            awaitFrames(context, 2)
            window.monitor = monitor
            window.videoModes = modes
            fire(context) { gui.gui.pop() }
            awaitFrames(context, 2)
            assertSame(screen<VideoSettingsMenu>(gui), video)
            assertEquals(choices(video), modes to false)
        }
        val widgets = video.widgets.toList()
        fire(context) { gui.gui.push(PauseMenu(gui)); gui.gui.pop() }
        awaitFrames(context, 2)
        assertEquals(video.widgets, widgets)
    }

    fun `a key binding waiting for a key stays waiting across a resize`() = run { context, gui ->
        fire(context) { gui.gui.push(KeyBindsScreen(gui)) }
        awaitFrames(context, 2)
        val binds = screen<KeyBindsScreen>(gui)!!
        val row = binds.rows.filterIsInstance<KeyBindsScreen.Row.Key>().first { it.entry.id == "key.smoothCamera" }
        click(context, gui, binds, binds.rows.filterIsInstance<KeyBindsScreen.Row.Key>().first().change)
        assertSame(binds.selected, binds.rows.filterIsInstance<KeyBindsScreen.Row.Key>().first())
        fire(context) { context.window.size = Vec2i(1000, 600) }
        awaitFrames(context, 2)
        assertSame(screen<KeyBindsScreen>(gui), binds)
        assertSame(binds.selected, binds.rows.filterIsInstance<KeyBindsScreen.Row.Key>().first())
        key(context, KeyCodes.KEY_K)
        assertNull(binds.selected)
        assertEquals(binds.key(binds.rows.filterIsInstance<KeyBindsScreen.Row.Key>().first().entry.id), "key.keyboard.k")
        assertEquals(binds.key(row.entry.id), "key.keyboard.unknown")
    }

    private class TextScreen(guiRenderer: GUIRenderer) : SpecScreen(guiRenderer) {
        override val keepsState get() = true
        val box = add(TextBoxElement(guiRenderer).apply { size = Vec2f(200, 20) })

        override fun layout(width: Int, height: Int) = move(box, 10, 10)
    }

    private class DefaultScreen(guiRenderer: GUIRenderer) : SpecScreen(guiRenderer) {
        val first = add(ButtonElement(guiRenderer, "a") {})
        val second = add(ButtonElement(guiRenderer, "b") {})
        override fun layout(width: Int, height: Int) { move(first, 10, 10); move(second, 10, 40) }
    }

    fun `default rebuild screens reset focus on resize and menus keep focus when hidden`() = run { context, gui ->
        val screen = DefaultScreen(gui)
        fire(context) {
            gui.gui.push(screen)
            gui.widgetInput.setType(InputType.KEYBOARD_TAB)
            screen.focus(screen.second)
        }
        awaitFrames(context, 2)
        fire(context) { context.window.size = Vec2i(900, 500) }
        awaitFrames(context, 2)
        assertSame(screen.focusedElement, screen.first)
        fire(context) { gui.gui.clear(); gui.gui.push(MultiplayerWarningScreen(gui)) }
        awaitFrames(context, 2)
        val menu = screen<MultiplayerWarningScreen>(gui)!!
        fire(context) { menu.focus(menu.check) }
        fire(context) { gui.gui.push(OptionsMenu(gui)) }
        awaitFrames(context, 2)
        assertTrue(menu.narratables().any { it.element === menu.check && it.focused })
    }

    private fun scroll(screen: OptionsListScreen) = OptionsListScreen::class.java.getDeclaredField("scroll").apply { isAccessible = true }.getDouble(screen)

    private fun click(context: RenderContext, gui: GUIRenderer, screen: SpecScreen, element: Element) {
        val local = screen.position(element)!! + element.size / 2.0f
        val size = Vec2f(context.window.size)
        fire(context) { context.events.fire(MouseMoveEvent(context, position = Vec2f(local.x * size.x / gui.scaledSize.x, local.y * size.y / gui.scaledSize.y), delta = Vec2f.EMPTY)) }
        awaitFrames(context, 1)
        key(context, KeyCodes.MOUSE_BUTTON_LEFT)
        awaitFrames(context, 1)
    }

    private fun shiftTab(context: RenderContext) {
        fire(context) { context.events.fire(KeyInputEvent(context, KeyCodes.KEY_LEFT_SHIFT, KeyChangeTypes.PRESS)) }
        key(context, KeyCodes.KEY_TAB)
        fire(context) { context.events.fire(KeyInputEvent(context, KeyCodes.KEY_LEFT_SHIFT, KeyChangeTypes.RELEASE)) }
    }

    private fun key(context: RenderContext, code: KeyCodes) {
        fire(context) {
            context.events.fire(KeyInputEvent(context, code, KeyChangeTypes.PRESS))
            context.events.fire(KeyInputEvent(context, code, KeyChangeTypes.RELEASE))
        }
        awaitFrames(context, 1)
    }

    private fun fire(context: RenderContext, action: () -> Unit) = context.rendering.runOnRenderThread(action)

    private inline fun <reified T> screen(guiRenderer: GUIRenderer): T? {
        return (guiRenderer.gui.elementOrder.firstOrNull() as? LayoutedGUIElement<*>)?.layout as? T
    }

    private fun awaitFrames(context: RenderContext, frames: Int) {
        val start = context.renderStats.totalFrames
        val timeout = TimeSource.Monotonic.markNow() + 30.seconds
        while (context.renderStats.totalFrames < start + frames) {
            check(!timeout.hasPassedNow()) { "Timed out waiting for $frames frames" }
            Thread.sleep(20)
        }
    }
}
