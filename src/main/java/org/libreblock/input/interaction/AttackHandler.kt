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

import org.libreblock.camera.target.TargetHandler
import org.libreblock.camera.target.targets.BlockTarget
import org.libreblock.camera.target.targets.EntityTarget
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.InteractionEntity
import org.libreblock.data.entities.entities.decoration.armorstand.ArmorStand
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.projectile.Projectile
import org.libreblock.data.entities.entities.projectile.ProjectileMotion
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.behavior.PerItemPredictions
import org.libreblock.input.interaction.InteractionUtil.canInteract
import org.libreblock.input.interaction.InteractionUtil.enabled
import org.libreblock.input.interaction.breaking.BreakHandler
import org.libreblock.protocol.packets.c2s.play.entity.SpectatorActionC2SP
import org.libreblock.protocol.packets.c2s.play.entity.interact.AttackC2SP
import org.libreblock.protocol.packets.c2s.play.entity.player.PlayerActionC2SP
import org.libreblock.util.math.SineTable
import kotlin.math.sqrt

/** The attack key (combat/interaction, Attack key). */
class AttackHandler(
    private val interactions: InteractionManager,
) {
    private val session = interactions.session
    private val player get() = session.player

    /** Statement 23, returns the instant flag. */
    fun start(): Boolean {
        if (interactions.missTime > 0) return false
        val target = interactions.camera.target.result
        if (target == null) {
            if (player.gamemode != Gamemodes.CREATIVE) interactions.missTime = MISS_TIME
            return false
        }
        if (!player.canInteract()) return false
        if (player.gamemode == Gamemodes.SPECTATOR) {
            session.connection.send(SpectatorActionC2SP((target as? EntityTarget)?.entity?.id))
            return true
        }
        val stack = player.items.inventory[EquipmentSlots.MAIN_HAND]
        if (!session.enabled(stack)) return false
        val charge = InteractionComponents[stack, InteractionComponents.MINIMUM_ATTACK_CHARGE] as Float?
        if (charge != null && charge > 0.0f && player.attackCounter / player.attackDelay < charge) return false
        if (InteractionComponents.has(stack, InteractionComponents.PIERCING_WEAPON)) {
            stab()
            return true
        }
        var instant = false
        when {
            target is EntityTarget -> if (inRange(target)) attack(target.entity)
            target is BlockTarget && !BreakHandler.isAir(session.world[target.blockPosition]) -> {
                interactions.breaking.start(target.blockPosition, target.direction)
                instant = BreakHandler.isAir(session.world[target.blockPosition])
            }

            else -> {
                if (player.gamemode != Gamemodes.CREATIVE) interactions.missTime = MISS_TIME
                player.resetAttackStrength()
            }
        }
        interactions.swing(Hands.MAIN, InteractionComponents.ATTACK_ANIMATION, stack)
        interactions.punch()
        return instant
    }

    fun inRange(target: EntityTarget): Boolean {
        val stack = interactions.camera.target.activeStack() ?: return true
        val range = InteractionComponents.map(stack, InteractionComponents.ATTACK_RANGE) ?: return true
        val (min, max) = interactions.camera.target.reach(player, range)
        val margin = range["hitbox_margin"] as Float
        val distance = sqrt(TargetHandler.distance2(interactions.camera.target.eye(player), target.position))
        return distance >= (min.toFloat() - margin).toDouble() && distance <= (max.toFloat() + margin).toDouble()
    }

    /** Statement 24. */
    fun continueAttack(held: Boolean) {
        val piercing = InteractionComponents.has(player.items.inventory[EquipmentSlots.MAIN_HAND], InteractionComponents.PIERCING_WEAPON)
        if (!held) {
            interactions.missTime = 0
            if (player.using == null && !piercing) interactions.breaking.stop()
            return
        }
        if (interactions.missTime > 0 || player.using != null || piercing) return
        when (val target = interactions.camera.target.result) {
            is BlockTarget -> {
                if (BreakHandler.isAir(session.world[target.blockPosition])) return
                if (interactions.breaking.continueBreaking(target.blockPosition, target.direction)) {
                    interactions.swing(Hands.MAIN, InteractionComponents.ATTACK_ANIMATION, player.items.inventory[EquipmentSlots.MAIN_HAND])
                    interactions.punch()
                }
            }

            else -> interactions.breaking.stop()
        }
    }

    /** Statement 25. */
    fun attack(entity: Entity) {
        interactions.hotbar.sync()
        session.connection.send(AttackC2SP(entity.id ?: return))
        localAttack(entity)
        player.resetAttackStrength()
        if (player.abilities.instantBreak) interactions.breaking.delay = BreakHandler.DELAY
    }

    private fun mayInteract(entity: Entity): Boolean {
        val position = entity.physics.position
        return session.world.border.isInside(TargetHandler.block(position))
    }

    /** Statement 26. */
    fun localAttack(entity: Entity) {
        val identifier = entity.type.identifier
        if (identifier in UNATTACKABLE || (identifier in ARROWS && !TargetHandler.redirectable(entity))) return
        if (entity is ArmorStand && !mayInteract(entity)) return
        if (entity is InteractionEntity && !entity.isResponsive) return
        if (identifier in ATTACHED && (!mayInteract(entity) || accepts(entity))) return
        val strength = player.attackStrength(0.5f)
        player.attackCounter = 0
        if (entity is Projectile && TargetHandler.redirectable(entity) && entity.deflect()) return
        val attackDamage = if (player.isRiptideAttacking) player.autoSpinAttackDamage.toDouble() else player.attributes[MinecraftAttributes.ATTACK_DAMAGE]
        var damage = attackDamage * (0.2f + strength * strength * 0.8f)
        if (player.items.inventory[EquipmentSlots.MAIN_HAND]?.item?.identifier == MACE) damage += PerItemPredictions.maceSmashBonus(player.physics.fallDistance, player.isFlyingWithElytra)
        if (damage <= 0.0 || !accepts(entity)) return
        var knockback = player.attributes[MinecraftAttributes.ATTACK_KNOCKBACK].toFloat() / 2.0f
        if (player.isSprinting && strength > 0.9f) knockback += 0.5f
        if (knockback <= 0.0f) return
        if (entity !is PlayerEntity) {
            val yaw = (player.physics.rotation.yaw * InteractionMath.RADIANS).toDouble()
            val velocity = entity.physics.velocity
            velocity.x += (-SineTable.sin(yaw) * knockback).toDouble()
            velocity.y += 0.1
            velocity.z += (SineTable.cos(yaw) * knockback).toDouble()
        }
        player.physics.velocity.x *= 0.6
        player.physics.velocity.z *= 0.6
        player.isSprinting = false
    }

    private fun accepts(entity: Entity): Boolean {
        val identifier = entity.type.identifier
        val path = identifier.path
        return when {
            entity is PlayerEntity -> entity !== player
            path.endsWith("boat") || path.endsWith("raft") || path.endsWith("minecart") || identifier == SHULKER_BULLET -> true
            identifier == END_CRYSTAL || identifier in ATTACHED -> ProjectileMotion.hurts(entity, player, ProjectileMotion.source(session, PLAYER_ATTACK, player, player))
            else -> false
        }
    }

    /** Statement 27. */
    fun stab() {
        interactions.hotbar.sync()
        session.connection.send(PlayerActionC2SP(PlayerActionC2SP.Actions.STAB, sequence = 0))
        player.attackCounter = 0
        val stack = player.items.inventory[EquipmentSlots.MAIN_HAND]
        interactions.swing(Hands.MAIN, InteractionComponents.ATTACK_ANIMATION, stack)
        InteractionComponents.map(stack, InteractionComponents.PIERCING_WEAPON)?.get("sound")?.let { interactions.use.playSound(it, player.physics.position) }
    }

    companion object {
        const val MISS_TIME = 10
        private val SHULKER_BULLET = minecraft("shulker_bullet")
        private val END_CRYSTAL = minecraft("end_crystal")
        private val PLAYER_ATTACK = minecraft("player_attack")
        private val MACE = minecraft("mace")
        private val UNATTACKABLE = setOf("item", "experience_orb", "falling_block", "eye_of_ender", "firework_rocket").map { minecraft(it) }.toSet()
        private val ARROWS = setOf("arrow", "spectral_arrow", "trident").map { minecraft(it) }.toSet()
        private val ATTACHED = setOf("painting", "item_frame", "glow_item_frame", "leash_knot", "cushion").map { minecraft(it) }.toSet()
    }
}
