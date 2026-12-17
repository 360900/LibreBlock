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

import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.LibreBlockSIT
import org.libreblock.assets.AssetsLoader
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.social.SocialList
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.pause.PauseMenu
import org.libreblock.gui.rendering.gui.gui.screen.social.PlayerOptionsScreen
import org.libreblock.gui.rendering.gui.gui.screen.social.SocialInteractionsScreen
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.UUID

@Test(groups = ["rendering"])
class SocialScreensTest {
    /** Live player options status and the parent screen behind the social blur. */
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
            assertEquals((options.status.text as ChatComponent).plain, language.forceTranslate(minecraft("gui.friends.presence.status.online")).plain)
            entry.removed = true
            context.rendering.runOnRenderThread { options.tick() }
            assertEquals((options.status.text as ChatComponent).plain, language.forceTranslate(minecraft("gui.friends.presence.status.offline")).plain)
            context.rendering.runOnRenderThread { gui.gui.push(PauseMenu(gui)) }
            awaitFrames(context, 1)
            context.rendering.runOnRenderThread { SocialInteractionsScreen.open(gui, false) }
            awaitFrames(context, 1)
            assertTrue(((gui.gui.elementOrder.first() as LayoutedGUIElement<*>).layout as SocialInteractionsScreen).drawParentBehind)
        } finally {
            client.stop()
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
