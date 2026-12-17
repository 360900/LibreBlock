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

package org.libreblock.data.entities

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.player.Arms
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.entities.entities.player.PlayerEntity.ArmPose
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.physics.spec.MovementSpecUtil.set
import org.libreblock.data.physics.spec.MovementSpecUtil.spawn
import org.libreblock.data.physics.spec.MovementSpecUtil.state
import org.libreblock.data.physics.spec.MovementSpecUtil.tick
import org.libreblock.data.physics.spec.MovementSpecUtil.world
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.items.Item
import org.libreblock.gui.rendering.entities.model.code.HumanoidAnimation
import org.libreblock.gui.rendering.entities.renderer.living.player.PlayerRenderer
import org.libreblock.gui.rendering.models.item.EntityItemOwner
import org.libreblock.physics.ItemUsing
import org.libreblock.protocol.network.session.play.PlaySession
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.*

/** Third-person use poses (rendering/entity-models 25 and 34), the crossbow pull (rendering/items) and the riptide spin (physics/movement 90 to 92, 99). */
@Test(groups = ["entities"])
class UseAnimationsTest {

    private fun stack(name: String, components: Map<String, Any?> = emptyMap()) = ItemStack(object : Item(minecraft(name)) {}, components = ItemComponents(components.mapKeys { minecraft(it.key) }))

    private fun LocalPlayerEntity.use(stack: ItemStack, ticks: Int) {
        equipment[EquipmentSlots.MAIN_HAND] = stack
        using = ItemUsing(Hands.MAIN, stack, 0).apply { tick = ticks }
    }

    private val horn = stack("goat_horn", mapOf("instrument" to mapOf("use_duration" to 7.0f, "range" to 256.0f)))

    fun `goat horn toots while its use duration lasts`() {
        val player = world().spawn()
        player.use(horn, 0)
        assertEquals(player.armPose(Hands.MAIN), ArmPose.TOOT_HORN)
        player.use(horn, 139)
        assertEquals(player.armPose(Hands.MAIN), ArmPose.TOOT_HORN)
        player.use(horn, 140)
        assertEquals(player.armPose(Hands.MAIN), ArmPose.ITEM)
        assertEquals(player.armPose(Hands.OFF), ArmPose.EMPTY)
    }

    fun `use animation selects the pose`() {
        val player = world().spawn()
        player.use(stack("stick", mapOf("consumable" to mapOf("consume_seconds" to 2.0f, "animation" to "toot_horn"))), 5)
        assertEquals(player.armPose(Hands.MAIN), ArmPose.TOOT_HORN)
        player.use(stack("apple", mapOf("consumable" to mapOf("consume_seconds" to 1.6f, "animation" to "eat"))), 5)
        assertEquals(player.armPose(Hands.MAIN), ArmPose.ITEM)
    }

    fun `crossbow charge fraction from the enchanted charge duration`() {
        val player = world().spawn()
        val crossbow = stack("crossbow")
        player.use(crossbow, 10)
        assertEquals(player.armPose(Hands.MAIN), ArmPose.CROSSBOW_CHARGE)
        assertEquals(HumanoidAnimation.crossbowCharge(player), 0.4f)
        player.use(crossbow, 30)
        assertEquals(HumanoidAnimation.crossbowCharge(player), 1.0f)
        player.use(stack("crossbow", mapOf("enchantments" to mapOf("minecraft:quick_charge" to 1))), 10)
        assertEquals(HumanoidAnimation.crossbowCharge(player), 0.5f)
        player.using = null
        assertEquals(HumanoidAnimation.crossbowCharge(player), 0.0f)

        val charged = stack("crossbow", mapOf("charged_projectiles" to listOf(mapOf("item" to 1))))
        player.equipment[EquipmentSlots.MAIN_HAND] = charged
        assertEquals(player.armPose(Hands.MAIN), ArmPose.CROSSBOW_HOLD)
    }

    fun `player model takes the entity's pose for each arm`() {
        val player = world().spawn()
        player.equipment[EquipmentSlots.MAIN_HAND] = stack("crossbow", mapOf("charged_projectiles" to listOf(mapOf("item" to 1))))
        assertEquals(PlayerRenderer.armPose(player, Arms.RIGHT, Arms.RIGHT), HumanoidAnimation.ArmPose.CROSSBOW_HOLD)
        assertEquals(PlayerRenderer.armPose(player, Arms.LEFT, Arms.RIGHT), HumanoidAnimation.ArmPose.EMPTY)
        assertEquals(PlayerRenderer.armPose(player, Arms.LEFT, Arms.LEFT), HumanoidAnimation.ArmPose.CROSSBOW_HOLD)
        player.use(stack("shield", mapOf("blocks_attacks" to emptyMap<String, Any?>())), 5)
        assertEquals(PlayerRenderer.armPose(player, Arms.RIGHT, Arms.RIGHT), HumanoidAnimation.ArmPose.BLOCK)
        player.use(stack("stick", mapOf("consumable" to mapOf("consume_seconds" to 2.0f, "animation" to "brush"))), 5)
        assertEquals(PlayerRenderer.armPose(player, Arms.RIGHT, Arms.RIGHT), HumanoidAnimation.ArmPose.BRUSH)
    }

    fun `use ticks of the item owner follow the entity`() {
        val player = world().spawn()
        player.use(stack("crossbow"), 12)
        val owner = EntityItemOwner(player)
        assertEquals(owner.useDuration, 72000)
        assertEquals(owner.remainingUseTicks, 72000 - 12)
    }

    private fun spinning(session: PlaySession, velocity: Vec3d = Vec3d(0.5, 0.0, 0.0)): LocalPlayerEntity {
        val player = session.spawn(velocity = velocity, onGround = true)
        player.autoSpinAttackTicks = 20
        player.autoSpinAttackDamage = 8.0f
        return player
    }

    fun `local riptide spin is active and counts down after travel`() {
        val player = spinning(world())
        assertTrue(player.isRiptideAttacking)
        player.tick()
        assertEquals(player.autoSpinAttackTicks, 19)
        assertTrue(player.isRiptideAttacking)
        player.autoSpinAttackTicks = 1
        player.tick()
        assertEquals(player.autoSpinAttackTicks, 0)
        assertFalse(player.isRiptideAttacking)
    }

    fun `riptide spin ends on a horizontal collision when nothing is touched`() {
        val session = world()
        session[1, 64, 0] = session.state("stone")
        session[1, 65, 0] = session.state("stone")
        val player = spinning(session)
        player.tick()
        assertTrue(player.physics.horizontalCollision)
        assertEquals(player.autoSpinAttackTicks, 0)
    }

    fun `riptide spin keeps going through a collision while a non-living entity is touched`() {
        val session = world()
        session[1, 64, 0] = session.state("stone")
        session[1, 65, 0] = session.state("stone")
        val item = session.registries.entityType[minecraft("item")]!!.build(session, Vec3d(0.6, 64.0, 0.5), EntityRotation.EMPTY, null, UUID.randomUUID())!!.apply { init() }
        session.world.entities.add(null, item.uuid, item)
        val player = spinning(session)
        player.tick()
        assertTrue(player.physics.horizontalCollision)
        assertEquals(player.autoSpinAttackTicks, 19)
    }

    fun `riptide spin ends on the first living entity touched and bounces back`() {
        val session = world()
        val pig = session.registries.entityType[minecraft("pig")]!!.build(session, Vec3d(1.2, 64.0, 0.5), EntityRotation.EMPTY, null, UUID.randomUUID())!!.apply { init() }
        session.world.entities.add(null, pig.uuid, pig)
        val player = spinning(session)
        player.tick()
        assertEquals(player.autoSpinAttackTicks, 0)
        assertTrue(player.physics.velocity.x < 0.0)
    }

    fun `riptide spin attacks the first living entity touched`() {
        val session = world()
        val pig = session.registries.entityType[minecraft("pig")]!!.build(session, Vec3d(1.2, 64.0, 0.5), EntityRotation.EMPTY, null, UUID.randomUUID())!!.apply { init() }
        session.world.entities.add(null, pig.uuid, pig)
        val player = spinning(session)
        player.attackCounter = 7
        player.tick()
        assertEquals(player.autoSpinAttackTicks, 0)
        assertEquals(player.attackCounter, 0)
    }

    private fun releasedRiptide(session: PlaySession, player: LocalPlayerEntity) {
        player.physics().submersion.heights[session.registries.fluid.water!!] = 1.0
        val trident = stack("trident", mapOf("enchantments" to mapOf("minecraft:riptide" to 3)))
        player.items.inventory[EquipmentSlots.MAIN_HAND] = trident
        player.using = ItemUsing(Hands.MAIN, trident, 72000 - 10)
        session.camera.interactions.use.predictions.release()
    }

    fun `riptide release lifts the player`() {
        val session = world()
        val player = session.spawn(onGround = true)
        releasedRiptide(session, player)
        assertEquals(player.autoSpinAttackTicks, 20)
        assertEquals(player.autoSpinAttackDamage, 8.0f)
        assertEquals(player.physics.position.y, 64.0 + 1.1999999f.toDouble(), 1.0E-6)
        assertEquals(player.physics.velocity.z, 3.0, 1.0E-4)
        assertFalse(player.physics.verticalCollision)
    }

    fun `riptide release lift is stopped by a ceiling`() {
        val session = world()
        session[0, 66, 0] = session.state("stone")
        val player = session.spawn(onGround = true)
        releasedRiptide(session, player)
        assertEquals(player.physics.position.y, 64.2, 1.0E-5)
        assertTrue(player.physics.verticalCollision)
        assertFalse(player.physics.onGround)
        assertEquals(player.physics.velocity.z, 3.0, 1.0E-4)
    }
}
