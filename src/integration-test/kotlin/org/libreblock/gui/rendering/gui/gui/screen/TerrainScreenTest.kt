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

package org.libreblock.gui.rendering.gui.gui.screen

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.assets.MemoryAssetsManager
import org.libreblock.config.profile.profiles.gui.chat.NarratorModes
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.narrator.Narrator
import org.libreblock.gui.narrator.NarratorBackend
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.GUIManager
import org.libreblock.gui.rendering.gui.gui.screen.credits.CreditsRollScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.gui.rendering.gui.gui.screen.menu.world.PopupScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenBackground
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSprites
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.WorldMessageScreen
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.GuiAnimation
import org.libreblock.gui.rendering.gui.mesh.GuiCacheCheck
import org.libreblock.gui.rendering.gui.mesh.GuiMeshCache
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.gui.test.RedrawProbe
import org.libreblock.gui.rendering.gui.widgets.InputType
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray
import org.libreblock.gui.rendering.title.Panorama
import org.libreblock.gui.rendering.textures.TextureTestUtil.png
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["gui"])
class TerrainScreenTest {

    private class TintRecorder : GuiVertexConsumer {
        val tints: MutableList<RGBAColor> = mutableListOf()
        val quads: MutableList<Pair<Vec2f, Vec2f>> = mutableListOf()
        override fun ensureSize(primitives: Int) = Unit
        override fun addQuad(positions: FloatArray, uv: PackedUVArray, texture: ShaderTexture, tint: RGBAColor, options: GUIVertexOptions?, glintUV: FloatArray?) {
            tints += tint
        }
        override fun addQuad(startX: Float, startY: Float, endX: Float, endY: Float, texture: ShaderTexture, uvStartX: Float, uvStartY: Float, uvEndX: Float, uvEndY: Float, tint: RGBAColor, options: GUIVertexOptions?) {
            tints += tint
            quads += Vec2f(startX, startY) to Vec2f(endX, endY)
        }
        override fun addQuad(start: Vec2f, end: Vec2f, tint: RGBAColor, options: GUIVertexOptions?) {
            tints += tint
            quads += start to end
        }
        override fun addChar(start: Vec2f, end: Vec2f, texture: ShaderTexture, uvStart: Vec2f, uvEnd: Vec2f, topShift: Float, bottomShift: Float, tint: RGBAColor, options: GUIVertexOptions?) = Unit
    }

    private class Speech : NarratorBackend {
        override val active = true
        val said = ArrayList<String>()
        override fun say(text: String, interrupt: Boolean, volume: Float) { said += text }
        override fun clear() = Unit
    }

    fun `disconnected terrain loading does not narrate ready to play`() {
        val session = createSession()
        val renderer = GuiRenderTestUtil.create()
        GUIRenderer::class.java.getDeclaredField("gui").apply { isAccessible = true }.set(renderer, GUIManager(renderer))
        renderer.context.session = session
        val speech = Speech()
        RenderContext::class.java.getDeclaredField("_narrator").apply { isAccessible = true }.set(renderer.context, Narrator(speech, { NarratorModes.ALL }))
        val screen = TerrainScreen(renderer, session)
        session.state = PlaySessionStates.DISCONNECTED
        screen.tick()
        assertTrue(speech.said.isEmpty())
    }

    /** A menu screen without an animation flag still follows the turning panorama while the blur option is off. */
    fun `a still menu screen draws its turning panorama again`() {
        val session = createSession()
        val renderer = GuiRenderTestUtil.create(session, Vec2f(427.0f, 240.0f))
        GUIRenderer::class.java.getDeclaredField("windowSize").apply { isAccessible = true }.set(renderer, Vec2f(427.0f, 240.0f)._0)
        renderer.environment.profiles.gui.menuBackgroundBlur = 0
        renderer.context::profile.forceSet(session.profiles.rendering)
        val assets = MemoryAssetsManager()
        val image = png(8, 8, 0xFF112233.toInt())
        for (face in 0 until 6) assets.push(minecraft("textures/gui/title/background/panorama_$face.png"), image)
        assets.push(minecraft("textures/gui/title/background/panorama_overlay.png"), image)
        session.assets += assets
        ScreenSprites.register(renderer.atlas)
        renderer.atlas.load()
        renderer.context.textures.static.load(null)
        renderer.context.textures.static.upload(null)
        val screen = object : Screen(renderer) {}
        screen.forceSilentApply()
        val probe = RedrawProbe(screen)
        probe.frame()
        val drawn = screen.cache.data.toArray()
        Panorama.advance(20.0f, 1.0f)
        val fresh = GuiMeshCache(renderer.context, renderer.halfSize)
        GuiAnimation.ignore { screen.forceRender(Vec2f.EMPTY, fresh, null) }
        assertTrue(GuiCacheCheck.difference(drawn, fresh.data.toArray()) != -1, "the panorama faces move with the spin")
        assertTrue(probe.frame(), "the screen draws the turning panorama again")
    }

    /** The Other loading screen draws the panorama and menu background, not a black fill (ui/title-loading, ui/screens). */
    fun `other terrain loading background draws the panorama and menu background`() {
        val session = createSession()
        val renderer = GuiRenderTestUtil.create()
        renderer.context.session = session
        val screen = TerrainScreen(renderer, session)
        assertTrue(screen.menuBlur)
        assertTrue(screen.panorama)
        val consumer = TintRecorder()
        screen.forceRender(Vec2f.EMPTY, consumer, null)
        assertTrue(HudCanvas.argb(ScreenBackground.PANORAMA_FALLBACK) in consumer.tints)
        assertFalse(HudCanvas.argb(0xFF000000.toInt()) in consumer.tints)
    }

    private fun tints(screen: Screen) = TintRecorder().also { screen.forceRender(Vec2f.EMPTY, it, null) }.tints

    /** Records what [Screen.drawBelow] runs below [screen] as the top screen, in order. */
    private fun below(screen: Screen, blur: Boolean = true) = mutableListOf<Any>().also { steps ->
        screen.drawBelow(blur, { steps += "panorama" }, { steps += it }, { steps += "blur" })
    }

    private class Over(guiRenderer: GUIRenderer, override val backgroundScreen: Screen) : Menu(guiRenderer)

    private fun popup(renderer: GUIRenderer, behind: PopupScreen?) = PopupScreen(renderer, behind, TextComponent("Title"), TextComponent("Message"), listOf(TextComponent("Done") to {}))

    /** In-game interface screens draw the 0xC0101010 to 0xD0101010 vertical gradient, other screens the menu background. */
    fun `screens draw the in-game gradient and menu background`() {
        val renderer = GuiRenderTestUtil.create()
        renderer.context.session = createSession()
        val inGame = object : Screen(renderer) { override val isInGameInterface get() = true }
        val gradient = tints(inGame)
        val height = renderer.scaledSize.y.toInt()
        assertTrue(HudCanvas.argb(ScreenSpec.mix(ScreenSpec.IN_GAME_TOP, ScreenSpec.IN_GAME_BOTTOM, 0.5f / height)) in gradient)
        assertFalse(RGBAColor(0.0f, 0.0f, 0.0f, 0.8f) in gradient)
        val menu = object : Screen(renderer) {}
        assertFalse(RGBAColor(0.0f, 0.0f, 0.0f, 0.8f) in tints(menu))
    }

    /** A screen rendered with an offset draws its background at that offset. */
    fun `screen background honors the render offset`() {
        val renderer = GuiRenderTestUtil.create(Vec2f(427.0f, 240.0f))
        renderer.context.session = createSession()
        val screen = object : Screen(renderer) { override val isInGameInterface get() = true }
        val offset = Vec2f(10.0f, 20.0f)
        val consumer = TintRecorder()
        screen.forceRender(offset, consumer, null)
        assertTrue(consumer.quads.isNotEmpty())
        assertEquals(consumer.quads.first(), offset to offset + Vec2f(427.0f, 1.0f))
        assertTrue(consumer.quads.all { (start, end) -> start.x >= offset.x && start.y >= offset.y && end.x <= offset.x + 427.0f && end.y <= offset.y + 240.0f })
    }

    /** The generic message screen has no panorama inside a world and has a focusable box. */
    fun `generic message screen background and focus`() {
        val renderer = GuiRenderTestUtil.create()
        renderer.context.session = createSession().apply { world.loaded = true }
        val screen = WorldMessageScreen(renderer, TextComponent("Saving"))
        assertFalse(screen.panorama)
        assertEquals(below(screen), listOf("blur"))
        assertFalse(HudCanvas.argb(ScreenBackground.PANORAMA_FALLBACK) in tints(screen))
        assertTrue(screen.box.canFocus)
        val boxWidth = HudCanvas.width(renderer, TextComponent("Saving")) + 24
        assertEquals(screen.box.size.x, boxWidth.toFloat())
        renderer.widgetInput.setType(InputType.KEYBOARD_TAB)
        screen.onOpen()
        assertEquals(screen.position(screen.box), Vec2f((renderer.scaledSize.x.toInt() / 2 - boxWidth / 2).toFloat(), (renderer.scaledSize.y.toInt() / 2 - 4).toFloat()))
        assertTrue(screen.focusedElement === screen.box)
        val focused = tints(screen)
        assertTrue(HudCanvas.argb(HudCanvas.WHITE) in focused)
        assertFalse(HudCanvas.argb(0xFFA0A0A0.toInt()) in focused)
        renderer.widgetInput.setType(InputType.MOUSE)
        screen.onOpen()
        assertTrue(HudCanvas.argb(0xFFA0A0A0.toInt()) in tints(screen))

        val alone = WorldMessageScreen(GuiRenderTestUtil.create(), TextComponent("Saving"))
        assertTrue(alone.panorama)
        assertEquals(below(alone), listOf("panorama", "blur"))
    }

    /** A session that is configured again has no level: its screens use the panorama and the menu background of the title. */
    fun `screens use the panorama while the session has no level`() {
        val renderer = GuiRenderTestUtil.create()
        val session = createSession()
        renderer.context.session = session
        val screen = object : Screen(renderer) {}
        session.world.loaded = true
        assertEquals(below(screen), listOf("blur"))
        assertFalse(HudCanvas.argb(ScreenBackground.PANORAMA_FALLBACK) in tints(screen))
        session.world.loaded = false
        assertEquals(below(screen), listOf("panorama", "blur"))
        assertTrue(HudCanvas.argb(ScreenBackground.PANORAMA_FALLBACK) in tints(screen))
    }

    /** A popup without a screen behind uses the default background: the panorama, then the blur, then its own menu background. */
    fun `a popup alone uses the default background`() {
        val renderer = GuiRenderTestUtil.create()
        val alone = popup(renderer, null)
        assertTrue(alone.menuBlur)
        assertEquals(below(alone), listOf("panorama", "blur"))
        assertEquals(below(alone, blur = false), emptyList<Any>())
        assertTrue(HudCanvas.argb(ScreenBackground.PANORAMA_FALLBACK) in tints(alone))
    }

    /** A popup over a screen draws that screen above the blur it requests, then only the dim and its panel, without a blur of its own. */
    fun `a popup keeps the blur of the screen behind`() {
        val renderer = GuiRenderTestUtil.create()
        val behind = popup(renderer, null)
        val over = popup(renderer, behind)
        assertTrue(over.menuBlur)
        assertEquals(below(over), listOf("panorama", "blur", behind))
        assertEquals(below(over, blur = false), listOf<Any>(behind))
        val tints = tints(over)
        assertTrue(HudCanvas.argb(0x80000000.toInt()) in tints)
        assertFalse(HudCanvas.argb(ScreenBackground.PANORAMA_FALLBACK) in tints)
        assertEquals(below(popup(renderer, over)), listOf("panorama", "blur", behind, over))
    }

    /** A screen opened over another one, like the social interactions screen, draws that screen first and blurs it as a whole. */
    fun `a background screen is blurred below the screen on top`() {
        val renderer = GuiRenderTestUtil.create()
        val behind = popup(renderer, null)
        val over = Over(renderer, behind)
        assertEquals(below(over), listOf(behind, "blur"))
        assertEquals(below(over, blur = false), listOf<Any>(behind))
    }

    /** Credits without the poem blur between the panorama and the tiles, the poem never blurs. */
    fun `credits blur only without the poem`() {
        val credits = CreditsRollScreen::class.java.allocate()
        assertFalse(credits.menuBlur)
        assertTrue(credits.backgroundBlur)
        credits::poem.forceSet(true)
        assertFalse(credits.backgroundBlur)
    }
}
