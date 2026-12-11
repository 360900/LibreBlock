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

package org.libreblock.input.interaction

import de.bixilon.kutil.cast.CastUtil.nullCast
import de.bixilon.kutil.rate.RateLimiter
import org.libreblock.camera.target.targets.EntityTarget
import org.libreblock.data.Tickable
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.registries.effects.vision.VisionEffect
import org.libreblock.data.registries.enchantment.tool.weapon.WeaponEnchantment
import org.libreblock.data.registries.fluid.fluids.WaterFluid
import org.libreblock.gui.rendering.particle.types.norender.emitter.EntityEmitterParticle
import org.libreblock.gui.rendering.particle.types.render.texture.simple.damage.CritParticle
import org.libreblock.gui.rendering.particle.types.render.texture.simple.damage.EnchantedHitParticle
import org.libreblock.physics.parts.climbing.ClimbingPhysics.isClimbing
import org.libreblock.protocol.packets.c2s.play.entity.interact.AttackC2SP

class AttackHandler(
    val interactions: InteractionManager,
) : Tickable {
    private val player = interactions.session.player
    private val rateLimiter = RateLimiter()
    private var cooldown = 0

    fun tryAttack(target: EntityTarget? = interactions.camera.target.target?.nullCast()) {
        if (target == null) return
        rateLimiter.perform { attack(target) }
    }

    private fun setCooldown() {
        if (player.gamemode == Gamemodes.CREATIVE) {
            return
        }
        cooldown = COOLDOWN
    }

    private fun forceAttack(target: EntityTarget) {
        if (cooldown > 0) {
            return
        }

        if (target.distance >= ATTACK_DISTANCE) {
            setCooldown()
            return
        }

        val entity = target.entity
        if (!entity.onAttack(player)) {
            return
        }

        interactions.session.connection.send(AttackC2SP(target.entity.id ?: return))
        if (player.gamemode == Gamemodes.SPECTATOR) {
            return
        }

        val sharpnessLevel = player.equipment[EquipmentSlots.MAIN_HAND]?.enchanting?.enchantments?.get(WeaponEnchantment.Sharpness) ?: 0

        val critical = (cooldown / COOLDOWN.toFloat()) > 0.9f && player.physics.fallDistance != 0.0f && !player.physics.onGround && !player.physics().isClimbing() && (player.physics.submersion[WaterFluid]) <= 0.0f && player.effects[VisionEffect.Blindness] == null && player.attachment.vehicle == null && entity is LivingEntity
        // TODO: use attack speed entity attribute

        val particle = interactions.session.world.particle ?: return

        if (critical) {
            particle += EntityEmitterParticle(interactions.session, entity, CritParticle)
        }

        if (sharpnessLevel > 0) {
            // ToDo: Entity animations
            particle += EntityEmitterParticle(interactions.session, entity, EnchantedHitParticle)
        }
    }


    private fun attack(target: EntityTarget) {
        if (player.activelyRiding || interactions.breaking.digging.status != null || interactions.use.long.isUsing) {
            return
        }
        forceAttack(target)
        player.hands.resetSwap()
        interactions.swingHand(Hands.MAIN)
    }

    override fun tick() {
        cooldown--
    }

    companion object {
        const val ATTACK_DISTANCE = 3.0
        const val COOLDOWN = 10
    }
}
