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

package org.libreblock.data.physics.spec

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.entities.StatusEffectInstance
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.entities.leash.Leash
import org.libreblock.data.physics.PhysicsTestUtil.addModifier
import org.libreblock.data.physics.spec.MovementSpecUtil.set
import org.libreblock.data.physics.spec.MovementSpecUtil.spawn
import org.libreblock.data.physics.spec.MovementSpecUtil.state
import org.libreblock.data.physics.spec.MovementSpecUtil.tag
import org.libreblock.data.physics.spec.MovementSpecUtil.world
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.effects.movement.MovementEffect
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.WorldTestUtil.fill
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.physics.entities.EntityPhysics
import org.libreblock.physics.parts.JumpPhysics
import org.libreblock.physics.parts.JumpPhysics.addJumpVelocity
import org.libreblock.physics.parts.JumpPhysics.getJumpPower
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.tick.Ticks.Companion.ticks
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

/** Block-below offsets and jump power, test vectors of other/corrections-1 sections 2 and 3. */
@Test(groups = ["physics"], dependsOnGroups = ["block"])
class BlockBelowAndJumpIT {

    private fun stone(): PlaySession {
        val session = world(null)
        session.world.fill(BlockPosition(-8, 63, -8), BlockPosition(8, 63, 8), session.state("stone"))
        return session
    }

    private fun LocalPlayerEntity.lookups(): List<BlockPosition> {
        val physics = physics()
        return listOf(EntityPhysics.SUPPORT_OFFSET, EntityPhysics.FALL_OFFSET, EntityPhysics.FRICTION_OFFSET).map { physics.getOnPosition(it) }
    }

    private fun LocalPlayerEntity.ground() = setOnGround(true)

    fun `offsets are single precision`() {
        assertEquals(EntityPhysics.FRICTION_OFFSET.toDouble(), 0.50000101327896118)
        assertEquals(EntityPhysics.FALL_OFFSET.toDouble(), 0.20000000298023224)
        assertEquals(EntityPhysics.SUPPORT_OFFSET.toDouble(), 0.0000099999997473787516)
    }

    fun `carpet on stone`() {
        val session = stone()
        session[0, 64, 0] = session.state("white_carpet")
        val player = session.spawn(y = 64.0625)
        player.ground()
        assertEquals(player.physics().supportingBlock, BlockPosition(0, 64, 0))
        assertEquals(player.lookups(), listOf(BlockPosition(0, 64, 0), BlockPosition(0, 63, 0), BlockPosition(0, 63, 0)))
        assertEquals(session.world[player.physics().getOnPosition(EntityPhysics.FALL_OFFSET)], session.state("stone"))
    }

    fun `stone top`() {
        val player = stone().spawn(y = 64.0)
        player.ground()
        assertEquals(player.physics().supportingBlock, BlockPosition(0, 63, 0))
        assertEquals(player.lookups(), List(3) { BlockPosition(0, 63, 0) })
    }

    fun `fence top`() {
        val session = stone()
        session[0, 64, 0] = session.state("oak_fence")
        val player = session.spawn(y = 65.5)
        player.ground()
        assertEquals(player.physics().supportingBlock, BlockPosition(0, 64, 0))
        assertEquals(player.lookups(), List(3) { BlockPosition(0, 64, 0) })
    }

    fun `wall top`() {
        val session = stone()
        session.registries.parent = CreativeTestUtil.vanilla
        session.tag(minecraft("walls"), "cobblestone_wall")
        session[0, 64, 0] = session.state("cobblestone_wall")
        val player = session.spawn(y = 65.5)
        player.physics().onGround = true
        player.physics()::supportingBlock.forceSet(BlockPosition(0, 64, 0))
        assertEquals(player.lookups(), List(3) { BlockPosition(0, 64, 0) })
    }

    fun `no supporting block`() {
        val player = stone().spawn(y = 64.1)
        assertEquals(player.physics().supportingBlock, null)
        assertEquals(player.lookups(), listOf(BlockPosition(0, 64, 0), BlockPosition(0, 63, 0), BlockPosition(0, 63, 0)))
    }

    fun `leash angular friction`() {
        val session = world(null)
        session[0, 63, 0] = session.state("ice")
        val player = session.spawn(y = 64.0)
        player.physics().onGround = true
        assertEquals(player.physics().supportingBlock, null)
        assertEquals(Leash.angularFriction(player), 0.98f * 0.91f)
        assertEquals(Leash.angularFriction(player).toDouble(), 0.8918, 1.0E-4)
        assertEquals(Leash.angularFriction(false, true, 0.98f), 0.8f)
        assertEquals(Leash.angularFriction(false, false, 0.98f), 0.91f)
    }

    private fun LocalPlayerEntity.boost(level: Int) {
        effects += StatusEffectInstance(MovementEffect.JumpBoost, level, 10000.ticks)
    }

    fun `jump power without and with jump boost`() {
        val player = stone().spawn(onGround = true)
        player.ground()
        assertEquals(player.physics().getJumpPower(), 0.41999998688697815)
        player.physics().velocity.put(Vec3d(0.0, -0.0784, 0.0))
        player.physics().addJumpVelocity()
        assertEquals(player.physics().velocity.y, 0.41999998688697815)
        player.boost(0)
        assertEquals(player.physics().getJumpPower(), 0.5199999809265137)
        player.effects -= MovementEffect.JumpBoost
        player.boost(1)
        assertEquals(player.physics().getJumpPower(), 0.6200000047683716)
    }

    fun `jump power on honey`() {
        val session = world(null)
        session.world.fill(BlockPosition(-8, 63, -8), BlockPosition(8, 63, 8), session.state("honey_block"))
        val player = session.spawn(y = 63.9375, onGround = true)
        player.ground()
        assertEquals(player.physics().getJumpPower(), 0.20999999344348907)
        player.boost(0)
        assertEquals(player.physics().getJumpPower(), 0.3100000023841858)
    }

    fun `jump strength 0 does not jump`() {
        val player = stone().spawn(onGround = true)
        player.ground()
        player.addModifier(MinecraftAttributes.HORSE_JUMP_STRENGTH, -1.0, 0)
        assertEquals(player.physics().getJumpPower(), 0.0)
        player.physics().velocity.put(Vec3d(0.0, -0.0784, 0.0))
        player.physics().addJumpVelocity()
        assertEquals(player.physics().velocity.y, -0.0784)
        assertEquals(JumpPhysics.jumpPower(0.0, 1.0f, 0.1f * (0 + 1)).toDouble(), 0.10000000149011612)
        assertEquals(JumpPhysics.JUMP_THRESHOLD.toDouble(), 0.0000099999997473787516)
    }
}
