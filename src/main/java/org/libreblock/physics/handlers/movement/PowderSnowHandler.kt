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

package org.libreblock.physics.handlers.movement

import org.libreblock.data.Tickable
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.registries.blocks.state.isAir
import org.libreblock.data.registries.effects.attributes.AttributeOperations
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.effects.attributes.container.AttributeModifier
import org.libreblock.data.registries.effects.attributes.integrated.IntegratedAttributeModifiers
import org.libreblock.physics.entities.living.LivingEntityPhysics

class PowderSnowHandler(
    private val physics: LivingEntityPhysics<*>,
) : Tickable {
    private val entity = physics.entity
    private val container = entity.attributes.getOrCreate(MinecraftAttributes.MOVEMENT_SPEED)
    private var slowness = 0.0f

    private fun calculateSlowness(): Float {
        val ticks = entity.ticksFrozen
        if (ticks <= 0) {
            return 0.0f
        }
        if (entity.session.world[physics.getLandingPosition()].isAir()) return 0.0f

        val scale = minOf(ticks, 140) / 140.0f
        return scale * -0.05f
    }

    override fun tick() {
        if (entity !is LocalPlayerEntity) return // the server sets the slowness of every other entity, it reaches the client with its synced attributes
        val slowness = calculateSlowness()
        if (slowness == this.slowness || (slowness > 0.0f && IntegratedAttributeModifiers.POWDER_SNOW_SLOW !in container)) {
            return
        }
        this.slowness = slowness
        container -= IntegratedAttributeModifiers.POWDER_SNOW_SLOW
        container += AttributeModifier("Powder snow slow", IntegratedAttributeModifiers.POWDER_SNOW_SLOW, slowness.toDouble(), AttributeOperations.ADD)
    }
}
