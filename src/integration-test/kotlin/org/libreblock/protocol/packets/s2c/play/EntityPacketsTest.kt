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

import org.libreblock.data.registries.effects.attributes.AttributeOperations
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.readVector
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.readVectorError
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.repeat
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.session
import org.libreblock.protocol.packets.s2c.play.entity.EntityAttributesS2CP
import org.libreblock.protocol.packets.s2c.play.entity.move.AddEntityMotionS2CP
import org.libreblock.protocol.packets.s2c.play.entity.move.EntityPositionSyncS2CP
import org.libreblock.protocol.packets.s2c.play.entity.move.MovementRotationS2CP
import org.libreblock.protocol.packets.s2c.play.entity.move.RelativeMoveS2CP
import org.libreblock.protocol.packets.s2c.play.world.ExplosionS2CP
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import kotlin.math.abs

@Test(groups = ["protocol"])
class EntityPacketsTest {
    private val session = session()

    private fun assertVector(x: Double, y: Double, z: Double, actual: de.bixilon.kmath.vec.vec3.d.Vec3d, tolerance: Double = 1.0E-4) {
        assertTrue(abs(x - actual.x) < tolerance && abs(y - actual.y) < tolerance && abs(z - actual.z) < tolerance, "expected ($x, $y, $z), got $actual")
    }

    fun `add entity motion impulses`() {
        assertVector(1.0, 0.0, 0.0, readVector(session, "02 05 F1 FF 7F FE FF FF", ::AddEntityMotionS2CP).impulse)
        assertVector(5.0, 0.0, 0.0, readVector(session, "02 05 F5 FF 7F FE FF FF 01", ::AddEntityMotionS2CP).impulse)
        assertVector(0.0, -0.49996948, 0.0, readVector(session, "02 05 F9 FF 7F FE 80 01", ::AddEntityMotionS2CP).impulse)
        assertVector(0.0, 0.0, 0.0, readVector(session, "02 05 00", ::AddEntityMotionS2CP).impulse)
        assertVector(0.0, 1.0, 0.0, readVector(session, "02 05 F9 FF 7F FF FF F9", ::AddEntityMotionS2CP).impulse)
        assertVector(8589934592.0, 0.0, 0.0, readVector(session, "02 05 F4 FF 7F FE FF FF 80 80 80 80 08", ::AddEntityMotionS2CP).impulse)
        assertVector(17179869183.0, 0.0, 0.0, readVector(session, "02 05 F7 FF 7F FE FF FF FF FF FF FF 0F", ::AddEntityMotionS2CP).impulse)
    }

    fun `entity position sync`() {
        val p = "3F F0 00 00 00 00 00 00 40 00 00 00 00 00 00 00 40 08 00 00 00 00 00 00"
        val r = "42 B4 00 00 42 34 00 00 43 34 00 00 01"
        val spec = "42 B4 00 00 00 00 00 00 42 B4 00 00 01"

        val linear = readVector(session, "24 07 00 $p $r", ::EntityPositionSyncS2CP)
        assertEquals(linear.steps.size, 1)
        assertVector(1.0, 2.0, 3.0, linear.steps[0].position)
        assertEquals(linear.rotation.yaw, 90.0f)
        assertEquals(linear.rotation.pitch, 45.0f)
        assertEquals(linear.headRotation, 180.0f)
        assertTrue(linear.onGround)

        val specLinear = readVector(session, "24 07 00 $p $spec", ::EntityPositionSyncS2CP)
        assertEquals(specLinear.rotation.pitch, 0.0f)
        assertEquals(specLinear.headRotation, 90.0f)

        val stepped = readVector(session, "24 07 01 01 $p 05 00 $r", ::EntityPositionSyncS2CP)
        assertEquals(stepped.steps.size, 1)
        assertEquals(stepped.steps[0].tickOffset, 5)

        readVectorError(session, "24 07 01 00 00 $r", ::EntityPositionSyncS2CP)
    }

    fun `explode`() {
        val x = "25 " + repeat("00", 8) + " 40 50 00 00 00 00 00 00 " + repeat("00", 8) + " 40 80 00 00 00 00 00 00"
        val empty = readVector(session, "$x 00 00 00", ::ExplosionS2CP)
        assertNull(empty.particle)
        assertNull(empty.sound)
        assertTrue(empty.blockParticles.isEmpty())

        val big = readVector(session, "25 " + repeat("00", 8) + " 40 50 00 00 00 00 00 00 " + repeat("00", 8) + " 42 CA 00 00 00 00 00 00 00 00 00", ::ExplosionS2CP)
        assertEquals(big.power, 101.0f)
        big.check(session)

        val sound = readVector(session, "$x 00 01 00 0B 6D 69 6E 65 63 72 61 66 74 3A 78 00 00", ::ExplosionS2CP)
        assertEquals(sound.sound!!.sound.toString(), "minecraft:x")

        val particle = readVector(session, "$x 01 1E 00 00", ::ExplosionS2CP)
        assertEquals(particle.particle!!.type.identifier.toString(), "minecraft:explosion")

        val blockParticle = readVector(session, "$x 00 00 01 1E 3F 80 00 00 3F 80 00 00 01", ::ExplosionS2CP)
        assertEquals(blockParticle.blockParticles.single().weight, 1)
        assertEquals(readVector(session, "$x 00 00 01 1E 3F 80 00 00 3F 80 00 00 00", ::ExplosionS2CP).blockParticles.single().weight, 0)

        readVectorError(session, "$x 00 00 01 1E 3F 80 00 00 3F 80 00 00 FF FF FF FF 0F", ::ExplosionS2CP)
        readVectorError(session, "$x 00 00 02 1E 3F 80 00 00 3F 80 00 00 FF FF FF FF 0F 1E 3F 80 00 00 3F 80 00 00 01", ::ExplosionS2CP)
        readVectorError(session, "$x 00 00 02 1E 3F 80 00 00 3F 80 00 00 FF FF FF FF 0F 1E 3F 80 00 00 3F 80 00 00 64", ::ExplosionS2CP)
        readVectorError(session, "$x 00 00 02 1E 3F 80 00 00 3F 80 00 00 FF FF FF FF 07 1E 3F 80 00 00 3F 80 00 00 FF FF FF FF 07", ::ExplosionS2CP)
    }

    fun `move entity pos`() {
        val linear = readVector(session, "37 07 01 10 00 00 00 F0 00", ::RelativeMoveS2CP)
        assertEquals(linear.movement.steps.single().delta.x, 1.0)
        assertEquals(linear.movement.steps.single().delta.z, -1.0)
        assertTrue(linear.movement.onGround)

        val stepped = readVector(session, "37 07 04 01 01 10 00 00 00 00 00 02 00 00 00 00 10 00", ::RelativeMoveS2CP)
        assertEquals(stepped.movement.steps.size, 2)
        assertTrue(stepped.movement.startImmediately)
        assertEquals(stepped.movement.steps[0].tickOffset, 1)
        assertEquals(stepped.movement.steps[1].tickOffset, 2)

        val rotation = readVector(session, "38 07 00 00 00 00 00 00 00 40 00", ::MovementRotationS2CP)
        assertEquals(rotation.rotation.yaw, 90.0f)
        assertEquals(rotation.rotation.pitch, 0.0f)

        val trailing = readVector(session, "38 07 04 01 01 10 00 00 00 00 00 02 00 00 00 00 10 00 40 00", ::MovementRotationS2CP)
        assertEquals(trailing.movement.steps.size, 2)
        assertEquals(trailing.rotation.yaw, 90.0f)

        readVectorError(session, "37 07 06 01 " + repeat("00", 14), ::RelativeMoveS2CP)
    }

    fun `update attributes`() {
        val id = "0B 6D 69 6E 65 63 72 61 66 74 3A 61"
        val base = "87 01 01 01 01 40 00 00 00 00 00 00 00 01 $id 3F E0 00 00 00 00 00 00"
        val total = readVector(session, "$base 02", ::EntityAttributesS2CP)
        assertEquals(total.attributes.single().modifiers.single().operation, AttributeOperations.MULTIPLY_TOTAL)
        val add = readVector(session, "$base 82 01", ::EntityAttributesS2CP)
        assertEquals(add.attributes.single().modifiers.single().operation, AttributeOperations.ADD)
        readVectorError(session, "$base 80", ::EntityAttributesS2CP)
        readVectorError(session, "87 01 01 81 01", ::EntityAttributesS2CP)

        val spec = readVector(session, "87 01 05 01 00 3F F0 00 00 00 00 00 00 01 $id 40 00 00 00 00 00 00 00 02", ::EntityAttributesS2CP)
        assertEquals(spec.entityId, 5)
        assertEquals(spec.attributes.single().value, 1.0)
        assertEquals(spec.attributes.single().modifiers.single().amount, 2.0)
        assertEquals(spec.attributes.single().modifiers.single().operation, AttributeOperations.MULTIPLY_TOTAL)
    }
}
