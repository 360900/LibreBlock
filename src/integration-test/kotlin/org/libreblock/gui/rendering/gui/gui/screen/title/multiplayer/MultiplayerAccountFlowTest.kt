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
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.gui.rendering.ClientAssets
import org.libreblock.gui.rendering.RenderLoader.loadBase
import org.libreblock.gui.rendering.Rendering
import org.libreblock.gui.rendering.RenderUtil.unload
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.title.account.AccountsScreen
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.protocol.versions.Versions
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["rendering", "gui"])
class MultiplayerAccountFlowTest {

    fun `joining without an account opens the accounts screen`() {
        val environment = ClientAssets.create(createProfiles())
        ServerListService.add(environment.profiles.eros, "Local", "127.0.0.1:25565", Versions.AUTOMATIC, emptyMap(), false)
        withRendering(environment) { guiRenderer ->
            val screen = MultiplayerScreen(guiRenderer, autoPing = false)
            guiRenderer.gui.push(screen)
            screen.entries.first().onMouseAction(Vec2f(1.0f, 1.0f), MouseButtons.LEFT, MouseActions.PRESS, 2)

            assertTrue((guiRenderer.gui.elementOrder.first() as LayoutedGUIElement<*>).layout is AccountsScreen)
        }
    }

    fun `direct connection focuses the address and enter connects`() {
        LibreBlockSIT.setup()
        IntegratedLanguage.load("en_us")
        val environment = ClientAssets.create(createProfiles())
        val account = OfflineAccount("Test", null)
        environment.profiles.account.entries[account.id] = account
        environment.profiles.account.selected = account
        withRendering(environment) { guiRenderer ->
            val screen = DirectConnectScreen(guiRenderer)
            guiRenderer.gui.push(screen)
            var connected: String? = null
            screen.connect = { connected = it }

            "127.0.0.1:25700".forEach { guiRenderer.gui.onCharPress(it.code) }
            assertEquals(screen.address.value, "127.0.0.1:25700")
            guiRenderer.gui.onKey(KeyCodes.KEY_ENTER, KeyChangeTypes.PRESS)

            assertEquals(connected, "127.0.0.1:25700")
        }
    }

    private fun withRendering(environment: org.libreblock.gui.rendering.RenderEnvironment, action: (GUIRenderer) -> Unit) {
        LibreBlockSIT.setup()
        IntegratedLanguage.load("en_us")
        val rendering = Rendering(environment)
        val context = rendering.context
        context.window.size = Vec2i(1920, 1080)
        try {
            Rendering.runInContext(context) {
                val latch = SimpleLatch(1)
                context.loadBase(latch)
                latch.dec()
                latch.await()
                action(context.renderer[GUIRenderer]!!)
                context.unload()
            }
        } finally {
            context.window.forceClose()
            context.system.destroy()
            context.window.destroy()
        }
    }
}
