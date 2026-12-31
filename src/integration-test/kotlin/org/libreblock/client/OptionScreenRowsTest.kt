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

import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.BaseComponent
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import it.unimi.dsi.fastutil.ints.IntSet
import it.unimi.dsi.fastutil.ints.IntSets
import org.libreblock.LibreBlockSIT
import org.libreblock.assets.pack.PackReloads
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.options.GameOptions
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.config.options.OptionsSpec as VideoOptionsSpec
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.config.profile.SelectedProfiles
import org.libreblock.config.profile.profiles.gui.chat.NarratorModes
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.language.placeholder.PlaceholderUtil
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.world.audio.MusicToasts
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.events.input.KeyInputEvent
import org.libreblock.gui.rendering.frame.WindowStartup
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.font.types.FontType
import org.libreblock.gui.rendering.font.types.font.Font
import org.libreblock.gui.rendering.font.types.font.FontOptions
import org.libreblock.gui.rendering.font.types.font.FontProvider
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.input.button.AbstractButtonElement
import org.libreblock.gui.rendering.gui.elements.input.slider.SliderElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.popper.PopperGUIElement
import org.libreblock.gui.rendering.gui.gui.popper.PopperManager
import org.libreblock.gui.rendering.gui.gui.popper.text.TextPopper
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.AccessibilityMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.ChatSettingsMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.ControlsSettingsMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.GUISettingsMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.KeyBindsScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.LanguageSettingsMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.MouseSettingsMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.MusicSettingsMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.OptionsMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.VideoSettingsMenu
import org.libreblock.gui.rendering.gui.gui.screen.spec.OptionsListScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.OptionsSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.gui.screen.spec.TooltipButtonElement
import org.libreblock.gui.rendering.gui.gui.screen.title.TitleScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.multiplayer.MultiplayerWarningScreen
import org.libreblock.gui.rendering.gui.hud.elements.other.ToastsElement
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugHUDElement
import org.libreblock.gui.rendering.gui.mesh.GuiMeshCache
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.gui.rendering.input.key.DefaultKeyBindings
import org.libreblock.gui.rendering.system.window.dummy.DummyWindow
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.client.resourcepack.PackService
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.io.IOException
import java.nio.file.Files
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.pow
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import org.libreblock.gui.narrator.NarrationCollector
import org.libreblock.gui.narrator.NarrationTriggers
import org.libreblock.gui.rendering.gui.gui.screen.spec.SpecScreen

/** The rows of the option screens, their labels and their `options.txt` lines. */
@Test(groups = ["rendering"])
class OptionScreenRowsTest {
    private lateinit var context: RenderContext
    private lateinit var gui: GUIRenderer
    private lateinit var options: GameOptions

    private fun run(test: (SelectedProfiles) -> Unit) {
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
            test(profiles)
        } finally {
            GameOptionsManager.enabled = false
            GameOptionsManager.attach(createProfiles(), previous)
            client.stop()
            file.parent.toFile().deleteRecursively()
        }
    }

    private fun t(key: String, vararg data: Any?) = ScreenText.tr(context, key, *data).message
    private fun on(key: String, on: Boolean) = value(key, t(if (on) "options.on" else "options.off"))
    private fun value(key: String, value: Any) = t("options.generic_value", t(key), value)
    private fun choice(key: String, value: String) = value(key, t(value))
    private fun narrator() = if (context.narrator.backend.active) choice("options.narrator", "options.off") else choice("options.narrator", "options.narrator.notavailable")

    private fun label(element: Element) = when (element) {
        is AbstractButtonElement -> element.textElement.chatComponent.message
        is SliderElement -> element.textElement.chatComponent.message
        is OptionsListScreen.HeaderElement -> element.text.message
        else -> throw IllegalStateException("$element")
    }

    private inline fun <reified T> top() = (gui.gui.elementOrder.first() as LayoutedGUIElement<*>).layout as T

    private inline fun <reified T : OptionsListScreen> open(crossinline create: () -> T): T {
        fire { gui.gui.push(create()) }
        awaitFrames(2)
        return top()
    }

    private fun rows(screen: OptionsListScreen) = screen.widgets.drop(1).map { label(it) }

    private fun button(screen: OptionsListScreen, label: String) = screen.widgets.first { label(it) == label } as AbstractButtonElement

    private fun press(screen: OptionsListScreen, label: String) {
        val button = button(screen, label)
        fire { button.submit() }
        awaitFrames(1)
    }

    private fun tooltips() = (PopperManager::class.java.getDeclaredField("poppers").apply { isAccessible = true }.get(gui.popper) as List<*>).map {
        (TextPopper::class.java.getDeclaredMethod("getTextElement").apply { isAccessible = true }.invoke((it as PopperGUIElement).layout) as TextElement).chatComponent.message
    }

    @Suppress("UNCHECKED_CAST")
    private fun placed(screen: SpecScreen) = SpecScreen::class.java.getDeclaredField("placed").apply { isAccessible = true }.get(screen) as List<SpecScreen.Placed>

    private fun narration(button: AbstractButtonElement): String {
        val collector = NarrationCollector()
        collector.update(NarrationTriggers.KEYBOARD, { key, data -> t(key, *data) }) { button.narrate(it, true) }
        return collector.collect(true)
    }

    private fun saved() = Files.readAllLines(options.file!!)
    private fun reloaded() = GameOptions(options.file).also { it.load() }
    private fun scroll(screen: OptionsListScreen) = OptionsListScreen::class.java.getDeclaredField("scroll").apply { isAccessible = true }.getDouble(screen)
    fun `the first video option is the exclusive fullscreen mode`() = run { _ ->
        fun first() = label(open { VideoSettingsMenu(gui) }.widgets.first { it is SliderElement })
        assertEquals(first(), choice("options.fullscreen.exclusive.mode", "options.fullscreen.unavailable"))
        fire { (context.window as DummyWindow).videoModes = listOf(WindowStartup.VideoMode(1920, 1080, 8, 8, 8, 60)) }
        assertEquals(first(), choice("options.fullscreen.exclusive.mode", "options.fullscreen.current"))
    }

    fun `the hold buttons of the controls carry the key names`() = run { _ ->
        val hold = listOf("key.sneak", "key.sprint", "key.attack", "key.use").map { choice(it, "options.key.hold") }
        assertEquals(rows(open { ControlsSettingsMenu(gui) }).filter { it.endsWith(": ${t("options.key.hold")}") }, hold)
        assertEquals(hold.first(), "Sneak: Hold")
    }

    fun `video settings warning tick relays out on another monitor`() = run { _ ->
        val screen = open { VideoSettingsMenu(gui) }
        fire { screen.onScroll(Vec2f(1.0f, 100.0f), Vec2f(0.0f, -10.0f)) }
        assertEquals(scroll(screen), 120.0)
        fire { (context.window as DummyWindow).monitor = 1L }
        fire { options.preferredGraphicsBackend.set("opengl") }
        awaitFrames(2)
        assertEquals(scroll(screen), 0.0)
    }

    fun `the GUI scale clamp counts force Unicode`() = run { profiles ->
        fire {
            profiles.gui.forceUnicodeFont = true
            context.window.size = Vec2i(1280, 720)
        }
        awaitFrames(2)
        fire { options.guiScale.set(4) }
        assertEquals(options.guiScale.value, 4)
    }

    fun `a font option interrupted by a broken glyph keeps the GUI scale`() = run { profiles ->
        fire { context.window.size = Vec2i(1280, 720) }
        awaitFrames(2)
        assertEquals(gui.guiScale, 3)
        val broken = object : FontType {
            override val codePoints: IntSet = IntSets.singleton('a'.code)
            override fun get(codePoint: Int) = throw IOException("broken")
        }
        val fonts = FontManager::class.java.getDeclaredField("fonts").apply { isAccessible = true }
        fire {
            val font = Font(listOf(FontProvider(broken, mapOf(FontOptions.UNIFORM to true))), context.font.missingGlyph)
            @Suppress("UNCHECKED_CAST")
            fonts.set(context.font, (fonts.get(context.font) as Map<ResourceLocation, FontType>) + (ResourceLocation("test", "broken") to font))
            profiles.gui.forceUnicodeFont = true
        }
        awaitFrames(2)
        assertTrue(profiles.gui.forceUnicodeFont)
        assertEquals(gui.guiScale, 3)
        fire { profiles.gui.forceUnicodeFont = false }
        awaitFrames(2)
        assertFalse(context.font.interrupted)
    }

    /** A display scale of 2 leaves the window at 640 by 360 points while the framebuffer has 1280 by 720 pixels: scale, cap and debug scale use the pixels. */
    fun `GUI and debug scale follow the framebuffer pixels`() = run { profiles ->
        fire {
            profiles.gui.forceUnicodeFont = true
            (context.window as DummyWindow).systemScale = Vec2f(2.0f)
            context.window.size = Vec2i(1280, 720)
        }
        awaitFrames(2)
        assertEquals(gui.guiScale, 4)
        assertEquals(gui.scaledSize, Vec2f(320.0f, 180.0f))
        assertEquals(options.maxGuiScale(), 4)
        assertEquals(gui.halfSize * (2.0f * gui.guiScale), Vec2f(1280.0f, 720.0f))
        assertEquals(context.system.viewport, Vec2i(1280, 720))
        val debug = DebugHUDElement.canvas(gui, Vec2f.EMPTY, GuiMeshCache(context, gui.halfSize), null)
        assertEquals(Pair(debug.width, debug.height), Pair(640, 360))
        fire { gui.onMouseMove(Vec2f(640.0f, 360.0f)) }
        assertEquals(gui.currentMousePosition, Vec2f(160.0f, 90.0f))
    }

    /** GUI Settings switches the Unicode font, which raises the cap from 3 to 4; back on Video Settings the slider reaches 4 and keeps its scroll and focus. */
    fun `the GUI scale slider follows the cap after GUI Settings`() = run { profiles ->
        fire { context.window.size = Vec2i(1280, 720) }
        awaitFrames(2)
        val screen = open { VideoSettingsMenu(gui) }
        val slider = screen.widgets.first { it is SliderElement && label(it).startsWith(t("options.guiScale")) } as SliderElement
        assertEquals(slider.max, 3.0)
        fire { screen.onScroll(Vec2f(1.0f, 100.0f), Vec2f(0.0f, -1.0f)) }
        val scrolled = scroll(screen)
        assertTrue(scrolled > 0.0)
        fire { screen.focus(slider) }
        open { GUISettingsMenu(gui) }
        fire { profiles.gui.forceUnicodeFont = true }
        awaitFrames(2)
        fire { gui.gui.pop() }
        awaitFrames(2)
        assertTrue(top<VideoSettingsMenu>() === screen)
        assertTrue(slider in screen.widgets)
        assertEquals(slider.max, 4.0)
        assertEquals(scroll(screen), scrolled)
        assertTrue(screen.focusedElement === slider)
        fire { slider.value = slider.max }
        assertEquals(options.guiScale.value, 4)
        assertEquals(label(slider), value("options.guiScale", 4))
    }

    private class HeaderGlyphs : GuiVertexConsumer {
        val tops = sortedSetOf<Float>()
        override fun ensureSize(primitives: Int) = Unit
        override fun addQuad(positions: FloatArray, uv: PackedUVArray, texture: ShaderTexture, tint: RGBAColor, options: GUIVertexOptions?, glintUV: FloatArray?) = Unit
        override fun addQuad(startX: Float, startY: Float, endX: Float, endY: Float, texture: ShaderTexture, uvStartX: Float, uvStartY: Float, uvEndX: Float, uvEndY: Float, tint: RGBAColor, options: GUIVertexOptions?) = Unit
        override fun addQuad(start: Vec2f, end: Vec2f, tint: RGBAColor, options: GUIVertexOptions?) = Unit
        override fun addChar(start: Vec2f, end: Vec2f, texture: ShaderTexture, uvStart: Vec2f, uvEnd: Vec2f, topShift: Float, bottomShift: Float, tint: RGBAColor, options: GUIVertexOptions?) {
            if (start.y < ScreenSpec.HEADER) tops += start.y
        }
    }

    /** The restart line sits 2 below the title and the two are centred in the 33 high header (y 7 and 18). */
    fun `the restart line centres the video settings header`() = run { _ ->
        val screen = open { VideoSettingsMenu(gui) }
        fun header() = HeaderGlyphs().also { fire { screen.forceRender(Vec2f.EMPTY, it, null) } }.tops
        val alone = header().first()
        fire { options.preferredGraphicsBackend.set("opengl") }
        awaitFrames(2)
        val lines = header()
        assertEquals(lines.first(), alone - 5.0f)
        assertTrue(lines.first() + 11.0f in lines, "$lines")
        assertFalse(lines.first() + 10.0f in lines, "$lines")
    }

    private fun shownToasts(): List<ToastsElement.Toast> {
        val shown = AtomicReference<List<ToastsElement.Toast>>()
        fire { shown.set(gui.toasts?.showing ?: emptyList()) }
        awaitFrames(1)
        return shown.get()
    }

    /** The narrator hotkey toast also shows outside a world, here over the title screen. */
    fun `the narrator toast shows on the title screen`() = run { _ ->
        val mode = context.narrator.mode
        try {
            if ((gui.gui.elementOrder.first() as LayoutedGUIElement<*>).layout !is TitleScreen) fire { gui.gui.push(TitleScreen(gui, "Player", "26.4")) }
            awaitFrames(1)
            assertTrue(top<Any>() is TitleScreen)
            assertTrue(shownToasts().none { it.kind == ToastsElement.Kinds.NARRATOR })
            fire { context.narrator.change(NarratorModes.ALL) }
            awaitFrames(3)
            val title = t(if (context.narrator.backend.active) "narrator.toast.enabled" else "narrator.toast.disabled")
            val toast = shownToasts().filterIsInstance<ToastsElement.SystemToast>().single { it.kind == ToastsElement.Kinds.NARRATOR }
            assertEquals(toast.title.message, title)
            assertEquals(gui.hud, null)
        } finally {
            fire { context.narrator.change(mode) }
        }
    }

    /** A pack load failure toast replaces the one already shown. */
    fun `pack load failure toasts replace each other`() = run { _ ->
        repeat(2) { PackService.toast(PackReloads.LOAD_FAIL, null) }
        awaitFrames(3)
        val toasts = gui.toasts!!
        assertEquals(toasts.shown + toasts.waiting, 1)
    }

    fun `f11 refreshes video settings under a child screen and a failed change rolls it back`() = run { _ ->
        val window = context.window as DummyWindow
        fire { window.fullscreen = false; options.fullscreen.set(false) }
        val screen = open { VideoSettingsMenu(gui) }
        val button = button(screen, on("options.fullscreen", false))
        open { GUISettingsMenu(gui) }

        fire { DefaultKeyBindings.toggleFullscreen(context) }
        assertTrue(options.fullscreen.value)
        assertEquals(label(button), on("options.fullscreen", true))
        awaitFrames(2)
        assertTrue(window.fullscreen)

        window.fullscreenFails = true
        try {
            var toggled: Pair<Boolean, String>? = null
            val applying = CompletableFuture<Pair<Boolean, String>>()
            window.onFullscreen = { applying.complete(options.fullscreen.value to label(button)) }
            fire { DefaultKeyBindings.toggleFullscreen(context); toggled = options.fullscreen.value to label(button) }
            assertEquals(toggled, false to on("options.fullscreen", false))
            // The rest of the frame's queue and tick keep the toggled state until the frame applies it.
            assertEquals(applying.get(30, TimeUnit.SECONDS), false to on("options.fullscreen", false))
            awaitFrames(2)
            assertTrue(window.fullscreen)
            assertTrue(options.fullscreen.value)
            assertEquals(label(button), on("options.fullscreen", true))
        } finally {
            window.onFullscreen = {}
            window.fullscreenFails = false
            fire { window.fullscreen = false; options.fullscreen.set(false) }
        }
    }

    fun `key binds save options when another screen covers them`() = run { _ ->
        fire { gui.gui.push(KeyBindsScreen(gui)) }
        awaitFrames(2)
        options.gamma.set(0.25)
        fire { gui.gui.push(OptionsMenu(gui)) }
        awaitFrames(2)
        assertTrue(saved().contains("gamma:0.25"))
    }

    fun `an options screen keeps the unknown lines of a newer options file`() = run { _ ->
        Files.writeString(options.file!!, "version:6000\nfutureOption:keep:this\nautoSuggestions:true\ngamma:0.25\nlaterOption:[1,2]\n")
        assertTrue(options.load())
        val screen = open { ChatSettingsMenu(gui) }
        press(screen, on("options.autoSuggestCommands", true))
        val head = listOf("version:6000", "futureOption:keep:this", "autoSuggestions:false", "gamma:0.25", "laterOption:[1,2]")
        assertEquals(saved().take(5), head)
        fire { gui.gui.pop() }
        awaitFrames(2)
        assertEquals(saved().take(5), head)

        val restarted = reloaded()
        assertFalse(restarted.autoSuggestions.value)
        assertEquals(restarted.gamma.value, 0.25)
        restarted.save()
        assertEquals(saved().take(5), head)
    }

    fun `accessibility rows`() = run { profiles ->
        val screen = open { AccessibilityMenu(gui) }
        assertEquals(rows(screen), listOf(
            narrator(), t("options.controls"),
            on("options.showSubtitles", false), on("options.accessibility.high_contrast", false),
            value("options.accessibility.menu_background_blurriness", 5), value("options.accessibility.text_background_opacity", "50%"),
            choice("options.accessibility.text_background", "options.accessibility.text_background.chat"), value("options.chat.opacity", "100%"),
            value("options.chat.line_spacing", "0%"), t("options.chat.delay_none"),
            value("options.notifications.display_time", "1.0x"), on("options.viewBobbing", true),
            value("options.screenEffectScale", "100%"), value("options.fovEffectScale", "100%"),
            value("options.darknessEffectScale", "100%"), value("options.damageTiltStrength", "100%"),
            value("options.glintSpeed", "50%"), value("options.glintStrength", "75%"),
            on("options.hideLightningFlashes", false), on("options.darkMojangStudiosBackgroundColor", false),
            value("options.accessibility.panorama_speed", "100%"), on("options.hideSplashTexts", false),
            on("options.accessibility.narrator_hotkey", true), on("options.rotateWithMinecart", false),
            on("options.accessibility.high_contrast_block_outline", false),
        ))
        assertTrue(button(screen, on("options.accessibility.high_contrast", false)).disabled)
        assertTrue(button(screen, on("options.rotateWithMinecart", false)).disabled)

        press(screen, on("options.darkMojangStudiosBackgroundColor", false))
        press(screen, on("options.hideSplashTexts", false))
        press(screen, on("options.hideLightningFlashes", false))
        press(screen, on("options.accessibility.narrator_hotkey", true))
        press(screen, choice("options.accessibility.text_background", "options.accessibility.text_background.chat"))
        assertTrue(profiles.gui.accessibility.monochromeLogo)
        assertTrue(profiles.gui.accessibility.hideSplashTexts)
        assertTrue(profiles.rendering.sky.hideLightningFlash)
        assertFalse(profiles.gui.accessibility.narratorHotkey)
        assertFalse(profiles.gui.chat.backgroundForChatOnly)
        assertTrue(rows(screen).containsAll(listOf(on("options.darkMojangStudiosBackgroundColor", true), choice("options.accessibility.text_background", "options.accessibility.text_background.everywhere"))))
        assertTrue(saved().containsAll(listOf("darkMojangStudiosBackground:true", "hideSplashTexts:true", "hideLightningFlashes:true", "narratorHotkey:false", "backgroundForChatOnly:false")))
        val next = reloaded()
        assertTrue(next.darkMojangStudiosBackground.value && next.hideSplashTexts.value && next.hideLightningFlashes.value && !next.narratorHotkey.value && !next.backgroundForChatOnly.value)
    }

    /** ui/screens statement 46, ui/social-accessibility 3.1: the inactive High Contrast button shows its error tooltip while hovered. */
    fun `inactive high contrast shows its tooltip`() = run { _ ->
        val screen = open { AccessibilityMenu(gui) }
        val button = button(screen, on("options.accessibility.high_contrast", false)) as TooltipButtonElement
        assertTrue(button.disabled)
        val at = screen.position(button)!! + Vec2f(10.0f, 10.0f)
        fire { screen.onMouseMove(at, at) }
        awaitFrames(2)
        assertEquals(tooltips(), listOf(t("options.accessibility.high_contrast.error.tooltip")))
    }

    /** ui/screens statement 50: a language change reloads the resources, after which the open Options and Language screens read their button labels again. */
    fun `open screens read their labels again after a reload`() = run { _ ->
        fire { gui.gui.push(OptionsMenu(gui)) }
        awaitFrames(2)
        val options = top<OptionsMenu>()
        fire { gui.gui.push(LanguageSettingsMenu(gui)) }
        awaitFrames(2)
        val language = top<LanguageSettingsMenu>()
        val buttons = listOf(options, language).flatMap { screen -> screen.widgets.filter { it is AbstractButtonElement && label(it) == t("gui.done") } }.map { it as AbstractButtonElement }
        val skin = options.buttons.first() as AbstractButtonElement
        assertEquals(buttons.size, 2)
        fire { for (button in buttons + skin) button.textElement.text = "stale" }
        ScreenText.invalidate()
        await { label(buttons[1]) == t("gui.done") }
        assertEquals(label(buttons[1]), t("gui.done"))
        fire { gui.gui.pop() }
        await { label(buttons[0]) == t("gui.done") && label(skin) == t("options.skinCustomisation") }
        assertEquals(label(buttons[0]), t("gui.done"))
        assertEquals(label(skin), t("options.skinCustomisation"))
    }

    fun `chat rows`() = run { profiles ->
        options.chatDelay.set(1.5)
        val screen = open { ChatSettingsMenu(gui) }
        assertEquals(rows(screen), listOf(
            choice("options.chat.visibility", "options.chat.visibility.full"), on("options.chat.color", true),
            on("options.chat.links", true), on("options.chat.links.prompt", true),
            value("options.chat.opacity", "100%"), value("options.accessibility.text_background_opacity", "50%"),
            value("options.chat.scale", "100%"), value("options.chat.line_spacing", "0%"),
            t("options.chat.delay", "1.5"), t("options.pixel_value", t("options.chat.width"), 320),
            t("options.pixel_value", t("options.chat.height.focused"), 180), t("options.pixel_value", t("options.chat.height.unfocused"), 90),
            narrator(), on("options.autoSuggestCommands", true),
            on("options.hideMatchedNames", true), on("options.reducedDebugInfo", false),
            on("options.onlyShowSecureChat", false), on("options.chat.drafts", false),
            on("menu.options.chat.hidden", false), on("menu.options.chat.sign", false),
        ))
        assertEquals(profiles.gui.chat.delay, 1.5)
        press(screen, choice("options.chat.visibility", "options.chat.visibility.full"))
        press(screen, on("options.autoSuggestCommands", true))
        press(screen, on("options.hideMatchedNames", true))
        press(screen, on("options.reducedDebugInfo", false))
        press(screen, on("options.onlyShowSecureChat", false))
        press(screen, on("options.chat.drafts", false))
        press(screen, on("menu.options.chat.sign", false))
        assertEquals(profiles.gui.chat.chatMode.ordinal, 1)
        assertFalse(profiles.gui.chat.autoSuggestions)
        assertFalse(profiles.gui.chat.hideMatchedNames)
        assertTrue(profiles.gui.hud.reducedDebugInfo)
        assertTrue(profiles.gui.chat.onlyShowSecureChat)
        assertTrue(profiles.gui.chat.saveDrafts)
        assertTrue(profiles.gui.chat.signChat)
        assertTrue(rows(screen).contains(choice("options.chat.visibility", "options.chat.visibility.system")))
        fire { gui.gui.pop() }
        awaitFrames(2)
        assertTrue(saved().containsAll(listOf("chatVisibility:1", "hideMatchedNames:false", "reducedDebugInfo:true", "onlyShowSecureChat:true", "saveChatDrafts:true", "autoSuggestions:false", "chatDelay:1.5")))
        assertEquals(reloaded().chatDelay.value, 1.5)
    }

    fun `volume sliders keep the decimal of the options file`() = run { profiles ->
        options.sounds.getValue("music").set(0.7)
        val screen = open { MusicSettingsMenu(gui) }
        assertEquals(rows(screen)[1], value("soundCategory.music", "70%"))
        fire { screen.widgets.filterIsInstance<SliderElement>().first().value = 0.7 }
        assertEquals(rows(screen)[0], value("soundCategory.master", "70%"))
        assertEquals(profiles.audio.volume.master, 0.7f)
        fire { gui.gui.pop() }
        awaitFrames(2)
        assertTrue(saved().containsAll(listOf("soundCategory_master:0.7", "soundCategory_music:0.7")))
    }

    fun `music and sounds rows`() = run { profiles ->
        val screen = open { MusicSettingsMenu(gui) }
        val rows = rows(screen)
        assertEquals(rows.take(11), GameOptions.SOUND_CATEGORIES.map { value("soundCategory.$it", "100%") })
        assertEquals(rows.drop(11), listOf(
            choice("options.audioDevice", "options.audioDevice.default"),
            on("options.showSubtitles", false), on("options.directionalAudio", false),
            choice("options.music_frequency", "options.music_frequency.default"), choice("options.musicToast", "options.musicToast.never"),
            on("menu.options.vanilla_sounds", profiles.resources.assets.vanillaSounds),
        ))
        press(screen, on("options.directionalAudio", false))
        press(screen, on("options.showSubtitles", false))
        press(screen, choice("options.music_frequency", "options.music_frequency.default"))
        press(screen, choice("options.musicToast", "options.musicToast.never"))
        assertTrue(profiles.audio.directional)
        assertTrue(profiles.gui.hud.subtitles)
        assertEquals(profiles.audio.musicFrequency.name, "FREQUENT")
        assertEquals(profiles.audio.musicToast, MusicToasts.PAUSE)
        assertTrue(rows(screen).contains(choice("options.musicToast", "options.musicToast.pauseMenu")))
        assertTrue(rows(screen).contains(choice("options.music_frequency", "options.music_frequency.frequent")))
        assertTrue(saved().containsAll(listOf("directionalAudio:true", "showSubtitles:true", "musicFrequency:\"FREQUENT\"", "musicToast:\"pause\"", "soundDevice:\"\"")))
        assertEquals(reloaded().musicFrequency.value, "FREQUENT")
    }

    /** The switch sits beside the field of view slider and opens no screen. */
    fun `the options screen switches the server listing`() = run { profiles ->
        fire { gui.gui.push(OptionsMenu(gui)) }
        awaitFrames(2)
        val screen = top<OptionsMenu>()
        val placed = placed(screen).first { label(it.element) == on("options.allowServerListing", true) }
        val button = placed.element as AbstractButtonElement
        val layout = OptionsSpec.options(gui.scaledSize.x.toInt(), gui.scaledSize.y.toInt())
        assertEquals(Pair(placed.x, placed.y), Pair(layout.serverListing.x, layout.serverListing.y))
        assertEquals(button.size, Vec2f(150.0f, 20.0f))
        val narrated = narration(button)
        for (part in listOf(t("gui.narrate.button", on("options.allowServerListing", true)), t("options.allowServerListing.tooltip"), t("narration.cycle_button.usage.focused", on("options.allowServerListing", false)))) assertTrue(part in narrated, "$part: $narrated")

        fire { button.onMouseEnter(Vec2f(5.0f, 5.0f), Vec2f(placed.x + 5.0f, placed.y + 5.0f)) }
        assertEquals(tooltips(), listOf(t("options.allowServerListing.tooltip")))
        fire { button.onMouseLeave() }
        assertEquals(tooltips(), emptyList<String>())

        fire { button.submit() }
        awaitFrames(1)
        assertTrue(top<Any>() === screen)
        assertEquals(label(button), on("options.allowServerListing", false))
        assertFalse(profiles.session.playerListing)
        fire { gui.gui.pop() }
        awaitFrames(1)
        assertTrue(saved().containsAll(listOf("allowServerListing:false", "inGameNotification:false", "realmsNotifications:true")))
    }

    fun `leaving video settings with changed textures runs a full pack reload`() = run { _ ->
        val root = Files.createTempDirectory("video-packs")
        val previous = PackService.folder
        val listeners = PackService.reloadListeners.toList()
        val reloads = AtomicInteger()
        try {
            PackService.folder = root
            PackService.refresh()
            PackService.reloadListeners.clear()
            PackService.reloadListeners += { reloads.incrementAndGet() }
            open { VideoSettingsMenu(gui) }
            Files.createDirectories(root.resolve("Fresh"))
            Files.writeString(root.resolve("Fresh/pack.mcmeta"), """{"pack":{"description":"fresh","min_format":104,"max_format":104}}""")
            options.mipmapLevels.set(if (options.mipmapLevels.value == 0) 1 else 0)
            fire { gui.gui.pop() }
            val start = TimeSource.Monotonic.markNow()
            while (reloads.get() == 0 && start.elapsedNow() < 30.seconds) Thread.sleep(20)
            assertEquals(reloads.get(), 1)
            assertTrue("file/Fresh" in PackService.repository.available)
        } finally {
            PackService.reloadListeners.clear()
            PackService.reloadListeners += listeners
            PackService.folder = previous
            PackService.refresh()
            root.toFile().deleteRecursively()
        }
    }

    fun `the font options of GUI settings look like the others`() = run { profiles ->
        val screen = open { GUISettingsMenu(gui) }
        fun colors(text: ChatComponent): Set<Any?> = if (text is BaseComponent) text.parts.flatMapTo(HashSet()) { colors(it) } else setOf((text as? TextComponent)?.color)
        val plain = button(screen, on("menu.options.gui.wawla", false))
        val unicode = button(screen, on("menu.options.gui.force_unicode_font", false))
        for (button in listOf(unicode, button(screen, on("menu.options.gui.japanese_glyph_variants", profiles.gui.japaneseGlyphVariants)))) {
            assertEquals(colors(button.textElement.chatComponent), colors(plain.textElement.chatComponent))
        }
        press(screen, on("menu.options.gui.force_unicode_font", false))
        assertTrue(profiles.gui.forceUnicodeFont)
        assertEquals(label(unicode), on("menu.options.gui.force_unicode_font", true))
    }

    fun `video settings from the title open GUI settings but disable world actions`() = run { _ ->
        val screen = open { VideoSettingsMenu(gui) }
        assertTrue(button(screen, t("menu.pause.options.debug")).disabled)
        press(screen, t("menu.options.video.gui"))
        val settings = top<GUISettingsMenu>()
        val last = button(settings, on("menu.options.gui.wawla_entity_hand", false))
        assertTrue(last.disabled)
        press(settings, on("menu.options.gui.wawla", false))
        assertFalse(last.disabled)
        val done = button(settings, t("gui.done"))
        val footer = settings.position(done)!!
        assertTrue(footer.y >= 0 && footer.y + done.size.y <= settings.height)
        fire { settings.onScroll(Vec2f(100, 100), Vec2f(0, -50)) }
        awaitFrames(2)
        assertTrue(settings.getAt(settings.position(last)!! + Vec2f(10, 10))?.first === last)
        assertEquals(settings.position(done), footer)
        press(settings, t("gui.done"))
        assertTrue(top<VideoSettingsMenu>() === screen)
    }

    /** The scale of GUI Settings is the GUI Scale option: 0 is automatic, and no value goes past the largest scale of the window. */
    fun `HUD scale steps through automatic and the scales that fit`() = run { _ ->
        val screen = open { GUISettingsMenu(gui) }
        val key = "menu.options.gui.hud_scale"
        for ((from, to, value) in listOf(Triple(t("options.guiScale.auto"), "1x", 1), Triple("1x", "2x", 2), Triple("2x", t("options.guiScale.auto"), 0))) {
            press(screen, value(key, from))
            assertEquals(options.guiScale.value, value)
            assertTrue(value(key, to) in rows(screen), rows(screen).first())
        }
    }

    /** The screen has these rows on every system; it asks for none. */
    fun `video settings show neither the DXGI nor the macOS menu bar option`() = run { _ ->
        val captions = listOf(
            "options.video.display.header", "options.fullscreen.exclusive.mode", "options.framerateLimit", "options.vsync", "options.inactivityFpsLimit", "options.guiScale", "options.fullscreen", "options.exclusiveFullscreen", "options.gamma", "options.graphicsApi",
            "options.video.quality.header", "options.graphics.preset", "options.biomeBlendRadius", "options.renderDistance", "options.prioritizeChunkUpdates", "options.simulationDistance", "options.ao", "options.renderClouds", "options.particles", "options.mipmapLevels",
            "options.entityShadows", "options.entityDistanceScaling", "options.accessibility.menu_background_blurriness", "options.renderCloudsDistance", "options.cutoutLeaves", "options.weatherRadius", "options.textureFiltering", "options.maxAnisotropy", "options.improvedFog", "options.improvedTransparency",
            "options.video.preferences.header", "options.autosaveIndicator", "options.vignette", "options.attackIndicator", "options.chunkFade", "menu.options.video.gui", "menu.options.video.clouds", "menu.options.video.fog", "menu.options.video.fullbright", "options.fovEffectScale", "menu.pause.options.debug", "profiles.title",
        ).map { t(it) }
        val rows = rows(open { VideoSettingsMenu(gui) })
        assertEquals(rows.mapIndexed { index, row -> captions.getOrNull(index)?.takeIf { row == it || row.startsWith("$it: ") } ?: row }, captions)
    }

    fun `video rows expose supported features and preserve unsupported options`() = run { profiles ->
        val screen = open { VideoSettingsMenu(gui) }
        val rows = rows(screen)
        assertTrue(rows.any { it.startsWith(t("options.graphicsApi")) })
        assertEquals(rows.indexOf(t("options.video.quality.header")), rows.indexOfFirst { it.startsWith(t("options.gamma")) } + 2)
        val preferences = rows.indexOf(t("options.video.preferences.header"))
        assertEquals(rows.subList(preferences - 2, preferences), listOf(on("options.improvedFog", true), on("options.improvedTransparency", false)))
        assertEquals(rows.subList(preferences + 1, preferences + 4), listOf(on("options.autosaveIndicator", true), on("options.vignette", true), choice("options.attackIndicator", "options.attack.crosshair")))
        options.preferredGraphicsBackend.set("opengl")
        press(screen, on("options.autosaveIndicator", true))
        assertFalse(profiles.gui.hud.autosaveIndicator)
        press(screen, on("options.improvedTransparency", false))
        assertTrue(profiles.gui.hud.oit)
        assertTrue(top<VideoSettingsMenu>() === screen)
        assertEquals(options.graphicsPreset.value, GameOptions.CUSTOM)
        assertTrue(reloaded().improvedTransparency.value)
        press(screen, on("options.improvedTransparency", true))
        assertFalse(profiles.gui.hud.oit)
        press(screen, on("options.vignette", true))
        assertTrue(saved().containsAll(listOf("preferredGraphicsBackend:\"opengl\"", "showAutosaveIndicator:false", "improvedTransparency:false", "vignette:false")))
        val next = reloaded()
        assertEquals(next.preferredGraphicsBackend.value, "opengl")
        assertFalse(next.showAutosaveIndicator.value)
    }

    /** Only one graphics API exists: the row shows the stored value, but no click, wheel or key changes it. */
    fun `the graphics API row is disabled and keeps its stored value`() = run { _ ->
        options.preferredGraphicsBackend.set("vulkan")
        val screen = open { VideoSettingsMenu(gui) }
        val shown = choice("options.graphicsApi", "options.graphicsApi.vulkanNonExperimental")
        val button = button(screen, shown)
        val at = screen.position(button)!! + Vec2f(10.0f, 10.0f)
        assertTrue(screen.getAt(at)?.first === button)
        fire {
            screen.onMouseAction(at, MouseButtons.LEFT, MouseActions.PRESS, 1)
            screen.onMouseAction(at, MouseButtons.LEFT, MouseActions.RELEASE, 1)
            screen.onScroll(at, Vec2f(0.0f, 1.0f))
            screen.onScroll(at, Vec2f(0.0f, -1.0f))
            screen.onScroll(at, Vec2f(0.0f, -1.0f))
        }
        assertEquals(options.preferredGraphicsBackend.value, "vulkan")
        assertFalse(screen.focusedElement === button)
        for (key in listOf(KeyCodes.KEY_ENTER, KeyCodes.KEY_SPACE, KeyCodes.KEY_KP_ENTER)) {
            fire { button.onKey(key, KeyChangeTypes.PRESS) }
            assertEquals(options.preferredGraphicsBackend.value, "vulkan", "$key")
        }
        assertTrue(button.disabled)
        assertFalse(button.canFocus)

        press(screen, on("options.autosaveIndicator", true))
        assertTrue(button.disabled)
        assertEquals(label(button), shown)
        assertTrue("preferredGraphicsBackend:\"vulkan\"" in saved())
        assertEquals(reloaded().preferredGraphicsBackend.value, "vulkan")
    }

    /** Video settings: off values read `options.off` or the fade key, and Fabulous picks RGSS on a GPU with anisotropy quirks. */
    fun `video settings off labels and fabulous with an anisotropy quirk`() = run { _ ->
        options.renderClouds.set("false")
        options.attackIndicator.set(0)
        options.chunkSectionFadeInTime.set(0.0)
        val system = context.system as DummyRenderSystem
        system.anisotropyQuirk = true
        try {
            val screen = open { VideoSettingsMenu(gui) }
            val rows = rows(screen)
            assertTrue(rows.containsAll(listOf(choice("options.renderClouds", "options.off"), choice("options.attackIndicator", "options.off"), t("options.chunkFade.none"))))
            val preset = screen.widgets.first { label(it).startsWith(t("options.graphics.preset")) } as SliderElement
            fire { preset.value = OptionsSpec.toEnumSlider(2, 4).toDouble() }
            awaitFrames(1)
            assertEquals(options.graphicsPreset.value, GameOptions.FABULOUS)
            assertTrue(options.improvedTransparency.value)
            assertTrue(top<VideoSettingsMenu>() === screen)
            assertEquals(options.textureFiltering.value, 1)
            assertEquals(options.maxAnisotropyBit.value, 2)
        } finally {
            system.anisotropyQuirk = false
        }
    }

    /** The fade texts hold the caption themselves, so the row adds none. */
    fun `the chunk fade row shows the game language text alone`() = run { _ ->
        val texts = mapOf("options.chunkFade" to "Caption", "options.chunkFade.none" to "Fade: never", "options.chunkFade.seconds" to "Fade: %s sec")
        val environment = context.environment
        val language = ScreenText.loadedLanguage()
        fun use(language: Translator?) = ScreenText.applyClient(ScreenText.ClientLoad(environment.assets, environment.profiles.eros.general.language, language, null))
        try {
            fire {
                use(object : Translator {
                    override fun translate(key: ResourceLocation?, parent: TextComponent?, restricted: Boolean, vararg data: Any?) = texts[key?.path]?.let { PlaceholderUtil.format(it, parent, restricted, *data) }
                })
            }
            val screen = open { VideoSettingsMenu(gui) }
            val slider = screen.widgets.first { "Fade: " in label(it) } as SliderElement
            assertEquals(label(slider), "Fade: 0.75 sec")
            fire { slider.value = 0.0 }
            assertEquals(label(slider), "Fade: never")
        } finally {
            fire { use(language); ScreenText.invalidate() }
        }
    }

    /** A relayout keeps the shown values except the GUI Scale range; a return from LibreBlock's own child screens, which change options, re-reads them. */
    fun `video settings keep their values on a resize`() = run { _ ->
        fire { context.window.size = Vec2i(640, 480) }
        awaitFrames(2)
        val screen = open { VideoSettingsMenu(gui) }
        val vignette = button(screen, on("options.vignette", true))
        val scale = screen.widgets.first { it is SliderElement && label(it).startsWith(t("options.guiScale")) } as SliderElement
        assertEquals(scale.max, 2.0)
        fire { options.vignette.set(false); context.window.size = Vec2i(1280, 720) }
        awaitFrames(2)
        assertEquals(scale.max, 3.0)
        assertEquals(label(vignette), on("options.vignette", true))
        open { GUISettingsMenu(gui) }
        fire { gui.gui.pop() }
        awaitFrames(2)
        assertEquals(label(vignette), on("options.vignette", false))
    }

    /** ui/widgets statement 39: each drag event sets the value from the mouse, also beyond the slider's bounds. */
    fun `a dragged slider follows the pointer beyond its bounds`() = run { _ ->
        val screen = open { AccessibilityMenu(gui) }
        val caption = t("options.accessibility.text_background_opacity")
        val slider = screen.widgets.first { label(it).startsWith(caption) } as SliderElement
        val origin = screen.position(slider)!!
        fun at(x: Float, y: Float) = origin + Vec2f(x, y)
        fire {
            screen.onMouseMove(at(75.0f, 10.0f), at(75.0f, 10.0f))
            screen.onMouseAction(at(75.0f, 10.0f), MouseButtons.LEFT, MouseActions.PRESS, 1)
        }
        awaitFrames(1)
        assertEquals(options.textBackgroundOpacity.value, 71.0 / 142.0, 1.0E-6)
        fire { screen.onMouseMove(at(40.0f, 60.0f), at(40.0f, 60.0f)) }
        awaitFrames(1)
        assertEquals(options.textBackgroundOpacity.value, 36.0 / 142.0, 1.0E-6)
        fire { screen.onMouseMove(at(400.0f, -30.0f), at(400.0f, -30.0f)) }
        awaitFrames(1)
        assertEquals(options.textBackgroundOpacity.value, 1.0)
        assertEquals(label(slider), value("options.accessibility.text_background_opacity", "100%"))
        fire { screen.onMouseAction(at(400.0f, -30.0f), MouseButtons.LEFT, MouseActions.RELEASE, 1) }
        awaitFrames(1)
        assertFalse(slider.isCapturingMouse)
        fire { screen.onMouseMove(at(-20.0f, 10.0f), at(-20.0f, 10.0f)) }
        awaitFrames(1)
        assertEquals(options.textBackgroundOpacity.value, 1.0)
    }

    /** ui/widgets statement 31 and ui/screens statement 37: an inactive widget's label is grey 0xA0A0A0 and white again once active; inactive Telemetry shows its tooltip. */
    fun `inactive widgets have grey labels`() = run { _ ->
        fire { gui.gui.push(OptionsMenu(gui)) }
        awaitFrames(2)
        val telemetry = top<OptionsMenu>().widgets.first { it is TooltipButtonElement && label(it) == t("options.telemetry") } as TooltipButtonElement
        assertTrue(telemetry.disabled)
        assertEquals(telemetry.tooltip?.message, t("options.telemetry.disabled"))
        assertEquals(telemetry.textElement.properties.fallbackColor, SliderElement.INACTIVE_LABEL)
        options.textureFiltering.set(0)
        val video = open { VideoSettingsMenu(gui) }
        val anisotropy = video.widgets.first { label(it).startsWith(t("options.maxAnisotropy")) } as SliderElement
        assertTrue(anisotropy.disabled)
        assertEquals(anisotropy.textElement.properties.fallbackColor, SliderElement.INACTIVE_LABEL)
        press(video, choice("options.textureFiltering", "options.textureFiltering.none"))
        press(video, choice("options.textureFiltering", "options.textureFiltering.rgss"))
        assertFalse(anisotropy.disabled)
        assertEquals(anisotropy.textElement.properties.fallbackColor, TextRenderProperties.DEFAULT.fallbackColor)
    }

    /** Pressing a cycle button with Shift held picks the previous value. */
    fun `shift reverses cycle buttons`() = run { _ ->
        val screen = open { ChatSettingsMenu(gui) }
        val button = button(screen, choice("options.chat.visibility", "options.chat.visibility.full"))
        fire { context.events.fire(KeyInputEvent(context, KeyCodes.KEY_LEFT_SHIFT, KeyChangeTypes.PRESS)) }
        awaitFrames(1)
        fire { button.onKey(KeyCodes.KEY_ENTER, KeyChangeTypes.PRESS) }
        awaitFrames(1)
        fire { context.events.fire(KeyInputEvent(context, KeyCodes.KEY_LEFT_SHIFT, KeyChangeTypes.RELEASE)) }
        awaitFrames(1)
        assertEquals(options.chatVisibility.value, 2)
        assertTrue(rows(screen).contains(choice("options.chat.visibility", "options.chat.visibility.hidden")))
    }

    /** A quadratic slider's label uses its stored value, so a half-scale FOV effect displays 50% rather than 49%. */
    fun `quadratic slider label keeps stored half percent`() = run { _ ->
        options.fovEffectScale.set(0.5)
        val screen = open { AccessibilityMenu(gui) }
        assertTrue(rows(screen).contains(value("options.fovEffectScale", "50%")))
    }

    fun `quadratic sliders label the stored percentage at a rounding boundary`() = run { _ ->
        options.fovEffectScale.set(0.3)
        options.darknessEffectScale.set(0.3)
        val accessibility = open { AccessibilityMenu(gui) }
        assertTrue(value("options.fovEffectScale", "30%") in rows(accessibility), rows(accessibility).toString())
        assertTrue(value("options.darknessEffectScale", "30%") in rows(accessibility), rows(accessibility).toString())
        fire { gui.gui.pop() }
        val video = open { VideoSettingsMenu(gui) }
        assertTrue(value("options.fovEffectScale", "30%") in rows(video), rows(video).toString())
    }

    fun `wheel sensitivity keeps the first step above one on release and reopen`() = run { profiles ->
        val screen = open { MouseSettingsMenu(gui) }
        val caption = t("options.mouseWheelSensitivity")
        val slider = screen.widgets.filterIsInstance<SliderElement>().first { label(it).startsWith(caption) }
        val origin = screen.position(slider)!!
        val at = origin + Vec2f((4.0 + (slider.size.x - 8.0) * VideoOptionsSpec.sliderPosition(1, -200, 100)).toFloat(), 10.0f)
        val expected = 10.0.pow(0.01)
        fire { screen.onMouseAction(at, MouseButtons.LEFT, MouseActions.PRESS, 1) }
        fire { screen.onMouseAction(at, MouseButtons.LEFT, MouseActions.RELEASE, 1) }
        assertEquals(profiles.controls.mouse.scrollSensitivity, expected)
        assertEquals(label(slider), value("options.mouseWheelSensitivity", "1.02"))
        fire { gui.gui.pop() }
        assertEquals(reloaded().mouseWheelSensitivity.value, expected)
        assertTrue(value("options.mouseWheelSensitivity", "1.02") in rows(open { MouseSettingsMenu(gui) }))
    }

    fun `wheel sensitivity keyboard adjustment saves the next step`() = run { profiles ->
        val screen = open { MouseSettingsMenu(gui) }
        val caption = t("options.mouseWheelSensitivity")
        val slider = screen.widgets.filterIsInstance<SliderElement>().first { label(it).startsWith(caption) }
        fire { context.events.fire(KeyInputEvent(context, KeyCodes.KEY_TAB, KeyChangeTypes.PRESS)) }
        awaitFrames(1)
        fire { screen.focus(slider) }
        fire { screen.onKey(KeyCodes.KEY_RIGHT, KeyChangeTypes.PRESS) }
        assertEquals(label(slider), value("options.mouseWheelSensitivity", "1.02"))
        val expected = 10.0.pow(0.01)
        assertEquals(profiles.controls.mouse.scrollSensitivity, expected)
        fire { gui.gui.pop() }
        assertEquals(reloaded().mouseWheelSensitivity.value, expected)
    }

    /** An immediately applied option slider re-syncs its handle to the stored value on release. */
    fun `immediate option sliders snap back on release`() = run { _ ->
        options.menuBackgroundBlurriness.set(5)
        val screen = open { AccessibilityMenu(gui) }
        val caption = t("options.accessibility.menu_background_blurriness")
        val slider = screen.widgets.first { label(it).startsWith(caption) } as SliderElement
        val at = screen.position(slider)!! + Vec2f(37.0f, 10.0f)
        fire { screen.onMouseAction(at, MouseButtons.LEFT, MouseActions.PRESS, 1) }
        awaitFrames(1)
        fire { screen.onMouseAction(at, MouseButtons.LEFT, MouseActions.RELEASE, 1) }
        awaitFrames(1)
        val stored = options.menuBackgroundBlurriness.value
        assertTrue(stored in 0..10)
        assertEquals(slider.value, (OptionsSpec.toSlider(stored, 0, 10) * 10.0f).toDouble(), 1.0e-4)
    }

    /** In adjust mode Left and Right move to the previous or next discrete option value. */
    fun `integer option sliders step one value per arrow key`() = run { _ ->
        options.menuBackgroundBlurriness.set(5)
        val screen = open { AccessibilityMenu(gui) }
        val caption = t("options.accessibility.menu_background_blurriness")
        val slider = screen.widgets.first { label(it).startsWith(caption) } as SliderElement
        fire { context.events.fire(KeyInputEvent(context, KeyCodes.KEY_TAB, KeyChangeTypes.PRESS)) }
        awaitFrames(1)
        fire { slider.onFocusChange(true) }
        fire { slider.onKey(KeyCodes.KEY_RIGHT, KeyChangeTypes.PRESS) }
        awaitFrames(1)
        assertEquals(options.menuBackgroundBlurriness.value, 6)
    }

    /** Checking the box and pressing Proceed sets the skip option and saves options. */
    fun `multiplayer warning proceed saves skip option`() = run { profiles ->
        fire { gui.gui.push(MultiplayerWarningScreen(gui)) }
        awaitFrames(2)
        val warning = top<MultiplayerWarningScreen>()
        warning.check.state = true
        fire { warning.proceed() }
        awaitFrames(2)
        assertTrue(profiles.eros.server.list.skipMultiplayerWarning)
        assertTrue(saved().contains("skipMultiplayerWarning:true"))
        fire { gui.gui.pop() }
    }

    /** The language search query is not trimmed before matching. */
    fun `language search does not trim the query`() = run { _ ->
        fire { gui.gui.push(LanguageSettingsMenu(gui)) }
        awaitFrames(2)
        val screen = top<LanguageSettingsMenu>()
        screen.search.value = "  English"
        awaitFrames(1)
        assertTrue(screen.list.entries.isEmpty())
        assertFalse(screen.list.canFocus)
        assertTrue(screen.narratables().any { it.element === screen.list })
    }

    /** ui/widgets statement 40: a delayed slider shows its own value until it is written, also when another delayed slider is written first, and is re-synced after its write. */
    fun `a delayed slider keeps its value when another one is written`() = run { _ ->
        options.biomeBlendRadius.set(2)
        options.renderDistance.set(12)
        val screen = open { VideoSettingsMenu(gui) }
        val biome = screen.widgets.first { label(it).startsWith(t("options.biomeBlendRadius")) } as SliderElement
        val render = screen.widgets.first { label(it).startsWith(t("options.renderDistance")) } as SliderElement
        fun position(value: Int, min: Int, max: Int) = min + VideoOptionsSpec.sliderPosition(value, min, max) * (max - min)
        fire { biome.value = position(5, 0, 7) }
        Thread.sleep(500)
        fire { render.value = position(20, 2, options.maxDistance) }
        val distance = value("options.renderDistance", t("options.chunks", 20))
        await { options.biomeBlendRadius.value == 5 }
        awaitFrames(1)
        assertEquals(options.biomeBlendRadius.value, 5)
        assertEquals(options.renderDistance.value, 12)
        assertEquals(label(render), distance)
        await { options.renderDistance.value == 20 }
        awaitFrames(2)
        assertEquals(options.renderDistance.value, 20)
        assertEquals(label(render), distance)
    }

    /** ui/screens statement 50: Done and Enter on a row apply the chosen language; leaving saves the options file (ui/options-video, Persistence 4). */
    fun `the language screen applies on done and enter and saves`() = run { profiles ->
        profiles.eros.general.language = "xx_xx"
        fire { gui.gui.push(LanguageSettingsMenu(gui)) }
        awaitFrames(2)
        val screen = top<LanguageSettingsMenu>()
        val language = screen.list.entries.first()
        fire { screen.list.chosen = language }
        fire { (screen.widgets.first { it is AbstractButtonElement && label(it) == t("gui.done") } as AbstractButtonElement).submit() }
        awaitFrames(2)
        assertEquals(profiles.eros.general.language, language.code)
        assertTrue(saved().contains("lang:${language.code}"))

        profiles.eros.general.language = "xx_xx"
        fire { gui.gui.push(LanguageSettingsMenu(gui)) }
        awaitFrames(2)
        val again = top<LanguageSettingsMenu>()
        fire {
            again.list.chosen = language
            again.list.onKey(KeyCodes.KEY_ENTER, KeyChangeTypes.PRESS)
        }
        awaitFrames(1)
        assertEquals(profiles.eros.general.language, language.code)
    }

    /** Entering backwards without a selection picks the last language; past the ends and on Left or Right selection and focus drop. */
    fun `the language list selection follows keyboard focus`() = run { _ ->
        fire { gui.gui.push(LanguageSettingsMenu(gui)) }
        awaitFrames(2)
        val screen = top<LanguageSettingsMenu>()
        val list = screen.list
        fun press(key: KeyCodes) = fire { screen.onKey(key, KeyChangeTypes.PRESS) }
        fire { list.chosen = null; screen.focus(screen.widgets.first { it is AbstractButtonElement }); screen.onKey(KeyCodes.KEY_UP, KeyChangeTypes.PRESS) }
        assertTrue(screen.focusedElement === list)
        assertTrue(list.chosen === list.entries.last())
        press(KeyCodes.KEY_DOWN)
        assertFalse(screen.focusedElement === list)
        assertEquals(list.chosen, null)

        fire { screen.focus(screen.search); screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS) }
        assertTrue(list.chosen === list.entries.first())
        press(KeyCodes.KEY_TAB)
        assertTrue(list.chosen === list.entries.first())
        fire { screen.focus(list) }
        press(KeyCodes.KEY_RIGHT)
        assertEquals(list.chosen, null)
        assertFalse(screen.focusedElement === list)
    }

    private fun fire(action: () -> Unit) = context.rendering.runOnRenderThread(action)

    private fun await(condition: () -> Boolean) {
        val timeout = TimeSource.Monotonic.markNow() + 30.seconds
        while (!condition()) {
            check(!timeout.hasPassedNow()) { "Timed out" }
            Thread.sleep(20)
        }
    }

    private fun awaitFrames(frames: Int) {
        val start = context.renderStats.totalFrames
        val timeout = TimeSource.Monotonic.markNow() + 30.seconds
        while (context.renderStats.totalFrames < start + frames) {
            check(!timeout.hasPassedNow()) { "Timed out waiting for $frames frames" }
            Thread.sleep(20)
        }
    }
}
