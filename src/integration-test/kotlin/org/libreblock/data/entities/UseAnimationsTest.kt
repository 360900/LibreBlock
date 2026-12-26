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

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.animal.Pig
import org.libreblock.data.entities.entities.player.Arms
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.entities.entities.player.Avatar.ArmPose
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.entities.entities.swing.SwingTypes
import org.libreblock.data.physics.spec.MovementSpecUtil.set
import org.libreblock.data.physics.spec.MovementSpecUtil.spawn
import org.libreblock.data.physics.spec.MovementSpecUtil.state
import org.libreblock.data.physics.spec.MovementSpecUtil.tick
import org.libreblock.data.physics.spec.MovementSpecUtil.world
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.items.Item
import org.libreblock.gui.rendering.camera.arm.HandTransforms
import org.libreblock.gui.rendering.camera.arm.UseAnimations
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.create
import org.libreblock.gui.rendering.entities.feature.item.ItemFeature
import org.libreblock.gui.rendering.entities.model.code.HumanoidAnimation
import org.libreblock.gui.rendering.entities.model.code.LivingRenderState
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import org.libreblock.gui.rendering.entities.model.code.SpearAnimation
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.HeldItems
import org.libreblock.gui.rendering.entities.renderer.living.player.AvatarRenderer
import org.libreblock.gui.rendering.entities.renderer.living.player.PlayerMeshes
import org.libreblock.gui.rendering.models.item.EntityItemOwner
import org.libreblock.physics.ItemUsing
import org.libreblock.protocol.network.session.play.PlaySession
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.*

/** Third-person use poses, the crossbow pull and the riptide spin. */
@Test(groups = ["entities"])
class UseAnimationsTest {

    private fun stack(name: String, components: Map<String, Any?> = emptyMap()) = ItemStack(object : Item(minecraft(name)) {}, components = ItemComponents(components.mapKeys { minecraft(it.key) }))

    private fun LocalPlayerEntity.use(stack: ItemStack, ticks: Int) {
        equipment[EquipmentSlots.MAIN_HAND] = stack
        using = ItemUsing(Hands.MAIN, stack, UseAnimations.of(stack, session.registries).second - ticks).apply { tick = ticks }
    }

    private val horn = stack("goat_horn", mapOf("instrument" to mapOf("use_duration" to 7.0f, "range" to 256.0f)))
    private val kineticSpear = stack("wooden_spear", mapOf("kinetic_weapon" to mapOf("delay_ticks" to 10, "forward_movement" to 2.0f)))

    private fun assertMatrix(expected: MMat4f, actual: MMat4f) {
        for (row in 0 until 4) for (column in 0 until 4) assertEquals(expected.unsafe[row, column], actual.unsafe[row, column], 1.0E-5f, "[$row,$column]")
    }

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
        assertEquals(HumanoidAnimation.crossbowCharge(player, 0.5f), 0.42f, 1.0E-6f)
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

    fun `a crossbow without charge time is drawn as at the end of the charge`() {
        val player = world().spawn()
        for (level in 5..6) for (ticks in intArrayOf(0, 1, 30)) {
            player.use(stack("crossbow", mapOf("enchantments" to mapOf("minecraft:quick_charge" to level))), ticks)
            assertEquals(HumanoidAnimation.crossbowCharge(player), 1.0f)
        }
        fun matrix(time: Float, ticks: Int) = MMat4f().apply { HandTransforms.crossbowCharge(this, 1.0f, time, ticks) }.unsafe
        assertEquals(matrix(0.0f, 0), matrix(0.0f, -1).also { assertFalse("NaN" in it.toString()) })
        assertFalse("NaN" in matrix(0.0f, 0).toString())
    }

    fun `player model takes the entity's pose for each arm`() {
        val player = world().spawn()
        player.equipment[EquipmentSlots.MAIN_HAND] = stack("crossbow", mapOf("charged_projectiles" to listOf(mapOf("item" to 1))))
        assertEquals(AvatarRenderer.armPose(player, Arms.RIGHT, Arms.RIGHT), HumanoidAnimation.ArmPose.CROSSBOW_HOLD)
        assertEquals(AvatarRenderer.armPose(player, Arms.LEFT, Arms.RIGHT), HumanoidAnimation.ArmPose.EMPTY)
        assertEquals(AvatarRenderer.armPose(player, Arms.LEFT, Arms.LEFT), HumanoidAnimation.ArmPose.CROSSBOW_HOLD)
        player.use(stack("shield", mapOf("blocks_attacks" to emptyMap<String, Any?>())), 5)
        assertEquals(AvatarRenderer.armPose(player, Arms.RIGHT, Arms.RIGHT), HumanoidAnimation.ArmPose.BLOCK)
        player.use(stack("stick", mapOf("consumable" to mapOf("consume_seconds" to 2.0f, "animation" to "brush"))), 5)
        assertEquals(AvatarRenderer.armPose(player, Arms.RIGHT, Arms.RIGHT), HumanoidAnimation.ArmPose.BRUSH)
    }

    fun `third person spear use pose follows the used ticks`() {
        val player = world().spawn()
        player.use(kineticSpear, 5)
        val state = LivingRenderState().apply { extract(player, 0.0f, 0.0f, 0.0f, false) }
        val pose = ModelPose(PlayerMeshes.WIDE).apply { reset() }
        HumanoidAnimation.setup(pose, state, HumanoidAnimation.Input(rightArm = HumanoidAnimation.ArmPose.SPEAR, using = Arms.RIGHT))

        val expected = ModelPose(PlayerMeshes.WIDE).apply {
            reset()
            SpearAnimation.arm(this["right_arm"], 1.0f, 0.0f, 0.0f, false, SpearAnimation.Use(SpearAnimation.Kinetic(10.0f, forward = 2.0f), 5.0f))
            HumanoidAnimation.bob(this, Arms.RIGHT, 0.0f)
        }
        val actual = pose["right_arm"]
        val wanted = expected["right_arm"]
        assertEquals(actual.pitch, wanted.pitch, 1.0E-5f)
        assertEquals(actual.yaw, wanted.yaw, 1.0E-5f)
        assertEquals(actual.roll, wanted.roll, 1.0E-5f)
    }

    fun `spear rule selects spear only for the using hand with kinetic data`() {
        val player = world().spawn()
        val offSpear = stack("wooden_spear", mapOf("kinetic_weapon" to mapOf("delay_ticks" to 10)))
        player.equipment[EquipmentSlots.MAIN_HAND] = kineticSpear
        player.equipment[EquipmentSlots.OFF_HAND] = offSpear
        player.using = ItemUsing(Hands.MAIN, kineticSpear, 0).apply { tick = 72000 }
        assertEquals(player.armPose(Hands.MAIN), ArmPose.SPEAR)
        assertEquals(player.armPose(Hands.OFF), ArmPose.ITEM)
    }

    fun `third person stab swing uses the spear attack instead of a whack`() {
        val player = world().spawn()
        player.startSwing(Hands.MAIN, SwingTypes.STAB, 10)
        repeat(3) { player.swing.tick() }
        val state = LivingRenderState().apply { extract(player, 1.0f, 0.0f, 0.0f, false) }
        assertEquals(state.swingType, SwingTypes.STAB)
        assertEquals(state.swing, 0.2f, 1.0E-6f)
        val pose = ModelPose(PlayerMeshes.WIDE).apply { reset() }
        HumanoidAnimation.setup(pose, state, HumanoidAnimation.Input(rightArm = HumanoidAnimation.ArmPose.ITEM), bob = false)
        assertEquals(pose["right_arm"].pitch, -kotlin.math.PI.toFloat() / 10.0f - kotlin.math.PI.toFloat() / 6.0f, 1.0E-5f)
        assertEquals(pose["right_arm"].yaw, 0.0f, 1.0E-5f)
        assertEquals(pose["left_arm"].pitch, 0.0f, 1.0E-5f)
    }

    fun `third person none swing applies no swing pose`() {
        val player = world().spawn()
        val still = ModelPose(PlayerMeshes.WIDE).apply { reset() }
        HumanoidAnimation.setup(still, LivingRenderState().apply { extract(player, 1.0f, 0.0f, 0.0f, false) }, HumanoidAnimation.Input(), bob = false)
        player.startSwing(Hands.MAIN, SwingTypes.NONE, 10)
        repeat(3) { player.swing.tick() }
        val state = LivingRenderState().apply { extract(player, 1.0f, 0.0f, 0.0f, false) }
        assertEquals(state.swing, 0.2f, 1.0E-6f)
        val pose = ModelPose(PlayerMeshes.WIDE).apply { reset() }
        HumanoidAnimation.setup(pose, state, HumanoidAnimation.Input(), bob = false)
        for (part in listOf("body", "right_arm", "left_arm")) {
            assertEquals(pose[part].yaw, still[part].yaw, 0.0f, part)
            assertEquals(pose[part].pitch, still[part].pitch, 0.0f, part)
            assertEquals(pose[part].x, still[part].x, 0.0f, part)
        }
    }

    fun `third person spear use pose transforms the held item`() {
        val renderer = EntityRendererTestUtil.create().create(Pig)
        val layer = HeldItems.Layer(renderer)
        val player = world().spawn()
        player.equipment[EquipmentSlots.MAIN_HAND] = kineticSpear
        player.use(kineticSpear, 5)
        val state = LivingRenderState().apply { extract(player, 0.0f, 0.0f, 0.0f, false) }
        val pose = ModelPose(PlayerMeshes.WIDE).apply { reset() }
        layer.submit(player, state, MMat4f()) { matrix, arm -> HeldItems.humanoid(matrix, pose, arm) }

        val feature = HeldItems.Layer::class.java.getDeclaredField("right").apply { isAccessible = true }.get(layer) as ItemFeature
        val expected = HeldItems.matrix(MMat4f(), Arms.RIGHT, false) { matrix, arm -> HeldItems.humanoid(matrix, pose, arm) }.apply {
            SpearAnimation.useItem(this, SpearAnimation.Kinetic(10.0f, forward = 2.0f), 5.0f, 1.0f, 0.0f, 0.0f)
        }
        assertMatrix(expected, feature.transform!!)
    }

    fun `third person spear item pose skips the non using hand`() {
        val renderer = EntityRendererTestUtil.create().create(Pig)
        val layer = HeldItems.Layer(renderer)
        val player = world().spawn()
        val offSpear = stack("wooden_spear", mapOf("kinetic_weapon" to mapOf("delay_ticks" to 20, "forward_movement" to 1.0f)))
        player.equipment[EquipmentSlots.OFF_HAND] = offSpear
        player.use(kineticSpear, 5)
        val state = LivingRenderState().apply { extract(player, 0.0f, 0.0f, 0.0f, false) }
        assertEquals(state.usingArm, Arms.RIGHT)
        val pose = ModelPose(PlayerMeshes.WIDE).apply { reset() }
        layer.submit(player, state, MMat4f()) { matrix, arm -> HeldItems.humanoid(matrix, pose, arm) }

        val left = HeldItems.Layer::class.java.getDeclaredField("left").apply { isAccessible = true }.get(layer) as ItemFeature
        val resting = HeldItems.matrix(MMat4f(), Arms.LEFT, false) { matrix, arm -> HeldItems.humanoid(matrix, pose, arm) }
        assertMatrix(resting, left.transform!!)

        player.using = null
        state.extract(player, 0.0f, 0.0f, 0.0f, false)
        layer.submit(player, state, MMat4f()) { matrix, arm -> HeldItems.humanoid(matrix, pose, arm) }
        assertMatrix(resting, left.transform!!)
    }

    fun `an equal stack from the server stays the used stack by identity`() {
        val renderer = EntityRendererTestUtil.create().create(Pig)
        val layer = HeldItems.Layer(renderer)
        val player = world().spawn()
        val pose = ModelPose(PlayerMeshes.WIDE).apply { reset() }
        val state = LivingRenderState()
        val item = stack("trident").item
        for (stack in listOf(ItemStack(item), ItemStack(item))) {
            player.equipment[EquipmentSlots.MAIN_HAND] = stack
            state.extract(player, 0.0f, 0.0f, 0.0f, false)
            layer.submit(player, state, MMat4f()) { matrix, arm -> HeldItems.humanoid(matrix, pose, arm) }
        }

        val feature = HeldItems.Layer::class.java.getDeclaredField("right").apply { isAccessible = true }.get(layer) as ItemFeature
        assertSame(feature.stack, player.equipment[EquipmentSlots.MAIN_HAND])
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
