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
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.LibreBlockSIT
import org.libreblock.assets.AssetsLoader
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.entities.entities.player.additional.AdditionalDataUpdate
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.social.SocialList
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.narrator.NarrationElements
import org.libreblock.gui.narrator.NarrationOutput
import org.libreblock.gui.narrator.NarrationTriggers
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.popper.PopperGUIElement
import org.libreblock.gui.rendering.gui.gui.popper.PopperManager
import org.libreblock.gui.rendering.gui.gui.popper.text.TextPopper
import org.libreblock.gui.rendering.gui.gui.screen.menu.pause.PauseMenu
import org.libreblock.gui.rendering.gui.gui.screen.social.PlayerOptionsScreen
import org.libreblock.gui.rendering.gui.gui.screen.social.SocialEntryElement
import org.libreblock.gui.rendering.gui.gui.screen.social.SocialInteractionsScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.gui.screen.spec.TooltipButtonElement
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.widgets.InputType
import org.libreblock.gui.rendering.gui.widgets.Rect
import org.libreblock.gui.rendering.sound.AudioPlayer
import org.libreblock.gui.rendering.system.window.CursorShapes
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.modding.event.events.TabListEntryChangeEvent
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.UUID
import kotlin.math.atan

@Test(groups = ["rendering"])
class SocialScreensTest {
    /** Live player options status, the parent screen behind the social blur and a focused row's profile button narration. */
    fun `social screens live status and parent behind blur`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val session = createSession()
            session::assets.forceSet(AssetsLoader.create(session.profiles.resources, session.version))
            session.assets.load()
            session::error.forceSet(DataObserver(null))
            client.enterPlay(session)
            val context = client.context
            val gui = context.renderer[GUIRenderer]!!
            val deadline = System.currentTimeMillis() + 30_000
            while (context.session !== session) {
                check(System.currentTimeMillis() < deadline) { "Timed out waiting for session" }
                Thread.sleep(20)
            }
            val entry = SocialList.Entry(UUID.randomUUID(), "Alex")
            context.rendering.runOnRenderThread { gui.gui.push(PlayerOptionsScreen(gui, entry) {}) }
            awaitFrames(context, 1)
            val options = (gui.gui.elementOrder.first() as LayoutedGUIElement<*>).layout as PlayerOptionsScreen
            val language = session.language
            assertEquals(options.portrait.size, Vec2f(110.0f, 160.0f))
            assertEquals(options.position(options.portrait), Vec2f(53.0f, 33.0f))
            assertEquals(options.position(options.done), Vec2f(113.0f, 214.0f))
            assertEquals(options.widgets.filterIsInstance<ButtonElement>(), listOf(options.name, options.mute, options.report, options.done))
            assertEquals(listOf(options.name, options.mute, options.report).map { options.position(it) }, listOf(Vec2f(203.0f, 65.0f), Vec2f(173.0f, 114.0f), Vec2f(173.0f, 140.0f)))
            assertTrue(options.report.disabled)
            assertEquals((options.report as TooltipButtonElement).tooltip?.message, language.forceTranslate(minecraft("gui.player_options.report.tooltip.disabled")).plain)
            assertEquals((options.status.text as ChatComponent).plain, language.forceTranslate(minecraft("gui.friends.presence.status.online")).plain)
            val mutePosition = options.position(options.mute)!! + Vec2f(10.0f, 10.0f)
            context.rendering.runOnRenderThread { options.onMouseMove(mutePosition, mutePosition) }
            await { openTooltips(gui).isNotEmpty() }
            assertEquals(openTooltips(gui), listOf(language.forceTranslate(minecraft("gui.player_options.mute.tooltip")).message))
            context.rendering.runOnRenderThread { options.mute.submit() }
            assertTrue(session.social.manager.isMuted(entry.uuid))
            assertEquals(options.mute.textElement.chatComponent.message, language.forceTranslate(minecraft("gui.player_options.unmute")).message)
            assertEquals(options.mute.tooltip?.message, language.forceTranslate(minecraft("gui.player_options.unmute.tooltip")).message)
            assertEquals(openTooltips(gui), listOf(language.forceTranslate(minecraft("gui.player_options.unmute.tooltip")).message))
            context.rendering.runOnRenderThread { options.mute.submit() }
            assertFalse(session.social.manager.isMuted(entry.uuid))
            assertEquals(openTooltips(gui), listOf(language.forceTranslate(minecraft("gui.player_options.mute.tooltip")).message))
            entry.removed = true
            context.rendering.runOnRenderThread { options.tick() }
            assertEquals((options.status.text as ChatComponent).plain, language.forceTranslate(minecraft("gui.friends.presence.status.offline")).plain)
            context.rendering.runOnRenderThread { gui.gui.push(PauseMenu(gui)) }
            awaitFrames(context, 1)
            context.rendering.runOnRenderThread { SocialInteractionsScreen.open(gui, false) }
            awaitFrames(context, 1)
            val social = (gui.gui.elementOrder.first() as LayoutedGUIElement<*>).layout as SocialInteractionsScreen
            assertTrue(social.drawParentBehind)
            session.events.fire(TabListEntryChangeEvent(session, mapOf(session.player.uuid to AdditionalDataUpdate(name = "Self"))))
            awaitFrames(context, 2)
            assertEquals((SocialInteractionsScreen::class.java.getDeclaredField("shown").apply { isAccessible = true }.get(social) as List<*>).map { (it as SocialList.Entry).uuid }, listOf(session.player.uuid))
            val row = (SocialInteractionsScreen::class.java.getDeclaredField("rows").apply { isAccessible = true }.get(social) as List<*>).single() as SocialEntryElement
            val parts = mutableListOf<String>()
            context.rendering.runOnRenderThread {
                row.onFocusChange(true)
                row.narratable().narrate(object : NarrationOutput {
                    override val trigger get() = NarrationTriggers.KEYBOARD
                    override fun tr(key: String, vararg data: Any?) = if (data.isEmpty()) key else "$key(${data.joinToString()})"
                    override fun add(type: NarrationElements, vararg text: String) {
                        parts += "$type ${text.joinToString()}"
                    }

                    override fun nest() = this
                })
            }
            assertEquals(parts.drop(1), listOf("TITLE gui.narrate.button(gui.friends.player_options)", "HINT gui.friends.player_options", "USAGE narration.button.usage.focused"))
        } finally {
            client.stop()
        }
    }

    /** The profile button's click, cursor, tooltip and highlight, the fractional scroll and the portrait following the pointer outside its box. */
    fun `profile button, scrolling and portrait`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles())
        var audio: AudioPlayer? = null
        try {
            client.start(audio = false, assets = false)
            val backend = ClientAudioTest.Backend()
            audio = AudioPlayer(client.rendering).apply {
                engine.backend = backend
                load()
            }
            client.rendering.audioPlayer = audio
            val session = createSession()
            session::assets.forceSet(AssetsLoader.create(session.profiles.resources, session.version))
            session.assets.load()
            session::error.forceSet(DataObserver(null))
            client.enterPlay(session)
            val context = client.context
            val gui = context.renderer[GUIRenderer]!!
            val deadline = System.currentTimeMillis() + 30_000
            while (context.session !== session) {
                check(System.currentTimeMillis() < deadline) { "Timed out waiting for session" }
                Thread.sleep(20)
            }
            await { field(audio, "loaded") === session.assets }
            // the test's assets have no sounds
            audio.definitions.add("minecraft", mapOf("ui.button.click" to mapOf("sounds" to listOf("random/click")))) { true }
            fun top() = (gui.gui.elementOrder.first() as LayoutedGUIElement<*>).layout
            fun run(action: () -> Unit) {
                context.rendering.runOnRenderThread(action)
                awaitFrames(context, 2)
            }
            fun join(name: String) = session.events.fire(TabListEntryChangeEvent(session, mapOf(UUID.randomUUID() to AdditionalDataUpdate(name = name))))
            run { SocialInteractionsScreen.open(gui, false) }
            val social = top() as SocialInteractionsScreen
            repeat(12) { join("Player$it") }
            awaitFrames(context, 2)
            fun rows() = field(social, "rows") as List<*>
            fun row(index: Int) = rows()[index] as SocialEntryElement
            fun scroll() = field(social, "scroll") as Double
            val tooltip = listOf(ScreenText.tr(context, "gui.friends.player_options").message)

            val button = social.position(row(0))!! + Vec2f(10.0f, 10.0f)
            run { social.onMouseMove(button, button) }
            assertEquals(context.window.cursorShape, CursorShapes.HAND)
            assertEquals(openTooltips(gui), tooltip)
            join("Late")
            await { context.window.cursorShape == CursorShapes.ARROW && openTooltips(gui).isEmpty() }
            assertEquals(context.window.cursorShape, CursorShapes.ARROW)
            assertEquals(openTooltips(gui), emptyList<String>())

            repeat(5) { run { social.onScroll(button, Vec2f(0.0f, -0.05f)) } }
            assertEquals(scroll(), 3.5, 0.001)
            val bar = Vec2f(social.position(row(0))!!.x + SocialEntryElement.WIDTH + 2, 100.0f)
            run {
                social.onMouseAction(bar, MouseButtons.LEFT, MouseActions.PRESS, 1)
                social.onMouseMove(bar + Vec2f(0.0f, 5.0f), bar)
                social.onMouseAction(bar, MouseButtons.LEFT, MouseActions.RELEASE, 1)
            }
            assertTrue(scroll() > 5.0)
            run {
                social.onMouseAction(bar + Vec2f(0.0f, 5.0f), MouseButtons.LEFT, MouseActions.PRESS, 1)
                for (step in 9 downTo 0) social.onMouseMove(bar + Vec2f(0.0f, step * 0.5f), bar)
                social.onMouseAction(bar, MouseButtons.LEFT, MouseActions.RELEASE, 1)
                social.onMouseMove(bar + Vec2f(0.0f, 20.0f), bar)
            }
            assertEquals(scroll(), 3.5, 0.001)

            run {
                social.onScroll(button, Vec2f(0.0f, 100.0f))
                gui.widgetInput.setType(InputType.KEYBOARD_TAB)
                social.focus(row(0))
                repeat(6) { social.onKey(KeyCodes.KEY_DOWN, KeyChangeTypes.PRESS) }
            }
            assertSame(social.focusedElement, row(6))
            assertTrue(scroll() > 0.0)
            assertEquals(field(row(6), "profileHovered"), true)
            assertEquals(openTooltips(gui), tooltip)
            val corner = social.position(row(6))!!
            assertEquals((popper(gui) as TextPopper).widget, Rect(corner.x.toInt() + 1, corner.y.toInt() + 2, 24, 24))
            assertFalse(minecraft("ui.button.click") in backend.played)
            run { social.onKey(KeyCodes.KEY_ENTER, KeyChangeTypes.PRESS) }
            assertEquals(backend.played.count { it == minecraft("ui.button.click") }, 1)
            assertFalse(tooltip.single() in openTooltips(gui))

            val options = top() as PlayerOptionsScreen
            val center = options.position(options.portrait)!! + Vec2f(55.0f, 80.0f)
            run { options.onMouseMove(center + Vec2f(200.0f, 0.0f), center) }
            assertEquals(field(options.portrait, "yaw") as Float, atan(0.5f) * 20.0f, 0.001f)
        } finally {
            client.rendering.audioPlayer = null
            client.stop()
            audio?.exit()
        }
    }

    private fun field(owner: Any, name: String): Any? = owner::class.java.getDeclaredField(name).apply { isAccessible = true }.get(owner)

    private fun popper(gui: GUIRenderer) = ((field(gui.popper, "poppers") as List<*>).single() as PopperGUIElement).layout

    private fun openTooltips(gui: GUIRenderer) = (PopperManager::class.java.getDeclaredField("poppers").apply { isAccessible = true }.get(gui.popper) as List<*>).map {
        (TextPopper::class.java.getDeclaredMethod("getTextElement").apply { isAccessible = true }.invoke((it as PopperGUIElement).layout) as TextElement).chatComponent.message
    }

    private fun await(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 30_000
        while (!condition()) {
            check(System.currentTimeMillis() < deadline) { "Timed out" }
            Thread.sleep(20)
        }
    }

    private fun awaitFrames(context: RenderContext, frames: Int) {
        val start = context.renderStats.totalFrames
        val deadline = System.currentTimeMillis() + 30_000
        while (context.renderStats.totalFrames < start + frames) {
            check(System.currentTimeMillis() < deadline) { "Timed out waiting for $frames frames" }
            Thread.sleep(20)
        }
    }
}
