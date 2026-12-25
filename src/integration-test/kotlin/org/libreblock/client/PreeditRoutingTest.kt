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
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.events.input.CharInputEvent
import org.libreblock.gui.rendering.events.input.KeyInputEvent
import org.libreblock.gui.rendering.events.input.PreeditInputEvent
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.input.textbox.TextBoxElement
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.elements.input.TextInputElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.gui.rendering.gui.hud.elements.chat.ChatElement
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.widgets.Composition
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.gui.rendering.system.window.dummy.DummyWindow
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.concurrent.CompletableFuture
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** Composition routing, focus handoff and committed text. */
@Test(groups = ["rendering"])
class PreeditRoutingTest {

    private class Boxes(guiRenderer: GUIRenderer) : Menu(guiRenderer) {
        val a = TextBoxElement(guiRenderer)
        val b = TextBoxElement(guiRenderer)

        init {
            this += a
            this += b
        }

        override fun onOpen() {
            super.onOpen()
            focus(a)
        }
    }

    fun `compositions follow focus and committed text clears them`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles())
        try {
            client.context.window.size = Vec2i(854, 480)
            client.start(audio = false, assets = false)
            val context = client.context
            val guiRenderer = context.renderer[GUIRenderer]!!
            awaitFrames(context, 2)

            lateinit var screen: Boxes
            fire(context) { screen = Boxes(guiRenderer); guiRenderer.gui.push(screen) }
            awaitFrames(context, 2)

            val composition = Composition.convert("にほん", 1, 1)
            fire(context) { context.events.fire(PreeditInputEvent(context, composition)) }
            awaitFrames(context, 2)
            assertSame(screen.a.composition, composition)
            assertSame(guiRenderer.preedit.stored, composition)

            fire(context) { screen.focus(screen.b) }
            awaitFrames(context, 1)
            assertNull(screen.a.composition)
            assertSame(screen.b.composition, composition)

            fire(context) { screen.b.onComposition(null); screen.b.onMouseAction(Vec2f(1.0f, 1.0f), MouseButtons.LEFT, MouseActions.PRESS, 1) }
            assertSame(screen.b.composition, composition)

            fire(context) { screen.b.onComposition(null); screen.focus(screen.b) }
            assertSame(screen.b.composition, composition)

            fire(context) { "abc".forEach { context.events.fire(CharInputEvent(context, it.code)) } }
            awaitFrames(context, 2)
            assertNull(guiRenderer.preedit.stored)
            assertNull(screen.b.composition)
            assertEquals(screen.b.value, "abc")

            fire(context) { context.events.fire(PreeditInputEvent(context, composition)); ChatElement.open(guiRenderer, "") }
            awaitFrames(context, 1)
            val chat = (guiRenderer.gui.elementOrder.first() as LayoutedGUIElement<*>).layout as ChatElement
            val input = ChatElement::class.java.getDeclaredField("input").apply { isAccessible = true }.get(chat) as TextInputElement
            assertSame(input.preedit.composition, composition)
            fire(context) { guiRenderer.gui.pop() }
            assertNull(input.preedit.composition)
            assertSame(guiRenderer.preedit.stored, composition)

            fire(context) { context.input.handler.handler = null; context.events.fire(CharInputEvent(context, 'x'.code)) }
            assertNull(guiRenderer.preedit.stored)
        } finally {
            client.stop()
        }
    }
    fun `compositions and field changes during a paste keep their order`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles())
        try {
            client.context.window.size = Vec2i(854, 480)
            client.start(audio = false, assets = false)
            val context = client.context
            val window = context.window as DummyWindow
            val guiRenderer = context.renderer[GUIRenderer]!!
            awaitFrames(context, 2)
            lateinit var screen: Boxes
            fire(context) { screen = Boxes(guiRenderer); guiRenderer.gui.push(screen) }
            awaitFrames(context, 3)
            assertTrue(window.textInputActive)
            val counts = { Pair(window.textInputStarts, window.textInputStops) }
            val before = counts()

            val first = Composition.convert("に", 1, 0)
            val second = Composition.convert("ほ", 1, 0)
            fun preedit(composition: Composition?) = context.events.fire(PreeditInputEvent(context, composition))
            val request = CompletableFuture<String?>()
            fire(context) {
                context.input.pendingPaste.start(request) { screen.a.value += it }
                context.events.fire(CharInputEvent(context, 'x'.code))
                preedit(first)
                context.events.fire(KeyInputEvent(context, KeyCodes.KEY_TAB, KeyChangeTypes.PRESS))
                preedit(second)
            }
            awaitFrames(context, 2)
            assertNull(screen.a.composition)
            assertEquals(counts(), before)

            fire(context) { request.complete("paste ") }
            awaitFrames(context, 2)
            assertEquals(screen.a.value, "paste x")
            assertNull(screen.a.composition)
            assertSame(screen.b.composition, second)
            assertEquals(counts(), Pair(before.first + 1, before.second + 1))

            fire(context) { // the restarted text input reports the end of the old composition
                preedit(null)
                assertNull(screen.b.composition)
                preedit(second)
                context.input.pendingPaste.start(CompletableFuture()) {}
                context.events.fire(CharInputEvent(context, 'y'.code))
                assertSame(guiRenderer.preedit.stored, second)
                guiRenderer.gui.pop() // the committed text goes with its screen, its composition too
            }
            awaitFrames(context, 1)
            assertNull(guiRenderer.preedit.stored)
            assertEquals(screen.b.value, "")
        } finally {
            client.stop()
        }
    }

    private fun fire(context: RenderContext, action: () -> Unit) = context.rendering.runOnRenderThread(action)

    private fun awaitFrames(context: RenderContext, frames: Int) {
        val start = context.renderStats.totalFrames
        val timeout = TimeSource.Monotonic.markNow() + 30.seconds
        while (context.renderStats.totalFrames < start + frames) {
            check(!timeout.hasPassedNow()) { "Timed out waiting for $frames frames" }
            Thread.sleep(20)
        }
    }
}
