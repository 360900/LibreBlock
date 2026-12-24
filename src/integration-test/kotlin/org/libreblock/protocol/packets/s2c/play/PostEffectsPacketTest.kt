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

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.container.creative.withGui
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.events.input.KeyInputEvent
import org.libreblock.gui.rendering.input.interaction.InteractionManagerKeys
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.gui.rendering.system.window.dummy.DummyWindow
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.packets.registry.DefaultPackets
import org.libreblock.protocol.packets.registry.PacketExtraHandler
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.buffer
import org.libreblock.protocol.packets.s2c.play.entity.player.CameraS2CP
import org.libreblock.protocol.packets.s2c.play.world.PostEffectsS2CP
import org.libreblock.protocol.protocol.ProtocolStates
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertThrows
import org.testng.annotations.Test
import java.util.UUID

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
        session.world.loaded = true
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

    private fun cow(session: PlaySession): Entity {
        val cow = session.registries.entityType[minecraft("cow")]!!.build(session, Vec3d(4.5, 64.0, 4.5), EntityRotation.EMPTY, null, UUID(0, 9))!!
        cow.init()
        session.world.entities.add(5, UUID(0, 9), cow)
        return cow
    }

    fun `the camera packet is applied in every game mode and only known ids change it`() {
        val session = createSession()
        session.world.entities.add(7, null, session.player)
        for (gamemode in Gamemodes.VALUES) {
            session.player.localGamemode = gamemode
            val cow = cow(session)
            CameraS2CP(buffer(session, "05")).handle(session)
            assertSame(session.camera.entity, cow, "$gamemode")
            CameraS2CP(buffer(session, "63")).handle(session)
            assertSame(session.camera.entity, cow, "$gamemode")
            CameraS2CP(buffer(session, "07")).handle(session)
            assertSame(session.camera.entity, session.player, "$gamemode")
            session.world.entities.remove(cow)
        }
    }

    fun `the camera stays on an entity that is removed and through game mode changes`() {
        val session = createSession()
        session.player.localGamemode = Gamemodes.SPECTATOR
        val cow = cow(session)
        CameraS2CP(buffer(session, "05")).handle(session)
        session.player.localGamemode = Gamemodes.SURVIVAL
        assertSame(session.camera.entity, cow)
        session.world.entities.remove(cow)
        assertSame(session.camera.entity, cow)
        assertEquals(cow.physics.position, Vec3d(4.5, 64.0, 4.5))
    }

    fun `sneaking keeps the camera on the other entity`() {
        val session = CreativeTestUtil.session()
        session.withGui {
            InteractionManagerKeys(context.input, session.camera.interactions).register()
            val cow = cow(session)
            session.camera.set(cow)
            (context.window as DummyWindow).fire(KeyInputEvent(context, KeyCodes.KEY_LEFT_SHIFT, KeyChangeTypes.PRESS))
            assertSame(session.camera.entity, cow)
        }
    }
}
