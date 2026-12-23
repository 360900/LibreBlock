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

package org.libreblock.input.interaction

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.camera.target.TargetHandler
import org.libreblock.camera.target.targets.EntityTarget
import org.libreblock.data.SoundCategories
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.StatusEffectInstance
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.ExperienceOrb
import org.libreblock.data.entities.entities.WindCharge
import org.libreblock.data.entities.entities.boss.enderdragon.EndCrystal
import org.libreblock.data.entities.entities.decoration.ItemFrame
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.entities.entities.projectile.Arrow
import org.libreblock.data.entities.entities.swing.Swing
import org.libreblock.data.entities.entities.swing.SwingTypes
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.effects.mining.MiningEffect
import org.libreblock.data.registries.effects.other.OtherEffect
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.entities.FireImmunity
import org.libreblock.data.registries.entities.damage.DamageType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.input.interaction.InteractionManager.Keys
import org.libreblock.input.interaction.InteractionSpecUtil.action
import org.libreblock.input.interaction.InteractionSpecUtil.bytes
import org.libreblock.input.interaction.InteractionSpecUtil.clientTick
import org.libreblock.input.interaction.InteractionSpecUtil.create
import org.libreblock.input.interaction.InteractionSpecUtil.encode
import org.libreblock.input.interaction.InteractionSpecUtil.entity
import org.libreblock.input.interaction.InteractionSpecUtil.hold
import org.libreblock.input.interaction.InteractionSpecUtil.item
import org.libreblock.input.interaction.InteractionSpecUtil.modify
import org.libreblock.input.interaction.InteractionSpecUtil.press
import org.libreblock.input.interaction.InteractionSpecUtil.spawn
import org.libreblock.input.interaction.InteractionSpecUtil.stone
import org.libreblock.physics.ItemUsing
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.tick.Ticks.Companion.ticks
import org.libreblock.protocol.packets.c2s.play.entity.interact.AttackC2SP
import org.libreblock.protocol.packets.c2s.play.entity.player.PlayerActionC2SP.Actions
import org.libreblock.protocol.packets.c2s.play.entity.player.PunchC2SP
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.Tag
import org.libreblock.tags.TagList
import org.libreblock.tags.TagManager
import org.libreblock.test.testEntryGamemode
import org.libreblock.util.KUtil.startInit
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** combat/interaction, Attack key, Attack strength and Swing: test vectors. */
@Test(groups = ["interaction"])
class AttackIT {

    private fun LocalPlayerEntity.speed(modifier: Float) = modify(MinecraftAttributes.ATTACK_SPEED, modifier.toDouble())

    private fun LocalPlayerEntity.full(): Int {
        for (counter in 0..100) {
            attackCounter = counter
            if (attackStrength(0.0f) == 1.0f) return counter
        }
        return -1
    }

    fun `empty hand strength`() {
        val player = create()
        assertEquals(player.attackDelay, 5.0f)
        val expected = floatArrayOf(0.0f, 0.2f, 0.4f, 0.6f, 0.8f, 1.0f)
        for (counter in 0..5) {
            player.attackCounter = counter
            assertEquals(player.attackStrength(0.0f), expected[counter])
        }
    }

    fun `sword strength`() {
        val player = create()
        player.speed(-2.4f)
        assertEquals(player.attributes[MinecraftAttributes.ATTACK_SPEED], 1.5999999046325684)
        assertEquals(player.attackDelay.toDouble(), 12.500000953674316)
        player.attackCounter = 12
        assertEquals(player.attackStrength(0.0f).toDouble(), 0.95999991893768310546875)
        assertEquals(player.attackStrength(0.5f), 0.99999994f)
        player.attackCounter = 13
        assertEquals(player.attackStrength(0.0f), 1.0f)
    }

    fun `first counter at full strength`() {
        val modifiers = floatArrayOf(-2.8f, -3.0f, -3.1f, -3.4f)
        val expected = intArrayOf(17, 20, 23, 34)
        for ((index, modifier) in modifiers.withIndex()) {
            val player = create()
            player.speed(modifier)
            assertEquals(player.full(), expected[index])
        }
    }

    fun `iron spear needs full charge then stabs`() {
        val player = create()
        player.hold("iron_spear")
        player.speed((1.0f / 0.95f) - 4.0f)
        assertEquals(player.attackDelay, 19.0f)
        player.clientTick()
        player.attackCounter = 18
        player.press(Keys.ATTACK)
        assertEquals(player.clientTick(), emptyList<Any>())

        player.attackCounter = 19
        val piercing = mapOf("sound" to Codecs.IdOr(-1, mapOf("sound_name" to "minecraft:item.spear.attack")))
        player.items.inventory[EquipmentSlots.MAIN_HAND] = ItemStack(item(player.session, "iron_spear"), components = ItemComponents(mapOf(InteractionComponents.PIERCING_WEAPON to piercing)))
        val sounds = ItemUseGapsIT.Sounds().also { player.session.world.audio = it }
        player.press(Keys.ATTACK)
        val packets = player.clientTick()
        val stab = sounds.played.single { it.sound.path == "item.spear.attack" }
        assertEquals(stab.category, SoundCategories.PLAYER)
        assertEquals(packets.size, 1)
        assertEquals(action(packets[0]), action(Actions.STAB, BlockPosition(0, 0, 0), Directions.DOWN, 0))
        assertEquals(player.swing.active!!.type, SwingTypes.STAB)
        assertEquals(player.attackCounter, 1)
    }

    fun `attack range bounds are single precision`() {
        val player = create()
        val range = linkedMapOf("min_reach" to 0.0f, "max_reach" to 2.2f, "min_creative_reach" to 0.0f, "max_creative_reach" to 5.0f, "hitbox_margin" to 0.1f, "mob_factor" to 1.0f)
        player.items.inventory[EquipmentSlots.MAIN_HAND] = ItemStack(item(player.session, "stick"), components = ItemComponents(mapOf(InteractionComponents.ATTACK_RANGE to range)))
        val entity = player.session.entity(AABB(0.0, 65.0, 2.5, 1.0, 66.0, 3.5))
        val eye = player.session.camera.target.eye(player)
        fun inRange(distance: Double) = player.session.camera.interactions.attack.inRange(EntityTarget(Vec3d(eye.x, eye.y, eye.z + distance), distance, Directions.NORTH, entity))
        assertTrue(inRange(2.29999995))
        assertFalse(inRange(2.30000003))
    }

    fun `attack range uses the stack in use`() {
        val player = create()
        fun stack(max: Float) = ItemStack(
            item(player.session, "stick"),
            components = ItemComponents(mapOf(
                InteractionComponents.ATTACK_RANGE to linkedMapOf(
                    "min_reach" to 0.0f, "max_reach" to max, "min_creative_reach" to 0.0f,
                    "max_creative_reach" to 5.0f, "hitbox_margin" to 0.0f, "mob_factor" to 1.0f,
                ),
            )),
        )
        val entity = player.session.entity(AABB(0.0, 65.0, 2.5, 1.0, 66.0, 3.5))
        val eye = player.session.camera.target.eye(player)
        val target = EntityTarget(Vec3d(eye.x, eye.y, eye.z + 3.0), 3.0, Directions.NORTH, entity)
        val attack = player.session.camera.interactions.attack
        player.items.inventory[EquipmentSlots.MAIN_HAND] = stack(1.0f)
        assertFalse(attack.inRange(target))
        player.using = ItemUsing(Hands.MAIN, stack(4.0f), 72000)
        assertTrue(attack.inRange(target))
        player.items.inventory[EquipmentSlots.MAIN_HAND] = stack(4.0f)
        player.using = ItemUsing(Hands.MAIN, stack(1.0f), 72000)
        assertFalse(attack.inRange(target))
        player.testEntryGamemode(Gamemodes.SPECTATOR)
        assertTrue(attack.inRange(target))
    }

    private fun redirectable(session: PlaySession, vararg types: EntityType) {
        val tag = Tag<RegistryItem>(types.toSet())
        session.tags = TagManager(mapOf(MinecraftTagTypes.ENTITY_TYPE to TagList(mapOf(minecraft("redirectable_projectile") to tag))))
    }

    private fun knockback(player: LocalPlayerEntity) {
        player.attributes.getOrCreate(MinecraftAttributes.ATTACK_DAMAGE).base = 1.0
        player.modify(MinecraftAttributes.ATTACK_KNOCKBACK, 1.0)
    }

    fun `non projectile in redirectable tag still accepts attacks`() {
        val player = create(floor = true)
        val session = player.session
        val crystal = session.spawn(EndCrystal, Vec3d(1.0, 64.0, 2.0), 20)
        redirectable(session, crystal.type)
        knockback(player)
        session.camera.interactions.attack.localAttack(crystal)
        assertEquals(crystal.physics.velocity.y, 0.1)
        assertEquals(crystal.physics.velocity.z, 0.5)
    }

    private fun fireAttacks(session: PlaySession, vararg extra: String) {
        val type = DamageType(minecraft("player_attack"), 0.1, "player", "when_caused_by_living_non_player")
        session.registries.damageType.add(5000, type)
        val tags = listOf("is_fire", *extra).associate { minecraft(it) to Tag<RegistryItem>(setOf(type)) }
        session.tags = TagManager(mapOf(minecraft("damage_type") to TagList(tags)))
    }

    private fun <T : Entity> PlaySession.build(factory: EntityFactory<T>, immunity: FireImmunity): T {
        val type = registries.entityType[factory]!!.copy(fireImmunity = immunity)
        return factory.build(this, type, EntityData(this), Vec3d(1.0, 64.0, 2.0), EntityRotation.EMPTY)!!.apply { startInit() }
    }

    fun `invulnerable end crystal refuses attacks`() {
        for (bypass in listOf(false, true)) {
            val player = create(floor = true)
            val session = player.session
            val crystal = session.build(EndCrystal, FireImmunity.IMMUNE)
            if (bypass) fireAttacks(session, "bypasses_invulnerability") else fireAttacks(session)
            knockback(player)
            player.physics.velocity.x = 1.0
            player.attackCounter = 7
            session.camera.interactions.attack.localAttack(crystal)
            assertEquals(player.attackCounter, 0)
            assertEquals(crystal.physics.velocity.y, if (bypass) 0.1 else 0.0)
            assertEquals(player.physics.velocity.x, if (bypass) 0.6 else 1.0)
        }
    }

    fun `refused block attached target resets the attack counter`() {
        val player = create(floor = true)
        val session = player.session
        fun attack(immunity: FireImmunity): Int {
            player.attackCounter = 7
            session.camera.interactions.attack.localAttack(session.build(ItemFrame, immunity))
            return player.attackCounter
        }
        fireAttacks(session)
        assertEquals(attack(FireImmunity.VULNERABLE), 7)
        assertEquals(attack(FireImmunity.IMMUNE), 0)
    }

    fun `an attacked frame keeps its item and itself`() {
        for (gamemode in listOf(Gamemodes.SURVIVAL, Gamemodes.CREATIVE)) {
            val player = create(floor = true)
            player.testEntryGamemode(gamemode)
            val session = player.session
            val frame = session.spawn(ItemFrame, Vec3d(1.0, 64.0, 2.0), 20)
            val stack = ItemStack(item(session, "stone"))
            val index = generateSequence(session.registries) { it.parent }.flatMap { it.entityDataIndexMap.entries }.first { "ITEM_FRAME_ITEM" in it.key.names }.value
            frame.data.set(index, stack)
            fireAttacks(session)
            knockback(player)
            player.attackCounter = 7
            session.camera.interactions.attack.attack(frame)
            assertEquals(frame.item, stack)
            assertEquals(session.world.entities[20], frame)
            assertEquals(frame.physics.velocity.y, 0.0)
        }
    }

    fun `non projectile in redirectable tag is not pickable`() {
        val session = create().session
        val orb = session.spawn(ExperienceOrb, Vec3d(1.0, 64.0, 2.0), 20)
        redirectable(session, orb.type)
        assertFalse(TargetHandler.canPick(orb))
        assertEquals(TargetHandler.pickRadius(orb), 0.0)
    }

    fun `redirectable projectile in no deflect window refuses attacks`() {
        val player = create(floor = true)
        val session = player.session
        val charge = session.spawn(WindCharge, Vec3d(1.0, 64.0, 2.0), 20)
        redirectable(session, charge.type)
        assertFalse(charge.deflect())
        knockback(player)
        player.isSprinting = true
        player.physics.velocity.x = 1.0
        player.attackCounter = 7
        session.camera.interactions.attack.localAttack(charge)
        assertEquals(player.attackCounter, 0)
        assertEquals(charge.physics.velocity.y, 0.0)
        assertEquals(charge.physics.velocity.z, 0.0)
        assertEquals(player.physics.velocity.x, 1.0)
        assertTrue(player.isSprinting)
    }

    fun `redirectable projectile after no deflect window stops attacks`() {
        val player = create(floor = true)
        val session = player.session
        val charge = session.spawn(WindCharge, Vec3d(1.0, 64.0, 2.0), 20)
        redirectable(session, charge.type)
        repeat(5) { charge.tick() }
        assertTrue(charge.deflect())
        knockback(player)
        player.attackCounter = 7
        val x = charge.physics.velocity.x
        val y = charge.physics.velocity.y
        val z = charge.physics.velocity.z
        session.camera.interactions.attack.localAttack(charge)
        assertEquals(player.attackCounter, 0)
        assertEquals(charge.physics.velocity.x, x, 0.0)
        assertEquals(charge.physics.velocity.y, y, 0.0)
        assertEquals(charge.physics.velocity.z, z, 0.0)
    }

    fun `redirectable tag decides projectile picking`() {
        val session = create().session
        val arrow = session.spawn(Arrow, Vec3d(1.0, 64.0, 2.0), 20)
        val charge = session.spawn(WindCharge, Vec3d(3.0, 64.0, 2.0), 21)
        assertFalse(TargetHandler.canPick(arrow))
        assertEquals(TargetHandler.pickRadius(arrow), 0.0)
        assertTrue(TargetHandler.canPick(charge))
        assertEquals(TargetHandler.pickRadius(charge), 1.0)

        redirectable(session, arrow.type)
        assertTrue(TargetHandler.redirectable(arrow))
        assertTrue(TargetHandler.canPick(arrow))
        assertEquals(TargetHandler.pickRadius(arrow), 1.0)
        assertFalse(TargetHandler.redirectable(charge))
        assertFalse(TargetHandler.canPick(charge))
        assertEquals(TargetHandler.pickRadius(charge), 0.0)
    }

    fun `riptide spin uses spin damage`() {
        val player = create(floor = true)
        val session = player.session
        val crystal = session.spawn(EndCrystal, Vec3d(1.0, 64.0, 2.0), 20)
        player.attributes.getOrCreate(MinecraftAttributes.ATTACK_DAMAGE).base = 0.0
        player.modify(MinecraftAttributes.ATTACK_KNOCKBACK, 1.0)
        player.autoSpinAttackTicks = 20
        player.autoSpinAttackDamage = 8.0f
        session.camera.interactions.attack.localAttack(crystal)
        assertEquals(crystal.physics.velocity.y, 0.1)
        assertEquals(crystal.physics.velocity.z, 0.5)
    }

    fun `attack an entity`() {
        val player = create(floor = true)
        val session = player.session
        session.entity(AABB(0.0, 65.0, 2.0, 1.0, 66.0, 2.5), id = 5)
        player.press(Keys.ATTACK)
        val packets = player.clientTick()
        assertEquals(packets.size, 2)
        assertEquals(session.encode(packets[0] as AttackC2SP), bytes(0x01, 0x05))
        assertEquals(session.encode(packets[1] as PunchC2SP), bytes(0x2E))
        assertEquals(player.attackCounter, 1)
        player.clientTick()
        assertEquals(player.attackCounter, 2)
    }

    fun `main hand change resets after the increase`() {
        val player = create(floor = true)
        player.hold("iron_sword")
        player.clientTick()
        player.clientTick()
        assertEquals(player.attackCounter, 1)
        player.hold("iron_pickaxe")
        player.clientTick()
        assertEquals(player.attackCounter, 0)
        assertEquals(player.swapCounter, 0)
    }

    fun `miss timer`() {
        val player = create(floor = true)
        player.press(Keys.ATTACK)
        assertTrue(player.clientTick().single() is PunchC2SP)
        for (tick in 1..9) {
            player.press(Keys.ATTACK)
            assertEquals(player.clientTick(), emptyList<Any>(), "tick $tick")
        }
        player.press(Keys.ATTACK)
        assertTrue(player.clientTick().single() is PunchC2SP)

        player.session.camera.interactions.attackDown = false
        player.clientTick()
        player.press(Keys.ATTACK)
        assertTrue(player.clientTick().single() is PunchC2SP)
    }

    fun `creative miss sets no timer`() {
        val player = create(floor = true)
        player.localGamemode = Gamemodes.CREATIVE
        player.press(Keys.ATTACK)
        assertTrue(player.clientTick().single() is PunchC2SP)
        player.press(Keys.ATTACK)
        assertTrue(player.clientTick().single() is PunchC2SP)
    }

    fun `swing restarts every 4 ticks while breaking`() {
        val player = create(floor = true)
        player.session.world[BlockPosition(0, 65, 2)] = stone(player.session)
        player.press(Keys.ATTACK)
        val starts = ArrayList<Int>()
        val progress = ArrayList<Float>()
        for (tick in 0..9) {
            player.clientTick()
            if (player.swing.ticks == 1) starts += tick
            if (tick < 4) progress += player.swing.value
        }
        assertEquals(starts, listOf(0, 4, 8))
        assertEquals(progress, listOf(0.0f, 1.0f / 6.0f, 2.0f / 6.0f, 3.0f / 6.0f))
        assertEquals(player.swing.active!!.hand, Hands.MAIN)
    }

    fun `restart keeps the progress`() {
        val player = create()
        player.startSwing(Hands.MAIN, SwingTypes.WHACK, 6)
        repeat(4) { player.swing.tick() }
        val progress = player.swing.value
        player.startSwing(Hands.MAIN, SwingTypes.WHACK, 6)
        assertEquals(player.swing.value, progress)
        player.startSwing(Hands.OFF, SwingTypes.WHACK, 6)
        assertEquals(player.swing.value, 0.0f)
    }

    fun `swing duration with effects`() {
        val haste = create()
        haste.effects += StatusEffectInstance(MiningEffect.Haste, 1, 1000.ticks)
        haste.startSwing(Hands.MAIN, SwingTypes.WHACK, 6)
        assertEquals(haste.swing.active!!.adjusted, 4)
        val fatigue = create()
        fatigue.effects += StatusEffectInstance(MiningEffect.MiningFatigue, 0, 1000.ticks)
        fatigue.startSwing(Hands.MAIN, SwingTypes.WHACK, 6)
        assertEquals(fatigue.swing.active!!.adjusted, 8)
        val both = create()
        both.effects += StatusEffectInstance(OtherEffect.ConduitPower, 0, 1000.ticks)
        both.effects += StatusEffectInstance(MiningEffect.MiningFatigue, 2, 1000.ticks)
        both.startSwing(Hands.MAIN, SwingTypes.WHACK, 6)
        assertEquals(both.swing.active!!.adjusted, 5)
    }
}
