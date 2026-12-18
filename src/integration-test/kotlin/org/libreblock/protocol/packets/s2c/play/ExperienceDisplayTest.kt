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

import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.Session
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.readBytes
import org.libreblock.protocol.packets.s2c.play.entity.player.ExperienceS2CP
import org.libreblock.protocol.packets.types.HandleablePacket
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import org.libreblock.test.IT
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** Spec world/waypoints statement 18. */
@Test(groups = ["protocol"])
class ExperienceDisplayTest {

    private fun PlaySession.experience(progress: Float) {
        val body = OutByteBuffer().apply { writeFloat(progress); writeVarInt(1); writeVarInt(10) }.toArray()
        readBytes(this, body, ::ExperienceS2CP).handle(this)
    }

    private fun LocalPlayerEntity.tickTo(tick: Int) {
        while (age < tick) preTick()
    }

    fun `progress changes prime then start the timer`() {
        val session = createSession()
        val player = session.player
        assertEquals(player.experienceDisplayStart, Int.MIN_VALUE)
        player.tickTo(5)
        session.experience(0.0f)
        assertEquals(player.experienceDisplayStart, Int.MIN_VALUE)
        player.tickTo(10)
        session.experience(0.25f)
        assertEquals(player.experienceDisplayStart, Int.MIN_VALUE + 1)
        player.tickTo(20)
        session.experience(0.5f)
        assertEquals(player.experienceDisplayStart, 20)
    }

    fun `out of range values are stored verbatim and NaN progress compares unequal`() {
        val session = createSession()
        val player = session.player
        player.tickTo(30)
        session.experience(0.5f)
        val body = OutByteBuffer().apply { writeFloat(Float.NaN); writeVarInt(-3); writeVarInt(-7) }.toArray()
        val packet: HandleablePacket = readBytes(session, body, ::ExperienceS2CP)
        packet.handle(session as Session)
        assertEquals(player.experienceDisplayStart, 30)
        assertTrue(player.experienceCondition.bar.isNaN())
        assertEquals(player.experienceCondition.level, -3)
        assertEquals(player.experienceCondition.total, -7)
        player.tickTo(40)
        session.experience(Float.NaN)
        assertEquals(player.experienceDisplayStart, 40)
        session.experience(1.5f)
        assertEquals(player.experienceCondition.bar, 1.5f)
    }

    fun `enchanting and anvil container ticks set the timer`() {
        for (type in listOf(IT.REGISTRIES.containerType[minecraft("enchantment")]!!, IT.REGISTRIES.containerType[minecraft("anvil")]!!)) {
            val session = createSession()
            val player = session.player
            player.items.opened = type.factory!!.build(session, type, null, 0, 1)
            player.tickTo(50)
            assertEquals(player.experienceDisplayStart, 49)
            player.items.opened = null
            player.tickTo(200)
            assertEquals(player.experienceDisplayStart, 49)
            session.experience(0.25f)
            assertEquals(player.experienceDisplayStart, 200)
        }
    }
}
