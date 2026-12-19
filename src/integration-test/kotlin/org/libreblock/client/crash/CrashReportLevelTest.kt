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

package org.libreblock.client.crash

import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.registries.dimension.DimensionProperties
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["crash"])
class CrashReportLevelTest {
    fun `player mode comes from the player list entry`() {
        val session = createSession()
        session.world.loaded = true
        session.world.entities.add(42, session.player.uuid, session.player)
        val section = CrashReportSection("Affected level")
        ClientCrashes.level(section, session)
        val text = section["Players in level"]!!
        assertTrue(text.startsWith("1 total; "))
        assertTrue(text.contains("mode=null"), text)

        session.tabList.uuid[session.player.uuid] = PlayerAdditional("Alex", gamemode = Gamemodes.CREATIVE)
        val updated = CrashReportSection("Affected level")
        ClientCrashes.level(updated, session)
        assertTrue(updated["Players in level"]!!.contains("mode=CREATIVE"))
    }

    fun `level time shows the overworld clock in every dimension`() {
        for (clock in listOf(minecraft("the_end"), null)) {
            val session = createSession(dimension = DimensionProperties(defaultClock = clock))
            session.world.loaded = true
            session.clocks[minecraft("overworld")].total = 6000L
            session.clocks[minecraft("the_end")].total = 100L
            session.world.updateTime(1234L)
            val section = CrashReportSection("Affected level")
            ClientCrashes.level(section, session)
            assertEquals(section["Level time"], "1234 game time, 6000 day time")
        }
    }

    fun `unreadable level data replaces the spawn location`() {
        val session = createSession()
        session.world.loaded = true
        session::player.forceSet(LocalPlayerEntity::class.java.allocate())
        val section = CrashReportSection("Affected level")
        ClientCrashes.level(section, session)
        assertTrue(section["Level Data Unobtainable"]!!.startsWith("~~ERROR~~ NullPointerException"))
        assertTrue(section["Level spawn location"] == null)
    }
}
