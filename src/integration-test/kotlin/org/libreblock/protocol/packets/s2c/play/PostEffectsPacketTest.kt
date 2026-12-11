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

package org.libreblock.protocol.packets.s2c.play

import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.packets.registry.DefaultPackets
import org.libreblock.protocol.packets.registry.PacketExtraHandler
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.buffer
import org.libreblock.protocol.packets.s2c.play.world.PostEffectsS2CP
import org.libreblock.protocol.protocol.ProtocolStates
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertThrows
import org.testng.annotations.Test

/** rendering/post-effects, post effects packet and spectated effect state of a session. */
@Test(groups = ["protocol"])
class PostEffectsPacketTest {

    private fun hex(vararg ids: String) = buildString {
        append("%02X".format(ids.size))
        for (id in ids) {
            append("%02X".format(id.length))
            for (char in id) append("%02X".format(char.code))
        }
    }

    fun `play replaces the whole list`() {
        val session = createSession()
        PostEffectsS2CP(buffer(session, hex("minecraft:creeper", "minecraft:creeper"))).handle(session)
        assertEquals(session.player.postEffects, listOf(minecraft("creeper"), minecraft("creeper")))
        PostEffectsS2CP(buffer(session, hex("blur"))).handle(session)
        assertEquals(session.player.postEffects, listOf(minecraft("blur")))
    }

    fun `configuration fails and disconnects`() {
        val session = createSession()
        assertThrows(IllegalStateException::class.java) { PostEffectsS2CP(buffer(session, hex("minecraft:creeper")), configuration = true).handle(session) }
        assertEquals(session.player.postEffects, emptyList<Any>())
        assertSame(DefaultPackets.S2C[ProtocolStates.CONFIGURATION]!!["post_effects"]!!.extra, PacketExtraHandler.Disconnect)
    }

    fun `camera set chooses the spectated effect`() {
        val session = createSession()
        session.camera.effect.choose(minecraft("creeper"))
        session.camera.set(session.player)
        assertNull(session.camera.effect.requested)
    }
}
