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
package org.libreblock.protocol.packets.s2c.play

import org.libreblock.data.container.creative.CreativeInventory
import org.libreblock.data.entities.entities.player.local.Abilities
import org.libreblock.data.entities.event.EntityEvents
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugEntries
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.read
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.session
import org.libreblock.protocol.packets.s2c.play.entity.EntityEventS2CP
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** Entity event vectors of ui/social-accessibility 3.12 and 3.13. */
@Test(groups = ["protocol"])
class AccessibilityEventsTest {

    fun `operator items tab needs gamemaster permission`() {
        EntityEvents.load()
        val session = session()
        session.world.entities.add(7, null, session.player)
        session.player.id = 7
        session.player.abilities = Abilities(infiniteMaterials = true)
        val creative = CreativeInventory(session.player)
        read(session, "00 00 00 07 19", ::EntityEventS2CP).handle(session)
        assertFalse(creative.hasPermissions(true))
        for (event in listOf("1A", "1B", "1C")) {
            read(session, "00 00 00 07 $event", ::EntityEventS2CP).handle(session)
            assertTrue(creative.hasPermissions(true))
            assertFalse(creative.hasPermissions(false))
        }
        session.player.abilities = Abilities()
        assertFalse(creative.hasPermissions(true))
    }

    fun `server reduced debug info keeps the 14 reduced entries`() {
        EntityEvents.load()
        val session = session()
        session.world.entities.add(7, null, session.player)
        session.player.id = 7
        read(session, "00 00 00 07 16", ::EntityEventS2CP).handle(session)
        assertTrue(session.player.reducedDebugInfo)
        val allowed = DebugEntries.ALL.filter { DebugEntries.allowed(it, session.player.reducedDebugInfo, true) }
        assertEquals(allowed.size, 14)
        assertTrue(DebugEntries.PLAYER_SECTION_POSITION in allowed)
        read(session, "00 00 00 07 17", ::EntityEventS2CP).handle(session)
        assertFalse(session.player.reducedDebugInfo)
    }
}
