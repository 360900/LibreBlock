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

import de.bixilon.kutil.latch.SimpleLatch
import org.libreblock.LibreBlockSIT
import org.libreblock.client.Client
import org.libreblock.client.account.AccountService
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.testng.Assert.assertEquals
import org.testng.annotations.Test
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

@Test(groups = ["rendering"])
class AccountsScreenTest {

    fun `open account screens`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val profiles = createProfiles()
        AccountService.addOffline(profiles.account, "Test")
        val client = Client(profiles)
        try {
            client.start(audio = false)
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
}
