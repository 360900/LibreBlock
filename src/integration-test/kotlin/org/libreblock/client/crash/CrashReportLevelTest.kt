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

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.player.RemotePlayerEntity
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.registries.dimension.DimensionProperties
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.singleplayer.SingleplayerManager
import org.libreblock.singleplayer.SingleplayerSessions
import org.libreblock.singleplayer.SingleplayerWorld
import org.libreblock.test.ITUtil.allocate
import org.libreblock.util.crash.section.SessionCrashSection
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.UUID

@Test(groups = ["crash"])
class CrashReportLevelTest {
    fun `a shared report hides the session account, all level players and the hosted world and dimension`() {
        val session = createSession()
        val dimension = ResourceLocation("auditrealm", "ridge")
        val hostedWorld = SingleplayerWorld(name = "Lake (西)", directory = "lake-backup")
        val host = SingleplayerManager::class.java.allocate().apply { this::world.forceSet(hostedWorld) }
        val guest = RemotePlayerEntity(
            session, session.registries.entityType[PlayerEntity]!!, EntityData(session),
            Vec3d.EMPTY, EntityRotation.EMPTY, PlayerAdditional("AuditGuest"),
        ).apply { init() }
        session.world.loaded = true
        session.world.name = dimension
        session.world.entities.add(42, session.player.uuid, session.player)
        session.world.entities.add(43, UUID.randomUUID(), guest)
        SingleplayerSessions.attach(session, host)
        PlaySession.ACTIVE_CONNECTIONS += session
        try {
            val report = CrashReport("Audit crash", IllegalStateException("Could not open '~/worlds/${hostedWorld.directoryName}/world' for '${hostedWorld.name}'"))
            ClientCrashes.affectedLevel(report, session)
            val local = report.text() + "\n" + buildString { SessionCrashSection(arrayOf(session)).append(this, "") }
            assertTrue("Level dimension: $dimension" in local)
            assertTrue("name=${session.player.additional.name}, id=42" in local)
            assertTrue("name=AuditGuest, id=43" in local)
            assertTrue("Account: ${session.account.username}" in local)
            assertTrue(hostedWorld.name in local && hostedWorld.directoryName in local)

            val shared = CrashNames.collect(emptyList()).hide(local)
            assertTrue("Level dimension: <world>\n" in shared, shared)
            assertTrue("name=<player>, id=42" in shared, shared)
            assertTrue("name=<player>, id=43" in shared, shared)
            assertTrue("Account: <player>\n" in shared, shared)
            assertTrue("'~/worlds/<world>/world' for '<world>'" in shared, shared)
            for (name in listOf(dimension.namespace, dimension.path, hostedWorld.name, hostedWorld.directoryName, "AuditGuest")) {
                assertFalse(name in shared, shared)
            }

            session.world.name = minecraft("overworld")
            val usual = "Level dimension: ${session.world.name}"
            assertEquals(CrashNames.collect(emptyList()).hide(usual), usual)
        } finally {
            PlaySession.ACTIVE_CONNECTIONS -= session
            SingleplayerSessions.detach(session)
        }
    }

    fun `sharing hides all custom dimensions the server named, even if unvisited`() {
        val session = createSession()
        val current = minecraft("overworld")
        session.world.name = current
        session.knownDimensions = listOf(current, ResourceLocation("auditrealm", "unvisited_cavern"), ResourceLocation("auditrealm", "overworld"), ResourceLocation("auditrealm", "memory"))
        PlaySession.ACTIVE_CONNECTIONS += session
        try {
            val report = """
                Level dimension: $current
                Could not load auditrealm:unvisited_cavern (unvisited_cavern)
                Could not load auditrealm:overworld
                Level dimension: auditrealm:memory
                Out of memory
                Other dimensions: ${minecraft("the_nether")}, ${minecraft("the_end")}
            """.trimIndent()
            val shared = CrashNames.collect(emptyList()).hide(report)
            assertEquals(shared, """
                Level dimension: $current
                Could not load <world> (<world>)
                Could not load <world>
                Level dimension: <world>
                Out of memory
                Other dimensions: ${minecraft("the_nether")}, ${minecraft("the_end")}
            """.trimIndent())
        } finally {
            PlaySession.ACTIVE_CONNECTIONS -= session
        }
    }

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
