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

package org.libreblock.protocol.packets.s2c.play

import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.bossbar.BossbarManager
import org.libreblock.data.registries.dimension.Dimension
import org.libreblock.data.registries.dimension.DimensionProperties
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.world.World
import org.libreblock.modding.event.events.HudResetEvent
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.util.SessionUtil
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.read
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.repeat
import org.libreblock.protocol.packets.s2c.play.bossbar.BossbarS2CF
import org.libreblock.protocol.packets.s2c.play.bossbar.BossbarS2CP
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertThrows
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.UUID

/** What the client keeps when the server configures it again, and when it changes the dimension. */
@Test(groups = ["protocol"])
class ReconfigurationStateTest {
    private val overworld = "13 6D 69 6E 65 63 72 61 66 74 3A 6F 76 65 72 77 6F 72 6C 64"
    private val nether = "14 6D 69 6E 65 63 72 61 66 74 3A 74 68 65 5F 6E 65 74 68 65 72"
    private val a = UUID.fromString("0a0a0a0a-0a0a-0a0a-0a0a-0a0a0a0a0a0a")
    private val b = UUID.fromString("0b0b0b0b-0b0b-0b0b-0b0b-0b0b0b0b0b0b")

    private fun session(): PlaySession {
        val session = PlayPacketTestUtil.session()
        session::sessionId.forceSet(UUID.randomUUID())
        session::world.forceSet(World(session))
        session::util.forceSet(SessionUtil(session))
        session::bossbarManager.forceSet(BossbarManager())
        session.registries.dimension.add(1, Dimension(minecraft("the_nether"), DimensionProperties(minY = 0, height = 256)))
        return session
    }

    private fun PlaySession.bar(uuid: String, body: String) = read<BossbarS2CP>(this, repeat(uuid, 16) + body) { BossbarS2CF.create(it) }.handle(this)
    private fun PlaySession.add(uuid: String, progress: String = "3F 80 00 00") = bar(uuid, "00 08 00 01 78 $progress 00 00 00")
    private fun PlaySession.login() = read(this, "00 00 00 01 00 01 $overworld 14 0A 0A 00 01 00 00 $overworld 00 00 00 00 00 3F 01 00", ::InitializeS2CP).handle(this)
    private fun PlaySession.reconfigure() = read(this, "", ::ReconfigureS2CP).handle(this)

    fun `every update of a boss bar dropped by a reconfiguration fails`() {
        val session = session()
        session.login()
        session.add("0A")
        assertEquals(session.bossbarManager.ordered().size, 1)
        session.reconfigure()
        assertTrue(session.bossbarManager.ordered().isEmpty())
        session.login()
        for (update in listOf("02 3F 00 00 00", "03 08 00 01 79", "04 01 01", "05 01")) assertThrows(IllegalStateException::class.java) { session.bar("0A", update) }
        session.bar("0A", "01")
        assertTrue(session.bossbarManager.ordered().isEmpty())
        session.add("0A")
        session.bar("0A", "02 3F 00 00 00")
        assertEquals(session.bossbarManager.ordered().single().progress, 0.5f)
    }

    fun `a boss bar outlives a dimension change`() {
        val session = session()
        session.login()
        session.add("0A")
        read(session, "01 $nether 00 00 00 00 00 3F 00", ::RespawnS2CP).handle(session)
        session.bar("0A", "02 3F 00 00 00")
        assertEquals(session.bossbarManager.ordered().single().progress, 0.5f)
    }

    fun `a boss bar added again takes the place of the old one`() {
        val session = session()
        session.add("0A")
        session.add("0B")
        val old = session.bossbarManager.bossbars[a]!!
        session.add("0A", "3E 80 00 00")
        assertNotSame(session.bossbarManager.bossbars[a], old)
        assertEquals(session.bossbarManager.ordered(), listOf(session.bossbarManager.bossbars[a], session.bossbarManager.bossbars[b]))
        assertEquals(session.bossbarManager.bossbars[a]!!.progress, 0.25f)
    }

    fun `a reconfiguration drops the hud, header and footer but keeps the seen players`() {
        val session = session()
        session.login()
        var resets = 0
        session.events.listen<HudResetEvent> { resets++ }
        session.tabList.header = TextComponent("header")
        session.tabList.footer = TextComponent("footer")
        session.tabList.seen["Guest"] = a
        session.reconfigure()
        assertEquals(resets, 1)
        assertEquals(session.tabList.header, ChatComponent.EMPTY)
        assertEquals(session.tabList.footer, ChatComponent.EMPTY)
        assertEquals(session.tabList.seen["Guest"], a)
    }

    fun `the darkening by boss bars stands still and falls in the next level`() {
        val session = session()
        session.login()
        val environment = session.world.environment
        repeat(10) { environment.boss.tick(true, true) }
        assertEquals(environment.bossDarkening, 0.5f, 1.0E-5f)
        session.reconfigure()
        session.login()
        assertEquals(environment.bossDarkening, 0.5f, 1.0E-5f)
        environment.boss.tick(true, false)
        assertEquals(environment.bossDarkening, 0.4875f, 1.0E-5f)

        val next = World(session).environment
        next.follow(environment)
        assertEquals(next.bossDarkening, 0.4875f, 1.0E-5f)
    }
}
