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
import org.libreblock.config.profile.profiles.gui.chat.NarratorModes
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.gui.narrator.Narrator
import org.libreblock.gui.narrator.NarratorBackend
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.events.input.KeyInputEvent
import org.libreblock.gui.rendering.events.input.MouseEnterEvent
import org.libreblock.gui.rendering.events.input.MouseMoveEvent
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.input.button.AbstractButtonElement
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.input.slider.SliderElement
import org.libreblock.gui.rendering.gui.elements.input.textbox.TextBoxElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.MusicSettingsMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.OptionsMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.pause.PauseMenu
import org.libreblock.gui.rendering.gui.gui.screen.title.AccessibilityOnboardingScreen
import org.libreblock.gui.rendering.gui.widgets.InputType
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** Which widget has the focus when a screen opens, and what is drawn highlighted. */
@Test(groups = ["rendering"])
class ScreenFirstFocusTest {
    private class Scene(val context: RenderContext, val gui: GUIRenderer) {
        fun run(action: () -> Unit) = context.rendering.runOnRenderThread(action)

        fun tap(key: KeyCodes) = run {
            context.events.fire(KeyInputEvent(context, key, KeyChangeTypes.PRESS))
            context.events.fire(KeyInputEvent(context, key, KeyChangeTypes.RELEASE))
        }

        fun point(position: Vec2f) = run {
            val size = Vec2f(context.window.size)
            context.events.fire(MouseMoveEvent(context, Vec2f(position.x * size.x / gui.scaledSize.x, position.y * size.y / gui.scaledSize.y), Vec2f.EMPTY))
        }

        /** The onboarding screen opened in place of the loading screen with [type] as the last input. */
        fun onboarding(active: Boolean, type: InputType): AccessibilityOnboardingScreen {
            val backend = object : NarratorBackend {
                override val active = active
                override fun say(text: String, interrupt: Boolean, volume: Float) = Unit
                override fun clear() = Unit
            }
            var mode = NarratorModes.OFF
            RenderContext::class.java.getDeclaredField("_narrator").apply { isAccessible = true }.set(context, Narrator(backend, { mode }, { mode = it }, { 1.0f }))
            run {
                gui.widgetInput.setType(type)
                gui.gui.open(AccessibilityOnboardingScreen(gui) {})
            }
            return gui.gui.screens.single() as AccessibilityOnboardingScreen
        }
    }

    private fun scene(test: Scene.() -> Unit) {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles())
        try {
            client.context.window.size = Vec2i(854, 480)
            client.start(audio = false, assets = false)
            Scene(client.context, client.context.renderer[GUIRenderer]!!).test()
        } finally {
            client.stop()
        }
    }

    private fun GUIRenderer.highlighted(button: AbstractButtonElement, focused: Boolean) = widgetInput.isHighlighted(button.hovered, focused)

    fun `onboarding with an active speech library`() = scene {
        val screen = onboarding(true, InputType.MOUSE)
        val button = screen.narratorButton
        assertSame(screen.focusedElement, button)
        assertFalse(gui.highlighted(button, true))
        for ((key, mode) in listOf(KeyCodes.KEY_ENTER to NarratorModes.ALL, KeyCodes.KEY_SPACE to NarratorModes.CHAT, KeyCodes.KEY_KP_ENTER to NarratorModes.SYSTEM)) {
            tap(key)
            assertEquals(context.narrator.mode, mode)
            assertTrue(gui.highlighted(button, true))
        }

        run { screen.focus(screen.sounds); gui.gui.push(MusicSettingsMenu(gui)); gui.gui.pop() }
        assertSame(screen.focusedElement, screen.sounds)
        run { context.window.size = Vec2i(900, 500) }
        DialogFlowHarness.awaitFrames(context)
        assertSame(screen.focusedElement, screen.sounds)

        assertSame(onboarding(true, InputType.KEYBOARD_TAB).let { it.focusedElement }, (gui.gui.screens.single() as AccessibilityOnboardingScreen).narratorButton)
    }

    fun `onboarding without a speech library`() = scene {
        assertNull(onboarding(false, InputType.MOUSE).focusedElement)
        val screen = onboarding(false, InputType.KEYBOARD_TAB)
        assertTrue(screen.narratorButton.disabled)
        assertSame(screen.focusedElement, screen.widgets.first())
    }

    fun `options opened by key and by mouse`() = scene {
        for (keyboard in listOf(true, false)) {
            run { gui.gui.open(PauseMenu(gui)) }
            val pause = gui.gui.screens.single() as PauseMenu
            val options = pause.buttons[7]
            if (keyboard) {
                run { gui.widgetInput.setType(InputType.KEYBOARD_TAB); pause.focus(options) }
                tap(KeyCodes.KEY_ENTER)
            } else {
                point(pause.position(options)!! + Vec2f(5, 5))
                tap(KeyCodes.MOUSE_BUTTON_LEFT)
            }
            val menu = gui.gui.screens.first() as OptionsMenu
            if (keyboard) assertTrue(menu.focusedElement is SliderElement) else assertNull(menu.focusedElement)
        }
    }

    private class FieldMenu(guiRenderer: GUIRenderer) : Menu(guiRenderer) {
        val first = ButtonElement(guiRenderer, "a") {}
        val field = TextBoxElement(guiRenderer)
        override val initialFocus get() = field
        val current get() = focusedElement

        init {
            this += TextElement(guiRenderer, "title")
            this += first
            this += field
        }
    }

    fun `a fixed text field is edited whatever the last input`() = scene {
        for (type in listOf(InputType.MOUSE, InputType.KEYBOARD_ARROW, InputType.KEYBOARD_TAB, InputType.KEYBOARD_SELECTION)) {
            val menu = FieldMenu(gui)
            run { gui.widgetInput.setType(type); gui.gui.open(menu) }
            assertSame(menu.current, menu.field, type.name)
            assertTrue(menu.capturesTextInput, type.name)
        }
    }

    fun `the highlight follows the input type at once`() = scene {
        val menu = FieldMenu(gui)
        run { gui.gui.open(menu) }
        run { menu.focus(null) }
        val position = menu.position(menu.first)!!
        point(position + Vec2f(4, 4))
        assertTrue(menu.first.hovered)
        run { menu.focus(menu.first) }
        point(Vec2f(1, 1))
        assertFalse(menu.first.hovered)
        assertSame(menu.current, menu.first)
        tap(KeyCodes.KEY_ENTER)
        assertTrue(gui.highlighted(menu.first, true))
        run { context.events.fire(MouseEnterEvent(context)) }
        point(Vec2f(40, 1))
        assertTrue(gui.widgetInput.inputType.isKeyboard)
        tap(KeyCodes.MOUSE_BUTTON_RIGHT)
        assertFalse(menu.first.hovered)
        assertSame(menu.current, menu.first)
    }
}
