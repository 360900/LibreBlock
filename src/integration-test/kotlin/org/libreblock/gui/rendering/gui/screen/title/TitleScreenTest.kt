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
import org.libreblock.gui.rendering.RenderEnvironment
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.font.renderer.component.DummyComponentConsumer
import org.libreblock.gui.rendering.font.renderer.properties.FontProperties
import org.libreblock.gui.rendering.gui.gui.screen.CreditsScreen
import org.libreblock.gui.rendering.gui.gui.screen.credits.CreditsAndAttributionScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenBackground
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.gui.rendering.title.TitleSpec
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.gui.rendering.gui.gui.screen.title.TitleButtonElement
import org.libreblock.gui.rendering.gui.gui.screen.title.TitleScreen
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.io.ByteArrayInputStream
import java.io.FileNotFoundException
import java.io.InputStream
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray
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
        override fun addQuad(positions: FloatArray, uv: PackedUVArray, texture: ShaderTexture, tint: RGBAColor, options: GUIVertexOptions?) = Unit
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
        assertTrue(focused.quads.any { it.first.y >= 239.0f && it.second.y <= 240.0f && it.first.x > 200.0f })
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

    /** ui/screens statements 13 and 16: the button labels come from the game language and its packs, read again after a reload; the credits label stays LibreBlock's own. */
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

    fun `icon row tooltips name what they open`() {
        val screen = screen()
        assertTrue(screen.friends.disabled)
        assertEquals(screen.friends.tooltip?.message, "Friends list (not available in LibreBlock)")
        assertEquals(screen.language.tooltip?.message, "Language Settings")
        assertEquals(screen.accessibility.tooltip?.message, "Accessibility Settings")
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
            override fun addQuad(positions: FloatArray, uv: org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray, texture: org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture, tint: org.libreblock.data.text.formatting.color.RGBAColor, options: org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions?) {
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

    /** ui/title-loading statement 25 with the content top of ui/screens statement 3: min(33 + 30, 240 − 33 − 76). */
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
