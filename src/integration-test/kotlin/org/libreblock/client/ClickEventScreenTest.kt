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
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.text.events.click.ClickEvent
import org.libreblock.data.text.events.click.CopyToClipboardClickEvent
import org.libreblock.data.text.events.click.OpenFileClickEvent
import org.libreblock.data.text.events.click.OpenURLClickEvent
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.confirmation.URLConfirmationDialog
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.util.system.SystemAPI
import org.libreblock.util.system.SystemUtil
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.io.File
import java.net.URI
import java.net.URL
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** Click events run by screens outside chat (spec rendering/text statement 52, ui/chat statements 33 and 35): only open_url asks, and only when Prompt on Links is on. */
@Test(groups = ["rendering"], singleThreaded = true)
class ClickEventScreenTest {

    private class Recorder : SystemAPI {
        val calls = mutableListOf<String>()
        override fun openURL(url: URL) { calls += "url $url" }
        override fun openFile(file: File) { calls += "file ${file.path}" }
        override fun getClipboard(): String? = null
        override fun setClipboard(data: String) { calls += "clipboard $data" }
    }

    private fun run(test: (RenderContext, GUIRenderer, Recorder) -> Unit) {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val previous = SystemUtil.api
        val recorder = Recorder()
        val client = Client(createProfiles())
        try {
            client.context.window.size = Vec2i(854, 480)
            client.start(audio = false, assets = false)
            val guiRenderer = client.context.renderer[GUIRenderer]!!
            awaitFrames(client.context, 2)
            SystemUtil.api = recorder
            test(client.context, guiRenderer, recorder)
        } finally {
            SystemUtil.api = previous
            client.stop()
        }
    }

    fun `copy_to_clipboard copies at once without a confirmation screen`() = run { context, gui, recorder ->
        val before = top(gui)
        click(context, gui, CopyToClipboardClickEvent("abc"))
        click(context, gui, CopyToClipboardClickEvent(""))
        assertEquals(recorder.calls, listOf("clipboard abc"))
        assertTrue(top(gui) === before)
    }

    fun `open_file opens the path at once without a confirmation screen`() = run { context, gui, recorder ->
        val before = top(gui)
        click(context, gui, OpenFileClickEvent("/tmp/screenshot.png"))
        assertEquals(recorder.calls, listOf("file /tmp/screenshot.png"))
        assertTrue(top(gui) === before)
    }

    fun `open_url follows the web links and prompt on links options`() = run { context, gui, recorder ->
        val chat = gui.environment.profiles.gui.chat
        val url = URI("https://example.org/x").toURL()
        val before = top(gui)

        chat.webLinks = false
        click(context, gui, OpenURLClickEvent(url))
        assertTrue(recorder.calls.isEmpty())
        assertTrue(top(gui) === before)

        chat.webLinks = true
        chat.promptLinks = false
        click(context, gui, OpenURLClickEvent(url))
        assertEquals(recorder.calls, listOf("url $url"))
        assertTrue(top(gui) === before)

        chat.promptLinks = true
        click(context, gui, OpenURLClickEvent(url))
        val dialog = screen<URLConfirmationDialog>(gui)!!
        assertEquals(dialog.url, url)
        assertEquals(dialog.buttons.map { it.textElement.chatComponent.message }, listOf("gui.yes", "chat.copy", "gui.no").map { ScreenText.tr(context, it).message })
        fire(context) { dialog.onEscape() }
        awaitFrames(context, 1)
        assertNull(screen<URLConfirmationDialog>(gui))
        assertEquals(recorder.calls, listOf("url $url"))
    }

    private fun click(context: RenderContext, gui: GUIRenderer, event: ClickEvent) {
        fire(context) { event.onClick(gui, Vec2f.EMPTY, MouseButtons.LEFT, MouseActions.PRESS) }
        awaitFrames(context, 1)
    }

    private fun top(gui: GUIRenderer) = gui.gui.elementOrder.firstOrNull()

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
}
