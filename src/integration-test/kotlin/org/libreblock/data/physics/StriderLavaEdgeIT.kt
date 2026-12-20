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

package org.libreblock.data.physics

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.animal.Strider
import org.libreblock.data.physics.PhysicsTestUtil.createPlayer
import org.libreblock.data.registries.blocks.BlockStateTestUtil.state
import org.libreblock.data.registries.effects.attributes.AttributeOperations
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.effects.attributes.container.AttributeModifier
import org.libreblock.data.registries.effects.attributes.integrated.IntegratedAttributeModifiers
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.*

/** A strider standing on lava at a chunk edge, with a different block at the same in-chunk position of its own chunk. */
@Test(groups = ["physics"])
class StriderLavaEdgeIT {
    private val lava = BlockPosition(15, 64, 0)
    private val mirror = BlockPosition(31, 64, 0)

    private fun s(name: String) = CreativeTestUtil.vanilla.state(name)

    private fun strider(mirrored: String?): Strider {
        val session = createSession(1)
        session.registries.parent = CreativeTestUtil.vanilla
        createPlayer(session)
        session.world[lava] = s("lava")
        session.world[mirror] = mirrored?.let { s(it) }
        val strider = session.registries.entityType[minecraft("strider")]!!.build(session, Vec3d(16.1, 64.6, 0.5), EntityRotation.EMPTY, null, UUID.randomUUID())!! as Strider
        strider.init()
        assertTrue(strider.attachment.passengers.isEmpty())
        return strider
    }

    private fun Strider.landOnLava() {
        physics.pistonMove(Vec3d(0.0, -0.2, 0.0), Directions.DOWN)
        assertEquals(physics.position.y, 64.5, 1.0E-9)
        assertTrue(physics.onGround)
        assertEquals(physics.supportingBlock, lava)
    }

    fun `piston push onto edge lava lands on the lava, not the block at its in-chunk position`() {
        val strider = strider("slime_block")
        strider.physics.velocity.put(Vec3d(0.2, 0.0, -0.1))
        strider.landOnLava()
        assertEquals(strider.physics.velocity.x, 0.2)
        assertEquals(strider.physics.velocity.z, -0.1)
    }

    private val Strider.slowness get() = attributes.getOrCreate(MinecraftAttributes.MOVEMENT_SPEED).firstOrNull { it.id == IntegratedAttributeModifiers.POWDER_SNOW_SLOW }

    private fun Entity.freeze(ticks: Int) {
        data[Entity.TICKS_FROZEN_DATA] = ticks
        assertEquals(ticksFrozen, ticks)
    }

    private fun Strider.tickAcrossMirror(check: (String) -> Unit) {
        for (mirrored in listOf("stone", null)) {
            session.world[mirror] = mirrored?.let { s(it) }
            repeat(3) { physics().tickMovement() }
            assertEquals(physics.supportingBlock, lava)
            check("x=31 ${mirrored ?: "air"}")
        }
    }

    fun `synced powder snow slowness survives conflicting frozen ticks at the lava edge`() {
        for (frozen in listOf(0, 140)) {
            val strider = strider("stone")
            strider.landOnLava()
            val synced = AttributeModifier(null, IntegratedAttributeModifiers.POWDER_SNOW_SLOW, -0.025, AttributeOperations.ADD)
            strider.attributes.getOrCreate(MinecraftAttributes.MOVEMENT_SPEED).add(synced)
            strider.freeze(frozen)
            strider.tickAcrossMirror { assertEquals(strider.slowness, synced, "$it, frozen $frozen") }
        }
    }

    fun `frozen ticks add no powder snow slowness without a synced one at the lava edge`() {
        val strider = strider("stone")
        strider.landOnLava()
        strider.freeze(70)
        strider.tickAcrossMirror { assertFalse(IntegratedAttributeModifiers.POWDER_SNOW_SLOW in strider.attributes.getOrCreate(MinecraftAttributes.MOVEMENT_SPEED), it) }
    }
}
