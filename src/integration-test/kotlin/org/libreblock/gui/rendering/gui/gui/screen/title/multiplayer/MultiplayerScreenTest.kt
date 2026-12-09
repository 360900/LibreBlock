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

package org.libreblock.gui.rendering.gui.gui.screen.title.multiplayer

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.latch.SimpleLatch
import org.libreblock.LibreBlockSIT
import org.libreblock.client.server.ServerListService
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.accounts.types.offline.OfflineAccount
import org.libreblock.gui.rendering.ClientAssets
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.Rendering
import org.libreblock.gui.rendering.RenderLoader.loadBase
import org.libreblock.gui.rendering.RenderUtil.unload
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.system.base.IntegratedBufferTypes
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.gui.rendering.system.window.dummy.DummyWindow
import org.libreblock.protocol.versions.Versions
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["rendering", "gui"])
class MultiplayerScreenTest {

    fun `multiplayer screens build and render without a session`() {
        LibreBlockSIT.setup()
        val environment = ClientAssets.create(createProfiles())
        val account = OfflineAccount("Test", null)
        environment.profiles.account.entries[account.id] = account
        environment.profiles.account.selected = account
        val server = ServerListService.add(environment.profiles.eros, "Local", "127.0.0.1:25565", Versions.AUTOMATIC, emptyMap(), false)

        val rendering = Rendering(environment)
        val context = rendering.context
        context.window.size = Vec2i(1920, 1080)
        assertTrue(context.window is DummyWindow)
        assertNull(context.session)

        try {
            Rendering.runInContext(context) {
                val latch = SimpleLatch(1)
                context.loadBase(latch)
                latch.dec()
                latch.await()

                val guiRenderer = context.renderer[GUIRenderer]
                assertNotNull(guiRenderer)
                guiRenderer!!

                val screen = MultiplayerScreen(guiRenderer, autoPing = false)
                guiRenderer.gui.push(screen)

                assertEquals(1, screen.entries.size)
                val entry = screen.entries.first()
                entry.onMouseAction(Vec2f(1.0f, 1.0f), MouseButtons.LEFT, MouseActions.PRESS, 1)
                assertSame(screen.selected, entry)
                assertTrue(entry.selected)

                var joined = false
                screen.join = { joined = true }
                entry.onMouseAction(Vec2f(1.0f, 1.0f), MouseButtons.LEFT, MouseActions.PRESS, 2)
                assertTrue(joined)
                entry.onKey(KeyCodes.KEY_ENTER, KeyChangeTypes.PRESS)

                render(context)

                ServerEditScreen.open(guiRenderer, server)
                render(context)
                ServerProfilesScreen.open(guiRenderer, server.profiles)
                render(context)
                VersionSelectScreen.open(guiRenderer, null) {}
                render(context)
                DeleteServerScreen.open(guiRenderer, server) {}
                render(context)

                context.unload()
            }
        } finally {
            context.window.forceClose()
            context.system.destroy()
            context.window.destroy()
        }
    }

    private fun render(context: RenderContext) {
        repeat(2) {
            context.window.begin()
            context.framebuffer.update()
            context.framebuffer.clear()
            context.system.framebuffer = null
            context.system.clear(IntegratedBufferTypes.COLOR_BUFFER, IntegratedBufferTypes.DEPTH_BUFFER)
            context.renderer.draw()
            context.window.end()
        }
    }
}
