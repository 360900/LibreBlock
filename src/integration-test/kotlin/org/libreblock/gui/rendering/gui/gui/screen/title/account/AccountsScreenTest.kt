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

package org.libreblock.gui.rendering.gui.gui.screen.title.account

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.latch.SimpleLatch
import org.libreblock.LibreBlockSIT
import org.libreblock.client.Client
import org.libreblock.client.account.AccountService
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.gui.narrator.NarrationCollector
import org.libreblock.gui.narrator.NarrationTriggers
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.atlas.AtlasManager
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.title.TitleScreen
import org.libreblock.data.accounts.types.offline.OfflineAccount
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.gui.test.RecordingGuiConsumer
import org.libreblock.gui.rendering.gui.widgets.InputType
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.gui.rendering.textures.TextureTestUtil.upload
import org.libreblock.gui.rendering.textures.atlas.MissingTexture
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

@Test(groups = ["rendering"])
class AccountsScreenTest {

    fun `click account label opens accounts`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val profiles = createProfiles()
        AccountService.addOffline(profiles.account, "Test")
        val client = Client(profiles)
        try {
            client.start(audio = false, assets = false)
            val gui = client.context.renderer[GUIRenderer]!!.gui
            val titleCount = gui.elementOrder.size

            runOnRenderThread(client.context) {
                val title = (gui.elementOrder.single() as LayoutedGUIElement<*>).layout as TitleScreen
                title.forceSilentApply()
                val position = title.accountOffset + title.accountLabel.size / 2.0f
                gui.onMouseMove(position)
                gui.onKey(KeyCodes.MOUSE_BUTTON_LEFT, KeyChangeTypes.PRESS)
                gui.onKey(KeyCodes.MOUSE_BUTTON_LEFT, KeyChangeTypes.RELEASE)
            }
            awaitFrames(client.context, 2)

            assertEquals(gui.elementOrder.size, titleCount + 1)
            assertTrue((gui.elementOrder.first() as LayoutedGUIElement<*>).layout is AccountsScreen)
        } finally {
            client.stop()
        }
    }

    fun `the account label is reached and opened by keyboard`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val profiles = createProfiles()
        AccountService.addOffline(profiles.account, "Test")
        val client = Client(profiles)
        try {
            client.start(audio = false, assets = false)
            val gui = client.context.renderer[GUIRenderer]!!.gui
            var reached = false
            runOnRenderThread(client.context) {
                val title = (gui.elementOrder.single() as LayoutedGUIElement<*>).layout as TitleScreen
                for (press in 0..title.widgets.size) {
                    gui.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS)
                    if (title.focusedElement === title.accountLabel) break
                }
                reached = title.focusedElement === title.accountLabel
                gui.onKey(KeyCodes.KEY_ENTER, KeyChangeTypes.PRESS)
            }
            awaitFrames(client.context, 2)

            assertTrue(reached)
            assertTrue((gui.elementOrder.first() as LayoutedGUIElement<*>).layout is AccountsScreen)
        } finally {
            client.stop()
        }
    }

    fun `offline account username has focus and enter submits`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val profiles = createProfiles()
        val client = Client(profiles)
        try {
            client.start(audio = false, assets = false)
            val gui = client.context.renderer[GUIRenderer]!!.gui

            runOnRenderThread(client.context) { gui.push(OfflineAccountScreen) }
            awaitFrames(client.context, 2)

            runOnRenderThread(client.context) {
                "Test".forEach { gui.onCharPress(it.code) }
                gui.onKey(KeyCodes.KEY_ENTER, KeyChangeTypes.PRESS)
            }
            awaitFrames(client.context, 2)

            assertTrue(profiles.account.entries.containsKey("Test"))
            assertTrue(profiles.account.selected is OfflineAccount)
        } finally {
            client.stop()
        }
    }

    fun `account rows draw their text at whole pixels`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val profiles = createProfiles()
        AccountService.addOffline(profiles.account, "Test")
        val client = Client(profiles)
        try {
            client.start(audio = false, assets = false)
            val gui = client.context.renderer[GUIRenderer]!!.gui
            val drawn = RecordingGuiConsumer()
            runOnRenderThread(client.context) {
                client.context.font = GuiRenderTestUtil.font()
                gui.push(AccountsScreen)
                ((gui.elementOrder.first() as LayoutedGUIElement<*>).layout as AccountsScreen).forceRender(Vec2f.EMPTY, drawn, null)
            }
            assertTrue(drawn.chars.isNotEmpty())
            assertEquals(drawn.chars.map { it.start }.filter { it.x % 1.0f != 0.0f || it.y % 1.0f != 0.0f }, emptyList<Vec2f>())
        } finally {
            client.stop()
        }
    }

    /** A pack reload or a join replaces the atlas and gives the layers of the old one to others. */
    fun `account rows follow the atlas while the screen is open`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val profiles = createProfiles()
        AccountService.addOffline(profiles.account, "Test")
        val client = Client(profiles)
        try {
            client.start(audio = false, assets = false)
            val renderer = client.context.renderer[GUIRenderer]!!
            val drawn = ArrayList<Set<Texture>>()
            val current = ArrayList<Set<Texture>>()
            /** Another atlas in place of the last one, as a reload does */
            fun replace() {
                renderer.atlas.unload()
                renderer.atlas = AtlasManager(client.context)
                renderer.atlas.load(ButtonElement.ATLAS, listOf("disabled", "normal", "hovered").associateWith { mapOf("0" to mapOf("texture" to MissingTexture.ID.toString(), "resolution" to listOf(16, 16))) })
                renderer.atlas.load()
                client.context.upload()
            }
            runOnRenderThread(client.context) {
                client.context.font = GuiRenderTestUtil.font()
                replace()
                renderer.gui.push(AccountsScreen)
                val screen = (renderer.gui.elementOrder.first() as LayoutedGUIElement<*>).layout as AccountsScreen
                repeat(2) {
                    val recording = RecordingGuiConsumer()
                    screen.forceRender(Vec2f.EMPTY, recording, null)
                    drawn += recording.quads.mapNotNullTo(HashSet()) { it.texture as? Texture }
                    val atlas = renderer.atlas[ButtonElement.ATLAS]!!
                    current += listOf("disabled", "normal", "hovered").mapTo(HashSet()) { atlas[it]!!.texture }
                    replace()
                }
            }
            assertEquals(drawn.size, 2)
            assertTrue(drawn[0].any { it in current[0] })
            assertTrue(drawn[1].any { it in current[1] })
            assertEquals(drawn[1].filter { it in current[0] }, emptyList<Texture>())
        } finally {
            client.stop()
        }
    }

    fun `open account screens`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val profiles = createProfiles()
        AccountService.addOffline(profiles.account, "Test")
        val client = Client(profiles)
        try {
            client.start(audio = false, assets = false)
            val guiRenderer = client.context.renderer[GUIRenderer]!!
            val gui = guiRenderer.gui
            val title = gui.elementOrder.size

            runOnRenderThread(client.context) { gui.push(AccountsScreen) }
            awaitFrames(client.context, 2)
            assertEquals(gui.elementOrder.size, title + 1)

            runOnRenderThread(client.context) { gui.push(OfflineAccountScreen) }
            awaitFrames(client.context, 2)
            assertEquals(gui.elementOrder.size, title + 2)

            runOnRenderThread(client.context) { gui.pop() }
            awaitFrames(client.context, 2)
            assertEquals(gui.elementOrder.size, title + 1)
        } finally {
            client.stop()
        }
    }

    private fun runOnRenderThread(context: RenderContext, action: () -> Unit) {
        val latch = SimpleLatch(1)
        context.queue += {
            try {
                action()
            } finally {
                latch.dec()
            }
        }
        latch.await()
    }

    private fun awaitFrames(context: RenderContext, frames: Int) {
        val start = context.renderStats.totalFrames
        val timeout = TimeSource.Monotonic.markNow() + 30.seconds
        while (context.renderStats.totalFrames < start + frames) {
            check(!timeout.hasPassedNow()) { "Timed out waiting for $frames frames" }
            Thread.sleep(20)
        }
    }

    fun `accounts are reached, narrated and selected by keyboard`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val profiles = createProfiles()
        AccountService.addOffline(profiles.account, "First")
        AccountService.addOffline(profiles.account, "Second")
        val client = Client(profiles)
        try {
            client.start(audio = false, assets = false)
            val renderer = client.context.renderer[GUIRenderer]!!
            val gui = renderer.gui
            val narrated = ArrayList<String>()
            runOnRenderThread(client.context) {
                renderer.widgetInput.setType(InputType.KEYBOARD_TAB)
                gui.push(AccountsScreen)
                val screen = (gui.elementOrder.first() as LayoutedGUIElement<*>).layout as AccountsScreen
                fun narrate() {
                    val collector = NarrationCollector()
                    val focused = screen.narratables().singleOrNull { it.focused } ?: return
                    collector.update(NarrationTriggers.KEYBOARD, { key, data -> data.joinToString("").ifEmpty { key } }) { focused.narrate(it) }
                    narrated += collector.collect(true)
                }
                narrate()
                gui.onKey(KeyCodes.KEY_DOWN, KeyChangeTypes.PRESS)
                narrate()
                gui.onKey(KeyCodes.KEY_ENTER, KeyChangeTypes.PRESS)
            }
            assertEquals(narrated.size, 2)
            assertTrue("First" in narrated[0], narrated[0])
            assertTrue("Second" in narrated[1], narrated[1])
            assertEquals(profiles.account.selected?.username, "Second")
        } finally {
            client.stop()
        }
    }
}
