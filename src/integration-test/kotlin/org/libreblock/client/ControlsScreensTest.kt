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
import org.libreblock.config.key.InputKey
import org.libreblock.config.key.KeyActions
import org.libreblock.config.key.KeyBinding
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.gui.narrator.NarrationCollector
import org.libreblock.gui.narrator.NarrationTriggers
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.events.input.KeyInputEvent
import org.libreblock.gui.rendering.events.input.MouseMoveEvent
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.input.button.AbstractButtonElement
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.ControlsSettingsMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.KeyBindsScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.MouseSettingsMenu
import org.libreblock.gui.rendering.gui.gui.screen.spec.OptionsSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.gui.screen.spec.SpecScreen
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.input.key.KeyDisplayNames
import org.libreblock.gui.rendering.system.window.CursorShapes
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.gui.rendering.system.window.dummy.DummyWindow
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.util.MonotonicClock
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** Controls, Mouse Settings and Key Binds (spec ui/screens statements 43 and 44, ui/controls statements 75 to 77, ui/gaps A3, A6 and A8). */
@Test(groups = ["rendering"])
class ControlsScreensTest {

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
            for (option in GameOptionsManager.options.keys.values) option.reset()
        }
    }

    fun `child screens are new objects and return to the same controls screen`() = run { context, gui ->
        fire(context) { gui.gui.push(ControlsSettingsMenu(gui)) }
        awaitFrames(context, 2)
        val controls = screen<ControlsSettingsMenu>(gui)!!
        assertNull(controls.focusedElement)
        click(context, gui, controls, controls.mouseSettings)
        val m1 = screen<MouseSettingsMenu>(gui)!!
        key(context, KeyCodes.KEY_ESCAPE)
        assertSame(screen<ControlsSettingsMenu>(gui), controls)
        assertSame(controls.focusedElement, controls.mouseSettings)
        click(context, gui, controls, controls.mouseSettings)
        assertNotSame(screen<MouseSettingsMenu>(gui), m1)
        key(context, KeyCodes.KEY_ESCAPE)
        click(context, gui, controls, controls.keyBinds)
        val binds = screen<KeyBindsScreen>(gui)!!
        click(context, gui, binds, binds.done)
        assertSame(screen<ControlsSettingsMenu>(gui), controls)
        assertSame(controls.focusedElement, controls.keyBinds)
    }

    /** Statement 43: Mouse Settings... and Key Binds... are their translations as they are, whose texts carry their own ellipsis in every language. */
    fun `mouse settings and key binds read their translations`() = run { context, gui ->
        fire(context) { gui.gui.push(ControlsSettingsMenu(gui)) }
        awaitFrames(context, 2)
        val controls = screen<ControlsSettingsMenu>(gui)!!
        assertEquals(controls.mouseSettings.textElement.chatComponent.message, "Mouse Settings...")
        assertEquals(controls.keyBinds.textElement.chatComponent.message, "Key Binds...")
        assertEquals(ScreenText.tr(context, "options.font").message, "Font Settings...")
    }

    fun `keyboard mode focuses mouse settings first`() = run { context, gui ->
        fire(context) { gui.gui.push(ControlsSettingsMenu(gui)) }
        awaitFrames(context, 2)
        key(context, KeyCodes.KEY_TAB)
        fire(context) { gui.gui.push(ControlsSettingsMenu(gui)) }
        awaitFrames(context, 2)
        val controls = screen<ControlsSettingsMenu>(gui)!!
        assertSame(controls.focusedElement, controls.mouseSettings)
        assertTrue((controls.mouseSettings as AbstractButtonElement).hovered)
    }

    fun `defaults mark no row and a rebound forward marks forward and drop`() = run { context, gui ->
        fire(context) { gui.gui.push(KeyBindsScreen(gui)) }
        awaitFrames(context, 2)
        val binds = screen<KeyBindsScreen>(gui)!!
        val rows = binds.rows.filterIsInstance<KeyBindsScreen.Row.Key>()
        assertTrue(rows.all { binds.tooltip(it) == null })
        assertTrue(rows.all { it.reset.disabled })
        val forward = rows.first { it.entry.id == "key.forward" }
        val drop = rows.first { it.entry.id == "key.drop" }
        fire(context) { binds.set("key.forward", "key.keyboard.q") }
        assertEquals(binds.tooltip(forward)!!.message, ScreenText.tr(context, "controls.keybinds.duplicateKeybinds", ScreenText.tr(context, "key.drop").message).message)
        assertNotNull(binds.tooltip(drop))
        val label = forward.change.textElement.chatComponent.message
        assertTrue(label.startsWith("[ ") && label.endsWith(" ]"), label)
        assertFalse(forward.reset.disabled)
        assertTrue(drop.reset.disabled)
        click(context, gui, binds, forward.reset)
        assertEquals(binds.key("key.forward"), "key.keyboard.w")
        assertTrue(rows.all { binds.tooltip(it) == null })
    }

    fun `the waiting binding shows arrows, escape unbinds it and a mouse button binds it`() = run { context, gui ->
        fire(context) { gui.gui.push(KeyBindsScreen(gui)) }
        awaitFrames(context, 2)
        val binds = screen<KeyBindsScreen>(gui)!!
        val jump = binds.rows.filterIsInstance<KeyBindsScreen.Row.Key>().first { it.entry.id == "key.jump" }
        click(context, gui, binds, jump.change)
        assertSame(binds.selected, jump)
        assertEquals(jump.change.textElement.chatComponent.message, "> ${KeyDisplayNames.of(context, InputKey.parse("key.keyboard.space"))} <")
        key(context, KeyCodes.KEY_ESCAPE)
        assertSame(screen<KeyBindsScreen>(gui), binds)
        assertNull(binds.selected)
        assertEquals(binds.key("key.jump"), "key.keyboard.unknown")
        val keyboardCapture = context.input.lastKeybindSelectionMs
        click(context, gui, binds, jump.change)
        key(context, KeyCodes.MOUSE_BUTTON_4)
        assertEquals(binds.key("key.jump"), "key.mouse.4")
        assertEquals(context.input.lastKeybindSelectionMs, keyboardCapture)
        fire(context) { context.events.fire(KeyInputEvent(context, KeyCodes.KEY_F3, KeyChangeTypes.PRESS)) }
        click(context, gui, binds, jump.change)
        key(context, KeyCodes.KEY_F2)
        fire(context) { context.events.fire(KeyInputEvent(context, KeyCodes.KEY_F3, KeyChangeTypes.RELEASE)) }
        assertEquals(binds.key("key.jump"), "key.keyboard.f2")
        click(context, gui, binds, jump.change)
        key(context, KeyCodes.KEY_O)
        assertEquals(binds.key("key.jump"), "key.keyboard.o")
        fire(context) { binds.set("key.jump", "key.keyboard.space") }
    }

    fun `a mouse bound global key acts while a binding waits and a held global key is captured`() = run { context, gui ->
        fire(context) { gui.gui.push(KeyBindsScreen(gui)) }
        awaitFrames(context, 2)
        val binds = screen<KeyBindsScreen>(gui)!!
        val jump = binds.rows.filterIsInstance<KeyBindsScreen.Row.Key>().first { it.entry.id == "key.jump" }
        val fullscreen = GameOptionsManager.options.fullscreen.value
        try {
            fire(context) { binds.set("key.fullscreen", "key.mouse.4") }
            click(context, gui, binds, jump.change)
            context.input.lastKeybindSelectionMs = MonotonicClock.millis + 10_000L
            key(context, KeyCodes.MOUSE_BUTTON_4)
            assertEquals(GameOptionsManager.options.fullscreen.value, !fullscreen)
            assertSame(binds.selected, jump)
            fire(context) { context.events.fire(KeyInputEvent(context, KeyCodes.KEY_F2, KeyChangeTypes.REPEAT)) }
            assertNull(binds.selected)
            assertEquals(binds.key("key.jump"), "key.keyboard.f2")
        } finally {
            fire(context) {
                binds.set("key.fullscreen", "key.keyboard.f11")
                binds.set("key.jump", "key.keyboard.space")
            }
            GameOptionsManager.options.fullscreen.set(fullscreen)
        }
    }

    fun `an unbound binding is named unbound and a keyboard layout change refreshes the key names`() = run { context, gui ->
        val window = context.window as DummyWindow
        fire(context) { gui.gui.push(KeyBindsScreen(gui)) }
        awaitFrames(context, 2)
        val binds = screen<KeyBindsScreen>(gui)!!
        val rows = binds.rows.filterIsInstance<KeyBindsScreen.Row.Key>()
        val forward = rows.first { it.entry.id == "key.forward" }
        val smooth = rows.first { it.entry.id == "key.smoothCamera" }
        assertEquals(smooth.change.textElement.chatComponent.message, ScreenText.tr(context, "key.keyboard.unknown").message)
        assertEquals(smooth.change.textElement.chatComponent.message, "Unbound")
        assertEquals(forward.change.textElement.chatComponent.message, ScreenText.tr(context, "key.keyboard.w").message)
        window.layout = mapOf(KeyCodes.KEY_W to "z")
        fire(context) { binds.tick() }
        assertEquals(forward.change.textElement.chatComponent.message, "Z")
        window.layout = emptyMap()
        fire(context) { binds.tick() }
        assertEquals(forward.change.textElement.chatComponent.message, ScreenText.tr(context, "key.keyboard.w").message)
    }

    fun `a rebound key drives the live binding`() = run { context, gui ->
        var down = false
        fire(context) { context.input.bindings.register(libreblock("move_jump"), KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.KEY_SPACE), ignoreConsumer = true)) { down = it } }
        fire(context) { gui.gui.push(KeyBindsScreen(gui)) }
        awaitFrames(context, 2)
        val binds = screen<KeyBindsScreen>(gui)!!
        fire(context) { binds.set("key.jump", "key.keyboard.k") }
        fire(context) { context.events.fire(KeyInputEvent(context, KeyCodes.KEY_SPACE, KeyChangeTypes.PRESS)) }
        assertFalse(down)
        fire(context) { context.events.fire(KeyInputEvent(context, KeyCodes.KEY_SPACE, KeyChangeTypes.RELEASE)) }
        fire(context) { context.events.fire(KeyInputEvent(context, KeyCodes.KEY_K, KeyChangeTypes.PRESS)) }
        assertTrue(down)
        fire(context) { context.events.fire(KeyInputEvent(context, KeyCodes.KEY_K, KeyChangeTypes.RELEASE)) }
        assertFalse(down)
        fire(context) { binds.set("key.jump", "key.keyboard.space") }
    }

    fun `flying and gliding have no binding besides the jump key`() = DialogFlowHarness.withPlay { context, _, _ ->
        val bindings = context.input.bindings
        val names = (bindings.javaClass.getDeclaredField("bindings").apply { isAccessible = true }.get(bindings) as Map<*, *>).keys
        assertEquals(listOf("move_jump", "move_change_fly", "move_start_elytra_fly").filter { libreblock(it) in names }, listOf("move_jump"))
    }

    fun `the zoom key is listed, rebound and reset like the other keys`() = DialogFlowHarness.withPlay { context, gui, _ ->
        try {
            val matrix = context.camera.matrix
            fun assertZoomKey(code: KeyCodes, zooms: Boolean) {
                fire(context) { context.events.fire(KeyInputEvent(context, code, KeyChangeTypes.PRESS)) }
                assertEquals(matrix.zoom, if (zooms) 2.0f else 0.0f)
                fire(context) { context.events.fire(KeyInputEvent(context, code, KeyChangeTypes.RELEASE)) }
                assertEquals(matrix.zoom, 0.0f)
            }
            fun scrollTo(screen: KeyBindsScreen, row: KeyBindsScreen.Row) {
                fire(context) { screen.onScroll(Vec2f(1.0f, 100.0f), Vec2f(0.0f, 4.0f - 2.0f * screen.rows.indexOf(row))) } // two steps a row, leaving two rows above
                awaitFrames(context, 1)
            }
            assertZoomKey(KeyCodes.KEY_C, true)

            fire(context) { gui.gui.push(KeyBindsScreen(gui)) }
            awaitFrames(context, 2)
            val binds = screen<KeyBindsScreen>(gui)!!
            val zoom = binds.rows.filterIsInstance<KeyBindsScreen.Row.Key>().single { it.entry.id == "key.zoom" }
            assertEquals(ScreenText.tr(context, zoom.entry.id).message, "Zoom")
            assertEquals(zoom.change.textElement.chatComponent.message, KeyDisplayNames.of(context, InputKey.parse("key.keyboard.c")))
            assertTrue(zoom.reset.disabled)
            assertNull(binds.tooltip(zoom))
            // the narrator only knows the game's keys
            val collector = NarrationCollector()
            for (button in listOf(zoom.change, zoom.reset)) {
                collector.update(NarrationTriggers.KEYBOARD, { key, data -> "$key ${data.joinToString()}" }) { button.narrate(it, true) }
                val narrated = collector.collect(true)
                assertTrue("Zoom" in narrated && "key.zoom" !in narrated, narrated)
            }
            scrollTo(binds, zoom)
            click(context, gui, binds, zoom.change)
            assertSame(binds.selected, zoom)
            key(context, KeyCodes.KEY_Z)
            assertEquals(binds.key("key.zoom"), "key.keyboard.z")
            assertEquals(GameOptionsManager.options.keys.getValue("key.zoom").value, "key.keyboard.z")
            assertFalse(zoom.reset.disabled)
            click(context, gui, binds, binds.done)
            assertZoomKey(KeyCodes.KEY_C, false)
            assertZoomKey(KeyCodes.KEY_Z, true)

            fire(context) { gui.gui.push(KeyBindsScreen(gui)) }
            awaitFrames(context, 2)
            val again = screen<KeyBindsScreen>(gui)!!
            val row = again.rows.filterIsInstance<KeyBindsScreen.Row.Key>().single { it.entry.id == "key.zoom" }
            scrollTo(again, row)
            click(context, gui, again, row.reset)
            assertEquals(again.key("key.zoom"), "key.keyboard.c")
            click(context, gui, again, again.done)
            assertZoomKey(KeyCodes.KEY_Z, false)
            assertZoomKey(KeyCodes.KEY_C, true)
        } finally {
            GameOptionsManager.options.keys.getValue("key.zoom").reset()
        }
    }

    fun `partially visible key bind rows stay clipped to the list`() = run { context, gui ->
        fire(context) { gui.gui.push(KeyBindsScreen(gui)) }
        awaitFrames(context, 2)
        val binds = screen<KeyBindsScreen>(gui)!!
        val jump = binds.rows.filterIsInstance<KeyBindsScreen.Row.Key>().first { it.entry.id == "key.jump" }
        fire(context) { binds.onScroll(Vec2f(100.0f, 100.0f), Vec2f(0.0f, -3.0f)) }
        awaitFrames(context, 1)
        val hit = binds.getAt(Vec2f(OptionsSpec.keyButtonX(427) + 10.0f, 34.0f))?.first
        assertSame(hit, jump.change)
    }

    private fun click(context: RenderContext, gui: GUIRenderer, screen: SpecScreen, element: Element) {
        val local = screen.position(element)!! + element.size / 2.0f
        val size = Vec2f(context.window.size)
        fire(context) { context.events.fire(MouseMoveEvent(context, position = Vec2f(local.x * size.x / gui.scaledSize.x, local.y * size.y / gui.scaledSize.y), delta = Vec2f.EMPTY)) }
        awaitFrames(context, 1)
        key(context, KeyCodes.MOUSE_BUTTON_LEFT)
        awaitFrames(context, 1)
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

    fun `key bind category rows are focusable text candidates`() = run { context, gui ->
        fire(context) { gui.gui.push(KeyBindsScreen(gui)) }
        awaitFrames(context, 2)
        val binds = screen<KeyBindsScreen>(gui)!!
        val category = binds.rows.filterIsInstance<KeyBindsScreen.Row.Category>().first()
        fire(context) { binds.focus(category.element) }
        val entry = binds.narratables().first()
        val collector = NarrationCollector()
        collector.update(NarrationTriggers.KEYBOARD, { key, data -> ScreenText.tr(context, key, *data).message }) { entry.narrate(it) }
        assertTrue(category.element.canFocus)
        assertTrue(collector.collect(true).contains(ScreenText.tr(context, category.category.translationKey).message))
    }

    fun `key binds drag their bar, scroll only over the list and move by rows`() = run { context, gui ->
        fire(context) { gui.gui.push(KeyBindsScreen(gui)) }
        awaitFrames(context, 2)
        val binds = screen<KeyBindsScreen>(gui)!!
        val scroll = { KeyBindsScreen::class.java.getDeclaredField("scroll").apply { isAccessible = true }.getDouble(binds) }
        fire(context) { binds.onScroll(Vec2f(100.0f, 1.0f), Vec2f(0.0f, -1.0f)) }
        assertEquals(scroll(), 0.0)
        val rows = binds.rows.filterIsInstance<KeyBindsScreen.Row.Key>()
        fire(context) { binds.focus(rows[0].change) }
        key(context, KeyCodes.KEY_DOWN)
        assertSame(binds.focusedElement, rows[1].change)
        val bar = Vec2f(OptionsSpec.keyRowLeft(binds.size.x.toInt()) + OptionsSpec.KEY_ROW_WIDTH + 9, 40)
        val down = bar + Vec2f(0.0f, 5.0f)
        fire(context) {
            binds.onMouseAction(bar, MouseButtons.LEFT, MouseActions.PRESS, 1)
            binds.onMouseMove(down, down); gui.updateCursor()
        }
        assertTrue(scroll() > 5.0)
        assertSame(context.window.cursorShape, CursorShapes.VERTICAL_RESIZE)
        fire(context) { binds.onMouseAction(down, MouseButtons.LEFT, MouseActions.RELEASE, 1) }
        assertFalse(binds.onMouseAction(Vec2f(1.0f, 1.0f), MouseButtons.LEFT, MouseActions.PRESS, 1))
    }

}
