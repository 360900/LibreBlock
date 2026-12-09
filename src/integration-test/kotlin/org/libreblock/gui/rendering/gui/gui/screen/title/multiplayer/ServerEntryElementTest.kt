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

import org.libreblock.LibreBlockSIT
import org.libreblock.client.server.ServerCard
import org.libreblock.config.profile.profiles.eros.ErosProfile
import org.libreblock.config.profile.profiles.eros.server.entries.ErosServer
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.protocol.network.session.status.StatusSessionStates
import org.libreblock.protocol.status.ServerStatus
import org.testng.Assert.assertFalse
import org.testng.annotations.AfterMethod
import org.testng.annotations.Test

@Test(groups = ["gui"])
class ServerEntryElementTest {

    @AfterMethod
    fun clear() {
        ServerCard.CARDS.clear()
    }

    fun `status changes rebuild the entry`() {
        LibreBlockSIT.setup()
        val guiRenderer = GuiRenderTestUtil.create()
        val server = ErosServer(profile = ErosProfile(), address = "127.0.0.1:25565")
        val card = ServerCard(server)
        val entry = ServerEntryElement(guiRenderer, card, {}, {})
        entry.cacheUpToDate = true

        card.ping.state = StatusSessionStates.PING_DONE
        card.ping.status = ServerStatus(mapOf("players" to mapOf("online" to 7, "max" to 20)))
        entry.tick()

        assertFalse(entry.cacheUpToDate)
    }
}
