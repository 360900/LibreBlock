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
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.config.profile.profiles.gui.chat.NarratorModes
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.language.lang.LanguageFile
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.events.click.ClickEvent
import org.libreblock.gui.narrator.Narrator
import org.libreblock.gui.narrator.NarratorBackend
import org.libreblock.gui.narrator.NarratorHotkey
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.font.renderer.element.CharSpacing
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.MusicSettingsMenu
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.gui.screen.title.AccessibilityOnboardingScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.TitleScreen
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.hud.elements.other.ToastsElement
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.widgets.InputType
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.gui.rendering.title.Panorama
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** other/gaps-6 Part 4: the onboarding screen opens over the title screen and Escape finishes it. */
@Test(groups = ["rendering"])
class AccessibilityOnboardingFlowTest {

    fun `escape fades out, saves the option and opens the title screen`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val gui = client.context.renderer[GUIRenderer]!!
            val option = GameOptionsManager.options.onboardAccessibility
            option.set(true)
            client.context.rendering.runOnRenderThread { AccessibilityOnboardingScreen.openOrNext(gui) { gui.gui.open(TitleScreen) } }
            val screen = gui.gui.screens.single() as AccessibilityOnboardingScreen
            assertTrue(Panorama.stopped)
            assertEquals(screen.narrationTitle, "Accessibility Setup")

            client.context.rendering.runOnRenderThread { gui.gui.push(MusicSettingsMenu(gui)) }
            client.context.rendering.runOnRenderThread { gui.gui.pop() }
            assertTrue(gui.gui.screens.single() === screen)
            assertTrue(option.value)

            client.context.rendering.runOnRenderThread { gui.gui.popOrPause() }
            val timeout = TimeSource.Monotonic.markNow() + 30.seconds
            while (gui.gui.screens.singleOrNull() !is TitleScreen) {
                check(!timeout.hasPassedNow()) { "Timed out" }
                Thread.sleep(20)
            }
            assertFalse(option.value)
            assertFalse(Panorama.stopped)
        } finally {
            client.stop()
        }
    }

    /** Selecting the focusable text panel by mouse or by key runs the click event in its text, and only that. */
    fun `the text panel runs its click event on a left click, Enter, Space and keypad Enter`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val translators = IntegratedLanguage.LANGUAGE.translators
        val language = translators[Namespaces.LIBREBLOCK]!!
        var title: ChatComponent = TextComponent("")
        translators[Namespaces.LIBREBLOCK] = object : Translator {
            override fun template(key: ResourceLocation?) = language.template(key)
            override fun translate(key: ResourceLocation?, parent: TextComponent?, restricted: Boolean, vararg data: Any?): ChatComponent? {
                if (key == libreblock("accessibility.onboarding.screen.title")) return title
                return language.translate(key, parent, restricted, *data)
            }
        }
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val gui = client.context.renderer[GUIRenderer]!!
            var clicks = 0
            val event = object : ClickEvent {
                override fun onClick(guiRenderer: GUIRenderer, position: Vec2f, button: MouseButtons, action: MouseActions) {
                    clicks++
                }
            }
            title = BaseComponent(mutableListOf<ChatComponent>(TextComponent("Read "), TextComponent("this", clickEvent = event)))
            GameOptionsManager.options.onboardAccessibility.set(true)
            client.context.rendering.runOnRenderThread { AccessibilityOnboardingScreen.openOrNext(gui) {} }
            val screen = gui.gui.screens.single() as AccessibilityOnboardingScreen
            client.context.rendering.runOnRenderThread {
                val layout = AccessibilityOnboardingScreen.layout(screen.width, screen.height, 1)
                val inside = Vec2f(layout.panel.x + 5, layout.panel.y + 5)
                val panel = screen.getAt(inside)!!.first
                assertTrue(panel.canFocus)

                screen.onMouseAction(inside, MouseButtons.RIGHT, MouseActions.PRESS, 1)
                screen.onMouseAction(inside, MouseButtons.LEFT, MouseActions.RELEASE, 1)
                assertEquals(clicks, 0)
                screen.onMouseAction(inside, MouseButtons.LEFT, MouseActions.PRESS, 1)
                assertEquals(clicks, 1)
                assertSame(screen.focusedElement, panel)

                screen.onKey(KeyCodes.KEY_ENTER, KeyChangeTypes.PRESS)
                assertEquals(clicks, 2)
                screen.onKey(KeyCodes.KEY_ENTER, KeyChangeTypes.RELEASE)
                assertEquals(clicks, 2)
                screen.onKey(KeyCodes.KEY_SPACE, KeyChangeTypes.PRESS)
                assertEquals(clicks, 3)
                screen.onKey(KeyCodes.KEY_KP_ENTER, KeyChangeTypes.REPEAT)
                assertEquals(clicks, 4)
                screen.onKey(KeyCodes.KEY_A, KeyChangeTypes.PRESS)
                assertEquals(clicks, 4)
                assertSame(screen.focusedElement, panel)
            }

            title = TextComponent("No click event")
            client.context.rendering.runOnRenderThread { AccessibilityOnboardingScreen.openOrNext(gui) {} }
            val plain = gui.gui.screens.single() as AccessibilityOnboardingScreen
            client.context.rendering.runOnRenderThread {
                val layout = AccessibilityOnboardingScreen.layout(plain.width, plain.height, 1)
                val inside = Vec2f(layout.panel.x + 5, layout.panel.y + 5)
                val panel = plain.getAt(inside)!!.first
                plain.onMouseAction(inside, MouseButtons.LEFT, MouseActions.PRESS, 1)
                assertSame(plain.focusedElement, panel)
                plain.onKey(KeyCodes.KEY_ENTER, KeyChangeTypes.PRESS)
            }
            assertEquals(clicks, 4)
            assertSame(gui.gui.screens.single(), plain)
        } finally {
            translators[Namespaces.LIBREBLOCK] = language
            client.stop()
        }
    }

    /** The narrator hotkey syncs the onboarding screen's cycle button too. */
    fun `narrator hotkey syncs the onboarding button`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles())
        val option = GameOptionsManager.options.onboardAccessibility
        val previous = option.value
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            val gui = context.renderer[GUIRenderer]!!
            var mode = NarratorModes.OFF
            val backend = object : NarratorBackend {
                override val active = true
                override fun say(text: String, interrupt: Boolean, volume: Float) = Unit
                override fun clear() = Unit
            }
            val narrator = Narrator(backend, { mode }, { mode = it }, { 1.0f })
            RenderContext::class.java.getDeclaredField("_narrator").apply { isAccessible = true }.set(context, narrator)
            option.set(true)
            context.rendering.runOnRenderThread { AccessibilityOnboardingScreen.openOrNext(gui) { gui.gui.open(TitleScreen) } }
            val screen = gui.gui.screens.single() as AccessibilityOnboardingScreen
            assertSame(screen.focusedElement, screen.narratorButton)
            assertFalse(screen.narratorButton.hovered)
            context.rendering.runOnRenderThread {
                gui.widgetInput.setType(InputType.KEYBOARD_TAB)
                gui.gui.push(MusicSettingsMenu(gui))
                gui.gui.pop()
            }
            assertSame(screen.focusedElement, screen.narratorButton)
            val before = screen.narratorButton.textElement.chatComponent.message
            context.rendering.runOnRenderThread { NarratorHotkey.press(gui) }
            assertEquals(mode, NarratorModes.ALL)
            val after = screen.narratorButton.textElement.chatComponent.message
            assertTrue(after != before)
            assertTrue(after.contains(ScreenText.tr(context, "options.narrator.all").message))
        } finally {
            option.set(previous)
            client.stop()
        }
    }

    /** The narrator toast also shows without a world. */
    fun `narrator mode change shows its toast on the title screen`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            val gui = context.renderer[GUIRenderer]!!
            var mode = NarratorModes.OFF
            val narrator = Narrator(object : NarratorBackend {
                override val active = true
                override fun say(text: String, interrupt: Boolean, volume: Float) = Unit
                override fun clear() = Unit
            }, { mode }, { mode = it }, { 1.0f }).apply { toast = context.narrator.toast }
            RenderContext::class.java.getDeclaredField("_narrator").apply { isAccessible = true }.set(context, narrator)
            context.rendering.runOnRenderThread { narrator.change(NarratorModes.ALL) }
            val field = GUIRenderer::class.java.getDeclaredField("menuToasts").apply { isAccessible = true }
            val timeout = TimeSource.Monotonic.markNow() + 10.seconds
            var toasts: ToastsElement? = null
            while (toasts == null || toasts.shown == 0) {
                check(!timeout.hasPassedNow()) { "No toast" }
                Thread.sleep(20)
                toasts = (field.get(gui) as? LayoutedGUIElement<*>)?.layout as? ToastsElement
            }
            val visible = ToastsElement::class.java.getDeclaredField("visible").apply { isAccessible = true }.get(toasts) as List<*>
            val toast = visible.single()!!.let { it::class.java.getDeclaredField("toast").apply { isAccessible = true }.get(it) } as ToastsElement.SystemToast
            assertEquals(toast.kind, ToastsElement.Kinds.NARRATOR)
            assertEquals(toast.title.message, ScreenText.tr(context, "narrator.toast.enabled").message)
            assertEquals(toast.message?.message, ScreenText.tr(context, "options.narrator.all").message)
        } finally {
            client.stop()
        }
    }

    /** After the language screen reloads the resources, the onboarding buttons read their labels again. */
    fun `buttons read their labels again after a reload`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val gui = client.context.renderer[GUIRenderer]!!
            GameOptionsManager.options.onboardAccessibility.set(true)
            client.context.rendering.runOnRenderThread { AccessibilityOnboardingScreen.openOrNext(gui) { gui.gui.open(TitleScreen) } }
            val screen = gui.gui.screens.single() as AccessibilityOnboardingScreen
            assertEquals(screen.sounds.labelRight, 130)
            assertEquals(screen.language.labelRight, 131)
            assertEquals(screen.proceed.labelRight, 148)
            val buttons = mapOf(screen.sounds to "options.sounds", screen.accessibility to "accessibility.onboarding.accessibility.button", screen.language to "options.language", screen.proceed to "gui.continue")
            client.context.rendering.runOnRenderThread { for (button in buttons.keys) button.textElement.text = "stale" }
            ScreenText.invalidate()
            val timeout = TimeSource.Monotonic.markNow() + 30.seconds
            while (buttons.keys.any { it.textElement.chatComponent.message == "stale" }) {
                check(!timeout.hasPassedNow()) { "Timed out" }
                Thread.sleep(20)
            }
            for ((button, key) in buttons) assertEquals(button.textElement.chatComponent.message, ScreenText.tr(client.context, key).message)
        } finally {
            client.stop()
        }
    }

    /** A panel line wrapped at 366 px stays one line, centred by its whole width, on a GUI narrower than the panel. */
    fun `panel lines are not wrapped again at the gui width`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val gui = client.context.renderer[GUIRenderer]!!
            client.context.rendering.runOnRenderThread { client.context.window.size = Vec2i(640, 480) }
            val timeout = TimeSource.Monotonic.markNow() + 30.seconds
            while (gui.scaledSize.x.toInt() != 320) {
                check(!timeout.hasPassedNow()) { "GUI width ${gui.scaledSize.x}" }
                Thread.sleep(20)
            }
            var width = 0
            var narrow = 0.0f
            var wide = 0.0f
            var lines = 0
            client.context.rendering.runOnRenderThread {
                var text = ""
                while (HudCanvas.width(gui, TextComponent(text)) <= 330 && text.length < 200) text += "a"
                val line = TextComponent(text)
                width = HudCanvas.width(gui, line)
                val properties = TextRenderProperties(charSpacing = CharSpacing.VERTICAL, shadow = false)
                narrow = HudCanvas.textElement(gui, line, properties).size.x
                val element = HudCanvas.textElement(gui, line, properties, AccessibilityOnboardingScreen.PANEL_WIDTH.toFloat())
                wide = element.size.x
                lines = element.info.lines.size
            }
            assertTrue(width in 331..AccessibilityOnboardingScreen.WRAP, "natural width $width")
            assertTrue(narrow <= 320.0f, "bounded by the GUI: $narrow")
            assertEquals(wide.toInt(), width)
            assertEquals(lines, 1)
        } finally {
            client.stop()
        }
    }

    /** A longer title is wrapped anew: the panel keeps its width and grows. */
    fun `the title panel takes the lines of a new language`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val gui = client.context.renderer[GUIRenderer]!!
            GameOptionsManager.options.onboardAccessibility.set(true)
            client.context.rendering.runOnRenderThread { AccessibilityOnboardingScreen.openOrNext(gui) { gui.gui.open(TitleScreen) } }
            val screen = gui.gui.screens.single() as AccessibilityOnboardingScreen
            var before = Vec2f.EMPTY
            var after = Vec2f.EMPTY
            client.context.rendering.runOnRenderThread {
                screen.forceSilentApply()
                before = screen.widgets.first().size
                IntegratedLanguage.LANGUAGE.translators[Namespaces.LIBREBLOCK] = LanguageFile("test", Namespaces.LIBREBLOCK, mutableMapOf("accessibility.onboarding.screen.title" to "word ".repeat(200)))
                ScreenText.invalidate()
                screen.tick()
                after = screen.widgets.first().size
            }
            assertEquals(after.x, before.x)
            assertTrue(after.y > before.y, "$before -> $after")
        } finally {
            IntegratedLanguage.load("en_us")
            client.stop()
        }
    }
}
