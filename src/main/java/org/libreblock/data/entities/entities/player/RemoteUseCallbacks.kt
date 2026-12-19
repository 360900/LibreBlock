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
package org.libreblock.data.entities.entities.player

import org.libreblock.data.SoundCategories
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.EntityEffects.itemData
import org.libreblock.data.entities.EntityEffects.particle
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.behavior.ConsumeParticle
import org.libreblock.data.registries.item.behavior.ItemData
import org.libreblock.data.registries.item.behavior.ItemUseCallbacks
import org.libreblock.data.registries.item.behavior.ItemUseState
import org.libreblock.data.registries.item.behavior.LocalStatusEffect
import org.libreblock.data.registries.item.behavior.SlotArrayInventoryOps

/** Item use of a remote living entity: its sounds are muted, its food, effects and cooldowns are not tracked. */
class RemoteUseCallbacks(private val entity: LivingEntity, override val state: ItemUseState) : ItemUseCallbacks {
    override val invulnerable get() = false
    override val infiniteMaterials get() = (entity as? PlayerEntity)?.gamemode == Gamemodes.CREATIVE
    override val foodLevel get() = 0
    override val saturation get() = 0.0f
    override val eyePosition get() = entity.physics.position.plus(y = entity.eyeHeight.toDouble())
    override val pitch get() = entity.physics.rotation.pitch
    override val yaw get() = entity.physics.rotation.yaw
    override val playerRandom get() = entity.random
    override val inventory get() = SlotArrayInventoryOps(emptyArray())
    override val registries get() = entity.session.registries
    override val tags get() = entity.session.tags

    override fun getHandStack(hand: Hands) = entity.equipment[hand.slot]
    override fun setHandStack(hand: Hands, stack: ItemStack?) {
        entity.equipment[hand.slot] = stack
    }

    override fun getEquipment(slot: EquipmentSlots) = entity.equipment[slot]
    override fun setEquipment(slot: EquipmentSlots, stack: ItemStack?) {
        entity.equipment[slot] = stack
    }

    override fun swingMainHandDefault() = Unit
    override fun playPlayerSound(sound: ResourceLocation, volume: Float, pitch: Float, category: SoundCategories) = Unit
    override fun playPlayerBoundSound(sound: ResourceLocation, volume: Float, pitch: Float, category: SoundCategories) = Unit
    override fun spawnConsumeParticle(particle: ConsumeParticle) = entity.particle(ITEM, particle.position, particle.velocity, entity.itemData(particle.stack))
    override fun updateFood(food: Int, saturation: Float) = Unit
    override fun addEffect(effect: LocalStatusEffect) = Unit
    override fun addCooldown(group: ResourceLocation, ticks: Int) = Unit
    override fun resolveTemplate(template: ItemData.Template) = template.resolve(entity.session.registries)

    private companion object {
        val ITEM = minecraft("item")
    }
}
