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
package org.libreblock.gui.rendering.gui.hud.elements.title

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.client.crash.ClientCrashes
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.chat.ChatTextPositions
import org.libreblock.data.chat.message.SimpleChatMessage
import org.libreblock.data.registries.chat.ChatMessageType
import org.libreblock.data.registries.chat.TypeProperties
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.modding.event.events.HudResetEvent
import org.libreblock.modding.event.events.chat.ChatMessageEvent
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.data.language.manager.LanguageManager
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.KeybindContents
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.hud.elements.hotbar.NowPlayingElement
import org.libreblock.gui.rendering.gui.hud.elements.hotbar.NowPlayingState
import org.libreblock.gui.rendering.gui.mesh.DummyGuiVertexConsumer
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.gui.test.RecordingGuiConsumer
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.modding.event.events.title.TitleSetEvent
import org.libreblock.modding.event.events.title.TitleSubtitleSetEvent
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.network.session.play.tick.TickTimer
import org.libreblock.util.MonotonicClock
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import kotlin.math.roundToInt

/** Title and action-bar fades use the timer minus the game-time partial tick. */
@Test(groups = ["gui", "hud"])
class HudFadeTest {

    private class Recorder : DummyGuiVertexConsumer() {
        val tints = ArrayList<Pair<Int, Int>>()

        override fun addChar(start: Vec2f, end: Vec2f, texture: ShaderTexture, uvStart: Vec2f, uvEnd: Vec2f, topShift: Float, bottomShift: Float, tint: RGBAColor, options: GUIVertexOptions?) {
            tints += Pair(((options?.alpha ?: 1.0f) * 255.0f).roundToInt(), tint.rgb)
        }
    }

    private class Sizing(recorder: Recorder) : GuiVertexConsumer by recorder {
        override fun ensureSize(primitives: Int) = Unit
    }

    private fun tint(element: Element): Pair<Int, Int> {
        val recorder = Recorder()
        element.forceRender(Vec2f.EMPTY, Sizing(recorder), null)
        return recorder.tints.first()
    }

    /**
     * The target of a 1 ms advance that takes [residual] past one whole tick to [partial]. The timer's float sum can round
     * just below the whole tick for some residuals left by earlier tests, so the step is raised until it wraps as the timer computes it.
     */
    private fun step(residual: Float, partial: Float): Float {
        var delta = 1.0f + partial - residual
        repeat(16) {
            val target = 1.0f / delta
            val sum = residual + 1.0f / target
            if (sum.toInt() == 1 && kotlin.math.abs(sum - 1.0f - partial) <= 1.0E-6f) return target
            delta = Math.nextUp(delta)
        }
        return 1.0f / delta
    }

    private fun atPartial(partial: Float, block: () -> Unit) {
        val timer = TickTimer.GAME
        val paused = timer.paused
        val frozen = timer.frozen
        MonotonicClock.freeze()
        try {
            timer.paused = false
            timer.frozen = false
            val millis = TickTimer.millis()
            timer.advance(millis - 1L, TickTimer.BASE)
            timer.advance(millis, step(timer.residual, partial))
            timer.advance(millis, TickTimer.BASE)
            assertEquals(timer.residual, partial, 1.0E-5f)
            block()
        } finally {
            MonotonicClock.unfreeze()
            timer.frozen = frozen
            timer.paused = paused
        }
    }

    private fun actionBar(renderer: GUIRenderer, test: (NowPlayingElement, (Int) -> Unit) -> Unit) {
        renderer.context.font = GuiRenderTestUtil.font()
        val bar = NowPlayingElement(renderer)
        bar.postInit()
        test(bar) { ticks -> repeat(ticks) { bar.tick() } }
    }

    private fun message(session: PlaySession) = ChatMessageEvent(session, SimpleChatMessage(TextComponent("ab"), ChatMessageType(minecraft("game"), TypeProperties("%s", emptyList(), emptyMap()), null, ChatTextPositions.HOTBAR)))

    fun `the action bar goes on through a reconfiguration`() {
        for ((loading, alpha) in listOf(15 to 191, 40 to null)) {
            val session = createSession()
            val renderer = GuiRenderTestUtil.create(session, Vec2f(960.0f, 540.0f))
            actionBar(renderer) { bar, ticks ->
                renderer.context.events.fire(message(session))
                ticks(10)
                renderer.context.events.fire(HudResetEvent(session))
                ticks(20)
                ticks(loading)
                if (alpha != null) atPartial(0.0f) { assertEquals(tint(bar).first, alpha) }
                else assertTrue(RecordingGuiConsumer().also { bar.forceRender(Vec2f.EMPTY, it, null) }.chars.isEmpty())
            }
        }
    }

    fun `the action bar goes on in the hud of the next connection`() {
        val session = createSession()
        val renderer = GuiRenderTestUtil.create(session, Vec2f(960.0f, 540.0f))
        val ticks = ClientCrashes.ticks
        try {
            actionBar(renderer) { bar, tick ->
                renderer.context.events.fire(message(session))
                tick(10)
                val kept = bar.keep()!!
                ClientCrashes.ticks += 35
                val next = NowPlayingElement(renderer)
                next.restore(kept)
                atPartial(0.0f) { assertEquals(tint(next).first, 191) }
                ClientCrashes.ticks += 25
                val late = NowPlayingElement(renderer).apply { restore(next.keep()!!.let { NowPlayingElement.Kept(it.text, it.animated, it.state, ClientCrashes.ticks - 25) }) }
                assertTrue(RecordingGuiConsumer().also { late.forceRender(Vec2f.EMPTY, it, null) }.chars.isEmpty())
            }
        } finally {
            ClientCrashes.ticks = ticks
        }
    }

    fun `a reconfiguration drops the title and its times`() {
        val session = createSession()
        val renderer = GuiRenderTestUtil.create(session, Vec2f(960.0f, 540.0f))
        renderer.context.font = GuiRenderTestUtil.font()
        val title = TitleElement(renderer)
        title.postInit()
        fun shown() = RecordingGuiConsumer().also { title.forceRender(Vec2f.EMPTY, it, null) }.chars.isNotEmpty()
        val state = TitleElement::class.java.getDeclaredField("state").apply { isAccessible = true }.get(title) as HudSpec.TitleState<*>
        state.times(5, 5, 5)
        renderer.context.events.fire(TitleSetEvent(session, TextComponent("ab")))
        repeat(7) { title.tick() }
        assertTrue(shown())
        renderer.context.events.fire(HudResetEvent(session))
        assertFalse(shown())
        assertEquals(state.timer, 0)
        renderer.context.events.fire(TitleSetEvent(session, TextComponent("cd")))
        assertEquals(state.timer, 100)
        repeat(99) { title.tick() }
        assertEquals(state.timer, 1)
        title.tick()
        assertFalse(shown())
    }

    fun `title fade out at timer 10`() {
        val session = createSession()
        val renderer = GuiRenderTestUtil.create(session, Vec2f(960.0f, 540.0f))
        renderer.context.font = GuiRenderTestUtil.font()
        val title = TitleElement(renderer)
        title.postInit()
        renderer.context.events.fire(TitleSetEvent(session, TextComponent("ab")))
        repeat(90) { title.tick() }

        atPartial(0.0f) { assertEquals(tint(title).first, 127) }
        atPartial(0.5f) { assertEquals(tint(title).first, 121) }
    }

    fun `the tick that ends the title removes it from the screen`() {
        val session = createSession()
        val renderer = GuiRenderTestUtil.create(session, Vec2f(960.0f, 540.0f))
        renderer.context.font = GuiRenderTestUtil.font()
        val title = TitleElement(renderer)
        title.postInit()
        renderer.context.events.fire(TitleSetEvent(session, TextComponent("ab")))
        repeat(99) { title.tick() }
        title.drawAsync()
        title.cacheUpToDate = true

        title.tick()
        title.drawAsync()
        assertFalse(title.cacheUpToDate)
        assertEquals(RecordingGuiConsumer().also { title.forceRender(Vec2f.EMPTY, it, null) }.chars.size, 0)

        title.cacheUpToDate = true
        title.tick()
        title.drawAsync()
        assertTrue(title.cacheUpToDate)
    }

    fun `title and subtitle stay centred on one line beyond the screen width`() {
        val session = createSession()
        session::profiles.forceSet(createProfiles())
        val gui = GuiRenderTestUtil.create(session, Vec2f(960, 540))
        val element = TitleElement(gui).apply { postInit() }
        fun render(titleLength: Int, subtitleLength: Int): RecordingGuiConsumer {
            gui.context.events.fire(TitleSetEvent(session, TextComponent("f".repeat(titleLength))))
            gui.context.events.fire(TitleSubtitleSetEvent(session, TextComponent("f".repeat(subtitleLength))))
            repeat(5) { element.tick() }
            return RecordingGuiConsumer().also { element.forceRender(Vec2f.EMPTY, it, null) }
        }
        fun RecordingGuiConsumer.glyphPositions() = chars.filter { it.tint == ChatColors.WHITE }.map { it.start }

        atPartial(0.0f) {
            val short = render(8, 12)
            assertEquals(short.glyphPositions(), List(8) { Vec2f(440 + 10 * it, 230) } + List(12) { Vec2f(450 + 5 * it, 280) })
            assertEquals(short.quads.size, 0)

            session.profiles.gui.chat.backgroundForChatOnly = false
            val long = render(100, 200)
            assertEquals(long.glyphPositions(), List(100) { Vec2f(-20 + 10 * it, 230) } + List(200) { Vec2f(-20 + 5 * it, 280) })
            assertEquals(long.quads.map { it.start to it.end }, listOf(Vec2f(-28, 222) to Vec2f(988, 274), Vec2f(-24, 276) to Vec2f(984, 302)))
            assertEquals(long.quads.map { it.tint.argb }, listOf(0x3F000000, 0x3F000000))
        }
    }

    fun `action bar stays centred on one line beyond the screen width`() {
        val session = createSession()
        val renderer = GuiRenderTestUtil.create(session, Vec2f(960.0f, 540.0f))
        renderer.context.font = GuiRenderTestUtil.font()
        val bar = NowPlayingElement(renderer)
        NowPlayingElement::class.java.getDeclaredMethod("show", ChatComponent::class.java, Boolean::class.javaPrimitiveType).apply { isAccessible = true }.invoke(bar, TextComponent("f".repeat(200)), false)
        val recorder = RecordingGuiConsumer()
        atPartial(0.0f) {
            bar.forceRender(Vec2f.EMPTY, recorder, null)
            assertEquals(recorder.chars.filter { it.tint == ChatColors.WHITE }.map { it.start }, List(200) { Vec2f(-20 + 5 * it, 468) })
        }
    }

    fun `animated action bar fade and hue at timer 10`() {
        val session = createSession()
        val renderer = GuiRenderTestUtil.create(session, Vec2f(960.0f, 540.0f))
        renderer.context.font = GuiRenderTestUtil.font()
        val bar = NowPlayingElement(renderer)
        NowPlayingElement::class.java.getDeclaredMethod("show", ChatComponent::class.java, Boolean::class.javaPrimitiveType).apply { isAccessible = true }.invoke(bar, TextComponent("disc"), true)
        repeat(50) { bar.tick() }

        atPartial(0.0f) {
            val (alpha, rgb) = tint(bar)
            assertEquals(alpha, 127)
            assertEquals(rgb, NowPlayingState.color(10.0f).rgb)
        }
        atPartial(0.5f) {
            val (alpha, rgb) = tint(bar)
            assertEquals(alpha, 121)
            assertEquals(rgb, NowPlayingState.color(9.5f).rgb)
        }
    }

    private fun rebinding(block: (bind: (String) -> Unit) -> Unit) {
        val resolver = KeybindContents.resolver
        var bound = ""
        try {
            KeybindContents.resolver = { if (it == "key.jump") bound else null }
            block { bound = it }
        } finally {
            KeybindContents.resolver = resolver
        }
    }

    private fun RecordingGuiConsumer.white() = chars.filter { it.tint == ChatColors.WHITE }.map { it.start.x }

    fun `a key bound anew moves the action bar but keeps its letters`() {
        val session = createSession()
        session::profiles.forceSet(createProfiles())
        session.profiles.gui.chat.backgroundForChatOnly = false
        val gui = GuiRenderTestUtil.create(session, Vec2f(960.0f, 540.0f))
        val bar = NowPlayingElement(gui)
        val language = LanguageManager()
        gui.context.font = GuiRenderTestUtil.font(1.0f).apply { this.language = { language } }
        val show = NowPlayingElement::class.java.getDeclaredMethod("show", ChatComponent::class.java, Boolean::class.javaPrimitiveType).apply { isAccessible = true }
        val text = ChatComponent.of(mapOf("keybind" to "key.jump"), language)
        fun render() = RecordingGuiConsumer().also { bar.forceRender(Vec2f.EMPTY, it, null) }
        rebinding { bind ->
            bind("a".repeat(40))
            show.invoke(bar, text, false)
            atPartial(0.0f) {
                assertEquals(render().white(), List(40) { 460.0f + it })
                bind("b".repeat(61))
                val drawn = render()
                assertEquals(drawn.white(), List(40) { 450.0f + it })
                assertEquals(drawn.quads.single().let { it.start.x to it.end.x }, 448.0f to 513.0f)
                val next = LanguageManager()
                gui.context.font.language = { next }
                assertEquals(render().white(), List(61) { 450.0f + it })
                bind("c".repeat(20))
                show.invoke(bar, ChatComponent.of(mapOf("keybind" to "key.jump"), language), false)
                assertEquals(render().white(), List(20) { 470.0f + it })
            }
        }
    }

    fun `a key bound anew moves the title and subtitle but keeps their letters`() {
        val session = createSession()
        session::profiles.forceSet(createProfiles())
        val gui = GuiRenderTestUtil.create(session, Vec2f(960.0f, 540.0f))
        gui.context.font = GuiRenderTestUtil.font(1.0f)
        val element = TitleElement(gui).apply { postInit() }
        fun render() = RecordingGuiConsumer().also { element.forceRender(Vec2f.EMPTY, it, null) }.white()
        rebinding { bind ->
            bind("a".repeat(4))
            gui.context.events.fire(TitleSetEvent(session, ChatComponent.of(mapOf("keybind" to "key.jump"), session.language)))
            gui.context.events.fire(TitleSubtitleSetEvent(session, ChatComponent.of(mapOf("keybind" to "key.jump"), session.language)))
            repeat(15) { element.tick() }
            atPartial(0.0f) {
                assertEquals(render(), List(4) { 472.0f + 4 * it } + List(4) { 476.0f + 2 * it })
                bind("b".repeat(7))
                assertEquals(render(), List(4) { 468.0f + 4 * it } + List(4) { 474.0f + 2 * it })
            }
        }
    }
}
