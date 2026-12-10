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

package org.libreblock.data.physics.enchantments

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.physics.PhysicsTestUtil.assertGround
import org.libreblock.data.physics.PhysicsTestUtil.assertPosition
import org.libreblock.data.physics.PhysicsTestUtil.assertVelocity
import org.libreblock.data.physics.PhysicsTestUtil.addModifier
import org.libreblock.data.physics.PhysicsTestUtil.createPlayer
import org.libreblock.data.physics.PhysicsTestUtil.runTicks
import org.libreblock.data.registries.effects.attributes.AttributeOperations
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.enchantment.armor.MovementEnchantment
import org.libreblock.data.registries.item.items.armor.materials.IronArmor
import org.libreblock.data.world.WorldTestUtil.fill
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.input.camera.PlayerMovementInput
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.test.IT
import org.testng.annotations.Test

@Test(groups = ["physics"], dependsOnGroups = ["block"])
class SwiftSneakTest {
    private val session by lazy {
        val session = createSession(5)
        session.world.fill(BlockPosition(-20, 0, -20), BlockPosition(20, 0, 20), IT.BLOCK_1)

        return@lazy session
    }

    private fun LocalPlayerEntity.applySwiftSneak(level: Int, slot: EquipmentSlots = EquipmentSlots.LEGS) {
        val boots = ItemStack(IT.REGISTRIES.item[IronArmor.IronLeggings]!!)
            .with(MovementEnchantment.SwiftSneak, level)

        this.equipment[slot] = boots
        if (slot == EquipmentSlots.LEGS) addModifier(MinecraftAttributes.SNEAKING_SPEED, 0.15 * level, 0, AttributeOperations.ADD)
    }

    fun wrongItem() {
        val player = createPlayer(session)
        player.forceTeleport(Vec3d(6.0, 1.0, 6.0))
        player.input = PlayerMovementInput(forward = true, sneak = true)
        player.applySwiftSneak(1, EquipmentSlots.HEAD)

        player.runTicks(20)

        player.assertPosition(6.0, 1.0, 7.178611658118211)
        player.assertVelocity(0.0, -0.0784000015258789, 0.035357466169115136)
        player.assertGround(true)
    }

    fun swiftSneak1() {
        val player = createPlayer(session)
        player.forceTeleport(Vec3d(6.0, 1.0, 6.0))
        player.input = PlayerMovementInput(forward = true, sneak = true)
        player.applySwiftSneak(1)

        player.runTicks(20)

        player.assertPosition(6.0, 1.0, 7.731324305490879)
        player.assertVelocity(0.0, -0.0784000015258789, 0.05303604115485036)
        player.assertGround(true)
    }

    fun swiftSneak2() {
        val player = createPlayer(session)
        player.forceTeleport(Vec3d(6.0, 1.0, 6.0))
        player.input = PlayerMovementInput(forward = true, sneak = true)
        player.applySwiftSneak(2)

        player.runTicks(20)

        player.assertPosition(6.0, 1.0, 8.28403740108465)
        player.assertVelocity(0.0, -0.0784000015258789, 0.07071463047698698)
        player.assertGround(true)
    }

    fun swiftSneak3() {
        val player = createPlayer(session)
        player.forceTeleport(Vec3d(6.0, 1.0, 6.0))
        player.input = PlayerMovementInput(forward = true, sneak = true)
        player.applySwiftSneak(3)

        player.runTicks(15)

        player.assertPosition(6.0, 1.0, 8.027325761775082)
        player.assertVelocity(0.0, -0.0784000015258789, 0.08837176765456681)
        player.assertGround(true)
    }

    fun swiftSneak10() {
        val player = createPlayer(session)
        player.forceTeleport(Vec3d(6.0, 1.0, 6.0))
        player.input = PlayerMovementInput(forward = true, sneak = true)
        player.applySwiftSneak(10)

        player.runTicks(15)

        player.assertPosition(6.0, 1.0, 8.678710056395438)
        player.assertVelocity(0.0, -0.0784000015258789, 0.11782694995063417)
        player.assertGround(true)
    }

    fun swiftSneak100() {
        val player = createPlayer(session)
        player.forceTeleport(Vec3d(6.0, 1.0, 6.0))
        player.input = PlayerMovementInput(forward = true, sneak = true)
        player.applySwiftSneak(10)

        player.runTicks(15)

        player.assertPosition(6.0, 1.0, 8.678710056395438)
        player.assertVelocity(0.0, -0.0784000015258789, 0.11782694995063417)
        player.assertGround(true)
    }
}
