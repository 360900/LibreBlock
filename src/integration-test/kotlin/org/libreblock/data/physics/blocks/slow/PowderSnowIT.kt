/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.physics.blocks.slow

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.physics.PhysicsTestUtil.assertGround
import org.libreblock.data.physics.PhysicsTestUtil.assertPosition
import org.libreblock.data.physics.PhysicsTestUtil.assertVelocity
import org.libreblock.data.physics.PhysicsTestUtil.createPlayer
import org.libreblock.data.physics.PhysicsTestUtil.runTicks
import org.libreblock.data.registries.blocks.MinecraftBlocks
import org.libreblock.data.registries.blocks.shapes.collision.context.EntityCollisionContext
import org.libreblock.data.registries.blocks.types.pixlyzer.snow.PowderSnowBlock
import org.libreblock.data.registries.effects.attributes.AttributeOperations
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.effects.attributes.container.AttributeModifier
import org.libreblock.data.registries.effects.attributes.integrated.IntegratedAttributeModifiers
import org.libreblock.data.registries.item.items.armor.materials.LeatherArmor
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.registries.shapes.shape.Shape
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.input.camera.PlayerMovementInput
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.test.IT
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.SkipException
import org.testng.annotations.Test

@Test(groups = ["physics"], dependsOnGroups = ["block"])
class PowderSnowIT : SlowMovementIT() {

    @Test(priority = -1)
    fun getPowderSnow() {
        this.block = IT.REGISTRIES.block[MinecraftBlocks.POWDER_SNOW]?.states?.default ?: throw SkipException("Can not find powder snow!")
    }

    private fun LocalPlayerEntity.setFrozenTicks(ticks: Int) {
        this.data[Entity.TICKS_FROZEN_DATA] = ticks
        val container = attributes.getOrCreate(MinecraftAttributes.MOVEMENT_SPEED)
        container -= IntegratedAttributeModifiers.POWDER_SNOW_SLOW
        if (ticks > 0) {
            val scale = minOf(ticks, 140) / 140.0f
            container += AttributeModifier(null, IntegratedAttributeModifiers.POWDER_SNOW_SLOW, (scale * -0.05f).toDouble(), AttributeOperations.ADD)
        }
    }

    private fun LocalPlayerEntity.addLeatherBoots() {
        equipment[EquipmentSlots.FEET] = ItemStack(IT.REGISTRIES.item[LeatherArmor.LeatherBoots]!!)
    }

    fun powderSnowLanding() {
        val player = landing()

        player.assertPosition(5.0, 9.870046447769717, 5.0)
        player.assertVelocity(0.0, -0.1552320045166016, 0.0)
        player.assertGround(false)
    }

    fun powderSnowLandingLeather() {
        val player = createPlayer(createSession(3))
        player.addLeatherBoots()
        landing(player)

        player.assertPosition(5.0, 11.0, 5.0)
        player.assertVelocity(0.0, -0.0784000015258789, 0.0)
        player.assertGround()
    }

    fun powderSnowDescendingLeather() {
        val player = createPlayer(createSession(3))
        player.addLeatherBoots()
        landing(player)
        player.input = PlayerMovementInput(sneak = true)
        player.runTicks(5)

        player.assertPosition(5.0, 10.335951984832766, 5.0)
        player.assertVelocity(0.0, -0.0784000015258789, 0.0)
        player.assertGround(false)
    }

    fun powderSnowFalling() {
        val player = falling()

        player.assertPosition(5.0, 9.904751976440435, 5.0)
        player.assertVelocity(0.0, -0.1552320045166016, 0.0)
        player.assertGround(false)
    }

    fun powderSnowFallingLeather() {
        val player = createPlayer(createSession(3))
        player.addLeatherBoots()
        falling(player)

        player.assertPosition(5.0, 11.0, 5.0)
        player.assertVelocity(0.0, -0.0784000015258789, 0.0)
        player.assertGround()
    }

    fun powderSnowLongFalling() {
        val player = createPlayer(createSession(2))
        player.forceTeleport(Vec3d(5.0, 15.0, 5.0))
        player.session.world[BlockPosition(5, 10, 5)] = block
        player.runTicks(20)

        player.assertPosition(5.0, 9.883151954124456, 5.0)
        player.assertVelocity(0.0, -0.0784000015258789, 0.0)
        player.assertGround(false)
    }

    private fun LocalPlayerEntity.snowCollision(position: BlockPosition): Shape? {
        val state = block!!
        return (state.block as PowderSnowBlock).getCollisionShape(session, EntityCollisionContext.of(this), position, state)
    }

    fun powderSnowPlayerCollision() {
        val position = BlockPosition(5, 10, 5)
        val player = createPlayer(createSession(3))
        player.session.world[position] = block
        player.forceTeleport(Vec3d(5.5, 11.0, 5.5))
        assertNull(player.snowCollision(position))

        player.addLeatherBoots()
        assertEquals(player.snowCollision(position), Shape.FULL)

        player.input = PlayerMovementInput(sneak = true)
        assertNull(player.snowCollision(position))
        val box = AABB(5.25, 10.25, 5.25, 5.75, 10.75, 5.75)
        assertTrue((block!!.block as PowderSnowBlock).isInside(player, position, block!!, box))
    }

    fun powderSnowFallingPlayerCollision() {
        val position = BlockPosition(5, 10, 5)
        val player = createPlayer(createSession(3))
        player.session.world[position] = block
        player.forceTeleport(Vec3d(5.5, 12.0, 5.5))
        player.physics.fallDistance = 3.0f

        assertEquals(player.snowCollision(position), AABB(0.0, 0.0, 0.0, 1.0, 0.9f.toDouble(), 1.0))
    }

    fun powderSnowFallingForwardsMovement() {
        val player = fallingForwardsMovement()

        player.assertPosition(5.0, 9.904751976440435, 5.2307760810686075)
        player.assertVelocity(0.0, -0.1552320045166016, 0.017836000462502232)
    }

    fun powderSnowFallingForwardsMovement2() {
        val player = createPlayer(createSession(3))
        player.setFrozenTicks(20)
        super.fallingForwardsMovement(player)

        player.assertPosition(5.0, 9.904751976440435, 5.2307760810686075)
        player.assertVelocity(0.0, -0.1552320045166016, 0.017836000462502232)
    }

    fun powderSnowForwardsMovement1() {
        val player = forwardsMovement()

        player.assertPosition(5.0, 10.0, 5.758892404971276)
        player.assertVelocity(0.0, -0.0784000015258789, 0.0)
        player.assertGround()
    }

    fun powderSnowForwardsMovement2() {
        val player = createPlayer(createSession(3))
        player.setFrozenTicks(20)
        forwardsMovement(player)

        player.assertPosition(5.0, 10.0, 5.708492408329568)
        player.assertVelocity(0.0, -0.0784000015258789, 0.0)
        player.assertGround()
    }

    fun powderSnowForwardsMovement3() {
        val player = createPlayer(createSession(3))
        player.setFrozenTicks(50)
        forwardsMovement(player)

        player.assertPosition(5.0, 10.0, 5.632892413367016)
        player.assertVelocity(0.0, -0.0784000015258789, 0.0)
        player.assertGround()
    }

    fun powderSnowForwardsMovement4() {
        val player = createPlayer(createSession(3))
        player.setFrozenTicks(100)
        forwardsMovement(player)

        player.assertPosition(5.0, 10.0, 5.506892369191454)
        player.assertVelocity(0.0, -0.0784000015258789, 0.0)
        player.assertGround()
    }

    fun powderSnowForwardsMovement5() {
        val player = createPlayer(createSession(3))
        player.setFrozenTicks(1000)
        forwardsMovement(player)

        player.assertPosition(5.0, 10.0, 5.406092402193699)
        player.assertVelocity(0.0, -0.0784000015258789, 0.0)
        player.assertGround()
    }

    fun powderSnowForwardsMovement6() {
        val player = createPlayer(createSession(3))
        player.setFrozenTicks(1000000)
        forwardsMovement(player)

        player.assertPosition(5.0, 10.0, 5.406092402193699)
        player.assertVelocity(0.0, -0.0784000015258789, 0.0)
        player.assertGround()
    }

    fun powderSnowSidewaysMovement1() {
        val player = super.sidewaysMovement1()

        player.assertPosition(5.2307760810686075, 9.904751976440435, 5.0)
        player.assertVelocity(0.017836000462502232, -0.1552320045166016, 0.0)
    }

    fun powderSnowSidewaysMovement2() {
        val player = super.sidewaysMovement2()

        player.assertPosition(4.166712796975605, 7.653729617588597, 5.0)
        player.assertVelocity(-0.1210041730153868, -0.7170746714356033, 0.0)
    }

    fun powderSnowCombinedMovement() {
        val player = super.combinedMovement()

        player.assertPosition(4.398752030221934, 7.653729617588597, 5.601247969778066)
        player.assertVelocity(-0.08730904914430217, -0.7170746714356033, 0.08730904914430217)
    }

    fun powderSnowStanding() {
        val player = super.standing()

        player.assertPosition(5.0, 10.0, 5.0)
        player.assertVelocity(0.0, -0.0784000015258789, 0.0)
        player.assertGround()
    }

    fun powderSnowStandingJump1() {
        val player = super.standingJump1()

        player.assertPosition(5.0, 10.629999980330467, 5.0)
        player.assertVelocity(0.0, -0.0784000015258789, 0.0)
        player.assertGround(false)
    }

    fun powderSnowStandingJump2() {
        val player = super.standingJump2()

        player.assertPosition(5.0, 10.394799975752832, 5.0)
        player.assertVelocity(0.0, -0.0784000015258789, 0.0)
        player.assertGround(false)
    }

    fun powderSnowUpperBodyClimb() {
        fun climb(boots: Boolean): LocalPlayerEntity {
            val player = createPlayer(createSession(3))
            if (boots) player.addLeatherBoots()
            player.forceTeleport(Vec3d(5.5, 10.0, 5.5))
            player.session.world[BlockPosition(5, 11, 5)] = block
            player.input = PlayerMovementInput(jump = true)
            player.runTicks(2)
            return player
        }
        climb(true).assertVelocity(0.0, 0.11760000228881837, 0.0)
        assertTrue(climb(false).physics.velocity.y < 0.0)
    }

    fun powderSnowUnfreeze() {
        val player = createPlayer(createSession(3))
        player.forceTeleport(Vec3d(5.0, 10.0, 5.0))
        player.session.world[BlockPosition(5, 10, 5)] = block
        player.session.world[BlockPosition(5, 9, 5)] = IT.BLOCK_1
        player.session.world[BlockPosition(5, 10, 6)] = block
        player.session.world[BlockPosition(5, 9, 6)] = IT.BLOCK_1

        player.runTicks(5)
        player.input = PlayerMovementInput(forward = true)
        player.runTicks(5)
        player.setFrozenTicks(90)
        player.runTicks(5)
        player.setFrozenTicks(0)
        player.runTicks(5)

        player.assertPosition(5.0, 10.0, 6.181250019861122)
        player.assertVelocity(0.0, -0.0784000015258789, 0.0)
        player.assertGround()
    }

    fun powderSnowDoesNotComputeSlowness() {
        val player = createPlayer(createSession(3))
        player.forceTeleport(Vec3d(5.0, 10.0, 5.0))
        player.session.world[BlockPosition(5, 10, 5)] = block
        player.session.world[BlockPosition(5, 9, 5)] = IT.BLOCK_1
        player.data[Entity.TICKS_FROZEN_DATA] = 140
        player.runTicks(2)

        val container = player.attributes.getOrCreate(MinecraftAttributes.MOVEMENT_SPEED)
        assertFalse(IntegratedAttributeModifiers.POWDER_SNOW_SLOW in container)
        assertEquals(player.attributes[MinecraftAttributes.MOVEMENT_SPEED], 0.1, 1.0E-6)
    }

    fun powderSnowKeepsSyncedSlowness() {
        val player = createPlayer(createSession(3))
        player.forceTeleport(Vec3d(5.0, 10.0, 5.0))
        player.session.world[BlockPosition(5, 10, 5)] = block
        player.session.world[BlockPosition(5, 9, 5)] = IT.BLOCK_1
        player.data[Entity.TICKS_FROZEN_DATA] = 140
        val synced = AttributeModifier(null, IntegratedAttributeModifiers.POWDER_SNOW_SLOW, -0.025, AttributeOperations.ADD)
        val container = player.attributes.getOrCreate(MinecraftAttributes.MOVEMENT_SPEED)
        container += synced
        player.runTicks(2)

        assertEquals(container.firstOrNull { it.id == IntegratedAttributeModifiers.POWDER_SNOW_SLOW }, synced)
    }
}
