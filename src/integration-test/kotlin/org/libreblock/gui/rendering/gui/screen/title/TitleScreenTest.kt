/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.gui.screen.title

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.LibreBlockSIT
import org.libreblock.assets.AssetsManager
import org.libreblock.assets.AssetsProgress
import org.libreblock.assets.properties.manager.AssetsManagerProperties
import org.libreblock.assets.properties.manager.pack.PackProperties
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.client.Client
import org.libreblock.client.ClientOptions
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.accounts.AccountAccess
import org.libreblock.data.accounts.AccountProperties
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.RenderEnvironment
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.font.renderer.component.DummyComponentConsumer
import org.libreblock.gui.rendering.font.renderer.properties.FontProperties
import org.libreblock.gui.rendering.gui.gui.screen.CreditsScreen
import org.libreblock.gui.rendering.gui.gui.screen.credits.CreditsAndAttributionScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.pause.PauseMenu
import org.libreblock.gui.rendering.gui.gui.screen.spec.IconButtonElement
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenBackground
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.gui.rendering.title.TitleSpec
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.gui.rendering.gui.gui.screen.title.SplashTexts
import org.libreblock.gui.rendering.gui.gui.screen.title.TitleButtonElement
import org.libreblock.gui.rendering.gui.gui.screen.title.TitleScreen
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.system.window.dummy.DummyWindow
import org.libreblock.gui.rendering.title.ReloadOverlay
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.AfterMethod
import org.testng.annotations.Test
import kotlin.math.ceil
import java.io.ByteArrayInputStream
import java.io.FileNotFoundException
import java.io.InputStream
import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs

@Test(groups = ["gui"])
class TitleScreenTest {

    private fun screen(version: String = "1.21.4", progress: AssetsProgress? = null, account: Any = "Player"): TitleScreen {
        LibreBlockSIT.setup()
        IntegratedLanguage.load("en_us")
        return TitleScreen(GuiRenderTestUtil.create(), account, version, progress)
    }

    private class Glyphs : GuiVertexConsumer {
        data class Glyph(val x: Float, val y: Float, val options: GUIVertexOptions?, val texture: ShaderTexture, val uvStart: Vec2f, val uvEnd: Vec2f) {
            fun sameChar(other: Glyph) = texture === other.texture && uvStart.x == other.uvStart.x && uvStart.y == other.uvStart.y && uvEnd.x == other.uvEnd.x && uvEnd.y == other.uvEnd.y
        }

        val glyphs = mutableListOf<Glyph>()
        val quads = mutableListOf<Pair<Vec2f, Vec2f>>()
        override fun ensureSize(primitives: Int) = Unit
        override fun addQuad(positions: FloatArray, uv: PackedUVArray, texture: ShaderTexture, tint: RGBAColor, options: GUIVertexOptions?, glintUV: FloatArray?) = Unit
        override fun addQuad(startX: Float, startY: Float, endX: Float, endY: Float, texture: ShaderTexture, uvStartX: Float, uvStartY: Float, uvEndX: Float, uvEndY: Float, tint: RGBAColor, options: GUIVertexOptions?) {
            quads += Vec2f(startX, startY) to Vec2f(endX, endY)
        }
        override fun addQuad(start: Vec2f, end: Vec2f, tint: RGBAColor, options: GUIVertexOptions?) { quads += Vec2f(start.x, start.y) to Vec2f(end.x, end.y) }
        override fun addChar(start: Vec2f, end: Vec2f, texture: ShaderTexture, uvStart: Vec2f, uvEnd: Vec2f, topShift: Float, bottomShift: Float, tint: RGBAColor, options: GUIVertexOptions?) {
            glyphs += Glyph(start.x, start.y, options, texture, uvStart, uvEnd)
        }

        fun indexOf(pattern: Glyphs): Int {
            val target = pattern.glyphs
            if (target.isEmpty() || target.size > glyphs.size) return -1
            for (start in 0..glyphs.size - target.size) {
                if (target.indices.all { glyphs[start + it].sameChar(target[it]) }) return start
            }
            return -1
        }
    }

    private fun field(screen: TitleScreen, name: String) = TitleScreen::class.java.getDeclaredField(name).apply { isAccessible = true }.get(screen)

    private fun withTitle(test: (TitleScreen) -> Unit) {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles())
        try {
            client.context.window.size = Vec2i(854, 480)
            client.start(audio = false, assets = false)
            val renderer = client.context.renderer[GUIRenderer]!!
            test(renderer.gui.screens.single() as TitleScreen)
        } finally {
            TitleSpec.clock = { System.nanoTime() / 1_000_000L }
            client.stop()
        }
    }

    fun `initial title fades in on open with the onboarding logo exception and monotonic clock`() = withTitle { screen ->
        TitleScreen.fadeNext = true
        TitleScreen.logoOpaqueNext = true
        screen.onOpen()
        assertTrue(field(screen, "fading") as Boolean)
        assertTrue(field(screen, "logoOpaque") as Boolean)
        assertFalse(TitleScreen.fadeNext)
        assertFalse(TitleScreen.logoOpaqueNext)
        screen.render(Vec2f.EMPTY, Glyphs(), null)
        val start = field(screen, "fadeStart") as Long
        assertTrue(abs(start - TitleSpec.millis()) < 5000)
    }

    fun `title fade alphas, copyright draw order and keyboard focus`() = withTitle { screen ->
        TitleScreen.fadeNext = true
        screen.onOpen()
        val fading = TitleScreen::class.java.getDeclaredField("fading").apply { isAccessible = true }
        val fadeStart = TitleScreen::class.java.getDeclaredField("fadeStart").apply { isAccessible = true }
        fading.setBoolean(screen, false)
        screen.render(Vec2f.EMPTY, Glyphs(), null)
        val expectedVersion = Glyphs().also { screen.versionLabel.render(Vec2f.EMPTY, it, null) }
        val expectedCopyright = Glyphs().also { screen.copyright.forceRender(Vec2f.EMPTY, it, null) }
        val expectedLogo = Glyphs().also { screen.titleLabel.render(Vec2f.EMPTY, it, null) }
        fading.setBoolean(screen, true)
        val now = TitleSpec.millis()
        TitleSpec.clock = { now }
        fadeStart.setLong(screen, now - 1500)
        val rec = Glyphs()
        screen.render(Vec2f.EMPTY, rec, null)
        val firstVersion = rec.indexOf(expectedVersion)
        val firstCopyright = rec.indexOf(expectedCopyright)
        val firstLogo = rec.indexOf(expectedLogo)
        assertTrue(firstVersion >= 0 && firstCopyright >= 0)
        val version = rec.glyphs[firstVersion]
        val copyright = rec.glyphs[firstCopyright]
        assertEquals(version.options?.alpha ?: 1.0f, 127.0f / 255.0f, 1.0e-4f)
        assertEquals(copyright.options?.alpha ?: 1.0f, 128.0f / 255.0f, 1.0e-4f)
        assertTrue(firstLogo >= 0 && firstCopyright < firstLogo)
        screen.focus(screen.copyright)
        val focused = Glyphs()
        screen.render(Vec2f.EMPTY, focused, null)
        val white = screen.guiRenderer.context.font.whiteGlyph!!.texture
        assertTrue(focused.glyphs.any { it.texture === white && it.y >= 239.0f && it.y < 240.0f && it.x > 200.0f })
        screen.onKey(KeyCodes.KEY_ENTER, KeyChangeTypes.PRESS)
        assertTrue(screen.guiRenderer.gui.screens.firstOrNull() is CreditsAndAttributionScreen)
    }

    fun `title screen layout`() {
        val screen = screen()
        assertEquals(screen.buttons.size, 5)
        assertEquals(
            screen.buttons.map { it.textElement.chatComponent.message },
            listOf("Singleplayer", "Multiplayer", "Mods & Packs", "Options...", "Quit Game"),
        )
        assertEquals(screen.accountLabel.chatComponent.message, "Player")
        assertEquals(screen.versionLabel.chatComponent.message, "LibreBlock 1.21.4")
    }

    private class MemoryAssets(private val files: Map<String, String>) : AssetsManager {
        override val loaded = true
        override fun get(path: ResourceLocation): InputStream = getOrNull(path) ?: throw FileNotFoundException(path.toString())
        override fun getOrNull(path: ResourceLocation) = files[path.toString()]?.let { ByteArrayInputStream(it.toByteArray()) }
        override val namespaces get() = files.keys.mapTo(HashSet()) { it.substringBefore(':') }
        override fun list(directory: String) = files.keys.map { ResourceLocation.of(it) }.filter { it.path.startsWith("$directory/") }
        override fun load(latch: AbstractLatch?) = Unit
        override fun unload() = Unit
        override fun getAssetsManager(path: ResourceLocation) = if (path.toString() in files) this else null
    }

    /** The button labels come from the game language and its packs, read again after a reload; the credits label stays LibreBlock's own. */
    fun `buttons follow the game language and the credits label stays libreblock's`() {
        LibreBlockSIT.setup()
        IntegratedLanguage.load("en_us")
        val files = mutableMapOf("minecraft:lang/en_us.json" to """{"menu.singleplayer":"Solo","menu.multiplayer":"Together","menu.options":"Settings...","menu.quit":"Leave","title.credits":"Copyright Publisher. Do not distribute!"}""")
        val renderer = GuiRenderTestUtil.create()
        renderer.context.environment = RenderEnvironment(createProfiles(), SessionAssetsManager(AssetsManagerProperties(PackProperties(0))).apply { this += MemoryAssets(files) }, null)
        ScreenText.invalidate()
        val screen = TitleScreen(renderer, "Player", "26.4")
        assertEquals(screen.buttons.map { it.textElement.chatComponent.message }, listOf("Solo", "Together", "Mods & Packs", "Settings...", "Leave"))
        assertEquals(screen.credits.message, "Credits")

        files["minecraft:lang/en_us.json"] = """{"menu.singleplayer":"Alone"}"""
        ScreenText.invalidate()
        screen.tick()
        assertEquals(screen.singleplayer.textElement.chatComponent.message, "Alone")
        assertEquals(screen.quit.textElement.chatComponent.message, "Quit Game")
        ScreenText.invalidate()
    }

    fun `a splash reload keeps the open title splash and feeds the next showing`() {
        LibreBlockSIT.setup()
        IntegratedLanguage.load("en_us")
        val renderer = GuiRenderTestUtil.create()
        val files = mutableMapOf("libreblock:texts/splashes/en_us.txt" to "First splash")
        val assets = SessionAssetsManager(AssetsManagerProperties(PackProperties(0))).apply { this += MemoryAssets(files) }
        renderer.context.environment = RenderEnvironment(createProfiles(), assets, null)
        val today = TitleScreen.today
        TitleScreen.today = { LocalDate.of(2026, 7, 5) }
        try {
            val screen = TitleScreen(renderer, "Player", "26.4")
            screen.forceSilentApply()
            assertEquals(screen.splash, "First splash")
            SplashTexts.apply(assets, "en_us", listOf("Second splash"))
            screen.tick()
            screen.forceSilentApply()
            screen.onHide()
            screen.onOpen()
            assertEquals(screen.splash, "First splash")
            screen.onClose()
            screen.onOpen()
            assertEquals(screen.splash, "Second splash")
        } finally {
            TitleScreen.today = today
        }
    }

    fun `a resource pack replaces the splashes`() {
        val own = "libreblock:texts/splashes/en_us.txt" to "Own splash"
        fun load(vararg files: Pair<String, String>) = TitleScreen.loadSplashes(SessionAssetsManager(AssetsManagerProperties(PackProperties(0))).apply { this += MemoryAssets(mutableMapOf(*files)) }, "en_us")
        assertEquals(load(own), listOf("Own splash"))
        assertEquals(load(own, "minecraft:texts/splashes.txt" to "  Pack splash \n\n Second\n"), listOf("Pack splash", "Second"))
    }

    fun `title screen layout follows minecraft`() {
        val screen = screen()
        screen.forceSilentApply()
        assertEquals(screen.buttons[0].size, Vec2f(TitleButtonElement.WIDTH, TitleButtonElement.HEIGHT))
        assertEquals(screen.buttons[1].size, Vec2f(TitleButtonElement.WIDTH, TitleButtonElement.HEIGHT))
        assertEquals(screen.buttons[2].size, Vec2f(TitleButtonElement.WIDTH, TitleButtonElement.HEIGHT))
        assertEquals(screen.buttons[3].size, Vec2f(98.0f, TitleButtonElement.HEIGHT))
        assertEquals(screen.buttons[4].size, Vec2f(98.0f, TitleButtonElement.HEIGHT))
    }

    fun `version label is text in every locale`() {
        val previous = Locale.getDefault()
        try {
            for (locale in listOf(Locale.GERMANY, Locale.forLanguageTag("tr-TR"), Locale.US)) {
                Locale.setDefault(locale)
                assertEquals(screen(version = "26.4").versionLabel.chatComponent.message, "LibreBlock 26.4")
            }
        } finally {
            Locale.setDefault(previous)
        }
    }

    fun `title screen shows download progress`() {
        val progress = AssetsProgress()
        progress.addTotal(10)
        repeat(4) { progress.step() }
        val screen = screen(progress = progress)
        screen.tick()
        assertEquals(screen.progressLabel.chatComponent.message, "Downloading assets... 4/10")

        progress.finish()
        screen.tick()
        assertEquals(screen.progressLabel.chatComponent.message, "")
    }

    fun `title screen renders a frame`() {
        val screen = screen()
        val consumer = DummyComponentConsumer()
        screen.render(Vec2f.EMPTY, consumer, null)
        assertFalse(consumer.quads.isEmpty())
        assertTrue(consumer.quads.size >= screen.buttons.size)
        assertEquals(screen.titleLabel.chatComponent.message, "LibreBlock")
        assertNotNull(screen.splash)
    }

    @AfterMethod(alwaysRun = true)
    fun resetFade() {
        TitleScreen.fadeNext = false
        TitleScreen.afterOnboarding = false
    }

    /** A title screen opened after startup loading ended, as the client opens it, on [clock] or the screen's own clock. */
    private fun opened(afterOnboarding: Boolean = false, clock: (() -> Long)? = null): TitleScreen {
        LibreBlockSIT.setup()
        IntegratedLanguage.load("en_us")
        val renderer = GuiRenderTestUtil.create()
        val profiles = createProfiles()
        renderer.context.environment = RenderEnvironment(profiles, SessionAssetsManager(AssetsManagerProperties(PackProperties(0))), null)
        GUIRenderer::class.java.getDeclaredField("profile").apply { isAccessible = true }.set(renderer, profiles.gui)
        renderer.context::window.forceSet(DummyWindow(renderer.context))
        val screen = if (clock == null) TitleScreen(renderer, "Player", "26.4") else TitleScreen(renderer, "Player", "26.4", clock = clock)
        TitleScreen.fadeNext = true
        TitleScreen.afterOnboarding = afterOnboarding
        screen.onOpen()
        screen.forceSilentApply()
        return screen
    }

    private class Recording : GuiVertexConsumer {
        val quads: MutableList<Quad> = mutableListOf()

        private fun add(x: Float, y: Float, options: GUIVertexOptions?) {
            quads += Quad(x, y, options?.alpha ?: 1.0f)
        }

        override fun ensureSize(primitives: Int) = Unit
        override fun addQuad(positions: FloatArray, uv: PackedUVArray, texture: ShaderTexture, tint: RGBAColor, options: GUIVertexOptions?, glintUV: FloatArray?) = add(positions[0], positions[1], options)
        override fun addQuad(startX: Float, startY: Float, endX: Float, endY: Float, texture: ShaderTexture, uvStartX: Float, uvStartY: Float, uvEndX: Float, uvEndY: Float, tint: RGBAColor, options: GUIVertexOptions?) = add(startX, startY, options)
        override fun addQuad(start: Vec2f, end: Vec2f, tint: RGBAColor, options: GUIVertexOptions?) = add(start.x, start.y, options)
        override fun addChar(start: Vec2f, end: Vec2f, texture: ShaderTexture, uvStart: Vec2f, uvEnd: Vec2f, topShift: Float, bottomShift: Float, tint: RGBAColor, options: GUIVertexOptions?) = add(start.x, start.y, options)
    }

    private data class Quad(val x: Float, val y: Float, val alpha: Float)

    /** The quads of one frame, by draw index, split into the title buttons, the copyright text, the logo and the version text. */
    private class Frame(screen: TitleScreen) {
        val quads: List<Quad> = Recording().apply { screen.render(Vec2f.EMPTY, this, null) }.quads
        private val width: Int = screen.width
        private val height: Int = screen.height
        private val placement: ScreenSpec.Title.Buttons = ScreenSpec.Title.buttons(width, height)
        private val brand: ScreenSpec.Title.BrandLogo = ScreenSpec.Title.brandLogo(width, height, screen.titleLabel.size.x.toInt())

        val buttons: List<Int> = indexes { it.y >= placement.first.y && it.y < placement.quit.y + TitleButtonElement.HEIGHT }
        val copyright: List<Int> = indexes { it.y >= height - 12 && it.x > width / 2 }
        val version: List<Int> = indexes { it.y >= height - 12 && it.x < width / 2 }
        val account: List<Int> = indexes { it.x >= screen.accountOffset.x && it.y >= screen.accountOffset.y && it.x < screen.accountOffset.x + screen.accountLabel.size.x && it.y < screen.accountOffset.y + screen.accountLabel.size.y }
        val logo: List<Int> = indexes { it.y >= brand.text.y - brand.scale && it.y < brand.text.y + screen.titleLabel.size.y + brand.scale }

        private fun indexes(region: (Quad) -> Boolean): List<Int> = quads.indices.filter { region(quads[it]) }
        fun alphas(indexes: List<Int>): Set<Float> = indexes.map { quads[it].alpha }.toSet()
    }

    /** The fade start is taken from the monotonic millisecond clock. */
    fun `the fade starts on the monotonic clock`() {
        val screen = opened()
        val before = TitleSpec.millis()
        screen.render(Vec2f.EMPTY, Recording(), null)
        val after = TitleSpec.millis()
        assertTrue(field(screen, "fadeStart") as Long in before..after)
    }

    /** Test vectors at 1000 and 1500 ms: version text alpha 127 (applied once), copyright alpha 128. */
    fun `widgets, logo, version and copyright fade on the clock`() {
        var now = 50_000L
        val screen = opened { now }
        val start = Frame(screen)
        assertTrue(start.version.isEmpty() && start.logo.isEmpty() && start.copyright.isEmpty())

        now = 51_000L
        val hidden = Frame(screen)
        assertTrue(hidden.version.isEmpty() && hidden.logo.isEmpty() && hidden.copyright.isEmpty())

        now = 51_500L
        val half = Frame(screen)
        assertFalse(half.version.isEmpty())
        assertFalse(half.copyright.isEmpty())
        assertFalse(half.logo.isEmpty())
        assertEquals(half.alphas(half.version), setOf(127 / 255.0f))
        assertEquals(half.alphas(half.logo), setOf(127 / 255.0f))
        assertEquals(half.alphas(half.account), setOf(127 / 255.0f))
        assertEquals(half.alphas(half.copyright), setOf(128 / 255.0f))

        now = 52_000L
        assertEquals(Frame(screen).let { it.alphas(it.version) }, setOf(1.0f))
        assertTrue(field(screen, "fading") as Boolean)
        now = 52_001L
        Frame(screen)
        assertFalse(field(screen, "fading") as Boolean)

        now = 0L
        val done = Frame(screen)
        assertEquals(done.alphas(done.version), setOf(1.0f))
    }

    /** Buttons and copyright text, then the logo, then the version text. */
    fun `copyright is drawn with the widgets before the logo and the version`() {
        var now = 0L
        val screen = opened { now }
        Frame(screen)
        now = 3_000L
        val frame = Frame(screen)
        for (region in listOf(frame.buttons, frame.copyright, frame.logo, frame.version)) assertFalse(region.isEmpty())
        assertTrue(frame.buttons.max() < frame.logo.min())
        assertTrue(frame.copyright.max() < frame.logo.min())
        assertTrue(frame.logo.max() < frame.version.min())
    }

    /** The title screen built before startup loading ended still fades in when opened after it; after the onboarding screen its logo stays opaque. */
    fun `a title screen opened after startup fades in`() {
        val screen = opened(afterOnboarding = true)
        assertTrue(field(screen, "fading") as Boolean)
        assertFalse(field(screen, "logoFades") as Boolean)
        assertFalse(TitleScreen.fadeNext)
    }

    /** After the onboarding screen the logo is opaque while the widgets are still hidden, and not drawn while the loading overlay hides the screen. */
    fun `the logo after onboarding is opaque but hidden under the loading overlay`() {
        var now = 0L
        val screen = opened(afterOnboarding = true) { now }
        Frame(screen)
        now = 500L
        val frame = Frame(screen)
        assertFalse(frame.logo.isEmpty())
        assertEquals(frame.alphas(frame.logo), setOf(1.0f))
        assertTrue(frame.version.isEmpty())

        screen.guiRenderer.overlay = ReloadOverlay(screen.guiRenderer, false, { 0.0f }, { false }) {}
        val covered = Frame(screen)
        assertTrue(covered.logo.isEmpty())
        assertTrue(covered.version.isEmpty())
        assertTrue(covered.copyright.isEmpty())
    }

    fun `icon row tooltips name what they open`() {
        val screen = screen()
        assertTrue(screen.friends.disabled)
        assertEquals(screen.friends.tooltip?.message, "Friends list (not available in LibreBlock)")
        assertEquals(screen.language.tooltip?.message, "Language Settings")
        assertEquals(screen.accessibility.tooltip?.message, "Accessibility Settings")
    }

    /** The pause menu's Friends button is the title screen's one: a 16 by 16 icon in a 20 by 20 button. */
    fun `the pause friends button is the title one`() {
        val title = screen()
        val pause = PauseMenu(title.guiRenderer).widgets.filterIsInstance<IconButtonElement>().first()
        fun icon(button: IconButtonElement) = listOf("iconWidth", "iconHeight").map { IconButtonElement::class.java.getDeclaredField(it).apply { isAccessible = true }.get(button) }
        for (button in listOf(title.friends, pause)) {
            assertEquals(button.sprite, "friends/friends")
            assertEquals(icon(button), listOf(16, 16))
            assertEquals(button.size, Vec2f(20, 20))
            assertTrue(button.disabled)
            assertEquals(button.tooltip?.message, "Friends list (not available in LibreBlock)")
        }
    }

    fun `the reload overlay checks for completion once per client tick`() {
        LibreBlockSIT.setup()
        var checks = 0
        val overlay = ReloadOverlay(GuiRenderTestUtil.create(), false, { 0.0f }, { checks++; false }) {}
        val start = System.nanoTime()
        repeat(200) { overlay.update() }
        val ticks = (System.nanoTime() - start) / 50_000_000L + 1
        assertTrue(checks in 1..ticks, "$checks checks in $ticks ticks")
    }

    fun `the focused copyright is underlined like text with a shadow copy`() {
        val screen = screen()
        screen.copyright.onFocusChange(true)
        val quads = Glyphs().also { screen.copyright.forceRender(Vec2f.EMPTY, it, null) }.quads
        val underline = quads.filter { it.first.y == 8.0f && it.second.y == 9.0f }
        val shadow = quads.filter { it.first.y == 9.0f && it.second.y == 10.0f }
        assertEquals(underline.minOf { it.first.x }, -1.0f)
        assertEquals(screen.copyright.size.x, ceil(underline.maxOf { it.second.x }))
        assertEquals(shadow.minOf { it.first.x }, 0.0f)
        assertEquals(shadow.maxOf { it.second.x }, underline.maxOf { it.second.x } + 1.0f)
    }

    fun `wordmark fits the logo group`() {
        val size = screen().titleLabel.size
        assertEquals(size.y, (FontProperties.CHAR_BASE_HEIGHT * ScreenSpec.Title.LOGO_SCALE).toFloat())
        val logo = ScreenSpec.Title.brandLogo(320, 240, size.x.toInt())
        assertTrue(logo.icon.x >= 0 && logo.right <= 320)
    }

    fun `panorama falls back to plain dark fill when faces are absent`() {
        LibreBlockSIT.setup()
        val gui = GuiRenderTestUtil.create()
        val tints = mutableListOf<org.libreblock.data.text.formatting.color.RGBAColor>()
        val consumer = object : org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer {
            override fun ensureSize(primitives: Int) = Unit
            override fun addQuad(positions: FloatArray, uv: org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray, texture: org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture, tint: org.libreblock.data.text.formatting.color.RGBAColor, options: org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions?, glintUV: FloatArray?) {
                tints += tint
            }
            override fun addQuad(startX: Float, startY: Float, endX: Float, endY: Float, texture: org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture, uvStartX: Float, uvStartY: Float, uvEndX: Float, uvEndY: Float, tint: org.libreblock.data.text.formatting.color.RGBAColor, options: org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions?) {
                tints += tint
            }
            override fun addQuad(start: Vec2f, end: Vec2f, tint: org.libreblock.data.text.formatting.color.RGBAColor, options: org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions?) {
                tints += tint
            }
            override fun addChar(start: Vec2f, end: Vec2f, texture: org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture, uvStart: Vec2f, uvEnd: Vec2f, topShift: Float, bottomShift: Float, tint: org.libreblock.data.text.formatting.color.RGBAColor, options: org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions?) = Unit
        }
        ScreenBackground.panorama(HudCanvas(gui, Vec2f.EMPTY, consumer, null))
        assertTrue(tints.isNotEmpty())
        assertEquals(tints.first(), HudCanvas.argb(ScreenBackground.PANORAMA_FALLBACK))
    }

    fun `credits screen renders libreblock header and credits`() {
        LibreBlockSIT.setup()
        IntegratedLanguage.load("en_us")
        val credits = CreditsScreen(GuiRenderTestUtil.create())
        val consumer = DummyComponentConsumer()
        credits.render(Vec2f.EMPTY, consumer, null)
        assertEquals(credits.headerText, "LibreBlock")
        assertTrue(credits.entries.any { it.text.contains("GNU General Public License") })
        assertFalse(consumer.quads.isEmpty())
    }

    fun `title screen widgets sit where the spec places them`() {
        val screen = screen()
        screen.forceSilentApply()
        val layout = ScreenSpec.Title.buttons(screen.width, screen.height)
        val placed = listOf(
            screen.singleplayer to layout.first, screen.multiplayer to layout.second, screen.modsPacks to layout.realms!!,
            screen.friends to ScreenSpec.Point(layout.icons[0], layout.iconsY), screen.language to ScreenSpec.Point(layout.icons[1], layout.iconsY), screen.accessibility to ScreenSpec.Point(layout.icons[2], layout.iconsY),
            screen.options to layout.options, screen.quit to layout.quit,
        )
        for ((element, corner) in placed) {
            assertSame(screen.getAt(Vec2f(corner.x + 1, corner.y + 1))?.first, element)
            assertSame(screen.getAt(Vec2f(corner.x + element.size.x - 1, corner.y + element.size.y - 1))?.first, element)
        }
        assertSame(screen.getAt(Vec2f(3.0f, 3.0f))?.first, screen.accountLabel)
    }

    fun `credits and attribution offers credits, attribution and licenses`() {
        LibreBlockSIT.setup()
        IntegratedLanguage.load("en_us")
        val screen = CreditsAndAttributionScreen(GuiRenderTestUtil.create())
        assertEquals(listOf(screen.credits, screen.attribution, screen.licenses).map { it.textElement.chatComponent.message }, listOf("Credits", "Attribution", "Licenses"))
        assertEquals(screen.credits.size, Vec2f(210, 20))
    }

    /** Stack top: min(33 + 30, 240 − 33 − 76). */
    fun `credits and attribution stack starts at the header and footer content top`() {
        LibreBlockSIT.setup()
        IntegratedLanguage.load("en_us")
        val screen = CreditsAndAttributionScreen(GuiRenderTestUtil.create())
        screen.layout(427, 240)
        assertEquals(listOf(screen.credits, screen.attribution, screen.licenses).map { screen.position(it) }, listOf(Vec2f(108, 63), Vec2f(108, 91), Vec2f(108, 119)))
        screen.layout(427, 150)
        assertEquals(screen.position(screen.credits), Vec2f(108, 41))
    }

    private fun gated(properties: AccountProperties, actions: () -> Set<String> = { emptySet() }): TitleScreen {
        LibreBlockSIT.setup()
        IntegratedLanguage.load("en_us")
        return TitleScreen(GuiRenderTestUtil.create(), "Player", "26.4", null, AccountAccess({ properties }, actions, { it.run() }))
    }

    /** other/gaps-5 Part 5. */
    fun `multiplayer button follows the account at layout`() {
        val allowed = gated(AccountProperties(serversAllowed = true))
        allowed.forceSilentApply()
        assertFalse(allowed.multiplayer.disabled)
        assertEquals(allowed.multiplayer.tooltip, null)
        assertFalse(allowed.modsPacks.disabled)

        val denied = gated(AccountProperties(serversAllowed = false))
        denied.forceSilentApply()
        assertTrue(denied.multiplayer.disabled)
        assertEquals(denied.multiplayer.tooltip?.message, "Multiplayer is unavailable")
        assertFalse(denied.modsPacks.disabled)
        assertFalse(denied.singleplayer.disabled)

        val ban = AccountProperties.Ban(expires = true)
        val temporary = gated(AccountProperties(true, mapOf(AccountProperties.MULTIPLAYER to ban)))
        temporary.forceSilentApply()
        assertTrue(temporary.multiplayer.disabled)
        assertEquals(temporary.multiplayer.tooltip?.message, "You're temporarily banned from online play")
        temporary.forceSilentApply()
        assertEquals(temporary.multiplayer.tooltip?.message, "You're temporarily banned from online play")

        val permanent = gated(AccountProperties(true, mapOf(AccountProperties.MULTIPLAYER to ban.copy(expires = false))))
        permanent.forceSilentApply()
        assertEquals(permanent.multiplayer.tooltip?.message, "You're banned from online play")

        val name = gated(AccountProperties(true, mapOf(AccountProperties.MULTIPLAYER to ban))) { setOf(AccountProperties.FORCED_NAME_CHANGE) }
        name.forceSilentApply()
        assertTrue(name.multiplayer.disabled)
        assertEquals(name.multiplayer.tooltip?.message, "You can't play online with this name")
    }

    fun `multiplayer launch flag disables the button at the next layout`() {
        val screen = gated(AccountProperties(serversAllowed = true))
        screen.forceSilentApply()
        assertFalse(screen.multiplayer.disabled)
        try {
            ClientOptions.disableMultiplayer = true
            assertFalse(screen.multiplayer.disabled)
            screen.forceSilentApply()
            assertTrue(screen.multiplayer.disabled)
            assertEquals(screen.multiplayer.tooltip?.message, "Multiplayer is unavailable")
        } finally {
            ClientOptions.disableMultiplayer = false
        }
    }
}
