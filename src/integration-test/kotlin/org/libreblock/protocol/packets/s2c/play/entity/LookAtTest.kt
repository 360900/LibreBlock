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

package org.libreblock.protocol.packets.s2c.play.entity

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.player.RemotePlayerEntity
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil
import org.libreblock.protocol.packets.s2c.play.entity.move.PlayerFaceS2CP
import org.testng.Assert.assertEquals
import org.testng.annotations.Test
import java.util.*

/** The forced look-at of other/gaps-7 Part 6; the local player stands at (0.5, 64, 0.5). */
@Test(groups = ["protocol"])
class LookAtTest {

    private fun session() = PlayPacketTestUtil.session().apply {
        player.forceTeleport(Vec3d(0.5, 64.0, 0.5))
        player.forceRotate(EntityRotation(12.0f, 34.0f))
    }

    private fun double(value: Double) = "%016x".format(java.lang.Double.doubleToRawLongBits(value))

    private fun PlaySession.look(eyes: Boolean, x: Double, y: Double, z: Double, entity: Int? = null): EntityRotation {
        val tail = if (entity == null) "00" else "01 %02x 01".format(entity)
        PlayPacketTestUtil.read(this, "${if (eyes) "01" else "00"} ${double(x)} ${double(y)} ${double(z)} $tail", ::PlayerFaceS2CP).handle(this)
        return player.physics.rotation
    }

    private fun assertRotation(rotation: EntityRotation, yaw: Float, pitch: Float, delta: Float = 0.0f) {
        assertEquals(rotation.yaw, yaw, delta)
        assertEquals(rotation.pitch, pitch, delta)
    }

    fun `eye height`() {
        assertEquals(PlayerFaceS2CP.anchor(session().player, PlayerFaceS2CP.PlayerFaces.EYES).y, 65.62000000476837)
    }

    fun `level target from the eyes`() {
        val rotation = session().look(true, 5.5, 65.62000000476837, 0.5)
        assertRotation(rotation, -90.0f, -0.0f)
        assertEquals(rotation.pitch.toRawBits(), (-0.0f).toRawBits())
    }

    fun `level target from the feet`() = assertRotation(session().look(false, 5.5, 65.62000000476837, 0.5), -90.0f, -17.952f, 0.001f)
    fun `target along z`() = assertEquals(session().look(true, 0.5, 70.0, 10.5).yaw, 0.0f)
    fun `target along negative x`() = assertEquals(session().look(true, -9.5, 65.62000000476837, 0.5).yaw, 90.0f)
    fun `target along negative z`() = assertEquals(session().look(true, 0.5, 65.62000000476837, -9.5).yaw, -180.0f)
    fun `target straight above`() = assertRotation(session().look(true, 0.5, 80.0, 0.5), -90.0f, -90.0f)
    fun `own anchor point`() = assertRotation(session().look(true, 0.5, 65.62000000476837, 0.5), -90.0f, -0.0f)

    fun `entity target`() = session().run {
        val other = RemotePlayerEntity(this, registries.entityType[PlayerEntity]!!, EntityData(this), Vec3d(10.5, 64.0, 0.5), EntityRotation.EMPTY, PlayerAdditional("Bo"))
        other.init()
        world.entities.add(7, UUID.randomUUID(), other)
        assertRotation(look(true, 0.0, 0.0, 0.0, 7), -90.0f, -0.0f)
    }

    fun `unknown entity uses the packet point`() = session().run {
        val rotation = look(true, 0.0, 0.0, 0.0, 7)
        assertEquals(rotation, PlayerFaceS2CP.rotation(-0.5, -65.62000000476837, -0.5, EntityRotation.EMPTY))
    }

    fun `the turn is instant`() = session().run {
        look(true, 0.5, 65.62000000476837, 10.5)
        assertEquals(player.physics.oldRotation, player.physics.rotation)
        assertEquals(player.physics.headYaw, 0.0f)
        assertEquals(player.oldHeadYaw, 0.0f)
        assertEquals(player.bodyYaw, 0.0f)
        assertEquals(player.oldBodyYaw, 0.0f)
    }

    fun `non finite angles are kept`() {
        val current = EntityRotation(12.0f, 34.0f)
        assertEquals(PlayerFaceS2CP.rotation(Double.NaN, Double.NaN, Double.NaN, current), current)
    }
}
